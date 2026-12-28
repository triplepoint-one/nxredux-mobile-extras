package com.nxextras.music.boombrick

import com.nxextras.music.Station
import org.json.JSONArray
import java.net.URLEncoder
import java.util.concurrent.Executor

/* Radio Browser's lists, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/radio/client.go and directory.go. */

/** A country or a genre, and how many stations it has. */
class Count(val name: String, val code: String, val stations: Int)

/** Stations and what they can be sorted by, most listened first. A list is good for ten minutes, one that didn't come is asked for again after 30 seconds. */
class Stations(work: Executor, back: Executor, changed: () -> Unit, now: () -> Long,
               stations: (String) -> List<Station> = ::loadStations, counts: (String) -> List<Count> = ::loadCounts) {
    private val lists = Known<String, List<Station>>(work, back, 40, changed, ::lasts, now, stations)
    private val sorts = Known<String, List<Count>>(work, back, 4, changed, ::lasts, now, counts)
    private fun lasts(l: List<*>?): Long = if (l == null) 30_000 else 600_000

    /** Null until an answer has come. */
    fun list(q: String): List<Station>? = lists.get(q)
    fun counts(q: String): List<Count>? = sorts.get(q)
    fun failed(q: String) = lists.failed(q) || sorts.failed(q)
    fun retry() { lists.retry(); sorts.retry() }

    companion object {
        private const val BASE = "https://all.api.radio-browser.info/json/"
        private const val LAST = "&reverse=true&hidebroken=true"
        private fun find(q: String) = BASE + "stations/search?" + q + "&order=clickcount" + LAST
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        val TOP = find("limit=100")
        fun country(code: String) = find("countrycode=" + enc(code) + "&limit=300")
        fun genre(tag: String) = find("tag=" + enc(tag) + "&tagExact=true&limit=300")
        fun search(name: String) = find("name=" + enc(name.trim()) + "&limit=100")
        const val COUNTRIES = BASE + "countries?order=stationcount" + LAST
        const val GENRES = BASE + "tags?order=stationcount&limit=200" + LAST

        /** A station from the fields Radio Browser has for it, or null for one that can't be played. */
        fun read(field: (String) -> String): Station? {
            fun get(k: String) = field(k).trim().replace('|', '/')
            val url = field("url_resolved").trim().ifEmpty { field("url").trim() }; val name = get("name")
            if (url.isEmpty() || name.isEmpty()) return null
            val codec = get("codec").uppercase().takeIf { it != "UNKNOWN" }.orEmpty(); val kbps = get("bitrate").toIntOrNull() ?: 0
            return Station(name, url, get("tags").split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(3).joinToString(", "),
                listOf(codec, if (kbps > 0) "${kbps}kbps" else "").filter { it.isNotEmpty() }.joinToString(" · "), get("country"), field("favicon").trim(), get("stationuuid"))
        }

        private fun loadStations(url: String): List<Station> = JSONArray(String(fetch(url)!!)).all().mapNotNull { o -> read { o.text(it) } }.distinctBy { it.url }
        private fun loadCounts(url: String): List<Count> = JSONArray(String(fetch(url)!!)).all()
            .map { Count(it.text("name").trim(), it.text("iso_3166_1").trim(), it.optInt("stationcount")) }
            .filter { it.name.isNotEmpty() && it.stations > 0 && (url != COUNTRIES || it.code.isNotEmpty()) }
    }
}

private val FORMAT = Regex("""(?:([A-Z][A-Z0-9+,/ ]*)(?: · |$))?(?:(\d+)kbps)?""")

/** The codec and the bitrate from a station's entry, "" and 0 for what isn't there. */
fun Station.codec(): Pair<String, Int> = FORMAT.matchEntire(slogan)?.let { it.groupValues[1].trim() to (it.groupValues[2].toIntOrNull() ?: 0) } ?: ("" to 0)

/** The second line of a station's row: "India · MP3 128 kbps · news, hindi". */
fun Station.about(): String {
    val (codec, kbps) = codec()
    return listOf(country, listOf(codec, if (kbps > 0) "$kbps kbps" else "").filter { it.isNotEmpty() }.joinToString(" "), genre.split(", ").take(2).joinToString(", ")).filter { it.isNotEmpty() }.joinToString(" · ")
}
