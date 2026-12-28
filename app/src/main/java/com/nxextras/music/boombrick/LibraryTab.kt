package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.music.Shelf
import com.nxextras.music.Station
import com.nxextras.music.Track

/* The Library tab and the pages it opens, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/screens/browse and internal/screens/layout.go. */

/** What the pages can do with the music on them. */
interface Host {
    /** The song that plays, by its number in Android's library, or 0. */
    val playing: Long
    /** The address of the station that plays, or nothing. */
    val tuned: String
    /** From one of them on, in their order. */
    fun play(songs: List<Track>, at: Int = 0, ms: Long = 0)
    /** Mixed, from any of them on. */
    fun shuffle(songs: List<Track>)
    fun enqueue(songs: List<Track>)
    fun listen(stations: List<Station>, at: Int)
    /** Looks for new music on the card. */
    fun rescan()
    /** Opens a page in this tab. */
    fun push(p: Page)
}

fun albumsAndSongs(albums: Int, songs: Int) = many(albums, "album") + " · " + many(songs, "song")
fun artOf(a: Shelf.Album) = Art(a.title, CoverOf.album(a))
/** The latest album's cover. */
fun artOf(a: Shelf.Artist) = Art(a.name, CoverOf.album(a.albums.last()))
fun artOf(g: Shelf.Genre) = Art(g.name)
fun artOf(s: Station) = Art(s.name, CoverOf.at(s.logo), letter = true)

private const val COVER = 212f
private const val ACROSS = (W - 3 * COVER - 2 * 36) / 2
/** Albums, three in a row. How high they are depends on the fonts, so that comes when they're drawn. */
private fun albumGrid() = Grid(3, COVER, COVER, gapX = 36f, gapY = 28f, pad = PAD, viewH = 0f)

/** Draws what's in a list below [top]. The light around what's chosen fades out over what's above it, the rest ends at the edge. */
internal inline fun Ui.list(g: Grid, x: Float, top: Float, light: (x: Float, y: Float, k: Float) -> Unit, cell: (i: Int, x: Float, y: Float, k: Float) -> Unit) {
    g.viewH = BOTTOM - top
    clip(-W, STATUS, 3 * W, BOTTOM - STATUS) {
        g.draw(now, x, top) { i, cx, cy, k -> light(cx, cy, k); clip(-W, top, 3 * W, BOTTOM - top) { cell(i, cx, cy, k) } }
    }
}
private fun Ui.albums(g: Grid, top: Float, card: (Int) -> Card) {
    g.cellH = cardHigh(COVER)
    list(g, ACROSS, top, { x, y, k -> cardLight(x, y, COVER, k) }) { i, x, y, k -> card(card(i), x, y, COVER, k) }
}

/** What a tab shows while there's no music: nothing at first, then that it's being read, or that there is none. */
internal fun Ui.noMusic(read: Boolean, reading: Boolean) {
    ground(if (read || reading) Ground.STATE else Ground.TAB)
    if (read) empty("Your library is empty", "Copy music to the Music folder on the SD card.", "")
    else if (reading) empty("Reading your music", "This takes a little while the first time.", "")
}
internal val TABS_ONLY = listOf("L1/R1" to "Tabs")
internal val RESCAN = listOf("Y" to "Rescan SD card") + TABS_ONLY

/** Albums, artists, songs or genres, chosen with L2 and R2. Genres only when some song is tagged with one. From [late] on it says that the music is being read. */
class LibraryTab(private val host: Host, private val late: Long) : Page {
    var shelf: Shelf? = null; private set
    var filter = ALBUMS; private set
    private val grids = List(4) { if (it == ALBUMS) albumGrid() else Grid(1, W - 2 * SIDE, ROW, pad = PAD, viewH = BOTTOM - TOP - FILTERS) }
    private var rows = List(4) { arrayOfNulls<Row>(0) }
    private var cards = arrayOfNulls<Card>(0)
    val grid get() = grids[filter]
    var names = listOf<String>(); private set
    var counts = listOf<String>(); private set

    /** Shows [s]. What was chosen in each list stays chosen, wherever it is now. */
    fun set(s: Shelf) {
        val old = shelf; shelf = s
        fun <T, K> keep(list: Int, before: List<T>?, now: List<T>, key: (T) -> K) {
            val f = grids[list].focus; val was = before?.getOrNull(f)?.let(key)
            grids[list].setCount(now.size, now.indexOfFirst { was != null && key(it) == was }.takeIf { it >= 0 } ?: f)
        }
        keep(ALBUMS, old?.albums, s.albums) { it.key }
        keep(ARTISTS, old?.artists, s.artists) { it.name }
        keep(SONGS, old?.songs, s.songs) { it.path }
        keep(GENRES, old?.genres, s.genres) { it.name.lowercase() }
        val sizes = listOf(s.albums.size, s.artists.size, s.songs.size, s.genres.size)
        rows = sizes.map { arrayOfNulls(it) }; cards = arrayOfNulls(s.albums.size)
        val n = if (s.genres.isEmpty()) GENRES else 4
        names = NAMES.take(n); counts = sizes.take(n).map(::count)
        if (filter >= n) filter = SONGS
    }
    private val empty get() = shelf?.albums?.isEmpty() == true

