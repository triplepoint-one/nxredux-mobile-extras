package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.music.AlbumPlace
import com.nxextras.music.Shelf
import com.nxextras.music.Station
import kotlin.math.max

/* The Home tab, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/screens/home. */

/** Something on Home to play. Not everything can be queued. */
class Tile(val title: String, val about: String, art: Art, val badge: String = "", val part: Float = 0f, val queue: (() -> Unit)? = null, val play: () -> Unit) {
    internal val card = Card(title, about, art, badge, part)
}

/** A row of them under a heading. [named]: as cards with their names below, otherwise as smaller covers. */
class Strip(val title: String, val about: String, val tiles: List<Tile>, val named: Boolean) {
    val size get() = if (named) 200f else 166f
    val gap get() = if (named) 32f else 28f
    /** How far to the left a tile starts. */
    internal fun left(i: Int) = i * (size + gap)
    internal val end get() = max(0f, left(tiles.size) - gap - (W - 2 * SIDE))
}

private const val IN_PROGRESS = 4
private const val RECENT = 12

/** What's on Home: albums you're part-way through, the stations you've saved, and what's new on the card. */
fun homeStrips(shelf: Shelf, places: List<AlbumPlace>, stations: List<Station>, host: Host): List<Strip> {
    // An album that has another name by now is found by its song.
    val going = places.mapNotNull { p ->
        val a = shelf.album(p.artist, p.album) ?: shelf.albumOf(p.track)
        val i = a?.songs?.indexOfFirst { it.id == p.track } ?: -1
        if (a == null || i < 0) null else Triple(a, i, p)
    }.distinctBy { it.first.key }.take(IN_PROGRESS)
    return listOf(
        Strip("Continue listening", "${going.size} in progress", going.map { (a, i, p) ->
            Tile(a.title, a.artist, artOf(a), "Local", p.part.toFloat(), { host.enqueue(a.songs) }) { host.play(a.songs, i, p.ms) }
        }, true),
        Strip("Radio", many(stations.size, "station"), stations.mapIndexed { i, s -> Tile(s.name, s.country, artOf(s)) { host.listen(stations, i) } }, true),
        Strip("Recently added", many(shelf.recent.size, "album"), shelf.recent.take(RECENT).map { a -> Tile(a.title, a.artist, artOf(a), queue = { host.enqueue(a.songs) }) { host.play(a.songs) } }, false),
    ).filter { it.tiles.isNotEmpty() }
}

class Home(private val host: Host, private val late: Long) : Page {
    var strips: List<Strip>? = null; private set
    var row = 0; private set
    var col = 0; private set
    private val scroll = Motion()
    private var offsets = listOf<Motion>()                      // how far each row has moved sideways
    private val strength = HashMap<Pair<Int, Int>, Motion>()    // of the tiles that have had the focus lately
    private var tops = floatArrayOf()                           // where the rows start; known once they've been drawn
    fun offset(r: Int) = offsets[r].target
    private fun k(r: Int, c: Int) = strength.getOrPut(r to c) { Motion() }
    private fun reach(r: Int, c: Int): Float { val s = strips!![r]; val l = s.left(c); val o = offsets[r].target; return if (l < o) l else max(o, l + s.size - (W - 2 * SIDE)) }

    /** Other rows. The same tile stays chosen, or if it has gone, the one in its place. */
    fun set(l: List<Strip>) {
        val before = strips.orEmpty(); val was = before.getOrNull(row); val tile = was?.tiles?.getOrNull(col)
        val now = l.filter { it.tiles.isNotEmpty() }
        offsets = now.map { s -> Motion(before.indexOfFirst { it.title == s.title }.let { if (it < 0) 0f else offsets[it].target }.coerceAtMost(s.end)) }
        strips = now; tops = floatArrayOf(); strength.clear()
        if (now.isEmpty()) { row = 0; col = 0; scroll.set(0f); return }
        val r = now.indexOfFirst { it.title == was?.title }
        row = if (r >= 0) r else row.coerceAtMost(now.lastIndex)
        val c = if (r >= 0) now[r].tiles.indexOfFirst { it.title == tile?.title && it.about == tile.about } else -1
        col = if (c >= 0) c else col.coerceAtMost(now[row].tiles.lastIndex)
        k(row, col).set(1f)
        offsets[row].set(reach(row, col))
    }

