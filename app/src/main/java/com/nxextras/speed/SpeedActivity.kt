package com.nxextras.speed

import android.os.Bundle
import android.os.SystemClock
import androidx.compose.runtime.Composable
import com.nxextras.core.LocalPad
import com.nxextras.core.Pad
import com.nxextras.core.PadHandler
import com.nxextras.core.ToolActivity
import com.nxextras.ui.Dot
import com.nxextras.ui.DotAlign
import com.nxextras.ui.DotHint
import com.nxextras.ui.DotStyle
import com.nxextras.ui.DotT
import com.nxextras.ui.DotTheme
import com.nxextras.ui.SdlScreen
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Speed (MIT, evolver79): how fast the Wi-Fi really is. Download, upload and ping against LibreSpeed's public servers
 * (Internet) or speed-server.py on a PC (Home server), drawn second by second as a dot graph with what the slowest
 * second means for films; Walk mode (Home server) keeps downloading while you move around; History keeps 100 runs.
 * A port of main.c: same screens, layout, wording and buttons. Settings and results live in
 * Android/data/com.nxextras/files/Speed/ (speed.txt, location.txt, history.txt), as in the pak's userdata folder.
 */
class SpeedActivity : ToolActivity() {
    private enum class Scr { TEST, WALK, HISTORY }

