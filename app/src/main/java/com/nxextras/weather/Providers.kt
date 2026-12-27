package com.nxextras.weather

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** HTTP GET like Nimbus's fetch_url (libcurl: follow redirects, 10 s to connect, 30 s in all). */
object Http {
    fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 30000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "Nimbus/1.0.0 (NX Extras; Android)")
        try {
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            if (code !in 200..299 && !body.trimStart().startsWith("{")) throw java.io.IOException("HTTP $code")
            return body
        } finally { c.disconnect() }
    }

    fun bytes(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "Nimbus/1.0.0 (NX Extras; Android)")
        try {
            if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}

class SearchResult(val name: String, val region: String, val country: String, val lat: Double, val lon: Double, val id: Int)

/** WeatherAPI.com, exactly as Nimbus calls it (used when an API key is set). */
object WeatherApi {
    fun forecast(key: String, loc: Location): String {
        val q = when {
            loc.id > 0 -> "id:${loc.id}"
            loc.latLon.isNotEmpty() -> loc.latLon
            else -> loc.name
        }
        return Http.get("https://api.weatherapi.com/v1/forecast.json?key=$key&q=${q.replace(" ", "%20")}&days=3&aqi=no")
    }

    fun search(key: String, query: String): List<SearchResult> {
        val body = Http.get("https://api.weatherapi.com/v1/search.json?key=$key&q=${query.replace(" ", "%20")}")
        val arr = JSONArray(body)
        val out = ArrayList<SearchResult>()
        for (i in 0 until arr.length()) {
            if (out.size >= 10) break
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name")
            if (name.isEmpty()) continue
            out.add(SearchResult(name, o.optString("region"), o.optString("country"), o.optDouble("lat"), o.optDouble("lon"), o.optInt("id")))
        }
        return out
    }
}

/**
 * Open-Meteo (no key) turned into WeatherAPI's forecast.json shape, so Nimbus's parser, offline cache and screens
 * work unchanged. Conditions map WMO codes onto WeatherAPI's condition codes, texts and icons; moon data comes from
 * [MoonCalc]; IP location (Nimbus's "auto:ip") from GeoJS.
 */
object OpenMeteo {
    private class Cond(val code: Int, val day: String, val night: String, val icon: Int)

    private val COND = listOf(
        Cond(1000, "Sunny", "Clear", 113), Cond(1003, "Partly cloudy", "Partly cloudy", 116),
        Cond(1006, "Cloudy", "Cloudy", 119), Cond(1009, "Overcast", "Overcast", 122),
        Cond(1135, "Fog", "Fog", 248), Cond(1147, "Freezing fog", "Freezing fog", 260),
        Cond(1150, "Patchy light drizzle", "Patchy light drizzle", 263), Cond(1153, "Light drizzle", "Light drizzle", 266),
        Cond(1168, "Freezing drizzle", "Freezing drizzle", 281), Cond(1171, "Heavy freezing drizzle", "Heavy freezing drizzle", 284),
        Cond(1183, "Light rain", "Light rain", 296), Cond(1189, "Moderate rain", "Moderate rain", 302),
        Cond(1195, "Heavy rain", "Heavy rain", 308), Cond(1198, "Light freezing rain", "Light freezing rain", 311),
        Cond(1201, "Moderate or heavy freezing rain", "Moderate or heavy freezing rain", 314),
        Cond(1213, "Light snow", "Light snow", 326), Cond(1219, "Moderate snow", "Moderate snow", 332),
        Cond(1225, "Heavy snow", "Heavy snow", 338),
        Cond(1240, "Light rain shower", "Light rain shower", 353), Cond(1243, "Moderate or heavy rain shower", "Moderate or heavy rain shower", 356),
        Cond(1246, "Torrential rain shower", "Torrential rain shower", 359),
        Cond(1255, "Light snow showers", "Light snow showers", 368), Cond(1258, "Moderate or heavy snow showers", "Moderate or heavy snow showers", 371),
        Cond(1273, "Patchy light rain with thunder", "Patchy light rain with thunder", 386),
        Cond(1276, "Moderate or heavy rain with thunder", "Moderate or heavy rain with thunder", 389),
    ).associateBy { it.code }

    private fun wmoToApi(wmo: Int, cloud: Int): Int = when (wmo) {
        0, 1 -> 1000
        2 -> 1003
        3 -> if (cloud >= 90) 1009 else 1006
        45 -> 1135
        48 -> 1147
        51 -> 1150
        53, 55 -> 1153
        56 -> 1168
        57 -> 1171
        61 -> 1183
        63 -> 1189
        65 -> 1195
        66 -> 1198
        67 -> 1201
        71, 77 -> 1213
        73 -> 1219
        75 -> 1225
        80 -> 1240
        81 -> 1243
        82 -> 1246
        85 -> 1255
        86 -> 1258
        95 -> 1273
        96, 99 -> 1276
        else -> 1003
    }

    private fun isSnow(wmo: Int) = wmo in listOf(71, 73, 75, 77, 85, 86)

