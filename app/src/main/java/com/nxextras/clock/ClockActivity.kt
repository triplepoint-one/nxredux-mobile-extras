package com.nxextras.clock

import android.os.SystemClock
import androidx.compose.runtime.Composable
import com.nxextras.core.Haptic
import com.nxextras.core.LocalPad
import com.nxextras.core.Pad
import com.nxextras.core.PadHandler
import com.nxextras.core.ToolActivity
import com.nxextras.ui.Sdl
import com.nxextras.ui.SdlFont
import com.nxextras.ui.SdlScreen
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.sin

/**
 * Clock: NothingClock (Lin0u0/NextUI-NothingClock-Pak v0.1.1, MIT) on the Hammer. Pages CLOCK / WEATHER / TIMER /
 * STOPWATCH with its Nothing design tokens, Doto / Space Grotesk / Space Mono at the pak's sizes, and its buttons:
 * L1/R1 page, L2 dark/light, Y seconds (clock) or units (weather), X location editor, A/B/Y per page, MENU exits.
 */
class ClockActivity : ToolActivity() {
    private class Theme(val bg: Int, val surface: Int, val surfaceRaised: Int, val border: Int, val borderVisible: Int,
                        val textDisabled: Int, val textSecondary: Int, val textPrimary: Int, val textDisplay: Int,
                        val accent: Int, val success: Int, val warning: Int, val interactive: Int)

    private val DARK = Theme(c(0x000000), c(0x111111), c(0x1A1A1A), c(0x222222), c(0x333333), c(0x666666), c(0x999999),
        c(0xE8E8E8), c(0xFFFFFF), c(0xD71921), c(0x4A9E5C), c(0xD4A843), c(0x5B9BF6))
    private val LIGHT = Theme(c(0xF5F5F5), c(0xFFFFFF), c(0xF0F0F0), c(0xE8E8E8), c(0xCCCCCC), c(0x999999), c(0x666666),
        c(0x1A1A1A), c(0x000000), c(0xD71921), c(0x4A9E5C), c(0xD4A843), c(0x007AFF))

    // Spacing and type scale (ui.h)
    private val SP_2XS = 4; private val SP_XS = 8; private val SP_SM = 12; private val SP_MD = 24; private val SP_LG = 36
    private val SP_XL = 48; private val SP_2XL = 64; private val SP_3XL = 80
    private val W = 1024; private val H = 768

    private val fDotoHero by lazy { SdlFont.of("Doto-Regular.ttf", 192) }
    private val fDotoXl by lazy { SdlFont.of("Doto-Regular.ttf", 128) }
    private val fDotoLg by lazy { SdlFont.of("Doto-Regular.ttf", 88) }
    private val fGroteskHeading by lazy { SdlFont.of("SpaceGrotesk-Regular.ttf", 44) }
    private val fMonoBody by lazy { SdlFont.of("SpaceMono-Regular.ttf", 30) }
    private val fMonoSm by lazy { SdlFont.of("SpaceMono-Regular.ttf", 26) }
    private val fMonoLabel by lazy { SdlFont.of("SpaceMono-Regular.ttf", 20) }

    private val haptic by lazy { Haptic(this) }
    private fun hapticNav() = haptic.pulse(38, 35)
    private fun hapticConfirm() = haptic.pulse(58, 55)

    // AppConfig (state.c): stored as config.json like the pak
    private var location = "Taipei"; private var metric = true; private var dark = true; private var showSeconds = true
    private var page = 0
    private val configFile by lazy { File(filesDir, "clock/config.json") }

    // PageState
    private var cdH = 0; private var cdM = 0; private var cdS = 0; private var cdRunning = false; private var cdFinished = false
    private var cdTarget = 0L; private var cdField = 0; private var cdTotal = 0
    private var tmRunning = false; private var tmStart = 0L; private var tmElapsed = 0L
    private val laps = ArrayList<Long>(); private var lapScroll = 0

    // WeatherData
    @Volatile private var wLoaded = false; @Volatile private var wLoading = false; @Volatile private var wError = false
    @Volatile private var wErrorMsg = ""
    private var condition = ""; private var tempC = 0; private var tempF = 0; private var feelsC = 0; private var feelsF = 0
    private var humidity = 0; private var windK = 0; private var windM = 0; private var uv = 0
    @Volatile private var lastFetch = 0L

