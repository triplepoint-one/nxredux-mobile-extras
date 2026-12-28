package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.music.EqSetting
import com.nxextras.music.Outlet
import com.nxextras.music.Output
import com.nxextras.music.Sleep
import kotlin.math.max
import kotlin.math.min

/* The menu that MENU opens, and the sleep timer's words, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/screens/quickmenu and internal/screens/sleep.go. */

/** What the menu and the settings can change. */
interface Controls {
    val sleep: Sleep
    val sleepLeft: Long
    fun sleep(m: Sleep)
    /** A station plays. It has no end to wait for. */
    val live: Boolean
    val playing: Boolean
    var levelling: Boolean
    /** The [Look] that's on. */
    var look: String
    fun on(x: Extra): Boolean
    fun switch(x: Extra, on: Boolean)
    /** What the search for missing covers is up to. */
    val hunting: String
    val outlet: Outlet
    fun curve(o: Output): EqSetting
    fun curve(o: Output, s: EqSetting)
    fun screenOff()
    /** Closes the app and lets the music play on. */
    fun leave()
    /** Stops the music and closes the app. */
    fun quit()
    /** Opens the queue. */
    fun queue()
    /** Opens the page with the player styles. */
    fun style()
    /** How many songs there are, or null while the card is being read. */
    val songs: Int?
    /** Reads the card again. */
    fun rescan()
    /** Opens a page over whatever is there, and B goes back to that. */
    fun open(p: Page)
    fun say(s: String)
    val card: Card3
    val version: String
    val device: String
}

/** "30 min · 18:22 left". Part of a second counts as a whole one. */
fun sleepWords(m: Sleep, left: Long): String = if (m.minutes == 0) m.label else (max(left, 0) + 999).div(1000).let { "${m.label} · ${it / 60}:${(it % 60).toString().padStart(2, '0')} left" }
/** When those words change. */
fun sleepNext(m: Sleep, left: Long, now: Long): Long = if (m.minutes == 0 || left <= 0) NEVER else now + (left - 1) % 1000 + 1
fun Sleep.offered(live: Boolean) = !live || !atEnd
/** The timer's next setting, or the one before, round and round. */
fun sleepAfter(m: Sleep, step: Int, live: Boolean): Sleep {
    var i = m.ordinal
    do i = Math.floorMod(i + step, Sleep.entries.size) while (!Sleep.entries[i].offered(live))
    return Sleep.entries[i]
}

/** Which one of a few things is chosen, and how much each of them looks it, from 0 to 1. */
class Spot(n: Int) {
    private val k = List(n) { Motion(if (it == 0) 1f else 0f) }
    var at = 0; private set
    fun set(i: Int) { at = i; k.forEachIndexed { j, m -> m.set(if (i == j) 1f else 0f) } }
    /** False when there's nothing that way. */
    fun to(i: Int, now: Long): Boolean {
        if (i !in k.indices || i == at) return false
        k[at].to(0f, now, Ms.FOCUS); at = i; k[i].to(1f, now, Ms.FOCUS)
        return true
    }
    fun up(p: Pad, now: Long) = to(at + if (p == Pad.UP) -1 else 1, now)
    fun k(i: Int, now: Long) = k[i].at(now)
    fun moving(now: Long) = k.any { !it.done(now) }
}

class QuickMenu(private val c: Controls, private val eq: EqPage, private val settings: Page) : Sheet {
    private enum class Line(val icon: String, val label: String, val does: String, val leads: Boolean = false) {
        SLEEP("moon", "Sleep timer", "Change"), DARK("power", "Screen off", "Turn off"), LEAVE("music", "Play in background", "Play in background"),
        QUEUE("queue", "Queue", "Open", true), EQ("eq", "Equaliser", "Open", true), SETTINGS("settings", "Settings", "Open", true), QUIT("logout", "Quit", "Quit")
    }
    override var isOpen = false; private set
    private val shown = Motion()
    private var lines = listOf<Line>()
    private var spot = Spot(0)

    override fun open(now: Long) {
        lines = Line.entries.filter { it != Line.LEAVE || c.playing }
        spot = Spot(lines.size)
        isOpen = true; shown.to(1f, now, Ms.DIALOG)
    }
    private fun close(now: Long) { isOpen = false; shown.to(0f, now, Ms.DIALOG) }
    override fun visible(now: Long) = isOpen || shown.at(now) > 0

    val rows: List<Setting> get() = lines.map { Setting(it.icon, it.label, when (it) { Line.SLEEP -> sleepWords(c.sleep, c.sleepLeft); Line.EQ -> eq.preset; else -> "" }, active = it == Line.SLEEP && c.sleep != Sleep.OFF, leads = it.leads) }

    override fun onPad(e: PadEvent, now: Long): Boolean {
        if (!e.down || !isOpen) return false
        val l = lines[spot.at]
        when (e.pad) {
            Pad.UP, Pad.DOWN -> return spot.up(e.pad, now)
            Pad.LEFT, Pad.RIGHT -> { if (l != Line.SLEEP) return false; step(if (e.pad == Pad.LEFT) -1 else 1) }
            Pad.A -> {
                if (e.repeat) return false
                if (l == Line.SLEEP) { step(1); return true }
                close(now)
                when (l) { Line.DARK -> c.screenOff(); Line.LEAVE -> c.leave(); Line.QUEUE -> c.queue(); Line.EQ -> c.open(eq); Line.SETTINGS -> c.open(settings); else -> c.quit() }
            }
            Pad.B, Pad.MENU -> { if (e.repeat) return false; close(now) }
            else -> return false
        }
        return true
    }
    private fun step(d: Int) = c.sleep(sleepAfter(c.sleep, d, c.live))

    val hints: List<Pair<String, String>> get() = lines[spot.at].let { listOf((if (it == Line.SLEEP) SIDEWAYS else "A") to it.does, "B" to "Close") }
    override fun moving(now: Long) = !shown.done(now) || spot.moving(now)
    override fun wakeAt(now: Long) = sleepNext(c.sleep, c.sleepLeft, now)

    override fun draw(u: Ui) {
        val rows = rows; val head = 56 + u.high(QUESTION)
        // The more lines there are, the lower they get, so that the panel stays clear of the hints.
        val high = min(SETTING, 345f / rows.size)
        u.panel(head + rows.size * high + 36, shown.at(u.now)) { x, y, w ->
            u.text("Quick menu", QUESTION, x + 40, y + 36, Theme.PAPER)
            rows.forEachIndexed { i, r -> u.setting(r, x + 20, y + head + i * high, w - 40, high, spot.k(i, u.now), i == rows.lastIndex) }
        }
        if (isOpen) { u.band(BOTTOM, HINTS, Theme.GROUND); u.hints(hints) }
    }
}

/** The screen is off and the music plays on. L1 and R1 skip, A plays or pauses, and any other button turns the screen on. */
class Dark(private val prev: () -> Unit, private val play: () -> Unit, private val next: () -> Unit) {
    var on = false
    private var woke: Pad? = null
    /** True when the button isn't for the pages. The one that turned the screen on does nothing else until it's let go. */
    fun onPad(e: PadEvent): Boolean {
        if (e.pad == woke) { if (e.down && !e.repeat) woke = null else { if (!e.down) woke = null; return true } }
        if (!on) return false
        if (e.down && !e.repeat) when (e.pad) { Pad.L1 -> prev(); Pad.A -> play(); Pad.R1 -> next(); else -> { on = false; woke = e.pad } }
        return true
    }
}
