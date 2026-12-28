package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.music.Station
import kotlin.math.min

/* The Radio tab, a country's or a genre's page, and the search, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/screens/radio. */

/** The stations the listener keeps, the latest first. */
interface Saved {
    val list: List<Station>
    fun has(s: Station): Boolean
    /** Keeps it, or lets go of it. True when it's kept now. */
    fun toggle(s: Station): Boolean
}

/** What the pages with stations work with. [back] closes the page in front, [say] shows a few words. */
class Air(val host: Host, val browser: Stations, val saved: Saved, val online: () -> Boolean, val back: () -> Unit, val say: (String) -> Unit)

private const val HEART = 26f
private const val OFFLINE = "Radio needs Wi-Fi or a hotspot. The music on your card still plays."
private const val UNREACHABLE = "Couldn’t reach Radio Browser"

/** Stations, or the countries and genres they can be sorted by, one under another. */
class StationList(private val air: Air, private val x: Float = SIDE, wide: Float = W - 2 * SIDE, private val high: Float = ROW) {
    val grid = Grid(1, wide, high, pad = PAD, viewH = 0f)
    var stations = listOf<Station>(); private set
    var sorts = listOf<Count>(); private set
    /** An answer has come. */
    var have = false; private set
    private var made = arrayOfNulls<Row>(0)

    /** Shows [l], null for a list that's still to come. The same station stays chosen, or if it has gone, the one in its place. */
    fun stations(l: List<Station>?) {
        have = l != null
        val now = l.orEmpty(); if (now === stations || now.isEmpty() && stations.isEmpty()) return
        val was = chosen?.url
        stations = now; made = arrayOfNulls(now.size)
        grid.setCount(now.size, now.indexOfFirst { it.url == was }.takeIf { it >= 0 } ?: grid.focus)
    }
    fun sorts(l: List<Count>?) {
        have = l != null
        val now = l.orEmpty(); if (now === sorts || now.isEmpty() && sorts.isEmpty()) return
        sorts = now; made = arrayOfNulls(now.size); grid.setCount(now.size)
    }

    val empty get() = made.isEmpty()
    val chosen: Station? get() = stations.getOrNull(grid.focus)
    val rows: List<Row> get() = made.indices.map(::row)
    /** A saved station's row keeps room for its heart. */
    private fun row(i: Int): Row {
        val s = stations.getOrNull(i); val room = if (s != null && air.saved.has(s)) HEART else 0f
        made[i]?.let { if (it.trail == room) return it }
        return (if (s != null) Row(s.name, s.about(), artOf(s), trail = room) else sorts[i].let { Row(it.name, many(it.stations, "station"), Art(it.name)) }).also { made[i] = it }
    }

    fun play() = air.host.listen(stations, grid.focus)
    fun toggle() { val s = chosen ?: return; air.say((if (air.saved.toggle(s)) "Saved " else "Removed ") + s.name) }
    /** What A and Y do on a station. */
    val hints: List<Pair<String, String>> get() = listOf("A" to "Play", "Y" to if (chosen?.let(air.saved::has) == true) "Remove" else "Save")

    fun draw(u: Ui, top: Float) {
        val on = air.host.tuned; val w = grid.cellW
        u.list(grid, x, top, { rx, y, k -> u.rowLight(rx, y, w, high, k) }) { i, rx, y, k ->
            val r = row(i)
            u.row(r, rx, y, w, high, k, on.isNotEmpty() && stations.getOrNull(i)?.url == on)
            if (r.trail > 0) u.icon("heart", HEART, rx + w - 16 - HEART, y + (high - HEART) / 2, u.accent.color, full = true)
        }
    }
}

/** What the pages with a list of stations share. */
abstract class StationPage(protected val air: Air) : Page {
    /** The list as it is now. Whoever asks for it has it looked for, too. */
    abstract val list: StationList
    protected abstract val asks: String
    protected open val way: List<Pair<String, String>> get() = listOf("B" to "Back")
    protected open val searches get() = true
    protected open val none get() = "No stations here"
    open val offline get() = !air.online()
    private fun failed(l: StationList) = !l.have && air.browser.failed(asks)

    /** Why there are no rows. */
    open val note: String get() { val l = list; return if (failed(l)) UNREACHABLE else if (!l.have) "Loading stations…" else none }
    val hints: List<Pair<String, String>> get() {
        if (offline) return way + TABS_ONLY
        val l = list; val search = if (searches) listOf("X" to "Search") else emptyList()
        return when {
            l.empty && failed(l) -> listOf("X" to "Retry")
            l.empty -> search
            l.sorts.isNotEmpty() -> listOf("A" to "Open") + search
            else -> l.hints + search
        } + way + TABS_ONLY
    }