    private val dot by lazy { Dot(DotTheme.SPEED) }   // after onCreate: NxFonts needs the app context
    private lateinit var history: SpeedHistory
    private lateinit var meter: SpeedMeter
    private var screen = Scr.TEST
    private var target = T_INTERNET
    private var histSel = 0
    private var histTop = 0
    private var toast = ""
    private var toastUntil = 0L
    private var walkT0 = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dir = (getExternalFilesDir(null)?.let { File(it, "Speed") } ?: File(filesDir, "Speed")).apply { mkdirs() }
        history = SpeedHistory(dir)
        meter = SpeedMeter(dir, history)
        meter.loadTargets(dir)
        SpeedWifi.start(this)
        meter.loadLocations()
        if (!meter.targets[target].ok) target = T_INTERNET
    }

    override fun onDestroy() { val m = meter; thread { m.stop() }; super.onDestroy() }

    @Composable
    override fun Content() {
        PadHandler(LocalPad.current) { e -> if (e.down && !e.repeat) onButton(e.pad); true }
        SdlScreen(animate = true) { dot.c = c; draw() }
    }

    private fun ticks() = SystemClock.uptimeMillis()
    private fun showToast(s: String) { toast = s; toastUntil = ticks() + 2600 }

    private fun fmtMbit(v: Double) = if (v < 0) "—" else if (v < 10) String.format(Locale.US, "%.1f", v) else String.format(Locale.US, "%.0f", v)
    /** the last three bytes tell mesh points apart */
    private fun fmtAp(bssid: String) = if (bssid.length > 8) "…" + bssid.substring(bssid.length - 8) else bssid.ifEmpty { "—" }

    /** What the slowest second means for films streamed from home (a stream wants about 1.5 x its rate). */
    private fun verdict(low: Double): Pair<String, Int> = when {
        low >= 12 -> "Smooth for 8 Mbit/s films" to DotT.GOOD
        low >= 6 -> "Smooth for 4 Mbit/s films" to DotT.GOOD
        low >= 3 -> "Films: use 2 Mbit/s" to DotT.WARN
        else -> "Films will stop to buffer" to DotT.CRITICAL
    }

    // ---------------------------------------------------------------- graph

    private val TOP_H = DotT.PAD + 26 + 20 + 2 * DotT.OPT_PITCH + DotT.OPT_H + DotT.PAD   // 302
    private val GRAPH_Y = DotT.CONTENT_TOP + TOP_H + DotT.GAP                          // 414
    private val CARD_W = (DotT.CONTENT_W - DotT.GAP) / 2                               // 464
    private val CARD2_X = DotT.MARGIN + CARD_W + DotT.GAP                              // 520
    private val IN_W = CARD_W - 60                                                     // 404
    private val G_PITCH = 18
    private val G_HEAD = DotT.PAD + 26 + 20
    private val gRows: Int; private val gVPitch: Int
    init {   // graph_fit: six rows on the 768 px screen
        val room = DotT.CONTENT_BOTTOM - GRAPH_Y - G_HEAD - DotT.PAD
        if ((6 - 1) * 22 + 10 <= room) { gRows = 6; gVPitch = 22 } else { gRows = 5; gVPitch = 18 }
    }

    private fun niceTop(v: Double): Double {
        for (s in doubleArrayOf(1.0, 2.0, 3.0, 5.0, 10.0, 15.0, 20.0, 30.0, 40.0, 50.0, 75.0, 100.0, 150.0, 200.0, 300.0, 500.0, 1000.0)) if (v <= s) return s
        return 2000.0
    }

    private fun column(x: Int, y: Int, frac: Double, col: Int) {
        var lit = (frac * gRows + .5).toInt()
        if (frac > 0.02 && lit == 0) lit = 1
        for (r in 0 until gRows) dot.circle(x, y + (gRows - 1 - r) * gVPitch + 5, 5, if (r < lit) col else DotT.TRACK)
    }

    private class Graph(val x0: Int, val y0: Int, val cols: Int)

    private fun graphPanel(label: String, right: String?): Graph {
        val h = DotT.CONTENT_BOTTOM - GRAPH_Y; val gh = (gRows - 1) * gVPitch + 10
        val y = dot.panel(DotT.MARGIN, GRAPH_Y, DotT.CONTENT_W, h, label)
        if (right != null) dot.text(DotStyle.PANEL_T, right, DotT.W - DotT.MARGIN - 30, GRAPH_Y + DotT.PAD, DotT.LABEL, DotAlign.RIGHT)
        return Graph(75, y + (GRAPH_Y + h - DotT.PAD - y - gh) / 2, (DotT.CONTENT_W - 70) / G_PITCH + 1)
    }

    // ---------------------------------------------------------------- test screen

    private fun wifiCard(walk: Boolean, m: MeterState) {
        val w = SpeedWifi.get()
        val head = (if (walk) "Wi-Fi now" else "Wi-Fi") + if (w.connected) " · " + fmtAp(w.bssid) else ""
        val p = DotT.OPT_PITCH
        val y = dot.panel(CARD2_X, DotT.CONTENT_TOP, CARD_W, TOP_H, head)
        val ox = CARD2_X + 30; val ow = CARD_W - 60
        if (!w.connected) { dot.opt(ox, y, ow, "Signal", "Not connected"); return }
        dot.opt(ox, y, ow, "Signal", "${w.dbm} dBm")
        var s = "${SpeedWifi.channel(w.freq)} · ${SpeedWifi.band(w.freq)} · ${w.width} MHz"
        if (w.width < 40 || dot.textW(DotStyle.VALUE, s) + dot.textW(DotStyle.UI, "Channel") + 24 > ow)
            s = "${SpeedWifi.channel(w.freq)} · ${SpeedWifi.band(w.freq)}"
        dot.opt(ox, y + p, ow, "Channel", s)
        if (walk) { dot.opt(ox, y + 2 * p, ow, "Mesh switches", "${w.roams}"); return }
        if (m.router >= 0) dot.opt(ox, y + 2 * p, ow, "Router ping", String.format(Locale.US, "%.0f ms", m.router))
        else dot.opt(ox, y + 2 * p, ow, "Link rate", String.format(Locale.US, "%.0f Mbit/s", w.rate))
    }

    /** adot: 0 none, 1 the accent, else that colour */
    private fun bigNumber(label: String, adot: Int, num: String, unit: String?) {
        dot.card(DotT.MARGIN, DotT.CONTENT_TOP, CARD_W, TOP_H)
        var x = 70
        if (adot != 0) { dot.adot(70, DotT.CONTENT_TOP + DotT.PAD + 6, if (adot == 1) dot.accent else adot); x = 96 }
        dot.text(DotStyle.PANEL_T, label, x, DotT.CONTENT_TOP + DotT.PAD, DotT.LABEL)
        val w = dot.text(DotStyle.DISPLAY_XL, num, 64, 156, DotT.TEXT)
        if (unit != null) dot.text(DotStyle.TITLE, unit, 64 + w + 14, 206, DotT.LABEL)
    }

    private fun drawTest() {
        val m = meter.get()
        val t = meter.targets[target]
        dot.header("SPEED", "${t.name} · ${t.detail}")
        val busy = m.phase == Phase.PING || m.phase == Phase.DOWN || m.phase == Phase.UP
        when (m.phase) {
            Phase.IDLE -> {
                bigNumber("READY", 0, "—", "Mbit/s")
                dot.text(DotStyle.BODY_S, if (t.ok) "Press A to measure" else t.detail, 70, 300, if (t.ok) DotT.LABEL else DotT.WARN, DotAlign.LEFT, IN_W)
            }
            Phase.FAIL -> {
                bigNumber("FAILED", DotT.CRITICAL, "—", "Mbit/s")
                dot.text(DotStyle.BODY_S, m.error, 70, 300, DotT.CRITICAL, DotAlign.LEFT, IN_W)
            }
            else -> {
                val lab = when (m.phase) { Phase.PING -> "PING"; Phase.UP -> "UPLOAD"; else -> "DOWNLOAD" }
                if (m.phase == Phase.PING) bigNumber(lab, 1, if (m.ping >= 0) String.format(Locale.US, "%.0f", m.ping) else "…", "ms")
                else bigNumber(lab, if (busy) 1 else 0, fmtMbit(if (busy) m.live else m.down), "Mbit/s")
                // the other results on one line under the number; shortest form that fits the card
                val up = fmtMbit(m.up); val dn = fmtMbit(m.down)
                var s = ""
                for (fit in 0 until 3) {
                    val parts = ArrayList<String>()
                    if (m.phase == Phase.UP) parts.add("DOWN $dn")
                    if (m.up >= 0) parts.add("UP $up")
                    if (m.ping >= 0) parts.add(when (fit) {
                        0 -> String.format(Locale.US, "PING %.0f ms ± %.0f", m.ping, m.jitter)
                        1 -> String.format(Locale.US, "PING %.0f ± %.0f", m.ping, m.jitter)
                        else -> String.format(Locale.US, "PING %.0f", m.ping)
                    })
                    s = parts.joinToString(" · ")
                    if (dot.textW(DotStyle.VALUE, s) <= IN_W) break
                }
                dot.text(DotStyle.VALUE, s, 70, 282, DotT.LABEL, DotAlign.LEFT, IN_W)
                if (busy) {
                    val f = if (m.phaseLen > 0) (nowMs() - m.phaseT0) / m.phaseLen else 0.0
                    dot.progress(70, 340, IN_W, minOf(1.0, f).toFloat())
                } else if (m.low >= 0) {
                    val (v, col) = verdict(m.low)
                    dot.adot(70, 340, col)
                    dot.text(DotStyle.BODY_S, v, 96, 330, DotT.TEXT, DotAlign.LEFT, IN_W - 24)
                }
            }
        }
        wifiCard(false, m)

        // the download, then the upload, two samples a second
        var top = 0.0
        for (i in 0 until m.ndown) if (m.sdown[i] > top) top = m.sdown[i].toDouble()
        for (i in 0 until m.nup) if (m.sup[i] > top) top = m.sup[i].toDouble()
        top = niceTop(if (top > 0) top else 1.0)
        val g = graphPanel("Mbit/s · down · up", if (m.ndown > 0) String.format(Locale.US, "TOP %.0f", top) else null)
        var c = 0
        var i = 0
        while (i + 1 < m.ndown && c < g.cols) { column(g.x0 + c * G_PITCH, g.y0, (m.sdown[i] + m.sdown[i + 1]) / 2 / top, DotT.TEXT); i += 2; c++ }
        if (m.nup > 0) c++
        i = 0
        while (i + 1 < m.nup && c < g.cols) { column(g.x0 + c * G_PITCH, g.y0, (m.sup[i] + m.sup[i + 1]) / 2 / top, DotT.SERIES_1); i += 2; c++ }
        while (c < g.cols) { column(g.x0 + c * G_PITCH, g.y0, 0.0, 0); c++ }

        if (busy) dot.dock(listOf(DotHint("B", "Stop")))
        else dot.dock(listOf(DotHint("A", if (m.phase == Phase.IDLE) "Test" else "Again"), DotHint("L1 R1", "Target"),
            if (target == T_INTERNET) DotHint("↑↓", "Location") else DotHint("X", "Walk"), DotHint("Y", "History")))
    }

    // ---------------------------------------------------------------- walk screen

    private fun drawWalk() {
        val m = meter.get()
        val t = meter.targets[T_SERVER]   // walk runs against the home server only
        val secs = (ticks() - walkT0) / 1000
        dot.header("SPEED · WALK", String.format(Locale.US, "%s · %d:%02d", t.name, secs / 60, secs % 60))
        if (m.phase == Phase.FAIL) {
            bigNumber("FAILED", DotT.CRITICAL, "—", "Mbit/s")
            dot.text(DotStyle.BODY_S, m.error, 70, 300, DotT.CRITICAL, DotAlign.LEFT, IN_W)
        } else {
            bigNumber("DOWNLOAD NOW", 1, fmtMbit(m.live), "Mbit/s")
            val w = SpeedWifi.get()
            var lo = -1.0
            for (i in (if (m.nwalk > 60) m.nwalk - 60 else 0) until m.nwalk) if (lo < 0 || m.wmbit[i] < lo) lo = m.wmbit[i].toDouble()
            val s = if (!w.connected) "NO WI-FI" else "SLOWEST LAST MINUTE ${fmtMbit(lo)}"
            dot.text(DotStyle.VALUE, s, 70, 282, if (w.connected) DotT.LABEL else DotT.CRITICAL, DotAlign.LEFT, IN_W)
            dot.text(DotStyle.BODY_S, "Walk: watch where it drops", 70, 330, DotT.LABEL, DotAlign.LEFT, IN_W)
        }
        wifiCard(true, m)

        // one column a second, the newest on the right; the signal as a dot over it; a mesh switch lights the top dot
        var top = 0.0
        for (i in 0 until m.nwalk) if (m.wmbit[i] > top) top = m.wmbit[i].toDouble()
        top = niceTop(if (top > 0) top else 1.0)
        val g = graphPanel("Mbit/s · signal · switch", String.format(Locale.US, "TOP %.0f", top))
        val first = if (m.nwalk > g.cols) m.nwalk - g.cols else 0
        for (c in 0 until g.cols) {
            val i = first + c; val x = g.x0 + c * G_PITCH
            if (i >= m.nwalk) { column(x, g.y0, 0.0, 0); continue }
            column(x, g.y0, m.wmbit[i] / top, DotT.TEXT)
            if (m.wdbm[i] != 0) {   // -90 dBm at the bottom row, -30 at the top
                val f = ((m.wdbm[i] + 90) / 60.0).coerceIn(0.0, 1.0)
                val r = (f * (gRows - 1) + .5).toInt()
                dot.circle(x, g.y0 + (gRows - 1 - r) * gVPitch + 5, 5, DotT.SERIES_1)
            }
            if (m.wroam[i]) dot.circle(x, g.y0 + 5, 5, DotT.WARN)   // a mesh switch: the top dot
        }
        dot.dock(listOf(DotHint("B", "Stop")))
    }

    // ---------------------------------------------------------------- history

    private val HIST_PITCH = DotT.ROW_H + 12
    private val HIST_ROWS = (DotT.CONTENT_BOTTOM - 96 + 12) / HIST_PITCH   // 5: clear of the dock
    private val when_ = SimpleDateFormat("dd MMM HH:mm", Locale.ENGLISH)

    private fun drawHistory() {
        val n = history.count()
        dot.header("SPEED · HISTORY", "$n run" + if (n == 1) "" else "s")
        if (n == 0) dot.text(DotStyle.TITLE, "No runs yet", 70, 300, DotT.ON_GROUND)
        if (histSel < histTop) histTop = histSel
        if (histSel >= histTop + HIST_ROWS) histTop = histSel - HIST_ROWS + 1
        var k = 0
        while (k < HIST_ROWS && histTop + k < n) {
            val r = history.get(histTop + k) ?: break
            val dn = fmtMbit(r.down); val up = fmtMbit(r.up)
            val name = if (r.up >= 0) "↓ $dn  ↑ $up Mbit/s" else "↓ $dn Mbit/s"
            val tname = if (r.target in 0 until NTARGETS) meter.targets[r.target].name else "?"
            val sub = String.format(Locale.US, "%s · ping %.0f ms · %d dBm · ch %d · %s", tname, r.ping, r.dbm, SpeedWifi.channel(r.freq), fmtAp(r.bssid))
            dot.row(DotT.MARGIN, 96 + k * HIST_PITCH, DotT.CONTENT_W, name, sub, when_.format(Date(r.whenSecs * 1000)), histTop + k == histSel)
            k++
        }
        dot.dock(listOf(DotHint("B", "Back")))
    }

    private fun draw() {
        dot.ground()
        when (screen) { Scr.TEST -> drawTest(); Scr.WALK -> drawWalk(); Scr.HISTORY -> drawHistory() }
        val now = ticks()
        if (now < toastUntil) { val l = toastUntil - now; dot.toast(toast, if (l < DotT.FADE_MS) l / DotT.FADE_MS.toFloat() else 1f) }
    }

    // ---------------------------------------------------------------- input

    private fun quit() { thread { meter.stop() }; finish() }

    private fun onButton(b: Pad) {
        val m = meter.get()
        val busy = m.phase == Phase.PING || m.phase == Phase.DOWN || m.phase == Phase.UP
        if (b == Pad.MENU) { quit(); return }
        if (screen == Scr.HISTORY) {
            if (b == Pad.B || b == Pad.Y) screen = Scr.TEST
            else if (b == Pad.UP && histSel > 0) histSel--
            else if (b == Pad.DOWN && histSel + 1 < history.count()) histSel++
            return
        }
        if (screen == Scr.WALK) {
            if (b == Pad.B || b == Pad.X) { meter.stop(); screen = Scr.TEST }
            return
        }
        if (busy) { if (b == Pad.B) meter.stop(); return }
        when (b) {
            Pad.A -> if (!meter.targets[target].ok) showToast(meter.targets[target].detail) else meter.start(target)
            Pad.X -> {   // minutes of downloading: the home server's job, not volunteers' LibreSpeed servers'
                if (!meter.targets[T_SERVER].ok) showToast("Walk needs the Home server: set server= in speed.txt")
                else { meter.walk(T_SERVER); walkT0 = ticks(); screen = Scr.WALK }
            }
            Pad.Y -> { histSel = 0; histTop = 0; screen = Scr.HISTORY }
            Pad.UP, Pad.DOWN -> {   // Internet's location: Auto, then the servers nearest first
                if (target != T_INTERNET) return
                val n = meter.locationCount()
                if (n == 0) { showToast("Finding LibreSpeed's servers…"); return }
                var i = meter.location() + if (b == Pad.DOWN) 1 else -1
                if (i < -1) i = n - 1 else if (i >= n) i = -1
                meter.setLocation(i)
                val (name, ms) = meter.locationName(i)
                showToast(when {
                    i < 0 -> "Auto: the quickest server"
                    ms >= 0 -> String.format(Locale.US, "%s · %.0f ms", name, ms)
                    else -> "$name · no answer at start"
                })
                meter.idle()
            }
            Pad.L1, Pad.R1, Pad.LEFT, Pad.RIGHT -> {
                meter.stop()
                target = (target + if (b == Pad.L1 || b == Pad.LEFT) NTARGETS - 1 else 1) % NTARGETS
                meter.idle()
            }
            Pad.B -> quit()
            else -> {}
        }
    }
}
