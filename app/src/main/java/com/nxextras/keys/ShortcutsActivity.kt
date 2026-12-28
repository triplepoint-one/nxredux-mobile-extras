package com.nxextras.keys

import android.content.BroadcastReceiver
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.nxextras.core.LocalPad
import com.nxextras.core.Pad
import com.nxextras.core.PadHandler
import com.nxextras.core.Shared
import com.nxextras.core.ToolActivity
import com.nxextras.music.nx.NxOverlay
import com.nxextras.music.nx.NxOverlays
import com.nxextras.ui.SetEnd
import com.nxextras.ui.SetPage
import com.nxextras.ui.SetRow
import com.nxextras.ui.setPad
import kotlin.concurrent.thread

/**
 * Shortcuts: gives F1 and F2 something to do, everywhere on the console and in games too, and sets what Fn changes.
 * While this page is open a press only shows which line it belongs to, so nothing starts by accident.
 */
class ShortcutsActivity : ToolActivity() {
    private enum class Scr { HOME, KEY, JOB, APPS, FN }
    private class App(val pkg: String, val cls: String, val name: String, val icon: ImageBitmap?)

    private var k by mutableStateOf(KeysConfig())
    private var scr by mutableStateOf(Scr.HOME)
    private val sel = mutableStateMapOf<Scr, Int>()
    private val scrolls = Scr.entries.associateWith { ScrollState(0) }
    private var f by mutableStateOf(FKey.F1)
    private var way by mutableStateOf(Way.PRESS)
    private var apps by mutableStateOf<List<App>?>(null)
    private var fn by mutableStateOf<Boolean?>(null)
    private val ov = NxOverlay()
    private val helper = HelperSwitch(this, ov) { watch() }
    private val ui = Handler(Looper.getMainLooper())
    private var listener: BroadcastReceiver? = null

    override fun onResume() {
        super.onResume()
        k = Shared.keys(this)
        helper.look()
        listener = Shared.listen(this, Shared.CHANGED, Shared.SEEN) { i ->
            if (i.action == Shared.CHANGED) k = Shared.keys(this)
            else {
                val key = FKey.entries.firstOrNull { it.name == i.getStringExtra("key") }; val w = Way.entries.firstOrNull { it.name == i.getStringExtra("way") }
                if (key != null && w != null) seen(key, w)
            }
        }
        beat.run()
    }

    override fun onPause() {
        ui.removeCallbacksAndMessages(null)
        helper.stop()
        listener?.let { unregisterReceiver(it) }; listener = null
        Shared.tell(this, Shared.WATCH) { putExtra("on", false) }
        super.onPause()
    }

    /** Tells the helper again and again that this page is open, and looks at Fn. */
    private val beat: Runnable = object : Runnable { override fun run() { watch(); fn = FnSwitch().read(); ui.postDelayed(this, 1000) } }
    private fun watch() { helper.look(); Shared.tell(this, Shared.WATCH) { putExtra("on", true) } }

