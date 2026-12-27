package com.nxextras.racing

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

/*
 * RaceSlate's data model and decoders (rs_season.c, rs_standings.c, rs_results.c, rs_weather.c, rs_reference.c,
 * rs_circuit_atlas.c, rs_profiles.c, rs_timezone.c), ported one function at a time. Times are UTC epoch seconds.
 * RaceSlate is GPL-3.0 (github.com/Lin0u0/nextui-raceslate-pak); this port keeps that licence.
 */

enum class SessionKind(val label: String) {
    PRACTICE_1("PRACTICE 1"), PRACTICE_2("PRACTICE 2"), PRACTICE_3("PRACTICE 3"),
    SPRINT_QUALIFYING("SPRINT QUALIFYING"), SPRINT("SPRINT"), QUALIFYING("QUALIFYING"), RACE("RACE")
}

class RsSession(val kind: SessionKind, val startsAt: Long)

class RsEvent(
    val round: Int, val name: String, val circuitId: String, val circuitName: String, val locality: String,
    val country: String, val latitude: Double, val longitude: Double, val sprintWeekend: Boolean,
    val timeEstimated: Boolean, val sessions: List<RsSession>,
)

class RsSeason(val season: Int, val events: List<RsEvent>) {
    /** rs_season_next_session plus event_for_session: the first session after [now] and its weekend. */
    fun next(now: Long): Pair<RsEvent, RsSession>? {
        var best: Pair<RsEvent, RsSession>? = null
        for (e in events) for (s in e.sessions) if (s.startsAt > now && (best == null || s.startsAt < best.second.startsAt)) best = e to s
        return best
    }
    companion object { val EMPTY = RsSeason(0, emptyList()) }
}

class DriverStanding(val position: Int, val points: Double, val wins: Int, val id: String, val code: String,
                     val givenName: String, val familyName: String, val constructorName: String)
class ConstructorStanding(val position: Int, val points: Double, val wins: Int, val id: String, val name: String)
class RsStandings(val season: Int, val round: Int, val drivers: List<DriverStanding>, val constructors: List<ConstructorStanding>) {
    companion object { val EMPTY = RsStandings(0, 0, emptyList(), emptyList()) }
}

enum class ResultKind { QUALIFYING, SPRINT, RACE }
class ClassEntry(val position: Int, val grid: Int, val laps: Int, val points: Double, val driverId: String, val driverCode: String,
                 val driverName: String, val constructorId: String, val constructorName: String, val status: String,
                 val time: String, val q1: String, val q2: String, val q3: String, val fastestLap: Boolean)
class Classification(val round: Int, val kind: ResultKind, val entries: List<ClassEntry>)
class ResultsCatalog(val list: MutableList<Classification> = ArrayList()) {
    fun find(round: Int, kind: ResultKind): Classification? = list.firstOrNull { it.round == round && it.kind == kind }
}

class WeatherPoint(val time: Long, val temperatureC: Double, val rainProbability: Int, val windKmh: Double)
class RsWeather(val points: List<WeatherPoint>) {
    /** rs_weather_nearest: the hourly point closest to [t], if within 90 minutes. */
    fun nearest(t: Long): WeatherPoint? {
        var best: WeatherPoint? = null; var d = Long.MAX_VALUE
        for (p in points) { val x = abs(p.time - t); if (x < d) { d = x; best = p } }
        return if (d <= 5400) best else null
    }
    companion object { val EMPTY = RsWeather(emptyList()) }
}

class CircuitRef(val id: String, val lengthKm: Double, val turns: Int, val direction: String, val firstYear: Int, val races: Int,
                 val lapRecord: String, val recordDriver: String, val recordYear: Int, val recentWinners: String,
                 val recentPoles: String, val mostWins: String, val mostPoles: String, val allWinners: String, val allPoles: String)

class AtlasEntry(val year: Int, val round: Int, val assetId: String, val referenceId: String, val latitude: Double, val longitude: Double)

