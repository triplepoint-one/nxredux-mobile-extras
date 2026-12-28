package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.music.Deck
import com.nxextras.music.Reel

/**
 * What plays and what follows. X lifts a song: up and down carry it, A drops it and B puts it back. After Boombrick 0.7.1 by
 * ujjwal313 (GPL-3.0): internal/screens/queue. [what] is the song or the station at a place in the queue.
 */
class Queue(private val deck: () -> Deck<*>?, private val reel: () -> Reel<*>?, private val what: (Int) -> Now, private val state: () -> Now) : Page {
    private val list = Grid(1, W - 2 * SIDES, ROW, pad = PAD, viewH = BOTTOM - 260)
    private var order = IntArray(0); private var pos = 0            // as last read
    private var version = -1; private var at = -1
    private val made = HashMap<Int, Row>()                          // the rows that have been needed, by their place in [order]
    private var lifted = -1                                         // where the lifted song was, or -1

    val focus: Int get() { read(0); return list.focus }
    val rows: List<Row> get() { read(0); return (0 until list.count).map(::row) }
    /** "12 tracks · 46 min" */
    var about = ""; private set
        get() { read(0); return field }

    /** Reads the queue again when it has changed. While a song is lifted the page keeps its own order. */
    private fun read(now: Long) {
        if (lifted >= 0) return
        val r = reel(); val v = r?.version ?: -1; val a = if (r == null || r.count == 0) -1 else r.at
        if (v == version && a == at) return
        val same = v == version; val was = pos
        order = r?.order ?: IntArray(0); pos = order.indexOf(a); version = v; at = a
        // When only the music went on, the list moves up under the choice, which stays on its song.
        val n = if (pos < 0) 0 else order.size - pos - 1
        list.setCount(n, if (same) (list.focus - (pos - was)).coerceIn(0, maxOf(n - 1, 0)) else list.focus)
        made.clear()
        if (!same) about = if (order.isEmpty()) "" else listOf(many(order.size, "track"), span(order.sumOf { what(it).length })).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private fun row(i: Int): Row = made.getOrPut(pos + 1 + i) {
        val n = what(order[pos + 1 + i])
        Row(n.title, n.artist, n.art, (i + 1).toString(), if (n.live) "Live" else if (n.length > 0) clock(n.length) else "")
    }

    override fun onPad(e: PadEvent, now: Long): Boolean {
        if (!e.down) return false
        read(now)
        val f = list.focus; val d = deck() ?: return false
        if (lifted >= 0) when (e.pad) {
            Pad.UP, Pad.DOWN -> {
                val to = if (e.pad == Pad.UP) f - 1 else f + 1
                if (to !in 0 until list.count) return false
                val i = pos + 1 + f; val j = pos + 1 + to
                order[i] = order[j].also { order[j] = order[i] }
                made.remove(i); made.remove(j)
                list.setFocus(to, now)
            }
            Pad.A -> {
                if (e.repeat) return false
                val from = lifted; val r = reel()
                lifted = -1
                // When the queue has changed meanwhile, the places mean something else now.
                if (r != null && r.version == version && r.at == at) d.move(pos + 1 + from, pos + 1 + f)
                version = -1; read(now)
            }
            else -> return false
        } else when (e.pad) {
            Pad.UP, Pad.DOWN -> return list.move(e.pad, now)
            Pad.A, Pad.X, Pad.Y -> {
                if (e.repeat || list.count == 0) return false
                when (e.pad) {
                    Pad.A -> { d.playIndex(pos + 1 + f); read(now); list.setFocus(0, now) }
                    Pad.X -> { lifted = f; made.clear() }
                    else -> { d.remove(pos + 1 + f); read(now) }
                }
            }
            else -> return false
        }
        return true
    }

    override fun back(): Boolean {
        if (lifted < 0) return false
        val f = lifted
        lifted = -1; version = -1
        read(0); list.setFocus(f, 0)
        return true
    }
    override fun opened() { back() }

    val hints: List<Pair<String, String>> get() {
        read(0)
        return if (lifted >= 0) listOf("A" to "Drop here", UPDOWN to "Move", "B" to "Cancel")
        else if (list.count == 0) listOf("B" to "Back")
        else listOf("A" to "Play now", "X" to "Move", "Y" to "Remove", "B" to "Back")
    }

    override fun moving(now: Long) = list.moving(now)
    override fun wakeAt(now: Long) = if (state().playing) now + 1000 else NEVER

    override fun draw(u: Ui) {
        read(u.now)
        val s = state(); val r = W - SIDES
        u.ground(Ground.TAB)
        u.statusBar()
        var y = STATUS + 12; val line = y + u.base(Types.TITLE); val ty = line - u.base(Types.META)
        u.text("Queue", Types.TITLE, SIDES, y, Theme.PAPER)
        if (lifted >= 0) {
            val m = u.fit("Moving “${row(list.focus).title}”", Types.META, 520f); val x = r - u.width(m, Types.META)
            u.text(m, Types.META, x, ty, u.accent.color); u.icon("updown", 22f, x - 30, line - 20, u.accent.color)
        } else u.textRight(about, Types.META, r, ty, Theme.INK2)
        y += u.high(Types.TITLE) + 12
        if (!s.any) {
            u.textMid("Nothing is queued", Types.BODY, W / 2, y + 60, Theme.INK3)
            u.hints(hints)
            return
        }
        dimmed(u, if (lifted >= 0) .6f else 1f) { panel(u, s, y) }
        y += PANEL + 16
        u.text("Up next", NEXT, SIDES, y, Theme.PAPER)
        y += u.high(NEXT) + 4
        list.viewH = BOTTOM - y
        if (list.count == 0) u.text("Nothing after this track", Types.META, SIDES + 16, y + PAD, Theme.INK3)
        u.clip(0f, STATUS, W, BOTTOM - STATUS) {
            list.draw(u.now, SIDES, y) { i, x, ry, k ->
                val w = list.cellW
                when {
                    lifted < 0 -> { u.rowLight(x, ry, w, ROW, k); u.clip(0f, y, W, BOTTOM - y) { u.row(row(i), x, ry, w, ROW, k) } }
                    i != list.focus -> dimmed(u, .55f) { u.clip(0f, y, W, BOTTOM - y) { u.row(row(i), x, ry, w, ROW, 0f, grip = true) } }
                    else -> lift(u, i, x, ry, w, y)
                }
            }
        }
        u.hints(hints)
    }

    private inline fun dimmed(u: Ui, k: Float, what: () -> Unit) { val a = u.alpha; u.alpha = a * k; what(); u.alpha = a }

    private fun lift(u: Ui, i: Int, x: Float, y: Float, w: Float, top: Float) {
        val mid = x + w / 2
        u.scaled(mid, y, 1.025f) { u.shadow(x, y + 18, w, ROW, 14f, 40f, 0x8c000000.toInt()) }
        u.clip(0f, top, W, BOTTOM - top) {
            u.scaled(mid, y, 1.025f) {
                u.round(x, y, w, ROW, 14f, Theme.LIFTED); if (Theme.look.glass) u.pane(x, y, w, ROW, 14f, 1f) else u.ring(x, y, w, ROW, 14f, 0f, 4f, u.accent.color)
                val r = row(i)
                u.row(Row(r.title, r.about, r.art, r.number), x, y, w, ROW, 0f, grip = true)
                u.icon("up", 24f, x + w - 40, y + ROW / 2 - 26, u.accent.color); u.icon("down", 24f, x + w - 40, y + ROW / 2 + 2, u.accent.color)
            }
        }
    }

    /** What plays now, and where it is. It's the player's word, also while the list below keeps its own order. */
    private fun panel(u: Ui, s: Now, y: Float) {
        val w = W - 2 * SIDES
        if (Theme.look.glass) u.glass(SIDES, y, w, PANEL, 14f, .8f) else u.ring(SIDES, y, w, PANEL, 14f, -1.5f, 1.5f, faded(u.accent.color, .5))
        u.art(s.art, SIDES + 12, y + 12, 64f, 8f)
        val x = SIDES + 92; val time = if (s.live) "Live" else clock(s.ms) + " / " + clock(s.length); val tw = u.width(time, Types.EVEN)
        u.text(time, Types.EVEN, SIDES + w - 16 - tw, u.mid(Types.EVEN, y, PANEL), Theme.INK2)
        val ty = y + (PANEL - u.high(LABEL) - u.high(Types.BODY)) / 2
        u.text("NOW PLAYING", LABEL, x, ty, u.accent.color)
        val by = if (s.live) (if (s.says.isEmpty()) "" else s.station!!.name) else s.artist
        u.text(u.fit(listOf(s.title, by).filter { it.isNotEmpty() }.joinToString(" · "), Types.BODY, SIDES + w - 40 - tw - x), Types.BODY, x, ty + u.high(LABEL), Theme.PAPER)
    }

    private companion object { const val SIDES = 40f; const val PANEL = 88f; val NEXT = Type(Face.OUTFIT_BOLD, 30f); val LABEL = Type(Face.FIGTREE_BOLD, 18f) }
}
