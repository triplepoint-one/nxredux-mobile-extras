package com.nxextras.racing

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * RaceSlate's runtime (main.c minus drawing): downloaded seasons, the background refresh from Jolpica and Open-Meteo,
 * favourites, settings and the first-launch notice. Files live in filesDir/racing with the pak's names
 * (snapshot.json, weather.json, seasons/YYYY/snapshot.json, favorites.txt, settings.txt, acknowledged).
 * The pak bundles its seasons. This app doesn't: Jolpica's data is CC BY-NC-SA 4.0, which a GPL-3.0 app can't pass on,
 * so each season is downloaded when it is first opened.
 */
class RacingRuntime(private val ctx: Context) {
    val app = RacingApp()
    var season = RsSeason.EMPTY; private set
    var standings = RsStandings.EMPTY; private set
    var weather = RsWeather.EMPTY; private set
    var results = ResultsCatalog(); private set
    val profiles = ProfileCatalog()
    val reference: Map<String, CircuitRef>
    val atlas: List<AtlasEntry>
    private val careers: List<RacingDecode.CareerRow>
    var status = "SAVED DATA · Y TO REFRESH"
    var favoriteDriver = ""; private set
    var favoriteConstructor = ""; private set
    var firstLaunch = false; private set
    var haptics = true; private set
    var hapticAvailable = false; private set
    var weatherLive = false; private set
    var textSize = 0; private set
    var latestSeason = 0; private set
    private var nowShift = 0L
    var fontsChanged = false
    private var lastRefreshAt = 0L
    private val dataDir = File(ctx.filesDir, "racing")
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)

    private class Refresh(val requested: Int) {
        @Volatile var ready = false
        var success = false
        var season = RsSeason.EMPTY; var standings = RsStandings.EMPTY; var weather = RsWeather.EMPTY
        var weatherLive = false; var results = ResultsCatalog(); var status = ""
    }
    @Volatile private var refresh: Refresh? = null

    fun now(): Long = System.currentTimeMillis() / 1000 + nowShift
    fun setNow(utc: Long) { nowShift = if (utc > 0) utc - System.currentTimeMillis() / 1000 else 0 }

    init {
        dataDir.mkdirs()
        loadSettings()
        reference = RacingDecode.reference(asset("reference/history.tsv") ?: "")
        careers = RacingDecode.careers(asset("reference/profiles.tsv") ?: "")
        atlas = RacingDecode.atlas(asset("circuits/atlas.tsv") ?: "")
        if (!loadData()) status = "NO RACE DATA YET · Y TO DOWNLOAD"
        latestSeason = season.season
        loadFavorites()
        hapticAvailable = vibrator?.hasVibrator() == true
        firstLaunch = !File(dataDir, "acknowledged").exists()
        if (firstLaunch) app.overlay = Overlay.DISCLAIMER
    }

    /** What main() does after the first frame: fetch live data when there is no forecast yet. */
    fun start(offline: Boolean) {
        if (offline) status = if (season.events.isEmpty()) "OFFLINE · NO RACE DATA YET" else "OFFLINE · SAVED DATA"
        else if (weather.points.isEmpty()) startRefresh()
    }

    // ---- files

    private fun asset(name: String): String? = try { ctx.assets.open("racing/$name").bufferedReader().use { it.readText() } } catch (e: Exception) { null }
    private fun read(f: File): String? = try { if (f.isFile) f.readText() else null } catch (e: Exception) { null }
    private fun writeAtomic(f: File, text: String): Boolean = try {
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp"); tmp.writeText(text)
        tmp.renameTo(f)
    } catch (e: Exception) { false }
    private fun json(text: String?): JSONObject? = try { text?.let { JSONObject(it) } } catch (e: Exception) { null }

    // ---- seasons

    private class Decoded(val season: RsSeason, val standings: RsStandings, val weather: RsWeather, val results: ResultsCatalog)

    /** decode_snapshot_text. */
    private fun decodeSnapshot(root: JSONObject?): Decoded? {
        root ?: return null
        val s = root.optJSONObject("schedule"); val d = root.optJSONObject("drivers"); val c = root.optJSONObject("constructors")
        if (s == null || d == null || c == null) return null
        val season = RacingDecode.schedule(s) ?: return null
        val drivers = RacingDecode.drivers(d) ?: return null
        val cons = RacingDecode.constructors(c) ?: if (season.season >= 1958) return null else emptyList()
        val results = ResultsCatalog()
        root.optJSONObject("results")?.let { RacingDecode.results(it, ResultKind.RACE, results) }
        root.optJSONObject("qualifying")?.let { RacingDecode.results(it, ResultKind.QUALIFYING, results) }
        root.optJSONObject("sprint")?.let { RacingDecode.results(it, ResultKind.SPRINT, results) }
        val w = root.optJSONObject("weather")?.let { RacingDecode.weather(it) } ?: RsWeather.EMPTY
        return Decoded(season, RsStandings(drivers.season, drivers.round, drivers.drivers, cons), w, results)
    }

    private fun apply(dec: Decoded, progression: JSONObject?) {
        season = dec.season; standings = dec.standings; results = dec.results
        profiles.buildSeason(standings, results, standings.round >= season.events.size); profiles.applyCareer(careers); profiles.applyProgression(progression)
    }

    /** load_cached_season: a season downloaded earlier. */
    private fun loadCachedSeason(year: Int): Boolean {
        val root = json(read(File(dataDir, "seasons/$year/snapshot.json"))) ?: return false
        val dec = decodeSnapshot(root) ?: return false
        weather = dec.weather; weatherLive = false
        apply(dec, root.optJSONObject("progression"))
        return true
    }

    /** load_data: the current season from the last refresh. False when nothing has been downloaded yet. */
    fun loadData(): Boolean {
        val root = json(read(File(dataDir, "snapshot.json"))) ?: return false
        val dec = decodeSnapshot(root) ?: return false
        val saved = dec.weather.points.isNotEmpty()
        weather = if (saved) dec.weather else RacingDecode.weather(json(read(File(dataDir, "weather.json")))) ?: weather
        apply(dec, root.optJSONObject("progression"))
        return true
    }

    fun selectUpcomingCalendar() {
        val next = season.next(now())
        val idx = next?.let { season.events.indexOf(it.first) } ?: (season.events.size - 1).coerceAtLeast(0)
        app.setCursor(Route.CALENDAR, idx)
    }

    private fun requestSeason(delta: Int) {
        if (season.events.isEmpty()) { status = "NO RACE DATA YET · Y TO DOWNLOAD"; return }
        val target = season.season + delta
        if (target < 1950) { status = "1950 IS THE FIRST CHAMPIONSHIP SEASON"; return }
        if (target > latestSeason) { status = "$latestSeason IS THE LATEST AVAILABLE SEASON"; return }
        if (target == latestSeason) { if (loadData()) { selectUpcomingCalendar(); status = "$target CURRENT SEASON RESTORED" }; return }
        if (loadCachedSeason(target)) { app.setCursor(app.route, 0); status = "$target SEASON · OFFLINE CACHE"; return }
        if (refresh != null) { status = "WAIT FOR THE CURRENT DOWNLOAD"; return }
        lastRefreshAt = System.currentTimeMillis()
        status = "DOWNLOADING $target SEASON…"
        launch(Refresh(target))
    }

    // ---- refresh

    private fun startRefresh() {
        if (refresh != null) return
        val t = System.currentTimeMillis()
        if (lastRefreshAt != 0L && t - lastRefreshAt < 60000) { status = "ONE REFRESH A MINUTE · TRY AGAIN SOON"; return }
        lastRefreshAt = t
        status = "REFRESHING VERIFIED HTTPS DATA…"
        launch(Refresh(0))
    }

    private fun launch(task: Refresh) {
        refresh = task
        val base = season
        Thread({ runRefresh(task, base) }, "racing-refresh").start()
    }

    private fun get(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "NX-Extras/1.0 (Racing; Android)")
        try { if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null } finally { c.disconnect() }
    } catch (e: Exception) { null }

    /**
     * The pak asks for limit=1000, but Jolpica now serves at most 100 rows a page, which cut the current season's
     * results off after round 5. This walks the pages and joins rows of the same round back together.
     */
    private fun getPaged(base: String, key: String): String? {
        var offset = 0; var total = Int.MAX_VALUE
        val races = LinkedHashMap<String, JSONObject>()
        var season = ""
        while (offset < total) {
            if (offset > 0) Thread.sleep(300)
            val root = json(get("$base?limit=100&offset=$offset")) ?: return null
            val mr = root.optJSONObject("MRData") ?: return null
            total = mr.optString("total", "0").toIntOrNull() ?: 0
            val table = mr.optJSONObject("RaceTable") ?: return null
            season = table.optString("season", season)
            val arr = table.optJSONArray("Races") ?: return null
            var rows = 0
            for (i in 0 until arr.length()) {
                val race = arr.optJSONObject(i) ?: continue
                val r = race.optString("round")
                val add = race.optJSONArray(key) ?: continue
                rows += add.length()
                val have = races[r]
                if (have == null) races[r] = race
                else { val into = have.optJSONArray(key) ?: org.json.JSONArray().also { have.put(key, it) }; for (j in 0 until add.length()) into.put(add.get(j)) }
            }
            if (rows == 0) break
            offset += 100
        }
        val out = org.json.JSONArray(); races.values.forEach { out.put(it) }
        return JSONObject().put("MRData", JSONObject().put("total", "$total").put("RaceTable", JSONObject().put("season", season).put("Races", out))).toString()
    }

    /** refresh_thread. */
    private fun runRefresh(task: Refresh, base: RsSeason) {
        val requested = task.requested
        val api = "https://api.jolpi.ca/ergast/f1"
        val scheduleText = get(if (requested > 0) "$api/$requested.json?limit=100" else "$api/current.json?limit=100")
        val parsed = RacingDecode.schedule(json(scheduleText))
        val newSeason = parsed ?: base
        var ok = parsed != null
        var driversText: String? = null; var consText: String? = null; var resultsText: String? = null
        var qualiText: String? = null; var sprintText: String? = null
        var drivers: RsStandings? = null; var cons: List<ConstructorStanding> = emptyList()
        val res = ResultsCatalog()
        if (ok) {
            val y = newSeason.season
            driversText = get("$api/$y/driverstandings.json?limit=100"); drivers = RacingDecode.drivers(json(driversText))
            ok = drivers != null
            consText = get("$api/$y/constructorstandings.json?limit=100")
            val c = RacingDecode.constructors(json(consText))
            val consOk = c != null || (y < 1958 && consText != null)
            cons = c ?: emptyList()
            ok = ok && consOk
        }
        var qualiValid = false; var sprintValid = false
        if (ok) {
            val y = newSeason.season
            Thread.sleep(300); resultsText = getPaged("$api/$y/results.json", "Results")
            ok = resultsText != null && RacingDecode.results(json(resultsText), ResultKind.RACE, res)
            Thread.sleep(300); qualiText = getPaged("$api/$y/qualifying.json", "QualifyingResults")
            qualiValid = qualiText != null && RacingDecode.results(json(qualiText), ResultKind.QUALIFYING, res)
            Thread.sleep(300); sprintText = getPaged("$api/$y/sprint.json", "SprintResults")
            sprintValid = sprintText != null && RacingDecode.results(json(sprintText), ResultKind.SPRINT, res)
        }
        var w = RsWeather.EMPTY; var weatherFetched = false; var weatherText: String? = null; var weatherOk = false
        if (requested == 0) {
            val next = newSeason.next(System.currentTimeMillis() / 1000)
            if (next != null) {
                val e = next.first
                val url = String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.6f&longitude=%.6f&hourly=temperature_2m,precipitation_probability,wind_speed_10m&timezone=UTC&wind_speed_unit=kmh&forecast_days=16", e.latitude, e.longitude)
                weatherText = get(url)
                RacingDecode.weather(json(weatherText))?.let { w = it; weatherOk = true; weatherFetched = true }
            }
        }
        if (weatherFetched) writeAtomic(File(dataDir, "weather.json"), weatherText!!)
        var cachedWeather: String? = null
        if (ok && !weatherFetched && requested == 0) {
            val cached = json(read(File(dataDir, "snapshot.json")))?.optJSONObject("weather")
            RacingDecode.weather(cached)?.let { w = it; cachedWeather = cached.toString(); weatherOk = true }
        }
        if (ok) {
            val empty = "{\"MRData\":{\"RaceTable\":{\"Races\":[]}}}"
            val gen = "{\"schedule\":$scheduleText,\"drivers\":$driversText,\"constructors\":$consText,\"results\":$resultsText," +
                "\"qualifying\":${if (qualiValid) qualiText else empty},\"sprint\":${if (sprintValid) sprintText else empty}," +
                "\"weather\":${if (weatherFetched) weatherText else cachedWeather ?: "null"}}"
            val path = if (requested > 0) File(dataDir, "seasons/${newSeason.season}/snapshot.json") else File(dataDir, "snapshot.json")
            ok = writeAtomic(path, gen)
        }
        if (ok) {
            task.season = newSeason; task.standings = RsStandings(drivers!!.season, drivers.round, drivers.drivers, cons)
            task.weather = w; task.weatherLive = weatherFetched; task.results = res
            task.status = if (requested > 0) "${newSeason.season} SEASON DOWNLOADED · CACHED OFFLINE"
                else if (weatherFetched) "ONLINE DATA AND WEATHER UPDATED"
                else if (weatherOk) "RACE DATA UPDATED · CACHED WEATHER KEPT" else "RACE DATA UPDATED · WEATHER UNAVAILABLE"
        } else if (weatherFetched) { task.weather = w; task.weatherLive = true; task.status = "WEATHER UPDATED · RACE DATA SOURCE UNAVAILABLE" }
        else task.status = if (base.events.isEmpty()) "DOWNLOAD FAILED · Y TO TRY AGAIN" else "REFRESH FAILED · SAVED DATA KEPT"
        task.success = ok
        task.ready = true
    }

    /** The main loop's check on the worker. Returns true when the screen changed. */
    fun poll(): Boolean {
        val t = refresh ?: return false
        if (!t.ready) return false
        if (t.weather.points.isNotEmpty()) { weather = t.weather; weatherLive = t.weatherLive }
        if (t.success) {
            season = t.season; standings = t.standings; results = t.results
            profiles.buildSeason(standings, results, standings.round >= season.events.size); profiles.applyCareer(careers)
            app.setCursor(app.route, 0)
            if (t.requested == 0) latestSeason = season.season
        }
        status = t.status
        refresh = null
        return true
    }

    // ---- input

    /** One button press, then the requests the press raised, as the pak's main loop handles them. */
    fun onAction(a: Action) {
        val before = app.route
        app.dispatch(a)
        pulse()
        if (app.route == Route.NEXT && season.season != latestSeason) loadData()
        if (before != Route.CALENDAR && app.route == Route.CALENDAR && season.season == latestSeason) selectUpcomingCalendar()
        val d = app.seasonDelta; app.seasonDelta = 0
        if (d != 0) requestSeason(d)
        if (app.refreshRequested) { app.refreshRequested = false; startRefresh() }
        if (app.favoriteRequested) { app.favoriteRequested = false; saveFavorite() }
        if (app.acknowledgementRequested) { app.acknowledgementRequested = false; if (firstLaunch) acknowledge() }
        if (app.settingsActionRequested) { app.settingsActionRequested = false; performSetting() }
        if (firstLaunch && app.overlay == Overlay.NONE) app.overlay = Overlay.DISCLAIMER
        clamp()
    }

    /** The pak lets the cursor run past the last row; here it stops on it. */
    private fun clamp() {
        if (app.overlay == Overlay.DETAIL && season.events.isEmpty()) app.overlay = Overlay.NONE   // nothing to open yet
        when (app.route) {
            Route.CALENDAR -> if (season.events.isNotEmpty()) app.cursor = minOf(app.cursor, season.events.size - 1)
            Route.STANDINGS -> {
                val n = if (app.standingsMode == StandingsMode.CONSTRUCTORS) standings.constructors.size else standings.drivers.size
                if (n > 0) app.cursor = minOf(app.cursor, n - 1)
            }
            else -> {}
        }
        if (app.overlay == Overlay.DETAIL && app.route == Route.CALENDAR && app.detailMode != DetailMode.HISTORY) {
            val ev = season.events.getOrNull(minOf(app.cursor, season.events.size - 1))
            val kind = when (app.detailMode) { DetailMode.RACE -> ResultKind.RACE; DetailMode.QUALIFYING -> ResultKind.QUALIFYING; else -> ResultKind.SPRINT }
            val n = ev?.let { results.find(it.round, kind)?.entries?.size } ?: 0
            app.detailCursor = app.detailCursor.coerceIn(0, maxOf(0, n - 1))
        }
    }

    private fun pulse() {
        if (!haptics || !hapticAvailable) return
        try { vibrator?.vibrate(VibrationEffect.createOneShot(24, VibrationEffect.DEFAULT_AMPLITUDE)) } catch (e: Exception) {}
    }

    // ---- favourites, notice, settings

    private fun loadFavorites() {
        read(File(dataDir, "favorites.txt"))?.lineSequence()?.forEach {
            if (it.startsWith("driver=")) favoriteDriver = it.substring(7).trim()
            else if (it.startsWith("constructor=")) favoriteConstructor = it.substring(12).trim()
        }
    }

    private fun saveFavorite() {
        val i = app.cursor
        if (app.standingsMode == StandingsMode.CONSTRUCTORS) {
            favoriteConstructor = standings.constructors.getOrNull(i)?.id ?: return; status = "FAVORITE CONSTRUCTOR SAVED"
        } else {
            favoriteDriver = standings.drivers.getOrNull(i)?.id ?: return; status = "FAVORITE DRIVER SAVED"
        }
        if (!writeAtomic(File(dataDir, "favorites.txt"), "driver=$favoriteDriver\nconstructor=$favoriteConstructor\n")) status = "FAVORITE COULD NOT BE SAVED"
    }

    private fun acknowledge() {
        if (writeAtomic(File(dataDir, "acknowledged"), "Racing notice acknowledged\n")) { firstLaunch = false; if (refresh == null) status = if (season.events.isEmpty()) "NO RACE DATA YET · Y TO DOWNLOAD" else "SAVED DATA · Y TO REFRESH" }
        else status = "ACKNOWLEDGEMENT COULD NOT BE SAVED"
    }

    private fun loadSettings() {
        val t = read(File(dataDir, "settings.txt")) ?: return
        if (t.contains("haptics=0")) haptics = false
        Regex("text_size=(\\d)").find(t)?.groupValues?.get(1)?.toIntOrNull()?.let { if (it in 0..2) textSize = it }
    }
    private fun saveSettings() { writeAtomic(File(dataDir, "settings.txt"), "haptics=${if (haptics) 1 else 0}\ntext_size=$textSize\n") }

    private fun performSetting() {
        when (Setting.entries[app.settingsCursor]) {
            Setting.HAPTICS -> {
                if (!hapticAvailable) { status = "HAPTICS UNSUPPORTED ON THIS DEVICE"; return }
                haptics = !haptics; saveSettings(); status = "HAPTICS ${if (haptics) "ENABLED" else "DISABLED"}"
            }
            Setting.TEXT_SIZE -> { textSize = (textSize + 1) % 3; fontsChanged = true; saveSettings(); status = "TEXT SIZE ${TEXT_SIZE_LABELS[textSize]}" }
            Setting.CLEAR_CACHE -> {
                File(dataDir, "snapshot.json").delete(); File(dataDir, "weather.json").delete()
                File(dataDir, "seasons").deleteRecursively()
                season = RsSeason.EMPTY; standings = RsStandings.EMPTY; results = ResultsCatalog(); weather = RsWeather.EMPTY
                profiles.profiles.clear(); latestSeason = 0
                status = "DOWNLOADED DATA CLEARED · Y DOWNLOADS IT AGAIN"
            }
            Setting.LICENSES -> status = "JOLPICA CC BY-NC-SA · F1DB/OPEN-METEO CC BY · FONTS OFL"
        }
    }

    companion object { val TEXT_SIZE_LABELS = arrayOf("COMPACT", "STANDARD", "LARGE") }
}