    override fun onPad(e: PadEvent, now: Long): Boolean {
        val l = strips
        if (!e.down || l == null) return false
        if (l.isEmpty()) { if (e.pad != Pad.Y || e.repeat) return false; host.rescan(); return true }
        var r = row; var c = col
        when (e.pad) {
            Pad.A, Pad.Y -> { val t = l[row].tiles[col]; val act = (if (e.pad == Pad.A) t.play else t.queue) ?: return false; if (e.repeat) return false; act(); return true }
            Pad.LEFT -> c--
            Pad.RIGHT -> c++
            Pad.UP -> r--
            Pad.DOWN -> r++
            else -> return false
        }
        r = r.coerceIn(l.indices); c = c.coerceIn(l[r].tiles.indices)
        if (r == row && c == col) return false
        strength.values.removeAll { it.target == 0f && it.done(now) }
        k(row, col).to(0f, now, Ms.FOCUS); k(r, c).to(1f, now, Ms.FOCUS)
        row = r; col = c
        offsets[r].to(reach(r, c), now, Ms.FOCUS)
        if (tops.isNotEmpty()) scroll.to(tops[r], now, Ms.FOCUS)
        return true
    }

    val hints: List<Pair<String, String>> get() {
        val l = strips ?: return TABS_ONLY
        if (l.isEmpty()) return RESCAN
        return listOfNotNull("A" to "Play", if (l[row].tiles[col].queue != null) "Y" to "Add to queue" else null) + TABS_ONLY
    }

    override fun moving(now: Long) = !scroll.done(now) || offsets.any { !it.done(now) } || strength.values.any { !it.done(now) }
    override fun wakeAt(now: Long) = if (strips == null && now < late) late else NEVER

    override fun draw(u: Ui) {
        val l = strips
        if (l.isNullOrEmpty()) u.noMusic(l != null, u.now >= late) else { u.ground(Ground.TAB); rows(u, l) }
        u.statusBar(); u.tabs("Home"); u.hints(hints)
    }

    private fun rows(u: Ui, l: List<Strip>) {
        val head = u.high(Types.HEADING) + 20
        fun high(s: Strip) = if (s.named) u.cardHigh(s.size) else s.size
        if (tops.isEmpty()) { tops = FloatArray(l.size); for (i in 1 until l.size) tops[i] = tops[i - 1] + head + high(l[i - 1]) + 30; scroll.set(tops[row]) }
        val from = TOP + PAD - scroll.at(u.now)
        // What's chosen comes last, so that its light lies on top. It keeps its place under the tabs, the last row's, too.
        fun tile(r: Int, c: Int) {
            val s = l[r]; val x = SIDE + s.left(c) - offsets[r].at(u.now); val y = from + tops[r] + head; val k = strength[r to c]?.at(u.now) ?: 0f
            if (k == 0f && (y > BOTTOM || y + high(s) < TOP || x > W + SIDE || x + s.size < -SIDE)) return
            u.cardLight(x, y, s.size, k); u.card(s.tiles[c].card, x, y, s.size, k, s.named)
        }
        u.clip(-W, TOP, 3 * W, BOTTOM - TOP) {
            for ((r, s) in l.withIndex()) {
                val y = from + tops[r]
                if (y < BOTTOM && y + head > TOP) u.heading(s.title, s.about, y)
                for (c in s.tiles.indices) if (r != row || c != col) tile(r, c)
            }
            tile(row, col)
        }
    }
}
