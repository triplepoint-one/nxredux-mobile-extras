package com.nxextras.weather

import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import com.nxextras.core.LocalPad
import com.nxextras.core.Pad
import com.nxextras.core.PadHandler
import com.nxextras.core.ToolActivity
import com.nxextras.ui.Pk
import com.nxextras.ui.PkAction
import com.nxextras.ui.PkConfirm
import com.nxextras.ui.PkDetail
import com.nxextras.ui.PkHost
import com.nxextras.ui.PkItem
import com.nxextras.ui.PkKeyboard
import com.nxextras.ui.PkList
import com.nxextras.ui.PkLoading
import com.nxextras.ui.PkMenu
import com.nxextras.ui.PkMessage
import com.nxextras.ui.PkScreen
import com.nxextras.ui.PkScroll
import com.nxextras.ui.PkTheme
import com.nxextras.ui.SdlScreen
import com.nxextras.ui.dots
import io.nayuki.qrcodegen.QrCode
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Nimbus (MIT, Eric Reinsmidt): weather with Current, 3-Day Forecast, Hourly and Sun & Moon pages, up to ten cities,
 * an offline cache and the pak's QR-code key setup. Same screens, keys and wording as on the Brick. Without a
 * WeatherAPI.com key it reads Open-Meteo (no key) shaped into WeatherAPI's format; with a key it calls WeatherAPI
 * exactly as the pak does.
 */
class WeatherActivity : ToolActivity() {
    private val theme = PkTheme(
        background = PkTheme.rgb(30, 30, 35), text = PkTheme.rgb(220, 220, 220), hint = PkTheme.rgb(140, 140, 150))
    private val pk by lazy { Pk(theme, "RoundedMplus1cNerdFont-Bold.ttf") }
    private val host by lazy { PkHost(pk) }
    private lateinit var store: NimbusStore
    private val cache = HashMap<Location, WeatherData>()
    private var current = 0
    private var sunIcon: Bitmap? = null
    private var moonIcon: Bitmap? = null
    private val main = Handler(Looper.getMainLooper())
    private var server: SetupServer? = null