    private fun condition(wmo: Int, cloud: Int, isDay: Boolean): JSONObject {
        val c = COND[wmoToApi(wmo, cloud)]!!
        return JSONObject()
            .put("text", if (isDay) c.day else c.night)
            .put("icon", "//cdn.weatherapi.com/weather/64x64/${if (isDay) "day" else "night"}/${c.icon}.png")
            .put("code", c.code)
    }

    private val DIRS = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
    private fun dir(deg: Double) = DIRS[(((deg % 360) + 360) % 360 / 22.5).roundToInt() % 16]
    private fun r1(x: Double) = (x * 10).roundToLong() / 10.0
    private fun r2(x: Double) = (x * 100).roundToLong() / 100.0
    private fun f(c: Double) = r1(c * 9 / 5 + 32)
    private fun mph(kph: Double) = r1(kph / 1.609344)
    private fun inch(mm: Double) = r2(mm / 25.4)

    /** "2026-12-12T06:38" -> "06:38 AM", WeatherAPI's astro format. */
    private fun ampm(minutesOfDay: Int): String {
        val h = minutesOfDay / 60; val m = minutesOfDay % 60
        val h12 = if (h % 12 == 0) 12 else h % 12
        return String.format(java.util.Locale.US, "%02d:%02d %s", h12, m, if (h < 12) "AM" else "PM")
    }
    private fun isoToAmPm(iso: String): String {
        val t = iso.substringAfter('T', "")
        if (t.length < 5) return ""
        return ampm(t.substring(0, 2).toInt() * 60 + t.substring(3, 5).toInt())
    }

    class Place(val name: String, val region: String, val country: String, val lat: Double, val lon: Double)

    fun ipLocation(): Place {
        val o = JSONObject(Http.get("https://get.geojs.io/v1/ip/geo.json"))
        return Place(o.optString("city"), o.optString("region"), o.optString("country"),
            o.optString("latitude").toDouble(), o.optString("longitude").toDouble())
    }

