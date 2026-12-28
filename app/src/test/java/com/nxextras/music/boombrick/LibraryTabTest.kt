package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.music.Shelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Library tab and its pages (internal/screens/browse/browse_test.go). */
class LibraryTabTest {
    private val asked = Asked()
    private fun tab(s: Shelf? = Shelves.shelf) = LibraryTab(asked, 600).also { t -> s?.let(t::set) }
    private val ODALYS = "Halfway,Rust,Ember,Tin Roof,Low Tide"
    private val LISTS = listOf("L2/R2" to "Filter", "L1/R1" to "Tabs")

    @Test fun `the filters run from albums to genres and don't go round`() {
        val t = tab()
        assertEquals(listOf("Albums", "Artists", "Songs", "Genres"), t.names); assertEquals(listOf("3", "2", "6", "3"), t.counts)
        assertFalse(t.press(Pad.L2)); assertEquals(0, t.filter)
        assertTrue(t.press(Pad.R2)); assertTrue(t.press(Pad.R2)); assertTrue(t.press(Pad.R2)); assertEquals(3, t.filter)
        assertFalse(t.press(Pad.R2)); assertEquals(3, t.filter)
        assertTrue(t.press(Pad.L2)); assertEquals(2, t.filter)
        assertFalse("holding it doesn't run through them", t.hold(Pad.L2)); assertEquals(2, t.filter)
    }

    @Test fun `A opens an album, Y queues it, X does nothing`() {
        val t = tab()
        assertEquals(listOf("A" to "Open", "Y" to "Add to queue") + LISTS, t.hints)
        assertTrue(t.press(Pad.A)); assertEquals("Afterhours", (asked.pages.last() as AlbumPage).title)
        assertTrue(t.press(Pad.RIGHT)); assertTrue(t.press(Pad.Y)); assertEquals("queue Rust,Ember,Tin Roof,Low Tide", asked.last)
        assertFalse(t.press(Pad.X)); assertEquals(1, asked.done.size)
        assertFalse("only once per press", t.hold(Pad.A)); assertEquals(1, asked.pages.size)
    }

    @Test fun `A opens an artist, Y queues all their songs, X shuffles them`() {
        val t = tab(); t.press(Pad.R2, Pad.DOWN)
        assertEquals(listOf("A" to "Open", "X" to "Shuffle", "Y" to "Add to queue") + LISTS, t.hints)
        assertEquals("2 albums · 5 songs", t.row(1).about); assertEquals("Odalys", t.row(1).title); assertTrue(t.row(1).round)
        t.press(Pad.Y); assertEquals("queue $ODALYS", asked.last)
        assertTrue(t.press(Pad.X)); assertEquals("shuffle $ODALYS", asked.last)
        t.press(Pad.A); assertEquals("Odalys", (asked.pages.last() as ArtistPage).artist.name)
    }

    @Test fun `A on a song plays the whole list from there`() {
        val t = tab(); t.press(Pad.R2, Pad.R2, Pad.DOWN)
        assertEquals(listOf("A" to "Play", "Y" to "Add to queue") + LISTS, t.hints)
        assertEquals("Blue Kiosk", t.row(0).title); assertEquals("Kenji Arata · Afterhours", t.row(0).about); assertEquals("3:20", t.row(0).time)
        t.press(Pad.A); assertEquals("play Blue Kiosk,Ember,Halfway,Low Tide,Rust,Tin Roof from 1", asked.last)
        t.press(Pad.Y); assertEquals("queue Ember", asked.last)
        assertFalse(t.press(Pad.X))
    }

    @Test fun `genres open like an album`() {
        val t = tab(); t.press(Pad.R2, Pad.R2, Pad.R2, Pad.DOWN, Pad.DOWN)
        assertEquals("Rock", t.row(2).title); assertEquals("3 songs · 11 min", t.row(2).about)
        t.press(Pad.X); assertTrue(asked.last.startsWith("shuffle "))
        t.press(Pad.A); assertEquals("Rock", (asked.pages.last() as AlbumPage).title)
    }

    @Test fun `without tagged genres there's no filter for them`() {
        val t = tab(Shelves.untagged); assertEquals(listOf("Albums", "Artists", "Songs"), t.names)
        t.press(Pad.R2, Pad.R2); assertFalse(t.press(Pad.R2))
        t.set(Shelves.shelf); assertTrue(t.press(Pad.R2)); assertEquals(3, t.filter)
        t.set(Shelves.untagged); assertEquals("the songs take their place", 2, t.filter)
    }

    @Test fun `new music leaves the choice where it was`() {
        val t = tab(); t.press(Pad.RIGHT, Pad.RIGHT)                                            // Northbound
        t.press(Pad.R2, Pad.DOWN, Pad.R2, Pad.DOWN, Pad.R2, Pad.DOWN)                           // Odalys, Ember, Jazz
        t.set(Shelf(Shelves.all + Shelves.aa))
        assertEquals("Jazz", t.row(t.grid.focus).title)
        t.press(Pad.L2); assertEquals("Ember", t.row(t.grid.focus).title)
        t.press(Pad.L2); assertEquals("Odalys", t.row(t.grid.focus).title)
        t.press(Pad.L2); t.press(Pad.A); assertEquals("Northbound", (asked.pages.last() as AlbumPage).title)
        t.set(Shelf(Shelves.copper)); assertEquals("and stays on the list", 0, t.grid.focus)
    }