    // Location editor
    private var locEditing = false; private var locBuf = StringBuilder(); private var locCursor = 0
    private val CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789 -_."

    private fun ticks() = SystemClock.uptimeMillis()
    private val t get() = if (dark) DARK else LIGHT

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        loadConfig()
        super.onCreate(savedInstanceState)
    }

    @Composable
    override fun Content() {
        PadHandler(LocalPad.current) { e ->
            if (!e.down) return@PadHandler true
            val dpad = e.pad == Pad.UP || e.pad == Pad.DOWN || e.pad == Pad.LEFT || e.pad == Pad.RIGHT
            if (e.repeat && !dpad) return@PadHandler true
            input(e.pad)
            true
        }
        SdlScreen(bg = t.bg, animate = true) { frame() }
    }

    override fun onPause() { super.onPause(); saveConfig() }

    // ---- config

    private fun loadConfig() {
        if (!configFile.exists()) return
        try {
            val j = JSONObject(configFile.readText())
            j.optString("location").takeIf { it.isNotEmpty() }?.let { location = it }
            if (j.has("metric")) metric = j.optInt("metric") != 0
            if (j.has("dark_mode")) dark = j.optInt("dark_mode") != 0
            if (j.has("show_seconds")) showSeconds = j.optInt("show_seconds") != 0
            page = j.optInt("last_page", 0).let { if (it in 0..3) it else 0 }
        } catch (e: Exception) {}
    }

    private fun saveConfig() {
        try {
            configFile.parentFile?.mkdirs()
            configFile.writeText(JSONObject().put("location", location).put("metric", if (metric) 1 else 0)
                .put("dark_mode", if (dark) 1 else 0).put("show_seconds", if (showSeconds) 1 else 0).put("last_page", page).toString(2))
        } catch (e: Exception) {}
    }

    // ---- input (main.c loop, then the page handlers)

    private fun input(p: Pad) {
        if (locEditing) { locInput(p); return }
        when (p) {
            Pad.L2 -> { dark = !dark; hapticNav(); saveConfig(); return }
            Pad.L1 -> { page = (page + 3) % 4; hapticNav(); return }
            Pad.R1 -> { page = (page + 1) % 4; hapticNav(); return }
            Pad.MENU -> { hapticConfirm(); saveConfig(); exitTool(); return }
            else -> {}
        }
        when (page) {
            0 -> if (p == Pad.Y) { showSeconds = !showSeconds; hapticNav(); saveConfig() }
            1 -> weatherInput(p)
            2 -> countdownInput(p)
            3 -> timerInput(p)
        }
    }

    private fun weatherInput(p: Pad) {
        when (p) {
            Pad.Y -> { metric = !metric; hapticNav(); saveConfig() }
            Pad.X -> { locEditing = true; locBuf = StringBuilder(location); locCursor = locBuf.length; hapticConfirm() }
            Pad.A -> { lastFetch = 0; fetchWeather(force = true); hapticConfirm() }
            else -> {}
        }
    }

    private fun countdownInput(p: Pad) {
        if (cdFinished) { if (p == Pad.A) { cdFinished = false; cdH = 0; cdM = 0; cdS = 0; cdTotal = 0; hapticConfirm() }; return }
        if (cdRunning) {
            if (p == Pad.A) {
                val now = ticks()
                if (now < cdTarget) { val r = (cdTarget - now) / 1000; cdH = (r / 3600).toInt(); cdM = ((r % 3600) / 60).toInt(); cdS = (r % 60).toInt() }
                cdRunning = false; hapticConfirm()
            }
            if (p == Pad.B) { cdRunning = false; cdH = 0; cdM = 0; cdS = 0; cdTotal = 0; hapticNav() }
            return
        }
        when (p) {
            Pad.LEFT -> { cdField = (cdField + 2) % 3; hapticNav() }
            Pad.RIGHT -> { cdField = (cdField + 1) % 3; hapticNav() }
            Pad.UP -> { when (cdField) { 0 -> cdH = (cdH + 1) % 24; 1 -> cdM = (cdM + 1) % 60; else -> cdS = (cdS + 1) % 60 }; hapticNav() }
            Pad.DOWN -> { when (cdField) { 0 -> cdH = (cdH + 23) % 24; 1 -> cdM = (cdM + 59) % 60; else -> cdS = (cdS + 59) % 60 }; hapticNav() }
            Pad.A -> {
                val total = cdH * 3600 + cdM * 60 + cdS
                if (total > 0) { cdTotal = total; cdTarget = ticks() + total * 1000L; cdRunning = true; cdFinished = false; hapticConfirm() }
            }
            Pad.B -> if (cdH + cdM + cdS > 0) { cdH = 0; cdM = 0; cdS = 0; cdTotal = 0; hapticNav() }   // paused, or still being set
            else -> {}
        }
    }

    private fun timerInput(p: Pad) {
        if (p == Pad.A) {
            if (tmRunning) { tmElapsed += ticks() - tmStart; tmRunning = false } else { tmStart = ticks(); tmRunning = true }
            hapticConfirm(); return
        }
        if (p == Pad.B && tmRunning) {
            if (laps.size < 20) { laps.add(tmElapsed + ticks() - tmStart); lapScroll = 0; hapticNav() }
            return
        }
        if (p == Pad.Y && !tmRunning) { tmElapsed = 0; laps.clear(); lapScroll = 0; hapticConfirm(); return }
        if (laps.isNotEmpty()) {
            if (p == Pad.DOWN) { lapScroll++; hapticNav() }
            if (p == Pad.UP && lapScroll > 0) { lapScroll--; hapticNav() }
        }
    }

    private fun locInput(p: Pad) {
        val len = locBuf.length
        when (p) {
            Pad.B -> { locEditing = false; hapticNav() }
            Pad.A -> {
                if (locBuf.isNotEmpty()) { location = locBuf.toString(); wLoaded = false; lastFetch = 0; saveConfig() }
                locEditing = false; hapticConfirm()
            }
            Pad.LEFT -> if (locCursor > 0) { locCursor--; hapticNav() }
            Pad.RIGHT -> if (locCursor < len) { locCursor++; hapticNav() }
            Pad.UP, Pad.DOWN -> {
                val up = p == Pad.UP
                if (locCursor >= len) { if (len < 127) { locBuf.append(if (up) 'A' else 'Z'); hapticNav() } }
                else {
                    val i = CHARS.indexOf(locBuf[locCursor])
                    locBuf.setCharAt(locCursor, if (i < 0) (if (up) CHARS[0] else CHARS.last()) else CHARS[(i + (if (up) 1 else CHARS.length - 1)) % CHARS.length])
                    hapticNav()
                }
            }
            Pad.X -> if (locCursor > 0 && len > 0) { locBuf.deleteCharAt(locCursor - 1); locCursor--; hapticNav() }
            else -> {}
        }
    }

    // ---- weather.c (wttr.in, j1 format), on a worker instead of blocking the frame

    private fun fetchWeather(force: Boolean = false) {
        if (wLoading) return
        if (!force && wLoaded && lastFetch > 0 && ticks() - lastFetch < 30 * 60 * 1000L) return
        wLoading = true; wError = false
        val loc = location
        Thread {
            try {
                val c = URL("https://wttr.in/" + URLEncoder.encode(loc, "UTF-8").replace("+", "%20") + "?format=j1").openConnection() as HttpURLConnection
                c.connectTimeout = 5000; c.readTimeout = 10000; c.setRequestProperty("User-Agent", "curl/7.0")
                val body = try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
                val root = try { JSONObject(body) } catch (e: Exception) { null }
                val cur = root?.optJSONArray("current_condition")
                if (root == null) { wErrorMsg = "PARSE ERROR"; wError = true }
                else if (cur == null || cur.length() == 0) { wErrorMsg = "NO DATA"; wError = true }
                else {
                    val i = cur.getJSONObject(0)
                    fun n(k: String) = i.optString(k, "0").toIntOrNull() ?: 0
                    tempC = n("temp_C"); tempF = n("temp_F"); feelsC = n("FeelsLikeC"); feelsF = n("FeelsLikeF")
                    humidity = n("humidity"); windK = n("windspeedKmph"); windM = n("windspeedMiles"); uv = n("uvIndex")
                    i.optJSONArray("weatherDesc")?.optJSONObject(0)?.optString("value")?.let { condition = it.uppercase() }
                    wLoaded = true; wError = false; lastFetch = ticks()
                }
            } catch (e: Exception) { wErrorMsg = "NETWORK ERROR"; wError = true }
            wLoading = false
        }.start()
    }

    // ---- drawing

    private fun c(rgb: Int) = (0xFF shl 24) or rgb
    private fun withAlpha(color: Int, a: Int) = (a shl 24) or (color and 0xFFFFFF)

    private class Area(val top: Int, val bottom: Int, val left: Int, val right: Int) {
        val w = right - left; val h = bottom - top; val cx = 512; val cy = (top + bottom) / 2
    }
    private fun area() = Area(SP_LG + fMonoLabel.height + SP_XS + SP_SM, H - SP_SM, SP_LG, W - SP_LG)

    private fun Sdl.frame() {
        clear(t.bg)
        navBar()
        when (page) { 0 -> clockPage(); 1 -> weatherPage(); 2 -> countdownPage(); else -> timerPage() }
        if (locEditing) locEditor()
    }

    private val PAGE_NAMES = arrayOf("CLOCK", "WEATHER", "TIMER", "STOPWATCH")

    private fun navColor(i: Int, active: Boolean): Int {
        if (i == 2) { if (cdFinished) return t.warning; if (cdRunning) return t.success }
        if (i == 3 && tmRunning) return t.success
        return if (active) t.textDisplay else t.textDisabled
    }

    private fun Sdl.navBar() {
        val f = fMonoLabel; val fh = f.height; val gap = SP_XL
        val widths = PAGE_NAMES.map { f.w(it) }
        var x = (W - (widths.sum() + gap * 3)) / 2
        val y = SP_LG
        for (i in 0 until 4) {
            val active = i == page
            val color = navColor(i, active)
            text(f, PAGE_NAMES[i], x, y, color)
            if (active) hline(x, x + widths[i], y + fh + SP_2XS, color)
            else if ((i == 2 && (cdRunning || cdFinished)) || (i == 3 && tmRunning)) rect(x + widths[i] + SP_2XS, y + fh / 4, 5, 5, color)
            x += widths[i] + gap
        }
    }

    private fun cellWidth(f: SdlFont) = ('0'..'9').maxOf { f.w(it.toString()) }

    /** ui_draw_dotclock: digits in fixed cells, ':' drawn as two square dots. Returns the width. */
    private fun Sdl.dotclock(f: SdlFont, s: String, x: Int, y: Int, color: Int, draw: Boolean = true): Int {
        val fh = f.height; val digitW = cellWidth(f)
        val dot = maxOf(4, fh / 20); val colonW = maxOf(digitW / 2, dot * 4); val dotGap = fh / 3
        var total = 0
        s.split(':').forEachIndexed { idx, seg ->
            if (idx > 0) {
                if (draw) {
                    val dcx = x + total + colonW / 2 - dot / 2; val dcy = y + fh / 2
                    rect(dcx, dcy - dotGap / 2 - dot, dot, dot, color); rect(dcx, dcy + dotGap / 2, dot, dot, color)
                }
                total += colonW
            }
            if (draw) seg.forEachIndexed { i, ch -> val g = ch.toString(); text(f, g, x + total + i * digitW + (digitW - f.w(g)) / 2, y, color) }
            total += seg.length * digitW
        }
        return total
    }
    private fun Sdl.dotclockWidth(f: SdlFont, s: String) = dotclock(f, s, 0, 0, 0, draw = false)

    private val DAYS = arrayOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
    private val MONTHS = arrayOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

    private fun Sdl.clockPage() {
        val cal = Calendar.getInstance()
        val ca = area(); val tf = fDotoHero
        val timeFh = tf.height; val dayFh = fGroteskHeading.height; val dateFh = fMonoLabel.height
        val buf = if (showSeconds) "%02d:%02d:%02d".format(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), cal.get(Calendar.SECOND))
            else "%02d:%02d".format(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
        val timeW = dotclockWidth(tf, buf)
        val dot = maxOf(4, timeFh / 20); val breathGap = dot * 5
        val blockH = timeFh + SP_SM + dayFh + SP_XS + dateFh
        val textY = ca.cy - blockH / 2; val blockX = ca.cx - timeW / 2
        if (!showSeconds) {
            val phase = (ticks() % 2000) / 2000f
            val a = 0.3f + 0.7f * (0.5f + 0.5f * sin(phase * 2f * PI.toFloat()))
            rect(blockX - breathGap - dot, textY + timeFh / 2 - dot / 2, dot, dot, withAlpha(t.warning, (a * 255).toInt()))
        }
        dotclock(tf, buf, blockX, textY, t.textDisplay)
        val dayY = textY + timeFh + SP_SM
        text(fGroteskHeading, DAYS[cal.get(Calendar.DAY_OF_WEEK) - 1], blockX, dayY, t.textPrimary)
        text(fMonoLabel, "%02d %s %04d".format(cal.get(Calendar.DAY_OF_MONTH), MONTHS[cal.get(Calendar.MONTH)], cal.get(Calendar.YEAR)),
            blockX, dayY + dayFh + SP_XS, t.textSecondary)
    }

    private fun tempColor(c: Int) = if (c <= 10) t.interactive else if (c > 30) t.warning else t.textPrimary

    private fun Sdl.weatherPage() {
        val ca = area()
        val heroFh = fDotoXl.height; val labelFh = fMonoLabel.height; val bodyFh = fMonoBody.height
        if (!wLoaded && !wLoading && !wError) fetchWeather()
        else if (wLoaded && !wLoading && lastFetch > 0 && ticks() - lastFetch >= 30 * 60 * 1000L) fetchWeather()
        if (wLoading && !wLoaded) { textCenter(fMonoBody, "[LOADING...]", ca.cx, ca.cy, t.textSecondary); return }
        if (wError || !wLoaded) { textCenter(fMonoBody, "[${wErrorMsg.ifEmpty { "NO DATA" }}]", ca.cx, ca.cy, t.warning); return }

        val temp = if (metric) tempC else tempF
        val heroY = ca.top + SP_XS
        val tc = tempColor(tempC)
        val tw = textCenter(fDotoXl, "$temp", ca.cx, heroY, tc)
        val degR = maxOf(4, heroFh / 14)
        arc(ca.cx + tw / 2 + degR + SP_2XS, heroY + heroFh / 5, degR - 1, 2, 0f, 360f, tc)
        val condY = heroY + heroFh + SP_XS
        textCenter(fMonoLabel, condition, ca.cx, condY, t.textSecondary)

        val cardX = ca.left; val cardY = condY + labelFh + SP_MD; val cardW = ca.w; val pad = SP_MD
        val rowH = maxOf(bodyFh, labelFh); val rowGap = SP_SM
        var cardH = pad + labelFh + SP_XS + 4 * (rowH + rowGap) + pad
        if (cardY + cardH > ca.bottom) cardH = ca.bottom - cardY
        rect(cardX, cardY, cardW, cardH, t.surface); border(cardX, cardY, cardW, cardH, t.borderVisible)
        val lx = cardX + pad; val vx = cardX + cardW - pad
        var y = cardY + pad
        text(fMonoLabel, location.uppercase(), lx, y, t.textDisabled)
        y += labelFh + SP_XS; hline(lx, vx, y, t.border); y += SP_XS
        fun row(label: String, value: String) { text(fMonoLabel, label, lx, y, t.textSecondary); textRight(fMonoBody, value, vx, y, t.textPrimary) }
        row("FEELS LIKE", "${if (metric) feelsC else feelsF}°"); y += rowH + rowGap
        row("HUMIDITY", "$humidity%"); y += rowH + rowGap
        row("WIND", "${if (metric) windK else windM} ${if (metric) "KM/H" else "MPH"}"); y += rowH + rowGap
        row("UV INDEX", "$uv")
        if (lastFetch > 0) {
            val ago = (ticks() - lastFetch) / 60000
            val uy = cardY + cardH + SP_XS
            if (uy + labelFh <= ca.bottom) textCenter(fMonoLabel, if (ago < 1) "UPDATED JUST NOW" else "UPDATED ${ago}M AGO", ca.cx, uy, t.textDisabled)
        }
    }

    private fun Sdl.countdownPage() {
        val ca = area()
        val labelFh = fMonoLabel.height; val timeFh = fDotoXl.height
        if (cdRunning) {
            val now = ticks()
            if (now >= cdTarget) { cdRunning = false; cdFinished = true; cdH = 0; cdM = 0; cdS = 0; haptic.pulse(76, 80) }
            else { val r = (cdTarget - now) / 1000; cdH = (r / 3600).toInt(); cdM = ((r % 3600) / 60).toInt(); cdS = (r % 60).toInt() }
        }
        val (status, sc) = when {
            cdFinished -> "[DONE]" to t.warning
            cdRunning -> "RUNNING" to t.success
            cdH > 0 || cdM > 0 || cdS > 0 -> "PAUSED" to t.textSecondary
            else -> "SET TIME" to t.textSecondary
        }
        textCenter(fMonoLabel, status, ca.cx, ca.cy - timeFh / 2 - labelFh - SP_MD, sc)
        val color = if (cdFinished) t.warning else if (cdRunning) t.textDisplay else t.textPrimary
        val field = if (!cdRunning && !cdFinished) cdField else -1
        val f = fDotoXl; val fh = f.height; val digitW = cellWidth(f)
        val y = ca.cy - fh / 2
        val buf = "%02d:%02d:%02d".format(cdH, cdM, cdS)
        val startX = ca.cx - dotclockWidth(f, buf) / 2
        dotclock(f, buf, startX, y, color)
        if (field >= 0) {
            val dot = maxOf(4, fh / 20); val colonW = maxOf(digitW / 2, dot * 4)
            val fieldX = startX + field * (2 * digitW + colonW)
            val fs = "%02d".format(when (field) { 0 -> cdH; 1 -> cdM; else -> cdS })
            val fw = f.w(fs)
            rect(fieldX + (2 * digitW - fw) / 2, y + fh - SP_XS, fw, SP_2XS, t.textDisplay)
        }
        if (cdRunning && cdTotal > 0) {
            val now = ticks()
            val remaining = if (now < cdTarget) (cdTarget - now) / 1000 else 0
            val progress = (1f - remaining.toFloat() / cdTotal).coerceIn(0f, 1f)
            val barY = ca.cy + timeFh / 2 + SP_LG
            val segW = (ca.w - 19 * 2) / 20; val filled = (progress * 20 + 0.5f).toInt()
            for (i in 0 until 20) rect(ca.left + i * (segW + 2), barY, segW, SP_SM, if (i < filled) t.textDisplay else t.border)
        }
    }

    private fun fmtMs(ms: Long): String {
        val total = ms / 1000; val tenths = (ms % 1000) / 100
        val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
        return if (h > 0) "%02d:%02d:%02d:%02d".format(h, m, s, tenths) else "%02d:%02d:%02d".format(m, s, tenths)
    }

    private fun Sdl.timerPage() {
        val ca = area()
        val heroFh = fDotoLg.height; val labelFh = fMonoLabel.height; val smFh = fMonoSm.height
        val elapsed = tmElapsed + if (tmRunning) ticks() - tmStart else 0
        val zoneH = ca.h * 60 / 100
        val ringCy = ca.top + zoneH / 2
        var radius = zoneH / 2 - SP_XS
        if (radius > ca.w / 2 - SP_SM) radius = ca.w / 2 - SP_SM
        val thick = maxOf(4, radius / 14)
        arc(ca.cx, ringCy, radius, thick, -90f, 360f, t.border)
        if (elapsed > 0) arc(ca.cx, ringCy, radius, thick, -90f, maxOf(1f, (elapsed % 60000) / 60000f * 360f), if (tmRunning) t.warning else t.textSecondary)
        val buf = fmtMs(elapsed)
        dotclock(fDotoLg, buf, ca.cx - dotclockWidth(fDotoLg, buf) / 2, ringCy - heroFh / 2, if (tmRunning) t.textDisplay else t.textPrimary)
        val (status, sc) = when { tmRunning -> "RUNNING" to t.success; elapsed > 0 -> "PAUSED" to t.textSecondary; else -> "STOPWATCH" to t.textSecondary }
        textCenter(fMonoLabel, status, ca.cx, ringCy + heroFh / 2 + SP_XS, sc)

        val listTop = ca.top + zoneH + SP_MD
        val rowH = smFh + SP_XS
        val maxVisible = maxOf(1, (ca.bottom - listTop - labelFh - SP_XS) / rowH)
        if (laps.isNotEmpty()) {
            val maxScroll = maxOf(0, laps.size - maxVisible)
            lapScroll = lapScroll.coerceIn(0, maxScroll)
            text(fMonoLabel, "LAP", ca.left, listTop, t.textDisabled)
            textRight(fMonoLabel, "SPLIT", ca.cx, listTop, t.textDisabled)
            textRight(fMonoLabel, "TIME", ca.right, listTop, t.textDisabled)
            hline(ca.left, ca.right, listTop + labelFh + SP_2XS, t.border)
            var y = listTop + labelFh + SP_XS
            var i = laps.size - 1 - lapScroll; var drawn = 0
            while (i >= 0 && drawn < maxVisible) {
                text(fMonoSm, "LAP ${i + 1}", ca.left, y, t.textSecondary)
                textRight(fMonoSm, fmtMs(laps[i] - if (i > 0) laps[i - 1] else 0), ca.cx, y, t.textSecondary)
                textRight(fMonoSm, fmtMs(laps[i]), ca.right, y, t.textPrimary)
                if (drawn < maxVisible - 1 && i > 0) hline(ca.left, ca.right, y + smFh + SP_2XS, t.border)
                y += rowH; i--; drawn++
            }
            if (lapScroll > 0) scrollArrow(ca.right - SP_MD, listTop, false)
            if (lapScroll < maxScroll) scrollArrow(ca.right - SP_MD, listTop, true)
        } else hline(ca.left, ca.right, listTop + labelFh + SP_2XS, t.border)
    }

    private fun Sdl.scrollArrow(xRight: Int, y: Int, up: Boolean) {
        val w = fMonoLabel.w("^")
        if (up) text(fMonoLabel, "^", xRight - w, y, t.textDisabled)
        else { c.save(); c.rotate(180f, xRight - w / 2f, y + fMonoLabel.height / 2f); text(fMonoLabel, "^", xRight - w, y, t.textDisabled); c.restore() }
    }

    private fun Sdl.locEditor() {
        val cx = W / 2
        rect(0, 0, W, H, Sdl.rgb(0, 0, 0, 200))
        val dw = 500; val dh = 280; val dx = cx - dw / 2; val dy = (H - dh) / 2
        rect(dx, dy, dw, dh, t.surface); border(dx, dy, dw, dh, t.borderVisible)
        text(fMonoLabel, "SET LOCATION", dx + SP_LG, dy + SP_LG, t.textSecondary)
        val textY = dy + SP_3XL + SP_2XL; val textX = dx + SP_LG
        val charW = fMonoBody.w("W")
        var x = textX
        for (i in locBuf.indices) {
            text(fMonoBody, locBuf[i].toString(), x, textY, if (i == locCursor) t.textDisplay else t.textPrimary)
            if (i == locCursor) hline(x, x + charW - 2, textY + 28, t.textDisplay)
            x += charW
        }
        if (locCursor >= locBuf.length) { text(fMonoBody, "_", x, textY, t.textDisplay); hline(x, x + charW - 2, textY + 28, t.textDisplay) }
        hline(dx + SP_LG, dx + dw - SP_LG, textY + SP_2XL + SP_XS, t.borderVisible)
        textCenter(fMonoLabel, "[UP/DN] CHAR   [LT/RT] MOVE   [X] DELETE", cx, textY - SP_LG - SP_XS, t.textDisabled)
        text(fMonoLabel, "[A] OK", dx + SP_LG, dy + dh - SP_2XL, t.textDisabled)
        text(fMonoLabel, "[B] CANCEL", dx + SP_LG + 120, dy + dh - SP_2XL, t.textDisabled)
    }
}