    /** Without the helper the page can still see a plain press, because it's in front. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val key = FKey.of(event.keyCode, event.scanCode) ?: return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) seen(key, Way.PRESS)
        return true
    }

    private fun seen(key: FKey, w: Way) {
        if (ov.open || scr == Scr.JOB || scr == Scr.APPS) return
        f = key; scr = Scr.KEY; sel[Scr.KEY] = w.ordinal
    }

    private fun change(c: (KeysConfig) -> KeysConfig) { k = Shared.changeKeys(this, c) }
    private fun back() { when (scr) { Scr.HOME -> exitTool(); Scr.KEY, Scr.FN -> scr = Scr.HOME; Scr.JOB -> scr = Scr.KEY; Scr.APPS -> scr = Scr.JOB } }
    private fun set(j: Job?) {
        change { it.set(Gesture(f, way), j) }
        scr = Scr.KEY
        if (j != null && !helper.on) ov.toast("Saved. It works once the helper is on")
    }

    private fun home(): List<SetRow> = buildList {
        for (key in FKey.entries) add(SetRow(key.name, sum(key), SetEnd.Value("", opens = true), a = { f = key; sel[Scr.KEY] = 0; scr = Scr.KEY }))
        add(SetRow("Fn", sum(k.night), SetEnd.Value("", opens = true), a = { scr = Scr.FN }))
        add(SetRow("Work in games", if (k.inGames) "Everywhere on the console" else "Only in the menus and in NX Extras. Games get every button untouched",
            SetEnd.Toggle(k.inGames), a = { change { it.copy(inGames = !it.inGames) } }))
        add(helper.row(null))
    }

    private fun sum(key: FKey): String = Way.entries.mapNotNull { w -> k.jobs[Gesture(key, w)]?.let { "${w.label}: ${it.label}" } }.let { if (it.isEmpty()) "Nothing yet" else it.joinToString(", ") }
    private fun sum(n: NightConfig): String = listOfNotNull(
        n.volume?.let { if (it == 0) "Muted" else "Volume $it %" }, if (n.lightsOff) "Lights off" else null,
        n.brightness?.let { "Brightness $it %" }, n.warm?.let { "Warmer screen" }).let { if (it.isEmpty()) "Nothing yet" else it.joinToString(", ") }

    private fun keyRows(): List<SetRow> = Way.entries.map { w ->
        val j = k.jobs[Gesture(f, w)]
        SetRow(w.label, header = if (w == Way.A) "While you hold ${f.name}" else null, end = SetEnd.Value(j?.label ?: "Nothing", opens = true),
            a = { way = w; sel[Scr.JOB] = jobs().indexOfFirst { it.second == j && !(it.first == APP && j != null) }.let { i -> if (j is Job.Open) 1 else maxOf(0, i) }; scr = Scr.JOB })
    } + SetRow("With ${f.name}", if (named) "Left to your game. NX Redux can save, load or fast forward with it: Options, Controls, Shortcuts"
        else "Left to your game. NX Redux can use it once the printed buttons are on", header = "While you hold MENU")

    /** Printed Buttons gives F1 and F2 a name. Without one, other apps can't tell the one from the other. */
    private val named by lazy {
        try { packageManager.getPackageInfo("com.nxextras.printedbuttons", 0).longVersionCode >= 3 } catch (e: PackageManager.NameNotFoundException) { false }
    }

    private fun jobs(): List<Pair<String, Job?>> = listOf(NOTHING to null, APP to null) + Do.entries.map { it.label to Job.Run(it) }

    private fun jobRows(): List<SetRow> {
        val now = k.jobs[Gesture(f, way)]
        var group = ""
        return jobs().map { (label, j) ->
            val g = (j as? Job.Run)?.what?.group ?: ""
            val head = if (g != group) g else null
            group = g
            when (label) {
                NOTHING -> SetRow(label, end = SetEnd.Value(if (now == null) "Now" else ""), a = { set(null) })
                APP -> SetRow(label, if (now is Job.Open) now.name else null, SetEnd.Value(if (now is Job.Open) "Now" else "", opens = true), a = { load(); sel[Scr.APPS] = 0; scr = Scr.APPS })
                else -> SetRow(label, end = SetEnd.Value(if (now == j) "Now" else ""), header = head, a = { set(j) })
            }
        }
    }