enum class ProfileType { DRIVER, CONSTRUCTOR }
class ProfilePoint(val round: Int, val position: Int, val points: Double)
class RsProfile(val type: ProfileType, val id: String, var name: String) {
    var country = ""; var starts = 0; var wins = 0; var podiums = 0; var poles = 0; var championships = 0
    var seasonOnly = false
    val series = ArrayList<ProfilePoint>()
}

const val MAX_PROFILE_SERIES = 32

object RacingDecode {
    private fun str(o: JSONObject?, k: String): String? {
        if (o == null || !o.has(k) || o.isNull(k)) return null
        val v = o.opt(k)
        return if (v is String) v else v?.toString()
    }
    private fun int(o: JSONObject?, k: String): Int = str(o, k)?.trim()?.toIntOrNull() ?: str(o, k)?.toDoubleOrNull()?.toInt() ?: 0
    private fun dbl(o: JSONObject?, k: String): Double = str(o, k)?.toDoubleOrNull() ?: 0.0

    /** days_from_civil + parse_utc: "YYYY-MM-DD" + "HH:MM:SSZ" to epoch seconds. */
    fun parseUtc(date: String?, time: String?): Long? {
        if (date == null || time == null) return null
        val d = date.split('-'); val t = time.trimEnd('Z').split(':')
        if (d.size < 3 || t.size < 3) return null
        val y = d[0].toIntOrNull() ?: return null; val m = d[1].toIntOrNull() ?: return null; val dd = d[2].take(2).toIntOrNull() ?: return null
        val h = t[0].toIntOrNull() ?: return null; val mi = t[1].toIntOrNull() ?: return null; val s = t[2].take(2).toIntOrNull() ?: return null
        if (m !in 1..12 || dd !in 1..31 || h !in 0..23 || mi !in 0..59 || s !in 0..60) return null
        return try { LocalDate.of(y, m, dd).toEpochDay() * 86400 + h * 3600L + mi * 60L + s } catch (e: Exception) { null }
    }

    /** rs_season_decode_schedule. A race the API has not timed yet is shown as TIME TBD instead of failing the season. */
    fun schedule(root: JSONObject?): RsSeason? {
        val table = root?.optJSONObject("MRData")?.optJSONObject("RaceTable") ?: return null
        val races = table.optJSONArray("Races") ?: return null
        val season = str(table, "season")?.toIntOrNull() ?: return null
        val events = ArrayList<RsEvent>()
        for (i in 0 until races.length()) {
            val race = races.optJSONObject(i) ?: return null
            val circuit = race.optJSONObject("Circuit") ?: return null
            val loc = circuit.optJSONObject("Location")
            var estimated = race.optBoolean("timeEstimated", false)
            val raceStart = parseUtc(str(race, "date"), str(race, "time"))
                ?: parseUtc(str(race, "date"), "12:00:00Z")?.also { estimated = true } ?: return null
            val sessions = ArrayList<RsSession>()
            fun add(field: String, kind: SessionKind) {
                val o = race.optJSONObject(field) ?: return
                val t = parseUtc(str(o, "date"), str(o, "time")) ?: parseUtc(str(o, "date"), "12:00:00Z") ?: return
                sessions.add(RsSession(kind, t))
            }
            add("FirstPractice", SessionKind.PRACTICE_1); add("SecondPractice", SessionKind.PRACTICE_2)
            add("ThirdPractice", SessionKind.PRACTICE_3); add("SprintQualifying", SessionKind.SPRINT_QUALIFYING)
            add("Sprint", SessionKind.SPRINT); add("Qualifying", SessionKind.QUALIFYING)
            sessions.add(RsSession(SessionKind.RACE, raceStart))
            sessions.sortBy { it.startsAt }
            events.add(RsEvent(int(race, "round"), str(race, "raceName") ?: return null, str(circuit, "circuitId") ?: return null,
                str(circuit, "circuitName") ?: return null, str(loc, "locality") ?: "", shortCountry(str(loc, "country") ?: ""),
                dbl(loc, "lat"), dbl(loc, "long"), race.has("Sprint"), estimated, sessions))
        }
        return if (season >= 1950 && events.isNotEmpty()) RsSeason(season, events) else null
    }

