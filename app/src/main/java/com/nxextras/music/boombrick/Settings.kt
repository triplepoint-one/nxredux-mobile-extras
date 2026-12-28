package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.music.Sleep
import java.util.concurrent.Executor
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/* The settings and their pages, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/screens/settings, internal/screens/storage.go and internal/space. The colour themes are ours. */

private const val SIDES = 40f
private const val HEAD = STATUS + 12
const val SETTING = 74f
private const val SETTING_LONG = 92f
/** A line's own room brings its words in to [SIDES]. */
private const val LINE_X = SIDES - 20
private const val LINE_W = W - 2 * LINE_X
private const val WIDE = W - 2 * SIDES
val QUESTION = Type(Face.OUTFIT_BOLD, 42f)
private val NOTE = Type(Face.FIGTREE, 20f, even = true)
private val OPEN = listOf("A" to "Open", "B" to "Back")
private val SWITCH = listOf("A" to "Switch", "B" to "Back")

/** The start of a page of the settings. Says where the rest begins. */
private fun Ui.head(title: String): Float { ground(Ground.FLAT); statusBar(); text(title, Types.TITLE, SIDES, HEAD, Theme.PAPER); return HEAD + high(Types.TITLE) + 12 }
private fun onOff(on: Boolean) = if (on) "On" else "Off"

/** What needs the internet, and can be switched on and off. [first]: whether it's on at first. What sends the names of songs isn't. */
enum class Extra(val key: String, val icon: String, val label: String, val about: String, val first: Boolean = false) {
    RADIO("boombrick.radio", "radio", "Radio", "Stations from all over the world, by Radio Browser", true),
    COVERS("boombrick.covers", "blocks", "Missing covers", "From MusicBrainz and the Cover Art Archive"),
    WORDS("boombrick.lyrics", "lyrics", "Missing lyrics", "From LRCLIB"),
}

class Settings(private val c: Controls, private val eq: EqPage, private val space: Space) : Page {
    private enum class Line(val icon: String, val label: String, val leads: Boolean = true) {
        THEME("palette", "Theme"), STYLE("cassette", "Player style"), EXTRAS("blocks", "Integrations"), STORAGE("sd", "Storage"), SCAN("refresh", "Rescan library", false),
        SLEEP("moon", "Sleep timer", false), LEVEL("sliders", "Volume levelling", false), EQ("eq", "Equaliser")
    }
    private val lines = Line.entries
    private val spot = Spot(lines.size)
    private val line get() = lines[spot.at]
    /** The sleep timer's line shows all its choices. */
    private var unfolded = false
    private val scroll = Motion()

    override fun opened() { spot.set(0); unfolded = false; scroll.set(0f) }

    val rows: List<Setting> get() = lines.map {
        Setting(it.icon, it.label, when (it) {
            Line.THEME -> Look.of(c.look).name
            Line.STYLE -> "Boombrick"
            Line.EXTRAS -> "${Extra.entries.count(c::on)} of ${Extra.entries.size} on"
            Line.STORAGE -> if (c.card.total > 0) size(c.card.free) + " free" else "—"
            Line.SCAN -> c.songs?.let { n -> many(n, "song") } ?: "Scanning…"
            Line.SLEEP -> sleepWords(c.sleep, c.sleepLeft)
            Line.LEVEL -> onOff(c.levelling)
            Line.EQ -> eq.preset
        }, active = it == Line.SLEEP && c.sleep != Sleep.OFF, leads = it.leads)
    }
    val foot: String get() = listOf(c.version, c.device, if (c.card.total > 0) c.card.name + " " + size(c.card.total) else "").filter { it.isNotEmpty() }.joinToString(" · ")

