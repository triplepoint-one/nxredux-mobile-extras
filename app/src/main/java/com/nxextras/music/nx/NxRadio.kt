package com.nxextras.music.nx

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nxextras.core.LocalPad
import com.nxextras.core.Pad
import com.nxextras.core.PadHandler
import com.nxextras.music.Radio
import com.nxextras.music.Source
import com.nxextras.ui.LogicalCanvas
import com.nxextras.ui.NxColors
import com.nxextras.ui.NxFonts
import com.nxextras.ui.NxPage
import com.nxextras.ui.NxRow
import com.nxextras.ui.Text
import com.nxextras.ui.drawStr
import com.nxextras.ui.strW
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/*
 * NX Redux's Online Radio (module_radio.c, ui_radio.c): the saved stations, Manage Stations by country from
 * radio-browser.info, the Manual Setup Help page and the radio Now Playing page.
 */

/** Stream_probeReachable: a quick connect so a dead or geo-blocked station fails in seconds. Fails open. */
private fun probe(url: String): Boolean = try {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 4000; c.readTimeout = 4000
    c.setRequestProperty("User-Agent", Radio.UA); c.setRequestProperty("Icy-MetaData", "1")
    try { c.responseCode !in listOf(403, 404, 410, 451) } finally { c.disconnect() }
} catch (e: java.net.UnknownHostException) { false } catch (e: java.net.ConnectException) { false }
  catch (e: java.net.SocketTimeoutException) { false } catch (e: Exception) { true }

private fun playStation(nav: Nav, i: Int) {
    val st = Radio.stations.getOrNull(i) ?: return
    if (!nav.online()) { nav.ov.toast("Internet connection required"); return }
    nav.ov.loading = st.name to "Connecting..."
    nav.scope.launch {
        val ok = withContext(Dispatchers.IO) { probe(st.url) }
        nav.ov.loading = null
        if (!ok) nav.ov.toast("Unavailable - offline or geo-blocked")
        else { nav.music.playRadio(i); nav.push(Scr.RadioPlaying) }
    }
}

private var disclaimerShown = false

/** enter_country_browse: loads the country list (cached), then opens Manage Stations. */
private fun manageStations(nav: Nav, force: Boolean, replace: Boolean = false) {
    nav.ov.loading = "Online Radio" to "Loading station list..."
    nav.scope.launch {
        val n = withContext(Dispatchers.IO) { Radio.loadCountries(force) }
        nav.ov.loading = null
        when {
            n < 0 -> nav.ov.toast("Couldn't load - check Wi-Fi")
            !disclaimerShown -> { nav.ov.toast("From radio-browser.info - availability varies"); disclaimerShown = true }
        }
        if (!replace) nav.push(Scr.RadioCountries) else nav.top.sel = 0
    }
}

private fun loadCountry(nav: Nav, code: String, force: Boolean) {
    nav.ov.loading = "Online Radio" to "Loading stations..."
    nav.scope.launch {
        val n = withContext(Dispatchers.IO) { Radio.loadStations(code, force) }
        nav.ov.loading = null
        if (n <= 0) nav.ov.toast(if (n < 0) "Couldn't load stations" else "No stations for this country")
        if (nav.top.s != Scr.RadioStations(code)) nav.push(Scr.RadioStations(code)) else nav.top.sel = 0
    }
}

private fun helpItems(nav: Nav, refresh: () -> Unit) = listOf(
    NxOverlay.Item("Refresh List") { refresh() },
    NxOverlay.Item("Manual Setup Help") { nav.push(Scr.RadioHelp) })

internal fun radioListSpec(nav: Nav): ListSpec {
    Radio.refresh()
    val st = Radio.stations
    return ListSpec("Music Player | Online Radio", st.map { NxRow(it.name, it.genre.ifEmpty { null }) },
        hints = listOf("B" to "Back", "A" to "Play"),
        open = { i -> playStation(nav, i) },
        empty = Triple("No stations saved", "Press A to manage stations", listOf("B" to "Back", "A" to "Manage")),
        emptyA = { manageStations(nav, false) },
        note = if (st.isNotEmpty() && !Radio.userStations) listOf("These are default stations", "Press MENU to manage stations") else emptyList(),
        context = { i ->
            buildList {
                add(NxOverlay.Item("Manage Stations") { manageStations(nav, false) })
                if (i in st.indices) add(NxOverlay.Item("Delete Station") {
                    val s = st[i]
                    nav.ov.confirm("Remove Station?", s.name) { Radio.removeByUrl(s.url) }
                })
            }
        })
}