    private fun standingsList(root: JSONObject?): JSONObject? =
        root?.optJSONObject("MRData")?.optJSONObject("StandingsTable")?.optJSONArray("StandingsLists")?.optJSONObject(0)

    /** rs_standings_decode_drivers. */
    fun drivers(root: JSONObject?): RsStandings? {
        val list = standingsList(root) ?: return null
        val arr = list.optJSONArray("DriverStandings") ?: return null
        val out = ArrayList<DriverStanding>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: return null
            val d = item.optJSONObject("Driver") ?: return null
            val c = item.optJSONArray("Constructors")?.optJSONObject(0)
            out.add(DriverStanding(int(item, "position"), dbl(item, "points"), int(item, "wins"), str(d, "driverId") ?: return null,
                str(d, "code") ?: "---", str(d, "givenName") ?: return null, str(d, "familyName") ?: return null, str(c, "name") ?: return null))
        }
        return if (out.isEmpty()) null else RsStandings(int(list, "season"), int(list, "round"), out, emptyList())
    }

    /** rs_standings_decode_constructors. */
    fun constructors(root: JSONObject?): List<ConstructorStanding>? {
        val arr = standingsList(root)?.optJSONArray("ConstructorStandings") ?: return null
        val out = ArrayList<ConstructorStanding>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: return null
            val c = item.optJSONObject("Constructor") ?: return null
            out.add(ConstructorStanding(int(item, "position"), dbl(item, "points"), int(item, "wins"),
                str(c, "constructorId") ?: return null, str(c, "name") ?: return null))
        }
        return out.ifEmpty { null }
    }

    /** rs_results_decode: adds (or replaces) one classification per round of [kind]. */
    fun results(root: JSONObject?, kind: ResultKind, catalog: ResultsCatalog): Boolean {
        val races = root?.optJSONObject("MRData")?.optJSONObject("RaceTable")?.optJSONArray("Races") ?: return false
        val key = when (kind) { ResultKind.RACE -> "Results"; ResultKind.SPRINT -> "SprintResults"; ResultKind.QUALIFYING -> "QualifyingResults" }
        for (i in 0 until races.length()) {
            val race = races.optJSONObject(i) ?: continue
            val rows = race.optJSONArray(key) ?: continue
            val entries = ArrayList<ClassEntry>()
            for (j in 0 until rows.length()) {
                val r = rows.optJSONObject(j) ?: continue
                val d = r.optJSONObject("Driver"); val c = r.optJSONObject("Constructor")
                val fl = r.optJSONObject("FastestLap")
                entries.add(ClassEntry(int(r, "position"), int(r, "grid"), int(r, "laps"), dbl(r, "points"),
                    str(d, "driverId") ?: "", str(d, "code") ?: "", "${str(d, "givenName") ?: ""} ${str(d, "familyName") ?: ""}",
                    str(c, "constructorId") ?: "", str(c, "name") ?: "", str(r, "status") ?: "CLASSIFIED",
                    str(r.optJSONObject("Time"), "time") ?: "", str(r, "Q1") ?: "", str(r, "Q2") ?: "", str(r, "Q3") ?: "",
                    fl != null && int(fl, "rank") == 1))
            }
            val round = int(race, "round")
            catalog.list.removeAll { it.round == round && it.kind == kind }
            catalog.list.add(Classification(round, kind, entries))
        }
        return true
    }

    /** rs_weather_decode: Open-Meteo hourly arrays, times in UTC "YYYY-MM-DDTHH:MM". */
    fun weather(root: JSONObject?): RsWeather? {
        val h = root?.optJSONObject("hourly") ?: return null
        val t = h.optJSONArray("time"); val a = h.optJSONArray("temperature_2m")
        val b = h.optJSONArray("precipitation_probability"); val c = h.optJSONArray("wind_speed_10m")
        if (t == null || a == null || b == null || c == null) return null
        val n = t.length()
        if (n <= 0 || a.length() != n || b.length() != n || c.length() != n) return null
        val out = ArrayList<WeatherPoint>()
        for (i in 0 until n) {
            val ts = t.optString(i, ""); if (ts.length < 16) continue
            if (a.isNull(i) || b.isNull(i) || c.isNull(i)) continue
            val at = parseUtc(ts.substring(0, 10), ts.substring(11, 16) + ":00Z") ?: continue
            out.add(WeatherPoint(at, a.optDouble(i), b.optInt(i), c.optDouble(i)))
        }
        return if (out.isEmpty()) null else RsWeather(out)
    }

    /** rs_reference_load: reference/history.tsv (15 columns, header skipped). */
    fun reference(text: String): Map<String, CircuitRef> {
        val out = LinkedHashMap<String, CircuitRef>()
        text.lineSequence().drop(1).forEach { line ->
            val f = line.trimEnd('\r').split('\t').filter { it.isNotEmpty() }
            if (f.size < 15) return@forEach
            out[f[0]] = CircuitRef(f[0], f[1].toDoubleOrNull() ?: 0.0, f[2].toIntOrNull() ?: 0, f[3], f[4].toIntOrNull() ?: 0,
                f[5].toIntOrNull() ?: 0, f[6], f[7], f[8].toIntOrNull() ?: 0, f[9], f[10], f[11], f[12], f[13], f[14])
        }
        return out
    }

    /** rs_circuit_atlas_load. */
    fun atlas(text: String): List<AtlasEntry> = text.lineSequence().drop(1).mapNotNull { line ->
        val f = line.trimEnd('\r').split('\t')
        if (f.size < 6 || f[2].isEmpty() || f[3].isEmpty()) null
        else AtlasEntry(f[0].toIntOrNull() ?: return@mapNotNull null, f[1].toIntOrNull() ?: return@mapNotNull null, f[2], f[3],
            f[4].toDoubleOrNull() ?: return@mapNotNull null, f[5].toDoubleOrNull() ?: return@mapNotNull null)
    }.toList()

    /** rs_circuit_atlas_nearest: the layout used that year and round, if it lies near the event's coordinates. */
    fun atlasNearest(atlas: List<AtlasEntry>, year: Int, round: Int, lat: Double, lon: Double): AtlasEntry? {
        var best = Double.MAX_VALUE; var entry: AtlasEntry? = null
        for (e in atlas) {
            if (e.year != year || e.round != round) continue
            val dy = e.latitude - lat; val dx = (e.longitude - lon) * 0.65
            val d = dx * dx + dy * dy
            if (d < best) { best = d; entry = e }
        }
        return if (best <= 0.25) entry else null
    }

    /** One profiles.tsv row: type, provider_id, source_id, name, country, starts, wins, podiums, poles, championships, series. */
    class CareerRow(val type: ProfileType, val id: String, val name: String, val country: String, val starts: Int, val wins: Int,
                    val podiums: Int, val poles: Int, val championships: Int)

    fun careers(text: String): List<CareerRow> = text.lineSequence().drop(1).mapNotNull { line ->
        val f = line.trimEnd('\r').split('\t')
        if (f.size != 11) null
        else CareerRow(if (f[0].startsWith("C")) ProfileType.CONSTRUCTOR else ProfileType.DRIVER, f[1], f[3], f[4],
            f[5].toIntOrNull() ?: 0, f[6].toIntOrNull() ?: 0, f[7].toIntOrNull() ?: 0, f[8].toIntOrNull() ?: 0, f[9].toIntOrNull() ?: 0)
    }.toList()
}