    override fun onPad(e: PadEvent, now: Long): Boolean {
        if (!e.down) return false
        when (e.pad) {
            Pad.UP, Pad.DOWN -> { if (!spot.up(e.pad, now)) return false; unfolded = false }
            Pad.LEFT, Pad.RIGHT -> {
                if (!unfolded) return false
                val d = if (e.pad == Pad.LEFT) -1 else 1; val all = Sleep.entries.filter { it.offered(c.live) }
                c.sleep(all.getOrNull(all.indexOf(c.sleep) + d) ?: return false)
            }
            Pad.A -> {
                if (e.repeat) return false
                when (line) {
                    Line.THEME -> c.open(Themes(c))
                    Line.STYLE -> c.style()
                    Line.EXTRAS -> c.open(Integrations(c))
                    Line.STORAGE -> c.open(Storage(c, space))
                    Line.SCAN -> if (c.songs == null) return false else c.rescan()
                    Line.SLEEP -> unfolded = !unfolded
                    Line.LEVEL -> c.levelling = !c.levelling
                    Line.EQ -> c.open(eq)
                }
            }
            else -> return false
        }
        return true
    }
    override fun back(): Boolean { val was = unfolded; unfolded = false; return was }

    val hints: List<Pair<String, String>> get() = when {
        unfolded -> listOf(SIDEWAYS to "Choose", "A" to "Done")
        line == Line.LEVEL -> SWITCH
        line == Line.SCAN -> if (c.songs == null) listOf("B" to "Back") else listOf("A" to "Rescan", "B" to "Back")
        line == Line.SLEEP -> listOf("A" to "Change", "B" to "Back")
        else -> OPEN
    }
    override fun moving(now: Long) = spot.moving(now) || !scroll.done(now)
    override fun wakeAt(now: Long) = sleepNext(c.sleep, c.sleepLeft, now)

    override fun draw(u: Ui) {
        val top = u.head("Settings"); val view = BOTTOM - top; val rows = rows; val from = top - scroll.at(u.now)
        var y = 0f; var a = 0f; var b = 0f
        u.clip(0f, top, W, view) {
            rows.forEachIndexed { i, r ->
                val h = if (unfolded && i == spot.at) choicesHigh(u) else SETTING
                if (unfolded && i == spot.at) choices(u, r.label, from + y, h) else u.setting(r, LINE_X, from + y, LINE_W, h, spot.k(i, u.now), false)
                if (i == spot.at) { a = y; b = y + h }
                y += h
            }
            y += 16
            y += about(u, from + y) + 24
            u.text(foot, NOTE, SIDES, from + y, Theme.INK3)
            y += u.high(NOTE) + 16
        }
        if (spot.at == rows.lastIndex) b = y
        // No further than it has to, and what's chosen starts in view even when it's higher than the page.
        scroll.to(min(max(scroll.target, b - view), a), u.now, Ms.FOCUS)
        u.hints(hints)
    }

    private fun choicesHigh(u: Ui) = 20 + u.high(Types.BODY) + u.high(Types.META) + 14 + 2 * u.high(CHOICE) + 8 + 20
    private fun choices(u: Ui, label: String, y0: Float, h: Float) {
        u.chosenSetting(LINE_X, y0, LINE_W, h, 1f)
        var y = y0 + 20
        u.text(label, Types.BODY, SIDES, y, Theme.PAPER); y += u.high(Types.BODY)
        u.text("Fades out, then pauses", Types.META, SIDES, y, Theme.INK3); y += u.high(Types.META) + 14
        val live = c.live
        for (line in Sleep.entries.chunked(4)) {
            // Every line shares the width among its own choices, so that the long words of the short last line have room.
            line.forEachIndexed { i, m ->
                val x = SIDES + i * (LINE_W - 40) / line.size; val on = m == c.sleep; val can = m.offered(live)
                u.choice(x, y + (u.high(CHOICE) - 24) / 2, 24f, if (!can) Theme.INK4 else if (on) Theme.KEY else Theme.paper(.45), on)
                u.text(m.label, CHOICE, x + 36, y, if (!can) Theme.INK4 else if (on) Theme.PAPER else Theme.INK2)
            }
            y += u.high(CHOICE) + 8
        }
    }