    private val locs get() = store.locations
    private fun weather(i: Int): WeatherData = locs.getOrNull(i)?.let { cache[it] } ?: EMPTY

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = NimbusStore(File(filesDir, "nimbus"))
        store.loadSettings()
        startUp()
    }

    @Composable
    override fun Content() {
        PadHandler(LocalPad.current) { e -> host.onPad(e) }
        SdlScreen(bg = theme.background, animate = true) { host.frame(c) }
    }

    /** Back from NX (Home, then Weather again) while still running: refresh like a fresh launch of the pak. */
    override fun onRestart() {
        super.onRestart()
        if (host.top is WeatherScreen && locs.isNotEmpty() && online()) fetch(current) {}
    }

    override fun onPause() { super.onPause(); host.releaseAll() }
    override fun onDestroy() { server?.stop(); super.onDestroy() }

    private fun quit() { server?.stop(); finish() }

    // ---------------------------------------------------------------- startup (main())

    private fun startUp() {
        store.loadApiKey()   // no key: Open-Meteo instead of the pak's forced setup screen
        if (!store.loadLocations()) locs.add(Location("auto:ip", isHome = true))
        current = store.homeIndex()
        host.push(WeatherScreen())
        if (!online()) {
            val hasCache = loadFromCache(current)
            offlineLoop(hasCache)
        } else fetch(current) {}
    }

    private fun offlineLoop(hasCache: Boolean) {
        val msg = if (hasCache) "No WiFi connection.\nCached weather data available." else "No WiFi connection.\nNo cached data available."
        host.push(PkConfirm(msg, "Retry", if (hasCache) "Continue" else "Quit") { retry ->
            when {
                retry && online() -> fetch(current) {}
                retry -> offlineLoop(hasCache)
                !hasCache -> quit()
            }
        })
    }

    private fun online(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // ---------------------------------------------------------------- data

    private fun loadIcons(w: WeatherData, offline: Boolean) {
        val get: (String) -> Bitmap? = if (offline) store::cachedIcon else store::fetchIcon
        if (w.iconUrl.isNotEmpty()) w.icon = get(w.iconUrl)
        for (d in w.forecast) if (d.iconUrl.isNotEmpty()) d.icon = get(d.iconUrl)
        val seen = HashMap<String, Bitmap?>()
        for (h in w.hours) if (h.iconUrl.isNotEmpty()) h.icon = seen.getOrPut(h.iconUrl) { get(h.iconUrl) }
        if (sunIcon == null) sunIcon = get("//cdn.weatherapi.com/weather/64x64/day/113.png")
        if (moonIcon == null) moonIcon = get("//cdn.weatherapi.com/weather/64x64/night/113.png")
    }

    private fun loadFromCache(i: Int): Boolean {
        val loc = locs.getOrNull(i) ?: return false
        val json = store.loadWeatherJson(loc) ?: return false
        val w = NimbusStore.parse(json) ?: return false
        w.isCached = true
        w.cachedTime = store.cacheTime(loc)
        loadIcons(w, true)
        cache[loc] = w
        return true
    }

    /** fetch_weather_for_location, on a worker thread behind its "Fetching weather for" screen. */
    private fun fetch(i: Int, then: (Boolean) -> Unit) {
        val loc = locs.getOrNull(i) ?: return then(false)
        val loading = PkLoading("Fetching weather for\n${loc.name}...")
        host.push(loading)
        val key = store.apiKey
        thread {
            var result: WeatherData? = null
            var parsed = true
            try {
                val json = if (key.isNotEmpty()) WeatherApi.forecast(key, loc) else OpenMeteo.forecast(loc)
                val w = NimbusStore.parse(json)
                if (w == null) parsed = false
                else { store.saveWeatherJson(loc, json); loadIcons(w, false); result = w }
            } catch (e: Exception) { result = null }
            main.post {
                host.pop(loading)
                val w = result
                when {
                    w != null -> {
                        w.isCached = false; w.cachedTime = ""
                        cache[loc] = w
                        if (loc.name == "auto:ip" && w.locationName.isNotEmpty()) {
                            loc.name = if (w.region.isNotEmpty()) "${w.locationName}, ${w.region}" else w.locationName
                            loc.latLon = String.format(Locale.US, "%.4f,%.4f", w.lat, w.lon)
                            loc.id = 0
                            store.saveLocations()
                        }
                        then(true)
                    }
                    !parsed -> { cache[loc] = WeatherData(); then(false) }
                    else -> then(false)
                }
            }
        }
    }

    // ---------------------------------------------------------------- screens

    private fun f0(x: Double) = String.format(Locale.US, "%.0f", Math.rint(x))

    private inner class WeatherScreen : PkScreen() {
        private val scroll = PkScroll()
        private var page = TAB_CURRENT

        override fun onPress(b: Pad, repeated: Boolean) {
            when (b) {
                Pad.B -> if (!repeated) quit()
                Pad.Y -> if (!repeated) openSettings {
                    if (locs.isNotEmpty()) {
                        if (current >= locs.size) current = store.homeIndex()
                        if (online()) fetch(current) {} else loadFromCache(current)
                    }
                    scroll.reset()
                }
                Pad.LEFT -> if (!repeated) { page--; if (page < 0) page = TAB_COUNT - 1; scroll.reset() }
                Pad.RIGHT -> if (!repeated) { page++; if (page >= TAB_COUNT) page = 0; scroll.reset() }
                Pad.L1 -> if (!repeated && locs.size > 1) switchTo(if (current - 1 < 0) locs.size - 1 else current - 1)
                Pad.R1 -> if (!repeated && locs.size > 1) switchTo(if (current + 1 >= locs.size) 0 else current + 1)
                Pad.UP -> scroll.input(-1)
                Pad.DOWN -> scroll.input(1)
                else -> {}
            }
        }

        private fun switchTo(next: Int) {
            if (online()) {
                cache.remove(locs[next])
                fetch(next) { ok ->
                    when {
                        ok -> current = next
                        loadFromCache(next) -> current = next
                        else -> host.push(PkMessage("Could not load weather.\nCheck connection and try again.", "OK"))
                    }
                    scroll.reset()
                }
            } else {
                if (loadFromCache(next)) current = next
                else host.push(PkMessage("No WiFi and no cached data\nfor this location.", "OK"))
                scroll.reset()
            }
        }

        override fun onFrame() = scroll.animate()

        override fun draw(pk: Pk) {
            val w = weather(current)
            val pad = pk.pad; val sw = pk.sw; val sh = pk.sh; val t = pk.theme
            val footerH = pk.tiny.h + pad * 2
            var y = pad * 3
            val dotR = pk.ds(3); val dotSp = dotR * 4
            if (w.valid) {
                val full = if (w.region.isNotEmpty()) "${w.locationName}, ${w.region}" else w.locationName
                val header = if (locs.size > 1) "$full (${current + 1}/${locs.size})" else full
                val maxW = sw - pad * 3 - ((TAB_COUNT - 1) * dotSp + dotR * 2) - pad * 3
                pk.textEllipsized(pk.medium, header, pad * 3, y, t.hint, maxW)
            } else pk.text(pk.medium, "Nimbus", pad * 3, y, t.hint)
            pk.dots(TAB_COUNT, page, sw - pad * 3 - (TAB_COUNT - 1) * dotSp, y + (pk.medium.h - dotR * 2) / 2, dotR)
            y += pk.medium.h + pad * 2
            pk.rect(pad * 3, y, sw - pad * 6, 1, t.hint)
            y += pad
            if (w.valid && w.isCached && w.cachedTime.isNotEmpty()) {
                val s = "Cached ${w.cachedTime}"
                pk.text(pk.tiny, s, sw - pk.tiny.w(s) - pad * 3, y, t.hint)
                y += pk.tiny.h + pad
            }
            val contentY = y
            val contentH = sh - footerH - contentY
            pk.clip(0, contentY, sw, contentH) {
                if (!w.valid) {
                    scroll.y = 0
                    pk.text(pk.medium, "No weather data", pad * 3, contentY + contentH / 3, t.hint)
                    pk.text(pk.small, "Press Y for settings", pad * 3, contentY + contentH / 3 + pk.medium.h + pad, t.hint)
                } else {
                    val total = when (page) {
                        TAB_CURRENT -> drawCurrent(pk, w, contentY)
                        TAB_FORECAST -> drawForecast(pk, w, contentY)
                        TAB_HOURLY -> drawHourly(pk, w, contentY)
                        else -> drawAstro(pk, w, contentY)
                    }
                    scroll.update(total, contentH)
                }
            }
            if (locs.size > 1) pk.hints("B" to "Quit", "L/R" to "View", "L1/R1" to "City", "Y" to "Menu")
            else pk.hints("B" to "Quit", "L/R" to "View", "Y" to "Menu")
        }

        private fun drawCurrent(pk: Pk, w: WeatherData, contentY: Int): Int {
            val pad = pk.pad; val t = pk.theme; val fahr = store.useFahrenheit
            var y = contentY - scroll.y
            val icon = pk.ds(64); val ix = pad * 3
            pk.image(w.icon, ix, y, icon, icon)
            val temp = if (fahr) "${f0(w.tempF)}°F" else "${f0(w.tempC)}°C"
            val tx = ix + icon + pad * 2
            val ty = y + icon / 2 - pk.xl.h / 2 - pad
            pk.text(pk.xl, temp, tx, ty, t.text)
            pk.text(pk.medium, w.conditionText, tx, ty + pk.xl.h + 2, t.hint)
            y += icon + pad * 2
            pk.rect(pad * 3, y, pk.sw - pad * 6, 1, t.hint)
            y += pad * 2
            val c1 = pad * 3; val c2 = pk.sw / 2 + pad; val row = pk.small.h + pad
            val feels = if (fahr) "Feels like ${f0(w.feelsF)}°F" else "Feels like ${f0(w.feelsC)}°C"
            val wind = if (fahr) "Wind: ${f0(w.windMph)} mph ${w.windDir}" else "Wind: ${f0(w.windKph)} km/h ${w.windDir}"
            val precip = if (fahr) String.format(Locale.US, "Precip: %.2f in", w.precipIn) else String.format(Locale.US, "Precip: %.1f mm", w.precipMm)
            pk.text(pk.small, feels, c1, y, t.text); pk.text(pk.small, "Humidity: ${w.humidity}%", c2, y, t.text); y += row
            pk.text(pk.small, wind, c1, y, t.text); pk.text(pk.small, "Cloud: ${w.cloud}%", c2, y, t.text); y += row
            pk.text(pk.small, precip, c1, y, t.text); pk.text(pk.small, "UV: ${f0(w.uv)}", c2, y, t.text); y += row
            val today = w.forecast.firstOrNull()
            if (today != null && today.sunrise.isNotEmpty() && today.sunset.isNotEmpty()) {
                val si = pk.small.h; val off = si + pad
                pk.image(sunIcon, c1, y, si, si); pk.text(pk.small, today.sunrise, c1 + off, y, t.text)
                pk.image(moonIcon, c2, y, si, si); pk.text(pk.small, today.sunset, c2 + off, y, t.text)
                y += row
            }
            y += pad * 2
            return y + scroll.y - contentY
        }

        private fun drawForecast(pk: Pk, w: WeatherData, contentY: Int): Int {
            val pad = pk.pad; val t = pk.theme; val fahr = store.useFahrenheit
            var y = contentY - scroll.y
            val c1 = pad * 3
            pk.text(pk.medium, "3-Day Forecast", c1, y, t.hint)
            y += pk.medium.h + pad * 2
            val icon = pk.ds(40)
            w.forecast.forEachIndexed { i, d ->
                val label = if (i == 0) "Today" else d.dayName
                val rowTop = y
                pk.image(d.icon, c1, y, icon, icon)
                val tx = c1 + icon + pad * 2
                pk.text(pk.small, "$label  ${d.conditionText}", tx, y, t.text)
                y += pk.small.h + 2
                val l2 = if (fahr) "H:${f0(d.maxF)}°  L:${f0(d.minF)}°  Rain:${d.chanceRain}%"
                         else "H:${f0(d.maxC)}°  L:${f0(d.minC)}°  Rain:${d.chanceRain}%"
                pk.text(pk.tiny, l2, tx, y, t.hint)
                y = maxOf(y + pk.tiny.h, rowTop + icon) + pad
                if (i < w.forecast.size - 1) { pk.rect(pad * 3, y, pk.sw - pad * 6, 1, t.hint); y += pad * 2 }
            }
            y += pad * 2
            return y + scroll.y - contentY
        }

        private fun drawHourly(pk: Pk, w: WeatherData, contentY: Int): Int {
            val pad = pk.pad; val t = pk.theme; val fahr = store.useFahrenheit
            var y = contentY - scroll.y
            val c1 = pad * 3
            pk.text(pk.medium, "Hourly", c1, y, t.hint)
            y += pk.medium.h + pad * 2
            val icon = pk.ds(28); val row = icon + pad
            var start = 0
            if (w.lastUpdated.isNotEmpty()) {
                val curHour = w.lastUpdated.substringAfter(' ', "").takeWhile { it.isDigit() }.toIntOrNull() ?: 0
                val prefix = w.lastUpdated.take(10)
                for (i in w.hours.indices) {
                    val hh = w.hours[i].time.substringAfter(' ', "").takeWhile { it.isDigit() }.toIntOrNull() ?: 0
                    if (w.hours[i].time.startsWith(prefix) && hh >= curHour) { start = i; break }
                }
            }
            var shown = 0
            var i = start
            while (i < w.hours.size && shown < 24) {
                val hr = w.hours[i]
                pk.image(hr.icon, c1, y, icon, icon)
                val tx = c1 + icon + pad * 2
                val ty = y + (icon - pk.small.h) / 2
                val temp = if (fahr) "${f0(hr.tempF)}°F" else "${f0(hr.tempC)}°C"
                val maxW = pk.sw - tx - pad * 3 - pk.ds(35)
                pk.textEllipsized(pk.small, String.format(Locale.US, "%-6s  %s  %s", hr.hourLabel, temp, hr.conditionText), tx, ty, t.text, maxW)
                if (hr.chanceRain > 0) {
                    val r = "${hr.chanceRain}%"
                    pk.text(pk.tiny, r, pk.sw - pk.tiny.w(r) - pad * 3, ty + (pk.small.h - pk.tiny.h) / 2, t.hint)
                }
                y += row
                i++; shown++
            }
            if (shown == 0) { pk.text(pk.small, "No hourly data available", pad * 3, y, t.hint); y += pk.small.h + pad }
            return y + scroll.y - contentY
        }

        private fun drawAstro(pk: Pk, w: WeatherData, contentY: Int): Int {
            val pad = pk.pad; val t = pk.theme
            var y = contentY - scroll.y
            val c1 = pad * 3; val vx = pad * 3 + pk.ds(100); val row = pk.small.h + pad
            pk.text(pk.medium, "Sun & Moon", c1, y, t.hint)
            y += pk.medium.h + pad * 2
            w.forecast.forEachIndexed { di, d ->
                pk.text(pk.small, if (di == 0) "Today  (${d.date})" else "${d.dayName}  (${d.date})", c1, y, t.text)
                y += pk.small.h + pad
                val si = pk.small.h
                if (d.sunrise.isNotEmpty()) {
                    pk.image(sunIcon, c1, y, si, si)
                    pk.text(pk.small, "Sunrise", c1 + si + pad, y, t.hint); pk.text(pk.small, d.sunrise, vx, y, t.text); y += row
                }
                if (d.sunset.isNotEmpty()) {
                    pk.image(moonIcon, c1, y, si, si)
                    pk.text(pk.small, "Sunset", c1 + si + pad, y, t.hint); pk.text(pk.small, d.sunset, vx, y, t.text); y += row
                }
                if (d.sunrise.isNotEmpty() && d.sunset.isNotEmpty()) {
                    val len = minutes(d.sunset) - minutes(d.sunrise)
                    if (len > 0) {
                        pk.text(pk.small, "Day Length", c1, y, t.hint); pk.text(pk.small, "${len / 60}h ${len % 60}m", vx, y, t.text); y += row
                    }
                }
                y += pad
                if (d.moonrise.isNotEmpty()) { pk.text(pk.small, "Moonrise", c1, y, t.hint); pk.text(pk.small, d.moonrise, vx, y, t.text); y += row }
                if (d.moonset.isNotEmpty()) { pk.text(pk.small, "Moonset", c1, y, t.hint); pk.text(pk.small, d.moonset, vx, y, t.text); y += row }
                if (d.moonPhase.isNotEmpty()) { pk.text(pk.small, "Phase", c1, y, t.hint); pk.text(pk.small, d.moonPhase, vx, y, t.text); y += row }
                if (d.moonIllumination > 0) { pk.text(pk.small, "Illumination", c1, y, t.hint); pk.text(pk.small, "${d.moonIllumination}%", vx, y, t.text); y += row }
                y += pad
                if (di < w.forecast.size - 1) { pk.rect(pad * 3, y, pk.sw - pad * 6, 1, t.hint); y += pad * 2 }
            }
            return y + scroll.y - contentY
        }

        /** sscanf("%d:%d %2s") of "06:00 AM" into minutes after midnight. */
        private fun minutes(s: String): Int {
            val m = Regex("""(\d+):(\d+)\s*(\w{0,2})""").find(s) ?: return 0
            var h = m.groupValues[1].toInt(); val mm = m.groupValues[2].toInt(); val ap = m.groupValues[3]
            if (ap.startsWith("P") && h != 12) h += 12
            if (ap.startsWith("A") && h == 12) h = 0
            return h * 60 + mm
        }
    }

    // ---------------------------------------------------------------- settings, locations, about

    private fun openSettings(after: () -> Unit) {
        host.push(PkMenu("Settings", { listOf("Units: ${if (store.useFahrenheit) "°F" else "°C"}", "Locations", "Change API Key", "About") },
            stay = true, onBack = after) { i ->
            when (i) {
                0 -> { store.useFahrenheit = !store.useFahrenheit; store.saveSettings() }
                1 -> showLocations()
                2 -> showApiKeySetup()
                3 -> showAbout()
            }
        })
    }

    private fun showLocations() {
        host.push(PkList("Locations", { locs.map { PkItem(if (it.isHome) "${it.name} (Home)" else it.name) } },
            listOf("B" to "Back", "X" to "Add", "A" to "Options"), secondary = Pad.X, stay = true) { action, i ->
            when (action) {
                PkAction.SECONDARY -> searchAndAdd()
                PkAction.SELECTED -> if (i >= 0) showLocationOptions(i)
                else -> {}
            }
        })
    }

    private fun searchAndAdd() {
        if (locs.size >= NimbusStore.MAX_LOCATIONS) {
            host.push(PkMessage("Maximum of ${NimbusStore.MAX_LOCATIONS} locations reached.", "OK")); return
        }
        host.push(PkKeyboard("", "City, zip, or postal code") { text ->
            if (text.isNullOrEmpty()) return@PkKeyboard
            val loading = PkLoading("Searching...")
            host.push(loading)
            val key = store.apiKey
            thread {
                val results = try { if (key.isNotEmpty()) WeatherApi.search(key, text) else OpenMeteo.search(text) } catch (e: Exception) { emptyList() }
                main.post {
                    host.pop(loading)
                    if (results.isEmpty()) { host.push(PkMessage("No locations found.\nTry a different search.", "OK")); return@post }
                    val labels = results.map { r -> if (r.region.isNotEmpty()) "${r.name}, ${r.region}, ${r.country}" else "${r.name}, ${r.country}" }
                    host.push(PkList("Select Location", { labels.map { PkItem(it) } }, listOf("B" to "Cancel", "A" to "Select")) { action, i ->
                        if (action != PkAction.SELECTED || i < 0) return@PkList
                        val s = results[i]
                        locs.add(Location(if (s.region.isNotEmpty()) "${s.name}, ${s.region}" else s.name,
                            String.format(Locale.US, "%.2f,%.2f", s.lat, s.lon), s.id, locs.isEmpty()))
                        store.saveLocations()
                    })
                }
            }
        })
    }

    private fun showLocationOptions(i: Int) {
        val loc = locs.getOrNull(i) ?: return
        val items = if (locs.size <= 1) listOf("Set as Home") else listOf("Set as Home", "Delete")
        host.push(PkMenu(loc.name, { items }) { sel ->
            when (sel) {
                0 -> { locs.forEach { it.isHome = false }; loc.isHome = true; store.saveLocations() }
                1 -> host.push(PkConfirm("Delete \"${loc.name}\"?", "Delete", "Cancel") { yes ->
                    if (!yes) return@PkConfirm
                    val wasHome = loc.isHome
                    cache.remove(loc)
                    locs.remove(loc)
                    if (wasHome && locs.isNotEmpty()) locs[0].isHome = true
                    if (current >= locs.size) current = if (locs.isNotEmpty()) locs.size - 1 else 0
                    store.saveLocations()
                })
            }
        })
    }

    private fun showAbout() {
        host.push(PkDetail("Nimbus", "Weather",
            listOf("Version" to packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(), "Platform" to "Android (NX Extras)", "UI" to "PakKit / Apostrophe",
                "Data" to if (store.apiKey.isNotEmpty()) "WeatherAPI.com" else "Open-Meteo", "License" to "MIT"),
            listOf("Nimbus by Eric Reinsmidt", "Built with PakKit and Apostrophe", "The original is a pak for NextUI",
                "Android port in NX Extras for NX Redux Mobile")))
    }

    // ---------------------------------------------------------------- API key setup (QR code + local web form)

    private fun localIp(): String? = try {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    } catch (e: Exception) { null }

    private fun showApiKeySetup() {
        val ip = localIp()
        if (!online() || ip == null) {
            host.push(PkMessage("WiFi not connected.\n\nConnect to WiFi and try again.", "OK")); return
        }
        val url = "http://$ip:$SETUP_PORT"
        lateinit var screen: KeySetup
        val srv = SetupServer { key -> main.post { store.saveApiKey(key); server?.stop(); server = null; screen.close() } }
        if (!srv.start()) { host.push(PkMessage("Could not start setup server.", "OK")); return }
        server = srv
        screen = KeySetup(url)
        host.push(screen)
    }

    private inner class KeySetup(private val url: String) : PkScreen() {
        private val qr: QrCode? = try { QrCode.encodeText(url, QrCode.Ecc.LOW) } catch (e: Exception) { null }
        override fun onPress(b: Pad, repeated: Boolean) {
            if (repeated) return
            if (b == Pad.B) { server?.stop(); server = null; close() }
            else if (b == Pad.X && store.apiKey.isNotEmpty()) { store.saveApiKey(""); server?.stop(); server = null; close() }
        }
        override fun draw(pk: Pk) {
            val pad = pk.pad; val sw = pk.sw; val sh = pk.sh; val t = pk.theme
            var y = pad * 3
            val title = "Nimbus Setup"
            pk.text(pk.large, title, (sw - pk.large.w(title)) / 2, y, t.text)
            y += pk.large.h + pad * 2
            val inst = "Scan QR code or visit URL to enter API key"
            pk.text(pk.small, inst, (sw - pk.small.w(inst)) / 2, y, t.hint)
            y += pk.small.h + pad * 3
            val footerH = pk.tiny.h + pad * 2
            val qrMax = minOf(sh - y - footerH - pk.medium.h - pk.small.h - pad * 6, sw / 2)
            val qrCy = y + qrMax / 2
            qr?.let { q ->
                val px = maxOf(1, qrMax / (q.size + 4))
                val total = px * (q.size + 4)
                val ox = sw / 2 - total / 2; val oy = qrCy - total / 2
                pk.rect(ox, oy, total, total, PkTheme.rgb(255, 255, 255))
                val quiet = px * 2
                for (yy in 0 until q.size) for (xx in 0 until q.size)
                    if (q.getModule(xx, yy)) pk.rect(ox + quiet + xx * px, oy + quiet + yy * px, px, px, PkTheme.rgb(0, 0, 0))
            }
            y = qrCy + qrMax / 2 + pad * 2
            pk.text(pk.medium, url, (sw - pk.medium.w(url)) / 2, y, t.text)
            y += pk.medium.h + pad
            val wait = "Waiting for API key..."
            pk.text(pk.small, wait, (sw - pk.small.w(wait)) / 2, y, t.hint)
            val hy = sh - pk.tiny.h - pad
            pk.text(pk.tiny, "B: Cancel", pad * 2, hy, t.hint)
            if (store.apiKey.isNotEmpty()) {
                val s = "X: No key (Open-Meteo)"
                pk.text(pk.tiny, s, sw - pk.tiny.w(s) - pad * 2, hy, t.hint)
            }
        }
    }

    /** The pak's setup_server: a one-page form on port 8090; a POST /key with a value ends it. */
    private class SetupServer(private val onKey: (String) -> Unit) {
        @Volatile private var running = true
        private var ss: ServerSocket? = null

        fun start(): Boolean = try {
            ss = ServerSocket().apply { reuseAddress = true; bind(java.net.InetSocketAddress(SETUP_PORT)); soTimeout = 500 }
            thread(isDaemon = true) { loop() }
            true
        } catch (e: Exception) { false }

        fun stop() { running = false; try { ss?.close() } catch (e: Exception) {} }

        private fun loop() {
            val s = ss ?: return
            while (running) {
                val c = try { s.accept() } catch (e: SocketTimeoutException) { continue } catch (e: Exception) { break }
                c.use { sock ->
                    sock.soTimeout = 3000
                    val req = try { readRequest(sock.getInputStream()) } catch (e: Exception) { return@use }
                    val out = sock.getOutputStream()
                    if (req.startsWith("POST") && req.contains("POST /key")) {
                        val body = req.substringAfter("\r\n\r\n", "")
                        val key = formValue(body, "key").trim()
                        if (key.isNotEmpty()) {
                            out.write(resp(SETUP_OK_HTML)); out.flush()
                            running = false
                            onKey(key)
                            return@use
                        }
                    }
                    out.write(resp(SETUP_HTML)); out.flush()
                }
            }
            try { s.close() } catch (e: Exception) {}
        }

        private fun readRequest(ins: java.io.InputStream): String {
            val buf = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(4096)
            while (buf.size() < 16384) {
                val n = ins.read(chunk); if (n <= 0) break
                buf.write(chunk, 0, n)
                val s = buf.toString("UTF-8")
                val he = s.indexOf("\r\n\r\n")
                if (he >= 0) {
                    val len = Regex("(?i)content-length:\\s*(\\d+)").find(s)?.groupValues?.get(1)?.toInt() ?: 0
                    if (s.toByteArray().size - (he + 4) >= len) break
                }
            }
            return buf.toString("UTF-8")
        }

        private fun formValue(body: String, field: String): String {
            val start = body.indexOf("$field=")
            if (start < 0) return ""
            val raw = body.substring(start + field.length + 1).substringBefore('&').take(255)
            return try { java.net.URLDecoder.decode(raw, "UTF-8") } catch (e: Exception) { raw }
        }

        private fun resp(html: String) = ("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nConnection: close\r\n\r\n$html").toByteArray()
    }

    companion object {
        private const val TAB_CURRENT = 0
        private const val TAB_FORECAST = 1
        private const val TAB_HOURLY = 2
        private const val TAB_COUNT = 4
        private const val SETUP_PORT = 8090
        private val EMPTY = WeatherData()

        private const val SETUP_HTML = "<!DOCTYPE html><html><head>" +
            "<meta name='viewport' content='width=device-width,initial-scale=1'>" +
            "<title>Nimbus Setup</title><style>" +
            "body{font-family:system-ui,sans-serif;max-width:480px;margin:40px auto;text-align:center;" +
            "padding:20px;background:#1e1e23;color:#dcdcdc;}" +
            "h1{color:#4a90d9;font-size:1.5em;}" +
            "input{width:100%;padding:12px;font-size:16px;border:2px solid #555;" +
            "border-radius:8px;background:#2a2a30;color:#dcdcdc;}" +
            "input:focus{border-color:#4a90d9;outline:none;}" +
            "button{width:100%;padding:12px;font-size:16px;background:#4a90d9;" +
            "color:white;border:none;border-radius:8px;cursor:pointer;margin-top:12px;}" +
            "button:hover{background:#3a7bc8;}" +
            "p{color:#8c8c96;font-size:14px;}" +
            "</style></head><body>" +
            "<h1>Nimbus Setup</h1>" +
            "<p>Enter your WeatherAPI.com API key below.</p>" +
            "<form method='POST' action='/key'>" +
            "<input type='text' name='key' placeholder='Your API key' autofocus>" +
            "<button type='submit'>Save</button>" +
            "</form>" +
            "<p>Get a free key at <b>weatherapi.com</b></p>" +
            "</body></html>"

        private const val SETUP_OK_HTML = "<!DOCTYPE html><html><head>" +
            "<meta name='viewport' content='width=device-width,initial-scale=1'>" +
            "<title>Nimbus Setup</title><style>" +
            "body{font-family:system-ui,sans-serif;max-width:480px;margin:40px auto;" +
            "padding:20px;background:#1e1e23;color:#dcdcdc;text-align:center;}" +
            "h1{color:#4a90d9;font-size:1.5em;}" +
            "p{color:#8c8c96;font-size:14px;}" +
            "</style></head><body>" +
            "<h1>API key saved!</h1>" +
            "<p>You can close this page.<br>Nimbus is loading...</p>" +
            "</body></html>"
    }
}
