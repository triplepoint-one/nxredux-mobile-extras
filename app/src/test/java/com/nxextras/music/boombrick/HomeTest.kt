package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.music.AlbumPlace
import com.nxextras.music.Shelf
import com.nxextras.music.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Home tab (internal/screens/home). */
class HomeTest {
    private val asked = Asked()
    private val home = Home(asked, 600)
    private fun strip(title: String, vararg names: String, named: Boolean = false) = Strip(title, "", names.map { Tile(it, "Artist", Art(it), play = { asked.done += "play $it" }) }, named)
    private val eight = arrayOf("A", "B", "C", "D", "E", "F", "G", "H")
    private fun right(n: Int) = repeat(n) { home.press(Pad.RIGHT) }
    private val at get() = home.row to home.col
    private fun seen() { val s = home.strips!![home.row]; val x = home.col * (s.size + s.gap) - home.offset(home.row); assertTrue("at $x", x >= -.01f && x + s.size <= W - 2 * SIDE + .01f) }

    /* What the rows hold */

    private fun rows(places: List<AlbumPlace> = emptyList(), stations: List<Station> = emptyList(), shelf: Shelf = Shelves.shelf) = homeStrips(shelf, places, stations, asked)
    private fun place(album: String, song: Int, part: Double, ms: Long = 4800) = AlbumPlace("Odalys", album, Shelves.copper[song].id, ms, part, 0)

    @Test fun `the latest music comes first`() {
        val r = rows().single()
        assertEquals("Recently added", r.title); assertEquals("3 albums", r.about); assertFalse(r.named)
        assertEquals(listOf("Copper Season", "Afterhours", "Northbound"), r.tiles.map { it.title })
        r.tiles[0].play(); assertEquals("play Rust,Ember,Tin Roof,Low Tide from 0", asked.last)
        r.tiles[1].queue!!(); assertEquals("queue Blue Kiosk", asked.last)
        assertEquals("1 album", rows(shelf = Shelf(Shelves.copper)).single().about)
        val many = Shelf((1..20).map { Shelves.north.copy(id = it.toLong(), album = "Album $it", path = "/m/$it/a.mp3") })
        assertEquals("20 albums", rows(shelf = many).single().about); assertEquals("no more than twelve", 12, rows(shelf = many).single().tiles.size)
    }

    @Test fun `albums you're part-way through go on where they were`() {
        val r = rows(listOf(AlbumPlace("Gone", "Deleted", 1, 0, .5, 0), place("Copper Season", 1, .7)))[0]
        assertEquals("Continue listening", r.title); assertEquals("1 in progress", r.about); assertTrue(r.named)
        val t = r.tiles.single(); assertEquals("Copper Season", t.title); assertEquals("Odalys", t.about); assertEquals(.7f, t.part); assertEquals("Local", t.badge)
        t.play(); assertEquals("play Rust,Ember,Tin Roof,Low Tide from 1 at 4800", asked.last)
        t.queue!!(); assertEquals("queue Rust,Ember,Tin Roof,Low Tide", asked.last)
    }

    @Test fun `an album with a new name is found by its song, and shows once`() {
        val r = rows(listOf(place("Copper Season (Disc 1)", 1, .7), place("Copper Season", 0, .2)))[0]
        assertEquals(1, r.tiles.size); assertEquals(.7f, r.tiles[0].part)
        r.tiles[0].play(); assertTrue(asked.last.contains("from 1"))
    }

    @Test fun `a song that has left its album can't go on there`() {
        val moved = Shelf(Shelves.all.map { if (it.title == "Ember") it.copy(album = "Embers") else it })
        assertEquals("Recently added", rows(listOf(place("Copper Season", 1, .7)), shelf = moved)[0].title)
    }

    @Test fun `no more than four are in progress`() {
        val many = Shelf((1..6).map { Shelves.north.copy(id = it.toLong(), album = "Album $it", path = "/m/$it/a.mp3") })
        assertEquals("4 in progress", rows((1..6).map { AlbumPlace("Odalys", "Album $it", it.toLong(), 1, .5, 0) }, shelf = many)[0].about)
    }

    @Test fun `saved stations stand between the two and only play`() {
        val s = listOf(Station("Nada", "http://a", country = "India"), Station("Kiosk", "http://b", country = "Norway"))
        val r = rows(listOf(place("Copper Season", 1, .7)), s)
        assertEquals(listOf("Continue listening", "Radio", "Recently added"), r.map { it.title }); assertEquals("2 stations", r[1].about)
        assertEquals("Norway", r[1].tiles[1].about); assertEquals(null, r[1].tiles[1].queue)
        r[1].tiles[1].play(); assertEquals("listen Kiosk of 2", asked.last)
        assertEquals("1 station", rows(stations = s.take(1))[0].about)
        assertEquals("they're there without any music, too", listOf("Radio"), rows(stations = s, shelf = Shelves.empty).map { it.title })
    }