    /** Whose player this is. Says how high it is. */
    private fun about(u: Ui, y: Float): Float {
        val h = ceil(32 + u.high(Types.BODY) + 2 * u.high(Types.META))
        if (Theme.look.glass) u.glass(SIDES, y, WIDE, h, 14f, .6f) else u.ring(SIDES, y, WIDE, h, 14f, -1f, 1f, Theme.paper(.14))
        u.text("Boombrick", Types.BODY, SIDES + 20, y + 16, Theme.PAPER)
        u.text("By ujjwal313, for the TrimUI Brick. Written again here for Android.", Types.META, SIDES + 20, y + 16 + u.high(Types.BODY), Theme.INK2)
        u.text("After version 0.7.1, GPL-3.0, github.com/ujjwal313/boombrick", Types.META, SIDES + 20, y + 16 + u.high(Types.BODY) + u.high(Types.META), Theme.INK3)
        return h
    }
    private companion object { val CHOICE = Type(Face.FIGTREE, 28f, even = true) }
}

/** The colour themes, each in its own colours. Looking through them changes nothing, A does. */
class Themes(private val c: Controls) : Page {
    private val grid = Grid(2, (WIDE - 14) / 2, 94f, 14f, 12f, pad = PAD, viewH = 0f).also { it.setCount(Look.all.size, Look.all.indexOf(Look.of(c.look))) }
    val chosen: Look get() = Look.all[grid.focus]
    private val on get() = Look.of(c.look)

    override fun onPad(e: PadEvent, now: Long): Boolean {
        if (!e.down) return false
        if (e.pad != Pad.A) return grid.move(e.pad, now)
        if (e.repeat || chosen == on) return false
        c.look = chosen.id
        return true
    }
    val hints: List<Pair<String, String>> get() = if (chosen == on) listOf("B" to "Back") else listOf("A" to "Use it", "B" to "Back")
    override fun moving(now: Long) = grid.moving(now)

    override fun draw(u: Ui) {
        val top = u.head("Theme") - PAD
        grid.viewH = BOTTOM - top
        u.clip(0f, top, W, BOTTOM - top) { grid.draw(u.now, SIDES, top) { i, x, y, k -> card(u, Look.all[i], x, y, k) } }
        u.hints(hints)
    }

    private fun card(u: Ui, l: Look, x: Float, y: Float, k: Float) {
        val w = grid.cellW; val h = grid.cellH
        u.round(x, y, w, h, 14f, l.ground)
        u.ring(x, y, w, h, 14f, -1f, 1f, Theme.paper(.18))
        // Themes that follow the cover show three colours, the others their own.
        val dots = if (l.covers) COLOURS else listOf(l.plain.color)
        fun at(i: Int) = x + w - 58 - 20 * (dots.size - 1 - i)
        if (!l.light) u.clip(x, y, w, h) { dots.forEachIndexed { i, col -> u.glow(at(i), y + (h - 36) / 2, 36f, 36f, 18f, 0f, 44f, faded(col, .35)) } }
        dots.forEachIndexed { i, col -> val d = at(i); u.round(d, y + (h - 36) / 2, 36f, 36f, 18f, col); u.ring(d, y + (h - 36) / 2, 36f, 36f, 18f, 0f, 3f, l.ground) }
        val words = w - 100 - 20 * (dots.size - 1); val lines = u.wrap(l.about, Types.SMALL, words).take(2)
        var ty = y + (h - u.high(Types.BODY) - lines.size * u.high(Types.SMALL)) / 2
        val nw = u.text(l.name, Types.BODY, x + 20, ty, l.paper)
        if (l == on) u.text("In use", Types.SMALL, x + 32 + nw, ty + u.base(Types.BODY) - u.base(Types.SMALL), l.key)
        ty += u.high(Types.BODY)
        for (s in lines) { u.text(s, Types.SMALL, x + 20, ty, l.ink3); ty += u.high(Types.SMALL) }
        if (k > 0) u.ring(x, y, w, h, 14f, 3f, 3f, faded(Theme.KEY, k.toDouble()))
    }
    private companion object { val COLOURS = listOf(75.0, 140.0, 330.0).map { Accent.of(it, .12).color } }
}

class Integrations(private val c: Controls) : Page {
    private val all = Extra.entries
    private val spot = Spot(all.size)
    val rows: List<Setting> get() = all.map { Setting(it.icon, it.label, onOff(c.on(it)), if (it == Extra.COVERS && c.on(it)) c.hunting else it.about) }

