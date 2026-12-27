package com.nxextras.weather

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.Locale

/*
 * Nimbus (MIT, Eric Reinsmidt) data side: locations.txt, settings.txt, api_key.txt and the per-location JSON cache in
 * the same formats as the pak, and parse_weather_data over WeatherAPI's forecast.json shape.
 */

class Location(var name: String, var latLon: String = "", var id: Int = 0, var isHome: Boolean = false)

class Hourly {
    var time = ""; var hourLabel = ""
    var tempF = 0.0; var tempC = 0.0; var feelsF = 0.0; var feelsC = 0.0
    var humidity = 0; var windMph = 0.0; var windKph = 0.0; var windDir = ""
    var chanceRain = 0; var chanceSnow = 0; var precipIn = 0.0; var precipMm = 0.0
    var cloud = 0; var uv = 0.0; var isDay = 0
    var conditionText = ""; var conditionCode = 0; var iconUrl = ""
    var icon: Bitmap? = null
}

class ForecastDay {
    var date = ""; var dayName = ""
    var maxF = 0.0; var maxC = 0.0; var minF = 0.0; var minC = 0.0
    var maxWindMph = 0.0; var maxWindKph = 0.0
    var chanceRain = 0; var chanceSnow = 0; var precipIn = 0.0; var precipMm = 0.0
    var avgHumidity = 0; var uv = 0.0
    var conditionText = ""; var conditionCode = 0; var iconUrl = ""
    var sunrise = ""; var sunset = ""; var moonrise = ""; var moonset = ""; var moonPhase = ""; var moonIllumination = 0
    var icon: Bitmap? = null
}

class WeatherData {
    var locationName = ""; var region = ""; var country = ""
    var lat = 0.0; var lon = 0.0
    var tempF = 0.0; var tempC = 0.0; var feelsF = 0.0; var feelsC = 0.0
    var humidity = 0; var windMph = 0.0; var windKph = 0.0; var windDir = ""
    var conditionText = ""; var conditionCode = 0; var isDay = 0; var iconUrl = ""
    var precipIn = 0.0; var precipMm = 0.0; var cloud = 0; var uv = 0.0; var lastUpdated = ""
    val forecast = ArrayList<ForecastDay>()
    val hours = ArrayList<Hourly>()
    var valid = false
    var isCached = false
    var cachedTime = ""
    var icon: Bitmap? = null
}

class NimbusStore(root: File) {
    val configDir = File(root, "config").apply { mkdirs() }
    val cacheDir = File(root, "cache").apply { mkdirs() }

    var useFahrenheit = true
    var apiKey = ""
    val locations = ArrayList<Location>()

