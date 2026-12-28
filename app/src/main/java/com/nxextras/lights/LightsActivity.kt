package com.nxextras.lights

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color.HSVToColor
import android.graphics.Color.RGBToHSV
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.nxextras.core.LocalPad
import com.nxextras.core.Pad
import com.nxextras.core.PadHandler
import com.nxextras.core.Shared
import com.nxextras.core.ToolActivity
import com.nxextras.keys.Helper
import com.nxextras.keys.HelperSwitch
import com.nxextras.music.nx.NxOverlay
import com.nxextras.music.nx.NxOverlays
import com.nxextras.ui.NxColors
import com.nxextras.ui.SetEnd
import com.nxextras.ui.SetPage
import com.nxextras.ui.SetRow
import com.nxextras.ui.setPad
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Lights: looks for the console's lights, with a colour, an effect, a speed and a brightness for each of them.
 * What's chosen here shows on the real lights straight away, through the helper when it runs and directly when it doesn't.
 */
class LightsActivity : ToolActivity() {
    private enum class Scr { HOME, LOOKS, ZONES, COLOUR }

    private var c by mutableStateOf(LightsConfig())
    private var scr by mutableStateOf(Scr.HOME)
    private val sel = mutableStateMapOf<Scr, Int>()
    private val scrolls = Scr.entries.associateWith { ScrollState(0) }
    private var zone by mutableIntStateOf(0)
    /** A look that's only being looked at: on the lights, but not saved. */
    private var draft by mutableStateOf<Look?>(null)
    private var mix by mutableStateOf(floatArrayOf(0f, 0f))
    private var battery by mutableStateOf(Status(charging = false, full = false, percent = 100, screenOn = true, night = false, music = false))
    private val ov = NxOverlay()
    private val helper = HelperSwitch(this, ov) { show() }
    private var works = false
    /** Just flipped to this look: it's shown for a moment, whatever else wants the lights. */
    private var flipped by mutableStateOf(false)
    /** TrimUI's own lights, to draw them while they're on. */
    private var theirs by mutableStateOf(emptyMap<Zone, ZoneLook>())