/** rs_profiles.c: the season's driver and constructor profiles, with career totals and the points/position series. */
class ProfileCatalog(val profiles: MutableList<RsProfile> = ArrayList()) {
    fun find(type: ProfileType, id: String): RsProfile? = profiles.firstOrNull { it.type == type && it.id == id }

    /** rs_profiles_build_season. The pak gives whoever leads a title at any time; here the last race has to be [over]. */
    fun buildSeason(standings: RsStandings, results: ResultsCatalog, over: Boolean) {
        profiles.clear()
        for (e in standings.drivers) profiles.add(RsProfile(ProfileType.DRIVER, e.id, "${e.givenName} ${e.familyName}").apply {
            seasonOnly = true; wins = e.wins; championships = if (over && e.position == 1) 1 else 0 })
        for (e in standings.constructors) profiles.add(RsProfile(ProfileType.CONSTRUCTOR, e.id, e.name).apply {
            seasonOnly = true; wins = e.wins; championships = if (over && e.position == 1) 1 else 0 })
        for (c in results.list) for ((idx, entry) in c.entries.withIndex()) for (type in ProfileType.entries) {
            val id = if (type == ProfileType.DRIVER) entry.driverId else entry.constructorId
            val p = find(type, id) ?: continue
            if (c.kind == ResultKind.RACE) {
                val first = type != ProfileType.CONSTRUCTOR || (0 until idx).none { c.entries[it].constructorId == id }
                if (first) p.starts++
                if (entry.position in 1..3) p.podiums++
            } else if (c.kind == ResultKind.QUALIFYING && entry.position == 1) p.poles++
        }
        rebuildSeries(results)
    }

