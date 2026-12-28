package com.nxextras.music.boombrick

import android.text.TextDirectionHeuristics
import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.music.Deck
import com.nxextras.music.Lrc
import com.nxextras.music.boombrick.LyricsFinder.State
import kotlin.math.max

/** A row of the line that's sung. [x] is how wide its first characters are, [start] where it begins in the line, which has [of] characters. */
class Sung(val text: String, val x: FloatArray, val start: Int, val of: Int) {
    val wide get() = x.last()
    /** How far along the light is when [part] of the whole line has been sung. */
    fun reach(part: Double): Float {
        val n = part * of - start; val i = n.toInt()
        return if (n <= 0) 0f else if (i >= text.length) wide else x[i] + (n - i).toFloat() * (x[i + 1] - x[i])
    }
}

/** [line] after it was broken into [rows]. A space that got lost at the end of a row still takes its time. */
fun sungRows(line: String, rows: List<String>, width: (String) -> Float): List<Sung> {
    var at = 0
    return rows.ifEmpty { listOf("") }.map { r ->
        val i = line.indexOf(r, at).let { if (it < 0) at else it }
        at = i + r.length
        Sung(r, FloatArray(r.length + 1) { width(r.substring(0, it)) }, i, line.length)
    }
}

/**
 * The words, as they're sung. After Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/screens/lyrics. While the internet [may] not be asked
 * for them, X does [allow] it.
 */