    override fun onPad(e: PadEvent, now: Long): Boolean {
        if (!e.down) return false
        when (e.pad) {
            Pad.UP, Pad.DOWN -> return spot.up(e.pad, now)
            Pad.A -> { if (e.repeat) return false; val x = all[spot.at]; c.switch(x, !c.on(x)) }
            else -> return false
        }
        return true
    }
    override fun moving(now: Long) = spot.moving(now)
    override fun draw(u: Ui) {
        var y = u.head("Integrations")
        rows.forEachIndexed { i, r -> u.setting(r, LINE_X, y, LINE_W, SETTING_LONG, spot.k(i, u.now), i == all.lastIndex); y += SETTING_LONG }
        for (s in u.wrap("To look for a cover or for lyrics, the names of the artist, the album and the song are sent there. Your music itself never leaves the device.", Types.META, WIDE)) { u.text(s, Types.META, SIDES, y + 20, Theme.INK3); y += u.high(Types.META) }
        u.hints(SWITCH)
    }
}

/** How full the card is, and how much of it is music. */
class Card3(val name: String, val total: Long, val free: Long, val music: Long) {
    val other get() = max(total - free - music, 0)
    val summary get() = size(total - free) + " used · " + size(free) + " free of " + size(total)
    val legend get() = listOf("Music " + size(music), "Other " + size(other), "Free " + size(free))
}

/** Measures what the player keeps besides the music, and throws it away. The work happens on [work], one job after another, all else on the screen's thread. */
class Space(private val parts: List<Part>, private val work: Executor, private val back: Executor, private val changed: () -> Unit) {
    /** [empty] deletes the files, away from the screen's thread. [after] forgets what's remembered of them, on it. */
    class Part(val name: String, val size: () -> Long, val empty: () -> Unit, val after: () -> Unit)
    val names = parts.map { it.name }
    /** Null while they're measured. */
    var sizes: List<Long>? = null; private set
    private var asked = 0

    fun measure() = go(null)
    /** Says how much that made free. */
    fun clear(freed: (Long) -> Unit) = go(freed)
    private fun go(freed: ((Long) -> Unit)?) {
        val n = ++asked
        sizes = null
        work.execute {
            val before = if (freed == null) 0 else parts.sumOf { it.size() }.also { parts.forEach { p -> p.empty() } }
            val now = parts.map { it.size() }
            back.execute {
                if (freed != null) { parts.forEach { it.after() }; freed(max(before - now.sum(), 0)) }
                if (n == asked) sizes = now
                changed()
            }
        }
    }
}

class Storage(private val c: Controls, private val space: Space) : Page {
    private var question: Question? = null
    override fun opened() = space.measure()
    val sizes: List<Pair<String, String>> get() = space.names.mapIndexed { i, n -> n to (space.sizes?.let { size(it[i]) } ?: "Measuring…") }
    private val asking get() = question?.takeIf { it.isOpen }

    override fun claims(p: Pad) = asking != null
    override fun onPad(e: PadEvent, now: Long): Boolean {
        asking?.let { return it.onPad(e, now) }
        if (!e.down || e.repeat || e.pad != Pad.A) return false
        question = Question("trash", "Clear caches?", "Covers and lyrics are looked up again when they’re needed. Your music stays as it is.", "Clear", "Cancel", now) { space.clear { c.say("Freed " + size(it)) } }
        return true
    }
    val hints: List<Pair<String, String>> get() = asking?.hints ?: listOf("A" to "Clear caches", "B" to "Back")
    override fun moving(now: Long) = question?.moving(now) == true