    override fun onPad(e: PadEvent, now: Long): Boolean {
        if (!e.down || offline) return false
        val l = list
        when (e.pad) {
            Pad.A -> { if (e.repeat || l.empty) return false; if (l.sorts.isNotEmpty()) open(l.sorts[l.grid.focus]) else l.play() }
            Pad.Y -> { if (e.repeat || l.stations.isEmpty()) return false; l.toggle() }
            Pad.X -> { if (e.repeat) return false; if (l.empty && failed(l)) air.browser.retry() else if (searches) air.host.push(SearchPage(air)) else return false }
            else -> return l.grid.move(e.pad, now)
        }
        return true
    }
    protected open fun open(c: Count) {}
    override fun moving(now: Long) = list.grid.moving(now)

    protected fun draw(u: Ui, top: Float, over: () -> Unit) {
        val off = offline
        u.ground(if (off) Ground.STATE else Ground.TAB)
        over()
        val l = list
        when {
            off -> u.offline(OFFLINE, SIDE, top, W - 2 * SIDE, BOTTOM - top)
            l.empty -> u.message(note, SIDE, top, W - 2 * SIDE, BOTTOM - top)
            else -> l.draw(u, top)
        }
        u.statusBar(); u.tabs("Radio"); u.hints(hints)
    }
}

/** The saved stations, the most heard ones, and all the others by country or genre. */
class RadioTab(air: Air) : StationPage(air) {
    var filter = if (air.saved.list.isEmpty()) TOP else SAVED; private set
    private val lists = List(4) { StationList(air) }
    val counts: List<String> get() = listOf(count(air.saved.list.size), "", "", "")
    override val asks get() = when (filter) { TOP -> Stations.TOP; COUNTRIES -> Stations.COUNTRIES; GENRES -> Stations.GENRES; else -> "" }
    override val offline get() = filter != SAVED && super.offline
    override val none get() = if (filter == SAVED) "Press Y on a station to save it" else super.none
    override val way get() = listOf("L2/R2" to "Filter")
    override val list: StationList get() = lists[filter].also {
        if (filter == SAVED) it.stations(air.saved.list) else if (!offline) if (filter == TOP) it.stations(air.browser.list(asks)) else it.sorts(air.browser.counts(asks))
    }

    override fun onPad(e: PadEvent, now: Long): Boolean {
        if (!e.down || e.pad != Pad.L2 && e.pad != Pad.R2) return super.onPad(e, now)
        val f = filter + if (e.pad == Pad.R2) 1 else -1
        if (e.repeat || f !in 0..3) return false
        filter = f
        return true
    }
    override fun open(c: Count) = air.host.push(SortPage(air, c.name, if (filter == COUNTRIES) Stations.country(c.code) else Stations.genre(c.name)))
    override fun draw(u: Ui) = draw(u, TOP_OF_LIST) { u.filters(NAMES, counts, filter, SIDE, com.nxextras.music.boombrick.TOP) }

    companion object {
        const val SAVED = 0; const val TOP = 1; const val COUNTRIES = 2; const val GENRES = 3
        private val NAMES = listOf("Saved", "Top", "Countries", "Genres")
        internal const val TOP_OF_LIST = com.nxextras.music.boombrick.TOP + FILTERS
    }
}

/** The stations of a country or a genre. */
class SortPage(air: Air, val title: String, override val asks: String) : StationPage(air) {
    private val shown = StationList(air)
    override val list: StationList get() = shown.also { if (!offline) it.stations(air.browser.list(asks)) }
    val about: String get() = list.let { if (it.have) many(it.stations.size, "station") else "" }
    override fun draw(u: Ui) = draw(u, TOP + PAD + u.high(Types.HEADING)) { u.heading(title, about, TOP + PAD) }
}

/** All stations with [query] in their name. */
class Results(air: Air, val query: String) : StationPage(air) {
    private val shown = StationList(air)
    override val asks = Stations.search(query)
    override val list: StationList get() = shown.also { if (!offline) it.stations(air.browser.list(asks)) }
    override val searches get() = false
    override val none get() = "No stations found"
    override val way get() = listOf("B" to if (offline) "Back" else "Edit search")
    override fun draw(u: Ui) = draw(u, RadioTab.TOP_OF_LIST) { u.query(query, SIDE, TOP + (FILTERS - QUERY_HIGH) / 2, W - 2 * SIDE) }
}

/** A keyboard, and beside it the best stations for what has been typed so far. */
class SearchPage(private val air: Air) : Page {
    val keys = Keys()
    var query = ""; private set
    var onResults = false; private set
    val list = StationList(air, RESULTS, W - SIDE - RESULTS, 76f).also { it.grid.setActive(false, 0) }
    private var typedAt = 0L
    private var asked = ""              // what was looked for last
    private val wanted get() = query.trim()