internal fun radioCountriesSpec(nav: Nav): ListSpec {
    val cs = Radio.countries
    return ListSpec("Music Player | Manage Stations", cs.map { NxRow(it.name) },
        open = { i -> loadCountry(nav, cs[i].code, false) },
        // L1/R1 jump by first letter (the country list is long)
        buttons = { e, sel ->
            if ((e.pad == Pad.L1 || e.pad == Pad.R1) && cs.isNotEmpty()) {
                val d = if (e.pad == Pad.R1) 1 else -1
                val cur = cs[sel].name.firstOrNull()?.uppercaseChar()
                var j = sel
                if (d > 0) { while (j < cs.size - 1 && cs[j].name.firstOrNull()?.uppercaseChar() == cur) j++ }
                else {
                    while (j > 0 && cs[j - 1].name.firstOrNull()?.uppercaseChar() == cur) j--
                    if (j == sel && j > 0) { j--; val c2 = cs[j].name.firstOrNull()?.uppercaseChar(); while (j > 0 && cs[j - 1].name.firstOrNull()?.uppercaseChar() == c2) j-- }
                }
                nav.top.sel = j
                true
            } else false
        },
        context = { _ -> helpItems(nav) { manageStations(nav, true, replace = true) } })
}

internal fun radioStationsSpec(nav: Nav, code: String): ListSpec {
    val list = Radio.catalogue(code)
    val selAdded = list.getOrNull(nav.top.sel)?.let { Radio.exists(it.url) } == true
    return ListSpec("Music Player | ${Radio.countryName(code)}",
        list.map { NxRow((if (Radio.exists(it.url)) "[+] " else "") + it.name, it.genre.ifEmpty { null }) },
        hints = listOf("B" to "Back", "A" to if (selAdded) "Remove" else "Add"),
        open = { i ->
            val s = list[i]
            if (Radio.exists(s.url)) nav.ov.confirm("Remove Station?", s.name) { Radio.removeByUrl(s.url) }
            else nav.ov.toast(if (Radio.add(s)) "Added: ${s.name}" else "Maximum 32 stations reached")
        },
        context = { _ -> helpItems(nav) { loadCountry(nav, code, true) } })
}

/** render_radio_help: how to add stations by hand. */
@Composable
internal fun RadioHelp(nav: Nav) {
    val lines = listOf("To add custom radio stations:", "", "1. Create or edit the file:", "   ${Radio.stationsPath}", "",
        "2. Add one station per line:", "   Name|URL|Genre|Slogan", "", "Example:", "   My Radio|http://example.com/stream|Music|Slogan", "",
        "Notes:", "- MP3, AAC, and M3U8 formats supported", "- Maximum 32 stations", "- Slogan is optional (shown when no song info)", "",
        "Find more stations at: fmstream.org")
    TextPage(nav, "Music Player | Add Stations", lines)
}

/** A page of plain text that scrolls. Long lines wrap; lines that start with three spaces are white, the rest grey. */
@Composable
internal fun TextPage(nav: Nav, title: String, lines: List<String>) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 44.dp.toPx() }
    PadHandler(LocalPad.current) { e ->
        if (e.pad == Pad.MENU) { if (e.down && !e.repeat) nav.ov.menu(listOf(nav.quitItem)); return@PadHandler true }
        if (!e.down) return@PadHandler false
        when (e.pad) {
            Pad.UP -> scope.launch { scroll.scrollBy(-step) }
            Pad.DOWN -> scope.launch { scroll.scrollBy(step) }
            Pad.B, Pad.A -> if (!e.repeat) nav.pop()
            else -> return@PadHandler false
        }
        true
    }
    NxPage(title, listOf("↑↓" to "Scroll", "B" to "Back")) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp).verticalScroll(scroll)) {
            lines.forEach { l ->
                if (l.isEmpty()) Spacer(Modifier.height(10.dp))
                else Text(l, color = if (l.startsWith("   ")) NxColors.ink else NxColors.hint, fontSize = 15.sp,
                    maxLines = 8, modifier = Modifier.padding(vertical = 1.dp))
            }
        }
    }
}

/** Word-wraps [s] into at most [max] lines of [maxW] (ui_radio.c's title wrap); the last line is cut with "…". */
internal fun DrawScope.wrap(m: TextMeasurer, s: String, px: Float, maxW: Float, max: Int): List<String> {
    val out = ArrayList<String>()
    var rest = s.trim()
    while (rest.isNotEmpty() && out.size < max) {
        if (out.size == max - 1 || strW(m, rest, px) <= maxW) { out += rest; break }
        var cut = -1
        var i = rest.indexOf(' ')
        while (i > 0) { if (strW(m, rest.substring(0, i), px) > maxW) break; cut = i; i = rest.indexOf(' ', i + 1) }
        if (cut <= 0) { var n = rest.length; while (n > 1 && strW(m, rest.substring(0, n), px) > maxW) n--; cut = n }
        out += rest.substring(0, cut).trimEnd()
        rest = rest.substring(cut).trimStart()
    }
    return out
}

/** The bordered grey badge NX draws top left ("RADIO", "PODCAST", "1.5x"); returns its right edge. */
internal fun DrawScope.badge(m: TextMeasurer, s: String, x: Float, top: Float): Float {
    val w = strW(m, s, F_TINY) + sc(10f)
    val h = F_TINY * 1.32f + sc(4f)
    drawRect(GRAY, Offset(x, top), GSize(w, h))
    drawRect(Color.Black, Offset(x + 1, top + 1), GSize(w - 2, h - 2))
    drawStr(m, s, x + sc(5f), top, F_TINY, GRAY, boxH = h)
    return x + w
}