    /* Getting around */

    @Test fun `it stays within the rows`() {
        home.set(listOf(strip("One", "a", "b", "c", "d", named = true), strip("Two", "a", "b", "c", "d", "e"), strip("Three", "a", "b", named = true)))
        assertFalse(home.press(Pad.LEFT)); assertFalse(home.press(Pad.UP))
        right(5); assertEquals(0 to 3, at)
        home.press(Pad.DOWN); right(1); assertEquals(1 to 4, at)
        home.press(Pad.DOWN); assertEquals("the row is shorter", 2 to 1, at); assertFalse(home.press(Pad.DOWN))
        assertFalse(home.release(Pad.UP)); assertTrue(home.hold(Pad.UP)); assertEquals(1 to 1, at)
    }

    @Test fun `A plays, Y queues, and the hints say what there is`() {
        home.set(listOf(Strip("One", "", listOf(Tile("a", "", Art("a"), queue = { asked.done += "queue a" }) { asked.done += "play a" }, Tile("b", "", Art("b")) { asked.done += "play b" }), false)))
        assertEquals(listOf("A" to "Play", "Y" to "Add to queue", "L1/R1" to "Tabs"), home.hints)
        assertTrue(home.press(Pad.A)); assertEquals("play a", asked.last); assertTrue(home.press(Pad.Y)); assertEquals("queue a", asked.last)
        assertFalse(home.hold(Pad.A)); assertFalse(home.press(Pad.X)); assertEquals(2, asked.done.size)
        right(1); assertEquals(listOf("A" to "Play", "L1/R1" to "Tabs"), home.hints); assertFalse(home.press(Pad.Y))
    }

    @Test fun `a row moves sideways no further than it has to`() {
        home.set(listOf(strip("One", "a", "b", "c", "d", named = true), strip("Two", "a", "b")))
        right(2); assertEquals(0f, home.offset(0)); right(1); assertEquals(3 * 232 + 200 - (W - 64), home.offset(0), .01f); seen()
        assertTrue(home.moving(60)); assertFalse(home.moving(120))
        home.press(Pad.LEFT, Pad.LEFT); val was = home.offset(0)
        home.press(Pad.DOWN, Pad.UP); assertEquals("and stays there while you're elsewhere", was, home.offset(0))
        assertEquals("the column goes along", 0 to 1, at)
    }

    @Test fun `new music leaves the choice on the same album`() {
        home.set(listOf(strip("Recently added", "One", "Two", "Three"))); right(2)
        home.set(listOf(strip("Continue listening", "Two"), strip("Recently added", "New", "One", "Two", "Three"))); assertEquals(1 to 3, at); seen()
        home.set(listOf(strip("Recently added", "X", "Y"))); assertEquals("or as near as it can", 0 to 1, at); seen()
        home.set(listOf(strip("Recently added", *eight))); right(7); assertTrue(home.offset(0) > 0)
        home.set(listOf(strip("Recently added", "H", "Z"), strip("Continue listening", "A", "B"))); assertEquals(0 to 0, at); seen(); assertEquals(0f, home.offset(0))
    }

    @Test fun `an album that moves out of view is followed`() {
        home.set(listOf(strip("Recently added", *eight))); right(2)
        home.set(listOf(strip("Recently added", "X", "Y", "Z", "W", "V", "A", "B", "C"))); assertEquals(0 to 7, at); seen()
    }

    @Test fun `a row that got shorter isn't left scrolled past its end`() {
        home.set(listOf(strip("Continue listening", "X"), strip("Recently added", *eight))); home.press(Pad.DOWN); right(7); home.press(Pad.UP)
        home.set(listOf(strip("Continue listening", "X"), strip("Recently added", "A", "B"))); assertEquals(0f, home.offset(1))
    }

    @Test fun `rows with nothing in them are left out, and without any the card can be read again`() {
        assertFalse("before the music has been read", home.press(Pad.Y)); assertEquals(listOf("L1/R1" to "Tabs"), home.hints); assertEquals(600L, home.wakeAt(0))
        home.set(listOf(strip("Recently added"))); assertEquals(0, home.strips!!.size)
        assertEquals(listOf("Y" to "Rescan SD card", "L1/R1" to "Tabs"), home.hints); assertEquals(NEVER, home.wakeAt(0))
        assertFalse(home.press(Pad.A)); assertFalse(home.press(Pad.DOWN)); assertTrue(home.press(Pad.Y)); assertEquals("rescan", asked.last)
        home.set(listOf(strip("Recently added", "A"))); assertEquals(0 to 0, at); home.press(Pad.A); assertEquals("play A", asked.last)
    }
}
