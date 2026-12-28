package com.nxextras.music

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nxextras.core.Net
import org.json.JSONArray
import java.io.File
import java.net.URLEncoder

/** One saved station: stations.txt's `Name|URL|Genre|Slogan`, and `|Country|Logo|ID` after it where the Boombrick look knows them. */
data class Station(val name: String, val url: String, val genre: String = "", val slogan: String = "",
                   val country: String = "", val logo: String = "", val id: String = "") {
    fun line(): String {
        val more = listOf(country, logo.takeIf { '|' !in it }.orEmpty(), id)
        return (listOf(name, url, genre, slogan) + if (more.all { it.isEmpty() }) emptyList() else more).joinToString("|")
    }

    companion object {
        fun read(line: String): Station? {
            val p = line.trimEnd('\r').split('|')
            if (p.size < 2 || p[0].isBlank() || p[1].isBlank()) return null
            fun at(i: Int) = p.getOrElse(i) { "" }
            return Station(p[0], p[1].trim(), if (at(2).equals("unknown", true)) "" else at(2), at(3), at(4), at(5), at(6))
        }
    }
}
data class Country(val code: String, val name: String)

/**
 * NX Redux's Online Radio stations (radio.c, radio_catalog.c): an empty list until the user saves some,
 * stations.txt (re-read when it changes on the card), and the radio-browser.info catalogue by
 * country with the home country first.
 */
object Radio {
    private const val RB = "https://all.api.radio-browser.info"
    const val UA = "NXExtras/1.0"

    lateinit var dir: File; private set
    val stations = mutableStateListOf<Station>()
    var userStations by mutableStateOf(false); private set
    var countries by mutableStateOf<List<Country>>(emptyList()); private set
    private val catalogue = HashMap<String, List<Station>>()
    private var seenMtime = 0L
    private var seenSize = -1L
    private var ready = false

    /** Where stations.txt lives, as the help page tells the user. */
    val stationsPath: String get() = "Android/data/com.nxextras/files/music-player/radio/stations.txt"

    fun init(ctx: Context) {
        if (ready) return
        ready = true
        dir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "music-player/radio")
        stations.clear()
        load()
    }

    private val file: File get() = File(dir, "stations.txt")

    /** Radio_getStations: picks up edits made to stations.txt on the card. */
    fun refresh() {
        val f = file
        if (f.exists() && (f.lastModified() != seenMtime || f.length() != seenSize)) load()
    }

    private fun note() { file.let { seenMtime = it.lastModified(); seenSize = it.length() } }

    private fun load() {
        val f = file
        if (!f.exists()) return
        val out = f.readLines().mapNotNull(Station::read)
        stations.clear(); stations += out
        note()
        if (out.isNotEmpty()) userStations = true
    }

    private fun clean(genre: String) = if (genre.equals("unknown", true)) "" else genre

    private fun save() {
        dir.mkdirs()
        file.writeText(stations.joinToString("") { it.line() + "\n" })
        note()
        if (stations.isNotEmpty()) userStations = true
    }

    fun exists(url: String) = stations.any { it.url == url }
    /** Radio_addStation + save. NX Redux stops at 32, this one doesn't. */
    fun add(s: Station) { stations += s.copy(genre = clean(s.genre)); save() }
    fun removeAt(i: Int) { if (i in stations.indices) { stations.removeAt(i); save() } }
    fun removeByUrl(url: String) { val i = stations.indexOfFirst { it.url == url }; if (i >= 0) removeAt(i) }

    /* ------------------------------------------------ radio-browser.info catalogue (cached like NetCache_ensure) */

    private fun cached(url: String, name: String, force: Boolean): String {
        val cache = File(dir, "cache/$name")
        if (!force && cache.exists() && cache.length() > 0) return cache.readText()
        val r = Net.get(url, UA)
        if (r.code !in 200..299) throw java.io.IOException("HTTP ${r.code}")
        cache.parentFile?.mkdirs(); cache.writeBytes(r.body)
        return r.text
    }

    /** Countries with stations, A to Z, the device's own country first. Returns the count, or -1 on a network error. */
    fun loadCountries(force: Boolean): Int = try {
        val a = JSONArray(cached("$RB/json/countries", "countries.json", force))
        val list = (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.optInt("stationcount") > 0 && it.optString("iso_3166_1").length == 2 && it.optString("name").isNotBlank() }
            .map { Country(it.getString("iso_3166_1").uppercase(), it.getString("name")) }
            .distinctBy { it.code }
            .sortedBy { it.name.lowercase() }
        val home = homeCountry()
        countries = list.sortedBy { if (it.code == home) 0 else 1 }
        countries.size
    } catch (e: Exception) { -1 }

    fun countryName(code: String) = countries.firstOrNull { it.code == code }?.name ?: "Stations"

    /** The 100 most-voted working stations of a country, sorted by name for the list. -1 on a network error. */
    fun loadStations(code: String, force: Boolean): Int = try {
        val url = "$RB/json/stations/bycountrycodeexact/${URLEncoder.encode(code, "UTF-8")}?hidebroken=true&order=votes&reverse=true&limit=100"
        val a = JSONArray(cached(url, "${code.filter { it.isLetterOrDigit() }}.json", force))
        val seen = HashSet<String>()
        val out = ArrayList<Station>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val u = o.optString("url_resolved").ifBlank { o.optString("url") }.trim()
            val name = o.optString("name").trim().replace('|', '/')
            if (u.isBlank() || name.isBlank() || !seen.add(u)) continue
            val tag = o.optString("tags").split(',').firstOrNull()?.trim().orEmpty().replace('|', '/')
            val codec = o.optString("codec").trim(); val br = o.optInt("bitrate")
            val slogan = if (codec.isNotEmpty() && br > 0) "$codec · ${br}kbps" else codec
            out += Station(name, u, clean(tag), slogan)
        }
        catalogue[code] = out.sortedBy { it.name.lowercase() }
        out.size
    } catch (e: Exception) { catalogue.remove(code); -1 }

    fun catalogue(code: String): List<Station> = catalogue[code].orEmpty()

    /** TZ_currentCountryCode: the region of the device's time zone (Asia/Calcutta -> IN). */
    private fun homeCountry(): String = try {
        android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().id)
    } catch (e: Exception) { "" }

    /** "Artist - Title" from the stream's ICY title, as NX Redux splits it. */
    fun splitIcy(s: String?): Pair<String, String> {
        val t = s?.trim().orEmpty()
        val i = t.indexOf(" - ")
        return if (i > 0) t.substring(0, i).trim() to t.substring(i + 3).trim() else "" to t
    }
}