    /** Takes what's known about the query, once the typing has stopped for a moment. Until there's an answer the last stations stay. */
    fun look(now: Long) {
        val q = wanted
        if (q.isEmpty()) { asked = ""; show(emptyList(), now); return }
        if (!air.online()) { if (onResults) toKeys(now); return }
        if (now < typedAt + PAUSE && q != asked) return
        asked = q
        val l = air.browser.list(Stations.search(q))
        if (l != null) { if (l !== whole) { whole = l; show(l.subList(0, min(l.size, 5)), now) } } else if (air.browser.failed(Stations.search(q))) show(emptyList(), now)
    }
    private var whole: List<Station>? = null
    private fun show(l: List<Station>, now: Long) {
        if (l.isEmpty()) whole = null
        list.stations(l)
        if (l.isEmpty() && onResults) toKeys(now)
    }

    val note: String get() {
        val q = wanted
        return when {
            q.isEmpty() -> "Type to search stations by name."
            q != asked -> "Searching…"
            air.browser.list(Stations.search(q)) != null -> "No stations found"
            air.browser.failed(Stations.search(q)) -> UNREACHABLE
            else -> "Searching…"
        }
    }

    private fun type(s: String, now: Long) { query = s; typedAt = now }
    private fun space(now: Long): Boolean { if (query.isEmpty() || query.endsWith(' ')) return false; add(' ', now); return true }
    private fun add(ch: Char, now: Long) { if (query.length < 80) type(query + ch, now) }
    private fun delete(now: Long): Boolean { if (query.isEmpty()) return false; type(query.dropLast(1), now); return true }
    private fun search(): Boolean { if (wanted.isEmpty() || !air.online()) return false; air.host.push(Results(air, wanted)); return true }
    private fun toResults(now: Long): Boolean {
        if (list.empty || !air.online()) return false
        onResults = true; keys.setActive(false, now); list.grid.setActive(true, now)
        return true
    }
    private fun toKeys(now: Long) { onResults = false; list.grid.setActive(false, now); keys.setActive(true, now) }

    override fun claims(p: Pad) = p == Pad.B || p == Pad.START && !onResults && air.online() && wanted.isNotEmpty()

    override fun onPad(e: PadEvent, now: Long): Boolean {
        if (!e.down) return false
        if (onResults) {
            if (!e.repeat) when (e.pad) {
                Pad.A -> { list.play(); return true }
                Pad.Y -> { list.toggle(); return true }
                Pad.B -> { toKeys(now); return true }
                else -> {}
            }
            if (list.grid.move(e.pad, now)) return true
            if (e.pad != Pad.LEFT) return false
            toKeys(now)
            return true
        }
        if (e.pad == Pad.B) return delete(now) || !e.repeat && run { air.back(); true }
        if (!e.repeat) when (e.pad) {
            Pad.A -> return when (val ch = keys.press()) { ' ' -> space(now); '\b' -> delete(now); '\n' -> search(); else -> { add(ch, now); true } }
            Pad.X -> return space(now)
            Pad.Y -> return toResults(now)
            Pad.START -> return search()
            else -> {}
        }
        return keys.move(e.pad, now) || e.pad == Pad.RIGHT && toResults(now)
    }

    val hints: List<Pair<String, String>> get() = when {
        !air.online() -> TYPING
        onResults -> list.hints + ("B" to "Keyboard") + TABS_ONLY
        list.empty -> TYPING + ("Start" to "Search")
        else -> TYPING + ("Y" to "To results") + ("Start" to "Search")
    }
    override fun moving(now: Long) = keys.moving(now) || list.grid.moving(now)
    override fun wakeAt(now: Long) = if (wanted.isNotEmpty() && wanted != asked && now < typedAt + PAUSE) typedAt + PAUSE else NEVER

    override fun draw(u: Ui) {
        look(u.now)
        val off = !air.online(); val y = TOP + PAD; val top = y + 30; val w = W - SIDE - RESULTS
        u.ground(if (off) Ground.STATE else Ground.TAB)
        keys.draw(u, SIDE, y, query)
        if (off) u.offline(OFFLINE, RESULTS, y, w, BOTTOM - y)
        else {
            u.text("TOP RESULTS", LABEL, RESULTS, y, Theme.INK3)
            if (list.empty) u.message(note, RESULTS, top, w, BOTTOM - top) else list.draw(u, top)
        }
        u.statusBar(); u.tabs("Radio"); u.hints(hints)
    }

    private companion object {
        const val PAUSE = 300L; const val RESULTS = SIDE + KEYS_WIDE + 28
        val LABEL = Type(Face.FIGTREE, 20f); val TYPING = listOf("A" to "Type", "B" to "Delete", "X" to "Space")
    }
}