    override fun draw(u: Ui) {
        var y = u.head("Storage")
        card(u, y); y += 124
        val l = sizes
        for ((i, s) in l.withIndex()) {
            u.text(s.first, Types.BODY, SIDES, u.mid(Types.BODY, y, 56f), Theme.PAPER); u.textRight(s.second, Types.EVEN, W - SIDES, u.mid(Types.EVEN, y, 56f), Theme.INK2)
            if (i < l.lastIndex) u.fill(SIDES, y + 55, WIDE, 1f, Theme.paper(.14))
            y += 56
        }
        u.pillLight("trash", "Clear caches", SIDES, y + 16, 1f); u.pill("trash", "Clear caches", SIDES, y + 16, 1f)
        question?.let { if (it.visible(u.now)) it.draw(u) else question = null }
        if (asking != null) u.band(BOTTOM, HINTS, Theme.GROUND)
        u.hints(hints)
    }

    private fun card(u: Ui, y0: Float) {
        val k = c.card
        if (Theme.look.glass) u.glass(SIDES, y0, WIDE, 112f, 14f, .6f) else u.ring(SIDES, y0, WIDE, 112f, 14f, -1f, 1f, Theme.paper(.14))
        val x = SIDES + 20; val y = y0 + 14; val w = WIDE - 40
        u.icon("sd", 26f, x, y + 4, Theme.PAPER); u.text(k.name, NAME, x + 36, u.mid(NAME, y, 34f), Theme.PAPER)
        if (k.total <= 0) return
        u.textRight(k.summary, Types.META, x + w, u.mid(Types.META, y, 34f), Theme.INK2)
        val cols = listOf(u.accent.color, Theme.INK3, Theme.paper(.12)); var from = x; val by = y + 42
        u.round(x, by, w, 10f, 5f, cols[2])
        for ((n, col) in listOf(k.music, k.other).zip(cols)) { val part = w * n / k.total; u.clip(from, by, part, 10f) { u.round(x, by, w, 10f, 5f, col) }; from += part }
        var lx = x
        for ((s, col) in k.legend.zip(cols)) { u.round(lx, by + 25, 12f, 12f, 3f, col); lx += 20 + u.text(s, Types.SMALL, lx + 20, by + 18, Theme.INK2) + 24 }
    }
    private companion object { val NAME = Type(Face.FIGTREE, 26f) }
}

/** Asks before something is done. It's open from the start; the first answer goes ahead, B is the second. */
class Question(private val icon: String, private val title: String, private val body: String, private val yes: String, private val no: String, now: Long, private val go: () -> Unit) {
    var isOpen = true; private set
    private val shown = Motion().also { it.to(1f, now, Ms.DIALOG) }
    private val spot = Spot(2)
    private fun close(now: Long) { isOpen = false; shown.to(0f, now, Ms.DIALOG) }
    fun visible(now: Long) = isOpen || shown.at(now) > 0
    fun moving(now: Long) = !shown.done(now) || spot.moving(now)
    val hints: List<Pair<String, String>> get() = listOf("A" to if (spot.at == 0) yes else no, "B" to no)

    fun onPad(e: PadEvent, now: Long): Boolean {
        if (!e.down) return false
        when (e.pad) {
            Pad.LEFT -> return spot.to(0, now)
            Pad.RIGHT -> return spot.to(1, now)
            Pad.A -> { if (e.repeat) return false; close(now); if (spot.at == 0) go() }
            Pad.B -> { if (e.repeat) return false; close(now) }
            else -> return false
        }
        return true
    }

    fun draw(u: Ui) {
        val l = u.wrap(body, BODY, 580f); val head = max(36f, u.high(QUESTION))
        u.panel(36 + head + 20 + l.size * u.high(BODY) + 28 + PILL_HIGH + 36, shown.at(u.now)) { x0, y0, _ ->
            var x = x0 + 40; var y = y0 + 36
            u.icon(icon, 36f, x, y + (head - 36) / 2, Theme.KEY); u.text(title, QUESTION, x + 52, u.mid(QUESTION, y, head), Theme.PAPER)
            y += head + 20
            for (s in l) { u.text(s, BODY, x, y, Theme.INK2); y += u.high(BODY) }
            y += 28
            listOf(yes, no).forEachIndexed { i, s -> val k = spot.k(i, u.now); u.pillLight("", s, x, y, k); x += u.pill("", s, x, y, k) + 12 }
        }
    }
    private companion object { val BODY = Type(Face.FIGTREE, 26f) }
}