    /** rs_profiles_rebuild_series: championship position and points after each round, with the FIA count-back on ties. */
    fun rebuildSeries(results: ResultsCatalog) {
        val n = profiles.size
        val totals = DoubleArray(n)
        val places = 64
        val finishes = Array(n) { IntArray(places) }
        val latest = Array(n) { IntArray(places) }
        profiles.forEach { it.series.clear() }
        val maxRound = results.list.maxOfOrNull { it.round } ?: 0
        for (round in 1..minOf(maxRound, MAX_PROFILE_SERIES)) {
            for (c in results.list) {
                if (c.round != round || (c.kind != ResultKind.RACE && c.kind != ResultKind.SPRINT)) continue
                for (e in c.entries) for (i in 0 until n) {
                    val p = profiles[i]
                    val id = if (p.type == ProfileType.DRIVER) e.driverId else e.constructorId
                    if (p.id == id) {
                        totals[i] += e.points
                        if (c.kind == ResultKind.RACE && e.position in 1..places) { finishes[i][e.position - 1]++; latest[i][e.position - 1] = round }
                    }
                }
            }
            for (i in 0 until n) {
                var position = 1
                for (o in 0 until n) if (profiles[o].type == profiles[i].type) {
                    var ahead = totals[o] > totals[i]
                    if (!ahead && totals[o] == totals[i] && o != i) {
                        var place = 0
                        while (place < places) { if (finishes[o][place] != finishes[i][place]) { ahead = finishes[o][place] > finishes[i][place]; break }; place++ }
                        if (place == places) for (pl in 0 until places) if (latest[o][pl] != latest[i][pl]) { ahead = latest[o][pl] > latest[i][pl]; break }
                    }
                    if (ahead) position++
                }
                if (profiles[i].series.size < MAX_PROFILE_SERIES) profiles[i].series.add(ProfilePoint(round, position, totals[i]))
            }
        }
    }

    /** rs_profiles_apply_career: career totals from reference/profiles.tsv replace the season-only counts. */
    fun applyCareer(rows: List<RacingDecode.CareerRow>) {
        for (r in rows) {
            val p = find(r.type, r.id) ?: continue
            p.country = r.country; p.starts = r.starts; p.wins = r.wins; p.podiums = r.podiums; p.poles = r.poles
            p.championships = r.championships; p.seasonOnly = false
        }
    }