    @Test fun `an empty library offers to look again`() {
        val t = tab(Shelves.empty)
        assertEquals(listOf("Y" to "Rescan SD card", "L1/R1" to "Tabs"), t.hints)
        assertFalse(t.press(Pad.A)); assertFalse(t.press(Pad.R2)); assertTrue(t.press(Pad.Y)); assertEquals("rescan", asked.last)
    }

    @Test fun `before the music has been read nothing can be done`() {
        val t = tab(null)
        assertEquals(listOf("L1/R1" to "Tabs"), t.hints)
        assertFalse(t.press(Pad.Y)); assertFalse(t.press(Pad.A)); assertFalse(t.press(Pad.R2)); assertEquals(0, asked.done.size)
        assertEquals("and after a moment it says why", 600L, t.wakeAt(100)); assertEquals(NEVER, t.wakeAt(700))
        t.set(Shelves.shelf); assertEquals(4, t.hints.size); assertEquals(NEVER, t.wakeAt(100))
    }

    /* An album's page */

    private val album = AlbumPage(asked, Shelves.shelf.album("Odalys", "Copper Season")!!)

    @Test fun `an album starts on Play`() {
        assertEquals("Copper Season", album.title); assertEquals("Odalys · 2019", album.who); assertEquals("4 songs · 13 min", album.length)
        assertEquals("1", album.rows[0].number); assertEquals("Rust", album.rows[0].title); assertEquals("", album.rows[0].about); assertEquals("3:20", album.rows[0].time)
        assertEquals(listOf("A" to "Play", "Y" to "Add to queue", "B" to "Back", "L1/R1" to "Tabs"), album.hints)
        album.press(Pad.A); assertEquals("play Rust,Ember,Tin Roof,Low Tide from 0", asked.last)
        assertEquals("a year nobody knows isn't shown", "Kenji Arata", AlbumPage(asked, Shelves.shelf.album("Kenji Arata", "Afterhours")!!).who)
    }

    @Test fun `right leads to Shuffle and on to the songs, left back`() {
        assertFalse(album.press(Pad.LEFT)); assertFalse(album.press(Pad.DOWN))
        assertTrue(album.press(Pad.RIGHT)); assertEquals("A" to "Shuffle", album.hints[0])
        album.press(Pad.A); assertEquals("shuffle Rust,Ember,Tin Roof,Low Tide", asked.last)
        album.press(Pad.Y); assertEquals("queue Rust,Ember,Tin Roof,Low Tide", asked.last)
        assertTrue(album.press(Pad.RIGHT)); assertEquals("A" to "Play", album.hints[0])
        assertTrue(album.press(Pad.DOWN)); album.press(Pad.A); assertEquals("play Rust,Ember,Tin Roof,Low Tide from 1", asked.last)
        album.press(Pad.Y); assertEquals("queue Ember", asked.last)
        assertFalse(album.press(Pad.RIGHT)); assertTrue(album.press(Pad.LEFT)); assertEquals("back on Shuffle", "A" to "Shuffle", album.hints[0])
        assertTrue(album.press(Pad.LEFT)); assertEquals("A" to "Play", album.hints[0])
    }

    @Test fun `what's held plays only once, but runs down the list`() {
        assertFalse(album.hold(Pad.A)); assertFalse(album.hold(Pad.Y)); assertFalse(album.release(Pad.A)); assertEquals(0, asked.done.size)
        album.press(Pad.RIGHT, Pad.RIGHT); assertTrue(album.hold(Pad.DOWN)); assertTrue(album.hold(Pad.DOWN)); album.press(Pad.Y); assertEquals("queue Tin Roof", asked.last)
    }

    @Test fun `a genre's page names each song's artist`() {
        val g = AlbumPage(asked, Shelves.shelf.genres.last())
        assertEquals("Rock", g.title); assertEquals("2 artists", g.who); assertEquals("3 songs · 11 min", g.length)
        assertEquals(setOf("Odalys", "Kenji Arata"), g.rows.map { it.about }.toSet())
        assertEquals("1 artist", AlbumPage(asked, Shelves.shelf.genres.first { it.name == "Jazz" }).who)
    }

    /* An artist's page */

    @Test fun `an artist's albums stand from the oldest on`() {
        val p = ArtistPage(asked, Shelves.shelf.artists[1])
        assertEquals("2 albums · 5 songs", p.about); assertEquals(listOf("Northbound" to "2016", "Copper Season" to "2019"), p.cards.map { it.title to it.about })
        assertEquals("without a year it says how many songs", "1 song", ArtistPage(asked, Shelves.shelf.artists[0]).cards[0].about)
        assertEquals(listOf("A" to "Open", "X" to "Shuffle all", "Y" to "Add to queue", "B" to "Back", "L1/R1" to "Tabs"), p.hints)
        p.press(Pad.RIGHT, Pad.Y); assertEquals("queue Rust,Ember,Tin Roof,Low Tide", asked.last)
        assertTrue(p.press(Pad.X)); assertEquals("shuffle $ODALYS", asked.last); assertFalse(p.hold(Pad.X))
        p.press(Pad.A); assertEquals("Copper Season", (asked.pages.last() as AlbumPage).title)
    }
}