    fun search(query: String): List<SearchResult> {
        val o = JSONObject(Http.get("https://geocoding-api.open-meteo.com/v1/search?name=${Http.enc(query)}&count=10&language=en&format=json"))
        val arr = o.optJSONArray("results") ?: return emptyList()
        val out = ArrayList<SearchResult>()
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            val name = r.optString("name")
            if (name.isEmpty()) continue
            // id 0: an Open-Meteo id is a GeoNames id, not a WeatherAPI one; lat,lon works for both services.
            out.add(SearchResult(name, r.optString("admin1"), r.optString("country"), r.optDouble("latitude"), r.optDouble("longitude"), 0))
        }
        return out
    }

    /** Where to ask for: the saved place, GeoJS for "auto:ip", or a name looked up once. */
    fun place(loc: Location): Place {
        if (loc.name == "auto:ip") return ipLocation()
        val parts = loc.latLon.split(',')
        val name = loc.name.substringBefore(", ")
        val region = if (loc.name.contains(", ")) loc.name.substringAfter(", ") else ""
        if (parts.size == 2) {
            val la = parts[0].trim().toDoubleOrNull(); val lo = parts[1].trim().toDoubleOrNull()
            if (la != null && lo != null) return Place(name, region, "", la, lo)
        }
        val r = search(loc.name).firstOrNull() ?: throw java.io.IOException("not found")
        return Place(r.name, r.region, r.country, r.lat, r.lon)
    }

    fun forecast(loc: Location): String {
        val p = place(loc)
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${p.lat}&longitude=${p.lon}" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,cloud_cover,wind_speed_10m,wind_direction_10m,uv_index" +
            "&hourly=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation_probability,precipitation,weather_code,cloud_cover,wind_speed_10m,wind_direction_10m,uv_index,is_day" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_sum,precipitation_probability_max,wind_speed_10m_max" +
            "&timezone=auto&forecast_days=3"
        val om = JSONObject(Http.get(url))
        if (om.optBoolean("error")) throw java.io.IOException(om.optString("reason"))
        return toWeatherApi(om, p).toString()
    }

    private fun JSONArray.d(i: Int) = if (isNull(i)) 0.0 else optDouble(i, 0.0)
    private fun JSONArray.n(i: Int) = if (isNull(i)) 0 else optDouble(i, 0.0).roundToInt()

    fun toWeatherApi(om: JSONObject, p: Place): JSONObject {
        val offset = om.optInt("utc_offset_seconds")
        val cur = om.getJSONObject("current")
        val curCloud = cur.optInt("cloud_cover")
        val curDay = cur.optInt("is_day") == 1
        val tc = cur.optDouble("temperature_2m"); val fc = cur.optDouble("apparent_temperature")
        val wk = cur.optDouble("wind_speed_10m"); val pm = cur.optDouble("precipitation", 0.0)
        val current = JSONObject()
            .put("last_updated", cur.optString("time").replace('T', ' '))
            .put("temp_c", r1(tc)).put("temp_f", f(tc))
            .put("is_day", if (curDay) 1 else 0)
            .put("condition", condition(cur.optInt("weather_code"), curCloud, curDay))
            .put("wind_mph", mph(wk)).put("wind_kph", r1(wk)).put("wind_dir", dir(cur.optDouble("wind_direction_10m")))
            .put("precip_mm", r2(pm)).put("precip_in", inch(pm))
            .put("humidity", cur.optInt("relative_humidity_2m")).put("cloud", curCloud)
            .put("feelslike_c", r1(fc)).put("feelslike_f", f(fc))
            .put("uv", r1(cur.optDouble("uv_index", 0.0)))

        val hourly = om.getJSONObject("hourly")
        val ht = hourly.getJSONArray("time")
        val daily = om.getJSONObject("daily")
        val days = daily.getJSONArray("time")
        val forecastDays = JSONArray()
        for (di in 0 until days.length()) {
            val date = days.getString(di)
            val hours = JSONArray()
            var humSum = 0; var humN = 0
            for (i in 0 until ht.length()) {
                val t = ht.getString(i)
                if (!t.startsWith(date)) continue
                val g = { k: String -> hourly.getJSONArray(k) }
                val hc = g("temperature_2m").d(i); val hf = g("apparent_temperature").d(i)
                val hk = g("wind_speed_10m").d(i); val hp = g("precipitation").d(i)
                val code = g("weather_code").n(i); val cl = g("cloud_cover").n(i)
                val prob = g("precipitation_probability").n(i)
                val day = g("is_day").n(i) == 1
                val hum = g("relative_humidity_2m").n(i)
                humSum += hum; humN++
                hours.put(JSONObject()
                    .put("time", t.replace('T', ' '))
                    .put("temp_c", r1(hc)).put("temp_f", f(hc)).put("is_day", if (day) 1 else 0)
                    .put("condition", condition(code, cl, day))
                    .put("wind_mph", mph(hk)).put("wind_kph", r1(hk)).put("wind_dir", dir(g("wind_direction_10m").d(i)))
                    .put("precip_mm", r2(hp)).put("precip_in", inch(hp))
                    .put("humidity", hum).put("cloud", cl)
                    .put("feelslike_c", r1(hf)).put("feelslike_f", f(hf))
                    .put("chance_of_rain", if (isSnow(code)) 0 else prob)
                    .put("chance_of_snow", if (isSnow(code)) prob else 0)
                    .put("uv", r1(g("uv_index").d(i))))
            }
            val dCode = daily.getJSONArray("weather_code").n(di)
            val mx = daily.getJSONArray("temperature_2m_max").d(di); val mn = daily.getJSONArray("temperature_2m_min").d(di)
            val wmax = daily.getJSONArray("wind_speed_10m_max").d(di); val psum = daily.getJSONArray("precipitation_sum").d(di)
            val pprob = daily.getJSONArray("precipitation_probability_max").n(di)
            val dayObj = JSONObject()
                .put("maxtemp_c", r1(mx)).put("maxtemp_f", f(mx)).put("mintemp_c", r1(mn)).put("mintemp_f", f(mn))
                .put("maxwind_mph", mph(wmax)).put("maxwind_kph", r1(wmax))
                .put("totalprecip_mm", r2(psum)).put("totalprecip_in", inch(psum))
                .put("avghumidity", if (humN > 0) (humSum.toDouble() / humN).roundToInt() else 0)
                .put("daily_chance_of_rain", if (isSnow(dCode)) 0 else pprob)
                .put("daily_chance_of_snow", if (isSnow(dCode)) pprob else 0)
                .put("condition", condition(dCode, if (dCode == 3) 100 else 0, true))
                .put("uv", r1(daily.getJSONArray("uv_index_max").d(di)))

            val midnight = LocalDate.parse(date).atStartOfDay().toEpochSecond(ZoneOffset.UTC) * 1000 - offset * 1000L
            val (rise, set) = MoonCalc.times(midnight, p.lat, p.lon)
            fun moonTime(h: Double?, none: String): String {
                if (h == null) return none
                val m = (h * 60).roundToInt()
                return if (m in 0 until 1440) ampm(m) else none
            }
            val (frac, phase) = MoonCalc.illumination(midnight + 12 * 3600000L)
            val astro = JSONObject()
                .put("sunrise", isoToAmPm(daily.getJSONArray("sunrise").optString(di)))
                .put("sunset", isoToAmPm(daily.getJSONArray("sunset").optString(di)))
                .put("moonrise", moonTime(rise, "No moonrise"))
                .put("moonset", moonTime(set, "No moonset"))
                .put("moon_phase", MoonCalc.phaseName(phase))
                .put("moon_illumination", (frac * 100).roundToInt())
            forecastDays.put(JSONObject().put("date", date).put("day", dayObj).put("astro", astro).put("hour", hours))
        }
        val location = JSONObject().put("name", p.name).put("region", p.region).put("country", p.country)
            .put("lat", p.lat).put("lon", p.lon).put("tz_id", om.optString("timezone"))
        return JSONObject().put("location", location).put("current", current)
            .put("forecast", JSONObject().put("forecastday", forecastDays))
            .put("source", "Open-Meteo")
    }
}