class LyricsPage(private val deck: () -> Deck<*>?, private val state: () -> Now, private val find: (Song) -> LyricsFinder.Answer,
                 private val leave: () -> Unit, held: (Pad) -> Boolean, private val may: () -> Boolean = { true }, private val allow: () -> Unit = {}) : Page {
    private var song: Song? = null
    private var shown = LyricsFinder.Answer(State.NONE)
    private var line = -1                                   // the one that was sung when it was drawn last
    private val rise = Motion()
    private val rows = HashMap<Int, List<Sung>>()
    private val scroll = Motion()                           // of words without times, in rows
    internal var plain: List<String>? = null                // those, broken into rows
    internal var fits = 1                                   // how many of them show at once
    internal val row: Int get() = scroll.target.toInt()
    private val scrub = Scrub({ state().song }, { state().ms }, { state().length }, { deck()?.seek(it) }, held)

    /** Looks up what plays. Everything worked out for other words is forgotten. */
    private fun read(): Now {
        val s = state(); val t = s.song
        val want = t?.toFind(s.length)
        val a = if (want == null) LyricsFinder.Answer(State.NONE) else find(want)
        val other = want?.path != song?.path || want?.title != song?.title
        if (other) scroll.set(0f)
        if (other || a.state != shown.state || a.lrc !== shown.lrc) { plain = null; rows.clear(); line = -1; rise.set(0f); if (!other) scroll.set(0f) }
        song = want; shown = a
        return s
    }

    /** What stands there instead of the words. */
    val message: String get() {
        val s = read()
        return if (!s.any) "Nothing is playing" else when (shown.state) {
            State.FOUND -> ""
            State.LOOKING -> "Looking for lyrics"
            State.NONE -> if (may()) "No lyrics for this song" else "No lyrics in this file. X looks them up on LRCLIB"
            State.INSTRUMENTAL -> "Instrumental"
            State.OFFLINE -> "Lyrics need a connection the first time"
            State.FAILED -> "Couldn’t get the lyrics just now"
        }
    }

    override fun onPad(e: PadEvent, now: Long): Boolean {
        if (scrub.onPad(e, now)) return true
        if (!e.down) return false
        when (e.pad) {
            Pad.A -> if (e.repeat) return false else deck()?.toggle()
            Pad.Y -> if (e.repeat) return false else leave()
            Pad.L1 -> if (e.repeat) return false else deck()?.prev()
            Pad.R1 -> if (e.repeat) return false else deck()?.next()
            Pad.X -> if (e.repeat || !read().any || shown.state != State.NONE || may()) return false else allow()
            Pad.LEFT, Pad.RIGHT -> { val s = state(); if (s.song == null) return false; deck()?.seek(max(s.ms + if (e.pad == Pad.LEFT) -STEP else STEP, 0)) }
            Pad.UP, Pad.DOWN -> {
                val to = row + if (e.pad == Pad.UP) -1 else 1
                // Down only until the last row shows. The original goes on until it's the first one.
                if (to < 0 || to > row && to > (plain ?: return false).size - fits) return false
                scroll.to(to.toFloat(), now, Ms.FOCUS)
            }
            else -> return false
        }
        return true
    }
    override fun back(): Boolean { leave(); return true }

    override fun moving(now: Long) = scrub.active || !rise.done(now) || !scroll.done(now)
    /** 30 pictures a second while a line fills up or the next one is about to start, otherwise four for the time below. */
    override fun wakeAt(now: Long): Long {
        val s = state(); val l = shown.lrc
        if (!s.playing) return NEVER
        if (l != null && l.synced) {
            val (i, part) = l.at(s.ms)
            if (i >= 0 && part < 1 || i < l.lines.lastIndex && l.lines[i + 1].start - s.ms <= 250) return now + 33
        }
        return now + 250
    }

    override fun draw(u: Ui) {
        val message = message; val s = state()
        if (!u.backdrop(s.art.cover)) u.ground(Ground.PLAYING)
        u.statusBar(song = false)
        header(u, s)
        val top = HEAD + ART + 16; val bottom = H - 22 - u.high(TIME)
        footer(u, s.at(scrub.shown(s.ms, u.now)), bottom)
        val l = shown.lrc
        if (message.isNotEmpty()) u.textMid(message, Types.BODY, W / 2, u.mid(Types.BODY, top, bottom - top), Theme.INK3)
        else if (l != null) u.clip(0f, top, W, bottom - top) { if (l.synced) sung(u, l, s.ms, top, bottom) else read(u, l, top, bottom) }
    }

    private fun header(u: Ui, s: Now) {
        if (!s.any) return
        u.art(s.art, SIDES, HEAD, ART, 8f)
        val x = SIDES + ART + 16; var right = W - SIDES
        shown.lrc?.let {
            val label = if (it.synced) "Synced" else "Plain"; val w = u.width(label, Types.SMALL) + 28; val y = HEAD + (ART - 34) / 2
            right -= w
            u.ring(right, y, w, 34f, 17f, -1.5f, 1.5f, Theme.paper(.30)); u.text(label, Types.SMALL, right + 14, u.mid(Types.SMALL, y, 34f), Theme.INK2)
            right -= 16
        }
        val y = HEAD + (ART - u.high(TITLE) - u.high(Types.META)) / 2
        u.text(u.fit(s.title, TITLE, right - x), TITLE, x, y, Theme.PAPER)
        u.text(u.fit(s.artist, Types.META, right - x), Types.META, x, y + u.high(TITLE), Theme.INK2)
    }

    private fun footer(u: Ui, s: Now, y: Float) {
        if (s.song == null) return
        val at = clock(s.ms); val all = clock(s.length); val aw = u.width(all, TIME)
        u.text(at, TIME, SIDES, y, Theme.INK2); u.text(all, TIME, W - SIDES - aw, y, Theme.INK2)
        val x = SIDES + u.width(at, TIME) + 16; val w = W - SIDES - aw - 16 - x; val t = y + (u.high(TIME) - 4) / 2
        u.round(x, t, w, 4f, 2f, Theme.paper(.18))
        if (s.length > 0) u.clip(x, t, w * (s.ms.toFloat() / s.length).coerceIn(0f, 1f), 4f) { u.round(x, t, w, 4f, 2f, u.accent.color) }
    }

    /** The line that's sung in the middle, two before it and three after it. They rise when the next one begins. */
    private fun sung(u: Ui, l: Lrc, ms: Long, top: Float, bottom: Float) {
        val (now, part) = l.at(ms); val lh = u.high(LINE)
        if (now != line) {
            rise.set(0f)
            if (now == line + 1 && line >= 0) { rise.set(lh + GAP); rise.to(0f, u.now, Ms.LINE) }
            line = now
        }
        val rows = if (now < 0) emptyList() else rows.getOrPut(now) { l.lines[now].text.let { t -> sungRows(t, u.wrap(t, CUR, WIDE)) { u.width(it, CUR) } } }
        val high = rows.size * ROWS; val y0 = (top + bottom - high) / 2 + rise.at(u.now)
        fun other(i: Int, y: Float, k: Double) { if (y >= top && y + lh <= bottom) u.text(u.fit(l.lines[i].text, LINE, WIDE), LINE, SIDES, y, Theme.paper(k)) }
        u.loose {
            for ((k, a) in BEFORE.withIndex()) if (now - 1 - k >= 0) other(now - 1 - k, y0 - MARGIN - (k + 1) * (GAP + lh), a)
            for ((k, a) in AFTER.withIndex()) if (now + 1 + k <= l.lines.lastIndex) other(now + 1 + k, y0 + high + MARGIN + GAP + k * (GAP + lh), a)
            val ch = u.high(CUR)
            for ((k, r) in rows.withIndex()) {
                val y = y0 + k * ROWS + (ROWS - ch) / 2; val f = r.reach(part)
                u.textGlow(r.text, CUR, SIDES, y, 30f, faded(u.accent.color, .35))
                u.text(r.text, CUR, SIDES, y, Theme.paper(.45))
                // Arabic and Hebrew are sung from the right, where a row begins.
                val rtl = TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(r.text, 0, r.text.length)
                if (f > 0) u.clip(if (rtl) SIDES + r.wide - f else 0f, y - 10, if (rtl) W else SIDES + if (f >= r.wide) W else f, ch + 20) { u.text(r.text, CUR, SIDES, y, Theme.PAPER) }
            }
        }
    }

    /** Words without times, to be scrolled. */
    private fun read(u: Ui, l: Lrc, top: Float, bottom: Float) {
        val rows = plain ?: l.lines.flatMap { u.wrap(it.text, LINE, WIDE).ifEmpty { listOf("") } }.also { plain = it }
        val lh = u.high(LINE); val step = lh + 8
        fits = max(((bottom - top - 12 + 8) / step).toInt(), 1)
        u.loose { rows.forEachIndexed { i, r -> val y = top + 12 + (i - scroll.at(u.now)) * step; if (y + lh >= top && y <= bottom) u.text(r, LINE, SIDES, y, Theme.paper(.60)) } }
    }

    private companion object {
        const val SIDES = 56f; const val HEAD = STATUS + 12; const val ART = 60f; const val WIDE = W - 2 * SIDES
        const val GAP = 22f; const val MARGIN = 10f; const val ROWS = 64.8f
        val TITLE = Type(Face.FIGTREE, 26f); val TIME = Types.EVEN; val LINE = Type(Face.OUTFIT_BOLD, 36f); val CUR = Type(Face.OUTFIT_BOLD, 60f)
        /** How bright the lines around are, from the nearest on. */
        val BEFORE = doubleArrayOf(.38, .32); val AFTER = doubleArrayOf(.60, .38, .20)
    }
}