    /** rs_profiles_decode_progression: the snapshot's precomputed series, where it has one. */
    fun applyProgression(root: JSONObject?) {
        if (root == null) return
        for ((key, type) in listOf("drivers" to ProfileType.DRIVER, "constructors" to ProfileType.CONSTRUCTOR)) {
            val groups = root.optJSONObject(key) ?: continue
            for (id in groups.keys()) {
                val p = find(type, id) ?: continue
                val arr: JSONArray = groups.optJSONArray(id) ?: continue
                p.series.clear()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (p.series.size >= MAX_PROFILE_SERIES || !o.has("round") || !o.has("position") || !o.has("points")) continue
                    p.series.add(ProfilePoint(o.optInt("round"), o.optInt("position"), o.optDouble("points")))
                }
            }
        }
    }
}

/** rs_timezone.c: the circuit's UTC offset at [utc], with the same European, North American and Melbourne DST rules. */
object TrackTime {
    private fun parts(utc: Long) = java.time.LocalDateTime.ofEpochSecond(utc, 0, ZoneOffset.UTC)
    private fun wday(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).dayOfWeek.value % 7   // Sunday = 0, as tm_wday
    private fun sundayInMonth(y: Int, m: Int, occurrence: Int) = 1 + (7 - wday(y, m, 1)) % 7 + (occurrence - 1) * 7
    private fun lastSunday(y: Int, m: Int): Int { val dim = LocalDate.of(y, m, 1).lengthOfMonth(); return dim - wday(y, m, dim) }
    private fun european(v: java.time.LocalDateTime): Boolean {
        val m = v.monthValue; val y = v.year
        if (m < 3 || m > 10) return false
        if (m in 4..9) return true
        return if (m == 3) { val d = lastSunday(y, 3); v.dayOfMonth > d || (v.dayOfMonth == d && v.hour >= 1) }
        else { val d = lastSunday(y, 10); v.dayOfMonth < d || (v.dayOfMonth == d && v.hour < 1) }
    }
    private fun american(v: java.time.LocalDateTime, std: Int): Boolean {
        val m = v.monthValue; val y = v.year
        if (m < 3 || m > 11) return false
        if (m in 4..10) return true
        return if (m == 3) { val d = sundayInMonth(y, 3, 2); val h = 2 - std; v.dayOfMonth > d || (v.dayOfMonth == d && v.hour >= h) }
        else { val d = sundayInMonth(y, 11, 1); val h = 1 - std; v.dayOfMonth < d || (v.dayOfMonth == d && v.hour < h) }
    }
    private fun transition(y: Int, m: Int): Long =
        LocalDate.of(y, m, 1).plusDays((sundayInMonth(y, m, 1) - 2).toLong()).toEpochDay() * 86400 + 16 * 3600
    private fun melbourne(utc: Long, v: java.time.LocalDateTime) = utc < transition(v.year, 4) || utc >= transition(v.year, 10)

    fun offset(id: String, utc: Long): Int {
        val v = parts(utc); val eu = european(v)
        return when (id) {
            "albert_park" -> (if (melbourne(utc, v)) 11 else 10) * 3600
            "shanghai", "marina_bay" -> 8 * 3600
            "suzuka" -> 9 * 3600
            "miami", "villeneuve" -> (if (american(v, -5)) -4 else -5) * 3600
            "americas" -> (if (american(v, -6)) -5 else -6) * 3600
            "vegas" -> (if (american(v, -8)) -7 else -8) * 3600
            "silverstone" -> if (eu) 3600 else 0
            "catalunya", "monaco", "red_bull_ring", "spa", "hungaroring", "zandvoort", "monza", "madring" -> if (eu) 7200 else 3600
            "baku", "yas_marina" -> 4 * 3600
            "losail" -> 3 * 3600
            "rodriguez" -> -6 * 3600
            "interlagos" -> -3 * 3600
            else -> 0
        }
    }
}

/**
 * The live API names these "USA", "UK" and "UAE", RaceSlate's bundled seasons spell them out; the long forms ran into the
 * calendar's venue column (in the pak too). Same short names everywhere.
 */
internal fun shortCountry(c: String): String = when (c.lowercase()) {
    "united states of america", "united states" -> "USA"
    "united kingdom", "great britain" -> "UK"
    "united arab emirates" -> "UAE"
    else -> c
}