    // ---- settings.txt: units=F|C
    fun loadSettings() {
        useFahrenheit = true
        val f = File(configDir, "settings.txt")
        if (!f.exists()) return
        f.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
            val eq = line.indexOf('=')
            if (eq > 0 && line.substring(0, eq).trim() == "units") {
                val v = line.substring(eq + 1).trim()
                useFahrenheit = v.startsWith("F") || v.startsWith("f")
            }
        }
    }
    fun saveSettings() = File(configDir, "settings.txt").writeText("units=${if (useFahrenheit) "F" else "C"}\n")

    // ---- api_key.txt
    fun loadApiKey(): Boolean {
        val f = File(configDir, "api_key.txt")
        apiKey = if (f.exists()) f.readLines().firstOrNull()?.trim() ?: "" else ""
        return apiKey.isNotEmpty()
    }
    fun saveApiKey(key: String) {
        apiKey = key.trim()
        val f = File(configDir, "api_key.txt")
        if (apiKey.isEmpty()) f.delete() else f.writeText("$apiKey\n")
    }

    // ---- locations.txt: Name|lat,lon|id|home (legacy location.txt: Name|lat,lon|id)
    fun homeIndex(): Int = locations.indexOfFirst { it.isHome }.let { if (it < 0) 0 else it }

    fun loadLocations(): Boolean {
        locations.clear()
        val f = File(configDir, "locations.txt")
        if (!f.exists()) {
            val legacy = File(configDir, "location.txt")
            if (!legacy.exists()) return false
            val line = legacy.readLines().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return false
            val p = line.split('|')
            if (p.size < 2) return false
            locations.add(Location(p[0].trim(), p[1].trim(), p.getOrNull(2)?.trim()?.toIntOrNull() ?: 0, true))
            return true
        }
        for (raw in f.readLines()) {
            if (locations.size >= MAX_LOCATIONS) break
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val p = line.split('|')
            if (p.size < 2) continue
            val loc = Location(p[0].trim(), p[1].trim(), p.getOrNull(2)?.trim()?.toIntOrNull() ?: 0, (p.getOrNull(3)?.trim()?.toIntOrNull() ?: 0) != 0)
            if (loc.name.isNotEmpty()) locations.add(loc)
        }
        var found = false
        for (l in locations) { if (l.isHome) { if (found) l.isHome = false; found = true } }
        if (!found && locations.isNotEmpty()) locations[0].isHome = true
        return locations.isNotEmpty()
    }

    fun saveLocations() {
        val sb = StringBuilder("# Nimbus — Locations\n# Format: Name|lat,lon|id|home\n")
        for (l in locations) sb.append("${l.name}|${l.latLon}|${l.id}|${if (l.isHome) 1 else 0}\n")
        File(configDir, "locations.txt").writeText(sb.toString())
    }

    // ---- weather cache: cache/weather_<djb2 of name + lat,lon>.json, the pak's file names
    fun cacheFile(loc: Location): File {
        var hash = 5381L   // unsigned long on the Brick's aarch64: 64-bit wrap, printed %08lx
        for (b in (loc.name + loc.latLon).toByteArray(Charsets.UTF_8)) hash = (hash shl 5) + hash + (b.toInt() and 0xFF)
        return File(cacheDir, "weather_${java.lang.Long.toHexString(hash).padStart(8, '0')}.json")
    }
    fun saveWeatherJson(loc: Location, json: String) = cacheFile(loc).writeText(json)
    fun loadWeatherJson(loc: Location): String? = cacheFile(loc).takeIf { it.exists() }?.readText()
    fun cacheTime(loc: Location): String {
        val f = cacheFile(loc)
        if (!f.exists()) return ""
        val c = Calendar.getInstance().apply { timeInMillis = f.lastModified() }
        var h = c.get(Calendar.HOUR_OF_DAY)
        val ampm = if (h >= 12) "PM" else "AM"
        if (h == 0) h = 12 else if (h > 12) h -= 12
        return String.format(Locale.US, "%d:%02d %s", h, c.get(Calendar.MINUTE), ampm)
    }

    // ---- icons: cache/<day|night>_<file>.png, fetched once from WeatherAPI's CDN
    private fun iconPath(url: String): File? {
        if (url.isEmpty()) return null
        val fname = url.substringAfterLast('/').ifEmpty { "icon.png" }
        val dn = if (url.contains("/day/")) "day" else "night"
        return File(cacheDir, "${dn}_$fname")
    }
    fun cachedIcon(url: String): Bitmap? = iconPath(url)?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    fun fetchIcon(url: String): Bitmap? {
        val p = iconPath(url) ?: return null
        if (p.exists()) return BitmapFactory.decodeFile(p.path)
        return try {
            val full = if (url.startsWith("//")) "https:$url" else url
            p.writeBytes(Http.bytes(full))
            BitmapFactory.decodeFile(p.path)
        } catch (e: Exception) { null }
    }

    companion object {
        const val MAX_LOCATIONS = 10

        private val DAYS = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        fun dayName(date: String): String = try {
            val d = java.time.LocalDate.parse(date)
            DAYS[d.dayOfWeek.value % 7]
        } catch (e: Exception) { "???" }

        /** "2024-01-15 14:00" -> "2 PM" */
        fun hourLabel(time: String): String {
            val sp = time.indexOf(' ')
            if (sp < 0) return ""
            val h = time.substring(sp + 1).takeWhile { it.isDigit() }.toIntOrNull() ?: 0
            return when { h == 0 -> "12 AM"; h < 12 -> "$h AM"; h == 12 -> "12 PM"; else -> "${h - 12} PM" }
        }

        private fun JSONObject.int(k: String): Int {
            val v = opt(k) ?: return 0
            return when (v) { is String -> v.trim().takeWhile { it.isDigit() || it == '-' }.toIntOrNull() ?: 0; is Number -> v.toInt(); else -> 0 }
        }

        /** parse_weather_data. Returns null on bad JSON or a WeatherAPI error object. */
        fun parse(json: String): WeatherData? {
            val root = try { JSONObject(json) } catch (e: Exception) { return null }
            if (root.has("error")) return null
            val w = WeatherData()
            root.optJSONObject("location")?.let { l ->
                w.locationName = l.optString("name"); w.region = l.optString("region"); w.country = l.optString("country")
                w.lat = l.optDouble("lat", 0.0); w.lon = l.optDouble("lon", 0.0)
            }
            root.optJSONObject("current")?.let { c ->
                w.tempF = c.optDouble("temp_f", 0.0); w.tempC = c.optDouble("temp_c", 0.0)
                w.feelsF = c.optDouble("feelslike_f", 0.0); w.feelsC = c.optDouble("feelslike_c", 0.0)
                w.humidity = c.int("humidity"); w.windMph = c.optDouble("wind_mph", 0.0); w.windKph = c.optDouble("wind_kph", 0.0)
                w.windDir = c.optString("wind_dir"); w.precipIn = c.optDouble("precip_in", 0.0); w.precipMm = c.optDouble("precip_mm", 0.0)
                w.cloud = c.int("cloud"); w.uv = c.optDouble("uv", 0.0); w.isDay = c.int("is_day"); w.lastUpdated = c.optString("last_updated")
                c.optJSONObject("condition")?.let { k -> w.conditionText = k.optString("text"); w.conditionCode = k.int("code"); w.iconUrl = k.optString("icon") }
            }
            val days = root.optJSONObject("forecast")?.optJSONArray("forecastday")
            if (days != null) for (i in 0 until minOf(3, days.length())) {
                val fd = days.optJSONObject(i) ?: continue
                val day = ForecastDay()
                day.date = fd.optString("date"); if (day.date.isNotEmpty()) day.dayName = dayName(day.date)
                fd.optJSONObject("day")?.let { d ->
                    day.maxF = d.optDouble("maxtemp_f", 0.0); day.maxC = d.optDouble("maxtemp_c", 0.0)
                    day.minF = d.optDouble("mintemp_f", 0.0); day.minC = d.optDouble("mintemp_c", 0.0)
                    day.maxWindMph = d.optDouble("maxwind_mph", 0.0); day.maxWindKph = d.optDouble("maxwind_kph", 0.0)
                    day.chanceRain = d.int("daily_chance_of_rain"); day.chanceSnow = d.int("daily_chance_of_snow")
                    day.precipIn = d.optDouble("totalprecip_in", 0.0); day.precipMm = d.optDouble("totalprecip_mm", 0.0)
                    day.avgHumidity = d.int("avghumidity"); day.uv = d.optDouble("uv", 0.0)
                    d.optJSONObject("condition")?.let { k -> day.conditionText = k.optString("text"); day.conditionCode = k.int("code"); day.iconUrl = k.optString("icon") }
                }
                fd.optJSONObject("astro")?.let { a ->
                    day.sunrise = a.optString("sunrise"); day.sunset = a.optString("sunset")
                    day.moonrise = a.optString("moonrise"); day.moonset = a.optString("moonset")
                    day.moonPhase = a.optString("moon_phase"); day.moonIllumination = a.int("moon_illumination")
                }
                fd.optJSONArray("hour")?.let { arr ->
                    for (h in 0 until arr.length()) {
                        if (w.hours.size >= 72) break
                        val hr = arr.optJSONObject(h) ?: continue
                        val o = Hourly()
                        o.time = hr.optString("time"); o.hourLabel = hourLabel(o.time)
                        o.tempF = hr.optDouble("temp_f", 0.0); o.tempC = hr.optDouble("temp_c", 0.0)
                        o.feelsF = hr.optDouble("feelslike_f", 0.0); o.feelsC = hr.optDouble("feelslike_c", 0.0)
                        o.humidity = hr.int("humidity"); o.windMph = hr.optDouble("wind_mph", 0.0); o.windKph = hr.optDouble("wind_kph", 0.0)
                        o.windDir = hr.optString("wind_dir"); o.chanceRain = hr.int("chance_of_rain"); o.chanceSnow = hr.int("chance_of_snow")
                        o.precipIn = hr.optDouble("precip_in", 0.0); o.precipMm = hr.optDouble("precip_mm", 0.0)
                        o.cloud = hr.int("cloud"); o.uv = hr.optDouble("uv", 0.0); o.isDay = hr.int("is_day")
                        hr.optJSONObject("condition")?.let { k -> o.conditionText = k.optString("text"); o.conditionCode = k.int("code"); o.iconUrl = k.optString("icon") }
                        w.hours.add(o)
                    }
                }
                w.forecast.add(day)
            }
            w.valid = true
            return w
        }
    }
}