    private val driver = LedDriver()
    private lateinit var engine: LightsEngine
    private val lane = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val listeners = ArrayList<BroadcastReceiver>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = LightsEngine(driver, Shared.lightsNote(this))
        works = engine.available
    }

    override fun onResume() {
        super.onResume()
        c = Shared.lights(this)
        helper.look()
        listeners += Shared.listen(this, Shared.CHANGED) { c = Shared.lights(this) }
        val b = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
                val percent = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100))
                battery = battery.copy(charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0, percent = percent,
                    full = percent >= 100 || status == BatteryManager.BATTERY_STATUS_FULL || status == BatteryManager.BATTERY_STATUS_NOT_CHARGING)
            }
        }
        registerReceiver(b, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        listeners += b
        show()
    }

    override fun onPause() {
        listeners.forEach { unregisterReceiver(it) }; listeners.clear()
        ui.removeCallbacksAndMessages(null)
        helper.stop()
        draft = null; flipped = false
        // The look stays on the lights, only the page's own say in it ends.
        if (helper.up) Shared.tell(this, Shared.PREVIEW) { putExtra("ms", 0L) } else direct()
        super.onPause()
    }

    override fun onDestroy() { lane.shutdown(); super.onDestroy() }

    // ------------------------------------------------------------ from the page to the lights

    private val renew = Runnable { show() }

    /** While a look is being changed it has the lights to itself, also when the battery or the music would want them. */
    private fun show() {
        ui.removeCallbacks(renew)
        if (!c.mine) { ui.removeCallbacks(peek); ui.post(peek); ui.postDelayed(peek, 400) }
        if (!helper.up) { direct(); return }
        val look = draft ?: if (scr == Scr.HOME && !flipped) null else c.look
        Shared.tell(this, Shared.PREVIEW) { look?.let { putExtra("look", it.encode()) }; putExtra("ms", if (look == null) 0L else Shared.LEASE_MS) }
        if (look != null) ui.postDelayed(renew, 2000)
    }

    private fun flip(d: Int) {
        ui.removeCallbacks(settle); flipped = true
        change { it.step(d) }
        ui.postDelayed(settle, Shared.LOOK_MS)
    }
    private val settle = Runnable { flipped = false; show() }

    private val peek = Runnable { lane.execute { val now = driver.now(); ui.post { theirs = now } } }

    private fun direct() { val cfg = c; val look = draft ?: c.look; lane.execute { engine.show(alone(cfg), look, cfg.info) } }

    private fun change(f: (LightsConfig) -> LightsConfig) { c = Shared.changeLights(this, f); show() }

    private fun edit(f: (Look) -> Look) {
        val own = c.own
        change { it.edit(f) }
        if (!own && c.own) ov.toast("This one's yours now: ${c.look.name}")
    }

    // ------------------------------------------------------------ pages

    private val zones: List<Zone> get() = if (zone == 0) Zone.LOOK else listOf(PAGES[zone]!!)
    private fun go(s: Scr) {
        if (s == Scr.LOOKS) sel[s] = c.looks.indexOfFirst { it.name == c.look.name }
        scr = s; show()
    }
    private fun back() { draft = null; when (scr) { Scr.HOME -> exitTool(); Scr.COLOUR -> go(Scr.ZONES); else -> go(Scr.HOME) } }
    private fun off() = ov.toast("Switch My lights on first")

    private fun home(): List<SetRow> = buildList {
        val on = c.mine && works
        if (c.dark) add(SetRow("Lights are off", "A shortcut switched them off", SetEnd.Value("Switch on", opens = true), a = { change { it.copy(dark = false) } }))
        add(SetRow("My lights", if (!works) "This console has no lights I can reach" else if (c.mine) "Off puts TrimUI's lights back just as they were" else "Off, so TrimUI's lights are untouched",
            SetEnd.Toggle(on), dim = !works, a = { if (works) change { it.copy(mine = !it.mine, dark = false) } }))
        add(SetRow("Look", "Left and right to flip through, A for the list", SetEnd.Flip(c.look.name, dots(c.look)), dim = !on,
            step = { d -> if (on) flip(d) else off() }, a = { if (on) go(Scr.LOOKS) else off() }))
        add(SetRow("Colours and effects", if (c.own) "Every light its own" else "Change something and the look becomes yours", SetEnd.Value("", opens = true), dim = !on,
            a = { if (on) go(Scr.ZONES) else off() }))
        fun helped(label: String, about: String?, end: SetEnd, header: String? = null, step: (Int) -> Unit, a: () -> Unit = { step(1) }) {
            val ok = on && helper.on
            fun ready() = if (!on) { off(); false } else if (!helper.on) { ov.toast("This needs the helper, at the bottom of the page"); false } else true
            add(SetRow(label, about, end, header, dim = !ok, step = { if (ready()) step(it) }, a = { if (ready()) a() }))
        }
        fun <T> next(all: List<T>, now: T, d: Int) = all[(all.indexOf(now) + d).mod(all.size)]
        helped("Follow", when (c.react) {
            React.NOTHING -> "Your look, as it is"
            React.PICTURE -> "The colours of whatever is on the screen"
            React.MUSIC -> "Your look, to the beat of Music"
        }, SetEnd.Choice(listOf("Nothing", "Picture", "Music"), c.react.ordinal), step = { d -> change { it.copy(react = next(React.entries, it.react, d)) } })
        helped("Charging light", "Breathes green, steady when full", SetEnd.Choice(listOf("Off", "Screen off", "Always"), c.charge.ordinal), header = "Battery and sleep",
            step = { d -> change { it.copy(charge = next(Charge.entries, it.charge, d)) } })
        helped("Low battery light", "Orange under 20 %, red under 10 %", SetEnd.Toggle(c.low && on && helper.on), step = { change { it.copy(low = !it.low) } })
        helped("When the screen is off", null, SetEnd.Choice(listOf("Lights off", "Stay on"), c.sleep.ordinal), step = { d -> change { it.copy(sleep = next(Sleep.entries, it.sleep, d)) } })
        add(helper.row(null))
    }

    private fun looks(): List<SetRow> = c.looks.mapIndexed { i, l ->
        SetRow(l.name, end = SetEnd.Dotted(dots(l), if (l.name == c.look.name) "In use" else ""), header = if (i == BUILT_IN.size) "Yours" else null,
            a = { draft = null; change { it.choose(l.name) }; go(Scr.HOME) })
    }

    private fun zoneRows(): List<SetRow> {
        val l = zones.map { c.look[it] }; val z = l[0]
        fun set(f: (ZoneLook) -> ZoneLook) = edit { look -> zones.fold(look) { a, k -> a.with(k, f(a[k])) } }
        val i = PALETTE.indexOf(z.rgb)
        val one = l.all { it.rgb == z.rgb }
        val info = zones.map { c.info[it.group] ?: 50 }
        val moves = l.any { it.effect != Effect.STATIC && it.effect != Effect.LINEAR }
        return listOf(
            SetRow("Effect", end = SetEnd.Flip(if (l.all { it.effect == z.effect }) z.effect.label else "Different"),
                step = { d -> val e = Effect.entries[(z.effect.ordinal + d).mod(Effect.entries.size)]; set { it.copy(effect = e) } }),
            SetRow("Colour", if (one) null else "Different ones. Pick one for all of them", SetEnd.Swatches(PALETTE, if (one && i < 0) PALETTE.size else if (one) i else -1, if (one && i < 0) z.rgb else null),
                step = { d -> val n = if (i < 0) (if (d < 0) PALETTE.lastIndex else 0) else (i + d).mod(PALETTE.size); set { it.copy(rgb = PALETTE[n]) } },
                a = { mix = mixOf(z.rgb); go(Scr.COLOUR) }),
            SetRow("Speed", if (moves) null else "For effects that move", SetEnd.Slider(z.speed / 4900f, "%.1f s".format(z.speed / 1000f)), dim = !moves,
                step = { d -> val v = (z.speed + d * 100).coerceIn(0, 4900); set { it.copy(speed = v) } }),
            SetRow("Brightness", if (zones.size == 1 && zones[0].group == Group.KEYS) "SELECT and START share this" else null,
                SetEnd.Slider(z.brightness / 100f, "${z.brightness} %"), step = { d -> val v = (z.brightness + d * 5).coerceIn(0, 100); set { it.copy(brightness = v) } }),
            SetRow("Battery light", "How bright it charges or warns", SetEnd.Slider(info[0] / 100f, "${info[0]} %"),
                step = { d -> val v = (info[0] + d * 5).coerceIn(0, 100); change { k -> k.copy(info = k.info + zones.map { it.group to v }) } }),
        )
    }

    private fun colourRows(): List<SetRow> {
        fun move(i: Int, by: Float, wrap: Float?) {
            val v = mix[i] + by
            mix = mix.copyOf().also { it[i] = if (wrap != null) (v + wrap) % wrap else v.coerceIn(0f, 1f) }
            draft = zones.fold(c.look) { a, k -> a.with(k, a[k].copy(rgb = rgbOf(mix))) }
            show()
        }
        return listOf(
            SetRow("Hue", end = SetEnd.Slider(mix[0] / 360f, "${mix[0].roundToInt()}°", (0..360 step 30).map { rgbOf(floatArrayOf(it.toFloat() % 360, 1f)) }), step = { move(0, it * 5f, 360f) }, a = { keep() }),
            SetRow("Strength", "Less is closer to white", SetEnd.Slider(mix[1], "${(mix[1] * 100).roundToInt()} %", listOf(0xFFFFFF, rgbOf(floatArrayOf(mix[0], 1f)))), step = { move(1, it * .05f, null) }, a = { keep() }),
        )
    }
    private fun keep() { val rgb = rgbOf(mix); val had = draft != null; draft = null; if (had) edit { look -> zones.fold(look) { a, k -> a.with(k, a[k].copy(rgb = rgb)) } }; go(Scr.ZONES) }

    /** X on a look. */
    private fun menu(name: String) {
        draft = null
        change { it.choose(name) }
        ov.menu(buildList {
            if (c.own) add(NxOverlay.Item("Rename") { ov.keyboard("Name this look", c.look.name) { t -> if (t != null) change { it.rename(t) }; relook() } })
            add(NxOverlay.Item("Duplicate") { change { it.duplicate() }; relook() })
            if (c.own) add(NxOverlay.Item("Delete") { ov.confirm("Delete ${c.look.name}?", "It can't be brought back.") { change { it.delete() }; relook() } })
        })
    }
    private fun relook() { sel[Scr.LOOKS] = c.looks.indexOfFirst { it.name == c.look.name } }

    @Composable
    override fun Content() {
        val at = sel[scr] ?: 0
        val rows = when (scr) { Scr.HOME -> home(); Scr.LOOKS -> looks(); Scr.ZONES -> zoneRows(); Scr.COLOUR -> colourRows() }
        val s = at.coerceIn(0, rows.lastIndex)
        PadHandler(LocalPad.current) { e ->
            if (setPad(e, rows, s) { n -> sel[scr] = n; if (scr == Scr.LOOKS) { draft = c.looks[n]; show() } }) return@PadHandler true
            if (e.down && !e.repeat) when (e.pad) {
                Pad.B -> back()
                Pad.MENU -> { draft = null; scr = Scr.HOME; exitTool() }
                Pad.L1, Pad.R1 -> if (scr == Scr.ZONES) { zone = (zone + if (e.pad == Pad.L1) -1 else 1).mod(PAGES.size); show() }
                Pad.X -> if (scr == Scr.LOOKS) menu(c.looks[s].name) else if (scr == Scr.HOME && c.mine && works) menu(c.look.name)
                Pad.Y -> if (scr == Scr.ZONES && zone > 0) { val z = c.look[zones[0]]; edit { it.all { z } }; ov.toast("All lights the same now") }
                else -> {}
            }
            true
        }
        val name = PAGES[zone]?.let { NAMES.getValue(it) } ?: "All lights"
        val look = draft ?: c.look
        val state = if (scr == Scr.HOME) decide(if (helper.on) c else c.copy(react = React.NOTHING, charge = Charge.OFF, low = false), battery.copy(preview = flipped)) else Show.Own
        val shown = when (state) {
            Show.Theirs -> if (works) theirs else emptyMap()
            Show.Dark -> emptyMap()
            is Show.Info -> Zone.LOOK.associateWith { infoLook(state.why).copy(brightness = c.info[it.group] ?: 50) }
            else -> look.zones
        }
        val accent = if (!c.mine || !works) NxColors.accent else accentOf(if (scr == Scr.ZONES || scr == Scr.COLOUR) zones.map { look[it] } else Zone.LOOK.map { look[it] })
        SetPage(
            path = when (scr) { Scr.HOME -> listOf("Lights"); Scr.LOOKS -> listOf("Lights", "Looks"); Scr.ZONES -> listOf("Lights", c.look.name, name); Scr.COLOUR -> listOf("Lights", c.look.name, name, "Colour") },
            rows = rows, selected = s, accent = accent, scroll = scrolls.getValue(scr),
            right = when {
                scr == Scr.COLOUR -> "#%06X".format(rgbOf(mix))
                scr == Scr.ZONES -> "${zone + 1} of ${PAGES.size}"
                scr != Scr.HOME || !works -> null
                state == Show.Theirs -> "TrimUI's lights"
                state == Show.Picture -> "Following the picture"
                state is Show.Info -> if (state.why == Info.CHARGING || state.why == Info.FULL) "Showing the charging light" else "Showing the battery light"
                else -> null
            },
            hints = when (scr) {
                Scr.HOME -> listOf("B" to "Back", "A" to "Select") + if (c.mine && works) listOf("X" to "Options") else emptyList()
                Scr.LOOKS -> listOf("B" to "Back", "A" to "Use it", "X" to "Options")
                Scr.ZONES -> listOf("B" to "Back", "L1" to "", "R1" to "Next light") + if (zone > 0) listOf("Y" to "Same for all") else emptyList()
                Scr.COLOUR -> listOf("B" to "Back", "A" to "Keep it")
            },
            top = { LightStrip(shown, if (scr == Scr.ZONES || scr == Scr.COLOUR) PAGES[zone] else null) },
        )
        NxOverlays(ov)
    }

    private fun dots(l: Look) = Zone.LOOK.map { l[it] }.filter { it.brightness > 0 }.map { it.rgb }.distinct().take(4)

    private companion object {
        /** The pages behind Colours and effects; null is all lights together. */
        val PAGES: List<Zone?> = listOf(null, Zone.STICKS, Zone.BAR, Zone.TRIGGERS, Zone.KEY1, Zone.KEY2)
        val PALETTE = listOf(0xFFFFFF, 0xFFB060, 0xFF0000, 0xFF4A00, 0xFF9000, 0xFFD000, 0x00FF30, 0x00FF90, 0x00E0FF, 0x0060FF, 0x8000FF, 0xFF30A0)

        fun mixOf(rgb: Int): FloatArray { val h = FloatArray(3); RGBToHSV(rgb shr 16 and 255, rgb shr 8 and 255, rgb and 255, h); return floatArrayOf(h[0], h[1]) }
        fun rgbOf(m: FloatArray): Int = HSVToColor(floatArrayOf(m[0], m[1], 1f)) and 0xFFFFFF

        /** The page takes on the colour of the lights, light enough to read. */
        fun accentOf(l: List<ZoneLook>): Color {
            val h = FloatArray(3)
            for (z in l) {
                if (z.brightness == 0) continue
                RGBToHSV(z.rgb shr 16 and 255, z.rgb shr 8 and 255, z.rgb and 255, h)
                if (h[1] > .25f) return Color(HSVToColor(floatArrayOf(h[0], h[1].coerceAtMost(.62f), 1f)))
            }
            return NxColors.accent
        }
    }
}