    override fun onPad(e: PadEvent, now: Long): Boolean {
        val s = shelf
        if (!e.down || s == null) return false
        if (empty) { if (e.pad != Pad.Y || e.repeat) return false; host.rescan(); return true }
        val at = grid.focus
        if (!e.repeat) when (e.pad) {
            Pad.L2, Pad.R2 -> { val f = filter + if (e.pad == Pad.R2) 1 else -1; if (f !in names.indices) return false; filter = f; return true }
            Pad.A -> { when (filter) {
                ALBUMS -> host.push(AlbumPage(host, s.albums[at]))
                ARTISTS -> host.push(ArtistPage(host, s.artists[at]))
                SONGS -> host.play(s.songs, at)
                else -> host.push(AlbumPage(host, s.genres[at]))
            }; return true }
            Pad.Y -> { host.enqueue(songs(s, at)); return true }
            Pad.X -> { if (filter != ARTISTS && filter != GENRES) return false; host.shuffle(songs(s, at)); return true }
            else -> {}
        }
        return grid.move(e.pad, now)
    }

    private fun songs(s: Shelf, i: Int): List<Track> = when (filter) {
        ALBUMS -> s.albums[i].songs
        ARTISTS -> s.artists[i].songs
        SONGS -> listOf(s.songs[i])
        else -> s.genres[i].songs
    }

    /** An artist, a song or a genre, made when it's first seen. */
    fun row(i: Int): Row = rows[filter][i] ?: shelf!!.let { s ->
        when (filter) {
            ARTISTS -> s.artists[i].let { Row(it.name, albumsAndSongs(it.albums.size, it.count), artOf(it), round = true) }
            GENRES -> s.genres[i].let { Row(it.name, songsAndTime(it.songs.size, it.ms), artOf(it)) }
            else -> s.songs[i].let { Row(it.title, "${it.artist} · ${it.album}", Art(it.album, CoverOf.of(it)), time = if (it.durationMs > 0) clock(it.durationMs) else "") }
        }
    }.also { rows[filter][i] = it }

    val hints: List<Pair<String, String>> get() = when {
        shelf == null -> TABS_ONLY
        empty -> RESCAN
        else -> listOfNotNull("A" to if (filter == SONGS) "Play" else "Open", if (filter == ARTISTS || filter == GENRES) "X" to "Shuffle" else null, "Y" to "Add to queue", "L2/R2" to "Filter") + TABS_ONLY
    }

    override fun moving(now: Long) = grid.moving(now)
    override fun wakeAt(now: Long) = if (shelf == null && now < late) late else NEVER

    override fun draw(u: Ui) {
        val s = shelf
        if (s == null || empty) u.noMusic(s != null, u.now >= late)
        else {
            u.ground(Ground.TAB)
            u.filters(names, counts, filter, SIDE, TOP)
            val top = TOP + FILTERS; val g = grid
            if (filter == ALBUMS) u.albums(g, top) { i -> cards[i] ?: s.albums[i].let { Card(it.title, it.artist, artOf(it)) }.also { cards[i] = it } }
            else u.list(g, SIDE, top, { x, y, k -> u.rowLight(x, y, g.cellW, ROW, k) }) { i, x, y, k -> u.row(row(i), x, y, g.cellW, ROW, k, filter == SONGS && s.songs[i].id == host.playing) }
        }
        u.statusBar(); u.tabs("Library"); u.hints(hints)
    }

    companion object {
        const val ALBUMS = 0; const val ARTISTS = 1; const val SONGS = 2; const val GENRES = 3
        private val NAMES = listOf("Albums", "Artists", "Songs", "Genres")
    }
}

/** An album's songs, or a genre's. The buttons at the left have the focus first. */
class AlbumPage private constructor(private val host: Host, private val art: Art, val title: String, val who: String, val length: String, private val songs: List<Track>, val rows: List<Row>) : Page {
    constructor(host: Host, a: Shelf.Album) : this(host, artOf(a), a.title, a.artist + if (a.year > 0) " · ${a.year}" else "", songsAndTime(a.songs.size, a.ms), a.songs, rowsOf(a.songs) { "" })
    constructor(host: Host, g: Shelf.Genre) : this(host, artOf(g), g.name, many(g.artists, "artist"), songsAndTime(g.songs.size, g.ms), g.songs, rowsOf(g.songs) { it.artist })