internal val BADGE_H get() = F_TINY * 1.32f + sc(4f)

internal fun DrawScope.clock(m: TextMeasurer) =
    drawStr(m, java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date()), 1024f - PAD, PAD, F_SMALL, WHITE, anchor = 1f)

/** render_radio_playing + RadioStatus_renderGPU. */
@Composable
internal fun RadioPlaying(nav: Nav) {
    val music = nav.music
    val m = rememberTextMeasurer(64)
    var tick by remember { mutableIntStateOf(0) }
    var help by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { music.tick(); tick++; delay(250) } }
    // Playback moved to another source (or stopped): back to the station list.
    var wasRadio by remember { mutableStateOf(false) }
    LaunchedEffect(music.source) { if (music.source == Source.RADIO) wasRadio = true else if (wasRadio) nav.backTo(Scr.RadioList) }

    PadHandler(LocalPad.current) { e ->
        if (e.pad == Pad.MENU) {
            if (e.down && !e.repeat) {
                if (help) help = false
                else nav.ov.menu(listOf(NxOverlay.Item("Playback Controls") { help = true }, nav.quitItem))
            }
            return@PadHandler true
        }
        if (!e.down) return@PadHandler false
        if (help) { if (!e.repeat && (e.pad == Pad.A || e.pad == Pad.B)) help = false; return@PadHandler true }
        when (e.pad) {
            Pad.UP, Pad.R1 -> if (!e.repeat) music.nextStation(1)
            Pad.DOWN, Pad.L1 -> if (!e.repeat) music.nextStation(-1)
            Pad.A -> if (!e.repeat) music.toggle()
            Pad.B -> if (!e.repeat) nav.backTo(Scr.RadioList)
            Pad.START -> if (!e.repeat) nav.exit()
            Pad.SELECT -> if (!e.repeat) nav.dark.start()
            else -> return@PadHandler false
        }
        true
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        LogicalCanvas(1024f, 768f) {
            if (tick < 0) return@LogicalCanvas
            val hw = 1024f; val hh = 768f
            val count = Radio.stations.size
            val top = PAD
            val bx = badge(m, "RADIO", PAD, top)
            val counter = if (music.stationIndex in 0 until count) "%02d - %02d".format(music.stationIndex + 1, count) else "-- - %02d".format(count)
            drawStr(m, counter, bx + sc(8f), top, F_TINY, GRAY, boxH = BADGE_H)
            clock(m)

            var y = sc(50f)
            val full = hw - PAD * 2
            val st = music.station
            drawStr(m, st?.genre?.ifEmpty { null } ?: "Radio", PAD, y, F_MEDIUM, GRAY, maxW = full / 2)
            y += F_MEDIUM * 1.32f + sc(2f)
            drawStr(m, st?.name ?: "Unknown Station", PAD, y, F_XLARGE, WHITE, maxW = full)
            y += F_XLARGE * 1.32f + sc(2f)
            if (music.radioTitle.isNotEmpty()) for (l in wrap(m, music.radioTitle, F_MEDIUM, full, 3)) {
                drawStr(m, l, PAD, y, F_MEDIUM, WHITE, maxW = full); y += F_MEDIUM * 1.32f + sc(2f)
            }
            if (music.radioArtist.isNotEmpty()) { drawStr(m, music.radioArtist, PAD, y, F_SMALL, GRAY, maxW = full); y += F_SMALL * 1.32f + sc(2f) }
            if (music.radioTitle.isEmpty() && music.radioArtist.isEmpty() && !st?.slogan.isNullOrEmpty())
                drawStr(m, st!!.slogan, PAD, y, F_SMALL, GRAY, maxW = full)

            if (music.radioStatus == "error" && music.radioError.isNotEmpty())
                drawStr(m, music.radioError, PAD, hh - sc(90f) - sc(20f), F_SMALL, Color(255, 100, 100))

            // Bottom line: "128 kbps" + status on the left, the buffer bar on the right
            if (music.radioStatus.isNotEmpty()) {
                val by = hh - sc(35f)
                val lineH = maxOf(F_SMALL * 1.32f, sc(8f))
                var x = PAD
                if (music.radioKbps > 0) x += drawStr(m, "${music.radioKbps} kbps", x, by, F_SMALL, Color.White, boxH = lineH) + sc(6f)
                drawStr(m, music.radioStatus, x, by, F_TINY, Color(128, 128, 128), boxH = lineH)
                val bw = sc(60f); val bh = sc(8f)
                val barX = hw - PAD - bw; val barY = by + (lineH - bh) / 2
                drawRect(Color(60, 60, 60), Offset(barX, barY), GSize(bw, bh))
                val fill = bw * music.bufferPct / 100f
                if (fill > 0) drawRect(Color.White, Offset(barX, barY), GSize(fill, bh))
            }
            if (!music.playing && music.radioStatus.isEmpty()) drawStr(m, "PAUSED", hw / 2, hh - sc(35f), F_TINY, GRAY, anchor = .5f)
        }
        if (help) ControlsHelp("Radio Player", RADIO_CONTROLS)
    }
}