    private fun load() {
        if (apps != null) return
        thread {
            val pm = packageManager
            val all = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo }.map { i ->
                App(i.packageName, i.name, i.loadLabel(pm).toString(), try { i.loadIcon(pm).toBitmap(72, 72).asImageBitmap() } catch (e: Exception) { null })
            }.sortedWith(compareBy({ it.pkg != packageName }, { it.name.lowercase() }))
            ui.post { apps = all }
        }
    }

    private fun appRows(): List<SetRow> = apps?.mapIndexed { i, a ->
        val first = i == 0 || (apps!![i - 1].pkg == packageName) != (a.pkg == packageName)
        SetRow(a.name, icon = a.icon, header = if (!first) null else if (a.pkg == packageName) "NX Extras" else "Everything else", a = { set(Job.Open(a.pkg, a.cls, a.name)) })
    } ?: listOf(SetRow("Looking for your apps"))

    private fun fnRows(): List<SetRow> {
        val n = k.night
        fun set(c: (NightConfig) -> NightConfig) = change { it.copy(night = c(it.night)) }
        /** Unchanged, then up in steps. */
        fun next(v: Int?, d: Int, first: Int, by: Int): Int? = when {
            v == null -> if (d > 0) first else 100
            d < 0 && v <= first -> null
            d > 0 && v >= 100 -> null
            else -> (v + d * by).coerceIn(first, 100)
        }
        val dims = Runner.canDim(this); val warms = NightConsole.canWarm(this)
        return listOf(
            SetRow("Volume", end = SetEnd.Flip(when (n.volume) { null -> SAME; 0 -> "Muted"; else -> "${n.volume} %" }), step = { d -> set { it.copy(volume = next(it.volume, d, 0, 5)) } }),
            SetRow("Lights off", end = SetEnd.Toggle(n.lightsOff), step = { set { it.copy(lightsOff = !it.lightsOff) } }),
            SetRow("Screen brightness", if (dims) null else "Android wants your OK first. Press A", SetEnd.Flip(n.brightness?.let { "$it %" } ?: SAME), dim = !dims,
                step = { d -> if (dims) set { it.copy(brightness = next(it.brightness, d, 0, 10)) } },
                a = { if (dims) set { it.copy(brightness = next(it.brightness, 1, 0, 10)) } else allow() }),
            SetRow("Warmer screen", if (warms) "Easier on the eyes at night" else "Needs the install script's helper option", SetEnd.Flip(n.warm?.let { "$it %" } ?: SAME), dim = !warms,
                step = { d -> if (warms) set { it.copy(warm = next(it.warm, d, 10, 10)) } }),
            SetRow("Reset", "Fn changes nothing any more", a = { set { NightConfig() } }),
        )
    }

    private fun allow() {
        try { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))) } catch (e: Exception) { ov.toast("Android has no page for this here") }
    }

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); load() }

    @Composable
    override fun Content() {
        val rows = when (scr) { Scr.HOME -> home(); Scr.KEY -> keyRows(); Scr.JOB -> jobRows(); Scr.APPS -> appRows(); Scr.FN -> fnRows() }
        val s = (sel[scr] ?: 0).coerceIn(0, rows.lastIndex)
        PadHandler(LocalPad.current) { e ->
            if (setPad(e, rows, s) { sel[scr] = it }) return@PadHandler true
            if (e.down && !e.repeat) when (e.pad) {
                Pad.B -> back()
                Pad.MENU -> { scr = Scr.HOME; exitTool() }
                Pad.L1, Pad.R1 -> if (scr == Scr.KEY) f = if (f == FKey.F1) FKey.F2 else FKey.F1
                Pad.X -> if (scr == Scr.KEY && s < Way.entries.size) change { it.set(Gesture(f, Way.entries[s]), null) }
                else -> {}
            }
            true
        }
        SetPage(
            path = when (scr) { Scr.HOME -> listOf("Shortcuts"); Scr.KEY -> listOf("Shortcuts", f.name); Scr.JOB -> listOf("Shortcuts", f.name, way.label); Scr.APPS -> listOf("Shortcuts", f.name, way.label, APP); Scr.FN -> listOf("Shortcuts", "Fn") },
            rows = rows, selected = s, scroll = scrolls.getValue(scr),
            right = when (scr) { Scr.HOME, Scr.KEY -> "Press F1 or F2 to find it"; Scr.FN -> fn?.let { if (it) "Fn is on" else "Fn is off" } ?: "No Fn switch found"; else -> null },
            hints = when (scr) {
                Scr.KEY -> listOf("B" to "Back") + (if (s < Way.entries.size) listOf("A" to "Change", "X" to "Clear") else emptyList()) + ("R1" to if (f == FKey.F1) "F2" else "F1")
                Scr.FN -> listOf("B" to "Back", "A" to "Change")
                else -> listOf("B" to "Back", "A" to "Select")
            })
        NxOverlays(ov)
    }

    private companion object { const val NOTHING = "Nothing"; const val APP = "Open an app"; const val SAME = "Unchanged" }
}