    private val list = Grid(1, W - SIDE - LIST, ROW, pad = PAD, viewH = BOTTOM - TOP).also { it.setCount(songs.size); it.setActive(false, 0) }
    private var inList = false
    private var button = PLAY
    private val strength = List(2) { Motion(if (it == PLAY) 1f else 0f) }

    private fun choose(b: Int, on: Boolean, now: Long) { if (on) button = b; strength[b].to(if (on) 1f else 0f, now, Ms.FOCUS) }
    private fun intoList(on: Boolean, now: Long) { inList = on; list.setActive(on, now); choose(button, !on, now) }

    override fun onPad(e: PadEvent, now: Long): Boolean {
        if (!e.down) return false
        when (e.pad) {
            Pad.A -> { if (e.repeat) return false; if (inList) host.play(songs, list.focus) else if (button == PLAY) host.play(songs) else host.shuffle(songs); return true }
            Pad.Y -> { if (e.repeat) return false; host.enqueue(if (inList) listOf(songs[list.focus]) else songs); return true }
            else -> {}
        }
        if (inList) {
            if (list.move(e.pad, now)) return true
            if (e.pad != Pad.LEFT) return false
            intoList(false, now)
            return true
        }
        when {
            e.pad == Pad.RIGHT && button == PLAY -> { choose(PLAY, false, now); choose(MIX, true, now) }
            e.pad == Pad.RIGHT -> intoList(true, now)
            e.pad == Pad.LEFT && button == MIX -> { choose(MIX, false, now); choose(PLAY, true, now) }
            else -> return false
        }
        return true
    }

    val hints get() = listOf("A" to if (!inList && button == MIX) "Shuffle" else "Play", "Y" to "Add to queue", "B" to "Back") + TABS_ONLY
    override fun moving(now: Long) = list.moving(now) || strength.any { !it.done(now) }

    override fun draw(u: Ui) {
        u.ground(Ground.TAB)
        u.art(art, SIDE, TOP + PAD, ART, 12f)
        var y = TOP + PAD + ART + PAD
        u.text(u.fit(title, Types.HEADING, ART), Types.HEADING, SIDE, y, Theme.PAPER); y += u.high(Types.HEADING)
        u.text(u.fit(who, Types.META, ART), Types.META, SIDE, y, Theme.INK2); y += u.high(Types.META)
        u.text(u.fit(length, Types.META, ART), Types.META, SIDE, y, Theme.INK3)
        val py = BOTTOM - PAD - PILL_HIGH; val play = strength[PLAY].at(u.now); val mix = strength[MIX].at(u.now)
        val mx = SIDE + u.pillWide("play", "Play") + 12
        u.pillLight("play", "Play", SIDE, py, play); u.pillLight("shuffle", "", mx, py, mix)
        u.pill("play", "Play", SIDE, py, play); u.pill("shuffle", "", mx, py, mix)
        val on = host.playing
        u.list(list, LIST, TOP, { x, ry, k -> u.rowLight(x, ry, list.cellW, ROW, k) }) { i, x, ry, k -> u.row(rows[i], x, ry, list.cellW, ROW, k, songs[i].id == on) }
        u.statusBar(); u.tabs("Library"); u.hints(hints)
    }

    private companion object {
        const val PLAY = 0; const val MIX = 1; const val ART = 200f; const val LIST = SIDE + ART + SIDE
        fun rowsOf(songs: List<Track>, about: (Track) -> String) = songs.mapIndexed { i, t -> Row(t.title, about(t), number = "${i + 1}", time = if (t.durationMs > 0) clock(t.durationMs) else "") }
    }
}

/** An artist's albums, the oldest first. */
class ArtistPage(private val host: Host, val artist: Shelf.Artist) : Page {
    val about = albumsAndSongs(artist.albums.size, artist.count)
    val cards = artist.albums.map { Card(it.title, if (it.year > 0) "${it.year}" else many(it.songs.size, "song"), artOf(it)) }
    private val grid = albumGrid().also { it.setCount(cards.size) }

    override fun onPad(e: PadEvent, now: Long): Boolean {
        if (!e.down) return false
        val album = artist.albums[grid.focus]
        when (e.pad) {
            Pad.A -> { if (e.repeat) return false; host.push(AlbumPage(host, album)) }
            Pad.X -> { if (e.repeat) return false; host.shuffle(artist.songs) }
            Pad.Y -> { if (e.repeat) return false; host.enqueue(album.songs) }
            else -> return grid.move(e.pad, now)
        }
        return true
    }

    val hints = listOf("A" to "Open", "X" to "Shuffle all", "Y" to "Add to queue", "B" to "Back") + TABS_ONLY
    override fun moving(now: Long) = grid.moving(now)

    override fun draw(u: Ui) {
        u.ground(Ground.TAB)
        u.heading(artist.name, about, TOP + PAD)
        u.albums(grid, TOP + PAD + u.high(Types.HEADING)) { cards[it] }
        u.statusBar(); u.tabs("Library"); u.hints(hints)
    }
}
