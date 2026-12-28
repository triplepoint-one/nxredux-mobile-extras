package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.music.Station
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Radio tab, its pages and the search (internal/screens/radio). */
class RadioTabTest {
    private val asked = Asked()
    private val urls = ArrayList<String>()
    private val waiting = ArrayList<Runnable>()
    private var slow = false; private var down = false; private var online = true; private var clock = 0L; private var left = 0
    private fun station(n: String, country: String = "India") = Station(n, "http://$n", "news, hindi, talk", "MP3 · 128kbps", country)
    private val kept = object : Saved {
        override var list = listOf<Station>()
        override fun has(s: Station) = list.any { it.url == s.url }
        override fun toggle(s: Station): Boolean { val on = !has(s); list = if (on) listOf(s) + list else list.filter { it.url != s.url }; return on }
    }
    private val answers = HashMap<String, List<Station>>()
    private val browser = Stations({ if (slow) waiting += it else it.run() }, { it.run() }, {}, { clock },
        { urls += it; if (down) throw IOException(); answers[it] ?: listOf("Nada", "Kiosk", "Vividh").map(::station) },
        { urls += it; if (down) throw IOException(); if (it == Stations.COUNTRIES) listOf(Count("India", "IN", 1204), Count("Norway", "NO", 1)) else listOf(Count("jazz", "", 40)) })
    private val air = Air(asked, browser, kept, { online }, { left++ }) { asked.done += it }
    private fun tab() = RadioTab(air)
    private val END = listOf("L2/R2" to "Filter", "L1/R1" to "Tabs")
    private val saveHints = listOf("A" to "Play", "Y" to "Save", "X" to "Search")

    @Test fun `it opens on the saved stations, or on the most heard while there are none`() {
        val t = tab(); assertEquals(RadioTab.TOP, t.filter); assertEquals(listOf("0", "", "", ""), t.counts)
        assertEquals(listOf("Nada", "Kiosk", "Vividh"), t.list.rows.map { it.title }); assertEquals("India · MP3 128 kbps · news, hindi", t.list.rows[0].about)
        kept.list = listOf(station("Nada")); assertEquals(RadioTab.SAVED, tab().filter); assertEquals("1", tab().counts[0])
    }

    @Test fun `the filters don't go round, and nobody asks for a list that isn't shown`() {
        val t = tab(); t.list; assertEquals(listOf(Stations.TOP), urls)
        assertTrue(t.press(Pad.R2)); assertEquals(listOf("India" to "1,204 stations", "Norway" to "1 station"), t.list.rows.map { it.title to it.about }); assertEquals(listOf(Stations.TOP, Stations.COUNTRIES), urls)
        assertEquals(listOf("A" to "Open", "X" to "Search") + END, t.hints); assertFalse("a country can't be saved", t.press(Pad.Y))
        assertTrue(t.press(Pad.R2)); assertEquals("jazz", t.list.rows[0].title); assertFalse(t.press(Pad.R2))
        repeat(3) { assertTrue(t.press(Pad.L2)) }; assertEquals(RadioTab.SAVED, t.filter); assertFalse(t.press(Pad.L2)); assertFalse(t.hold(Pad.R2))
    }

    @Test fun `A plays the list from the chosen station on`() {
        val t = tab(); assertEquals(saveHints + END, t.hints)
        t.press(Pad.DOWN, Pad.A); assertEquals("listen Kiosk of 3", asked.last); assertFalse(t.hold(Pad.A)); assertEquals(1, asked.done.size)
    }

    @Test fun `Y saves a station and takes it out again`() {
        val t = tab(); t.press(Pad.DOWN, Pad.Y); assertEquals("Saved Kiosk", asked.last); assertEquals(listOf("Kiosk"), kept.list.map { it.name })
        assertEquals("1", t.counts[0]); assertEquals("Y" to "Remove", t.hints[1]); assertTrue(t.list.rows[1].trail > 0); assertEquals(0f, t.list.rows[0].trail)
        t.press(Pad.Y); assertEquals("Removed Kiosk", asked.last); assertEquals("Y" to "Save", t.hints[1]); assertEquals(0f, t.list.rows[1].trail)
        kept.list = listOf(station("Nada"), station("Kiosk"), station("Vividh")); t.press(Pad.L2, Pad.DOWN, Pad.Y)
        assertEquals(listOf("Nada", "Vividh"), t.list.rows.map { it.title }); assertEquals("Vividh takes its place", 1, t.list.grid.focus)
    }

    @Test fun `with nothing saved it says how`() {
        val t = tab(); t.press(Pad.L2); assertEquals("Press Y on a station to save it", t.note); assertEquals(listOf("X" to "Search") + END, t.hints)
        assertFalse(t.press(Pad.A)); assertFalse(t.press(Pad.Y)); assertFalse(t.press(Pad.DOWN))
        online = false; assertFalse("saved ones need no list from the internet", t.offline)
    }

    @Test fun `the choice stays on its station when the list changes`() {
        val t = tab(); t.press(Pad.DOWN); clock = 700_000; answers[Stations.TOP] = listOf("New", "Nada", "Kiosk").map(::station)
        assertEquals("the old list until there's another", 3, t.list.rows.size); assertEquals("Kiosk", t.list.chosen!!.name); assertEquals(2, t.list.grid.focus)
        clock = 1_400_000; answers[Stations.TOP] = listOf("New", "Old").map(::station); t.list; assertEquals(1, t.list.grid.focus)
    }

    @Test fun `it says when it's loading, and when Radio Browser doesn't answer`() {
        slow = true; down = true
        val t = tab(); assertEquals("Loading stations…", t.note); assertEquals(listOf("X" to "Search") + END, t.hints)
        waiting.single().run(); assertEquals("Couldn’t reach Radio Browser", t.note); assertEquals(listOf("X" to "Retry") + END, t.hints)
        down = false; assertTrue(t.press(Pad.X)); assertEquals("Loading stations…", t.note); waiting.last().run(); assertEquals(3, t.list.rows.size); assertEquals(0, asked.pages.size)
        answers[Stations.TOP] = emptyList(); slow = false; clock = 700_000; t.list; assertEquals("No stations here", t.note)
    }

    @Test fun `offline only the saved stations and the filters are left`() {
        online = false; val t = tab(); assertTrue(t.offline); assertEquals(END, t.hints); assertEquals("nobody asks", 0, urls.size)
        assertFalse(t.press(Pad.X)); assertFalse(t.press(Pad.A)); assertFalse(t.press(Pad.DOWN)); assertTrue(t.press(Pad.R2)); assertTrue(t.offline)
        online = true; assertEquals(2, t.list.rows.size)
    }

    @Test fun `a country opens on a page of its own`() {
        val t = tab(); t.press(Pad.R2, Pad.A)
        val p = asked.pages.single() as SortPage; assertEquals("India", p.title); assertEquals("3 stations", p.about); assertEquals(Stations.country("IN"), urls.last())
        assertEquals(saveHints + listOf("B" to "Back", "L1/R1" to "Tabs"), p.hints)
        p.press(Pad.DOWN, Pad.A); assertEquals("listen Kiosk of 3", asked.last); p.press(Pad.Y); assertEquals("Saved Kiosk", asked.last)
        p.press(Pad.X); assertTrue(asked.pages.last() is SearchPage); assertFalse(p.press(Pad.R2))
        t.press(Pad.R2, Pad.A); assertEquals(Stations.genre("jazz"), (asked.pages.last() as SortPage).let { it.list; urls.last() })
        slow = true; t.press(Pad.L2, Pad.DOWN, Pad.A); assertEquals("nothing is counted that isn't there yet", "", (asked.pages.last() as SortPage).about)
    }

    /* Searching */

    private val page = SearchPage(air)
    /** Types on the keyboard by going to each letter. */
    private fun type(s: String) = s.forEach { ch -> page.keys.go(ch); page.press(Pad.A, now = clock) }
    private fun settle() { clock += 300; page.look(clock) }

    @Test fun `A types, B deletes, X makes a space`() {
        assertFalse("no space at the start", page.press(Pad.X)); type("ka"); assertEquals("ka", page.query)
        page.press(Pad.X); assertFalse("nor two of them", page.press(Pad.X)); type("1"); assertEquals("ka 1", page.query)
        page.press(Pad.B, Pad.B); assertEquals("ka", page.query); assertTrue("holding it goes on", page.hold(Pad.B)); assertEquals("k", page.query)
        page.press(Pad.B); assertEquals("", page.query); assertEquals(0, left)
        assertFalse("but doesn't leave", page.hold(Pad.B)); assertEquals(0, left); page.press(Pad.B); assertEquals("B with nothing to delete does", 1, left)
        type("a".repeat(90)); assertEquals(80, page.query.length)
    }

    @Test fun `the keys at the bottom do the same`() {
        type("a"); page.keys.go(' '); page.press(Pad.A); type("b"); assertEquals("a b", page.query)
        page.keys.go('\b'); page.press(Pad.A); assertEquals("a ", page.query)
        page.keys.go('\n'); page.press(Pad.A); assertEquals("a", (asked.pages.single() as Results).query)
    }

    @Test fun `it searches when the typing stops for a moment`() {
        assertEquals("Type to search stations by name.", page.note)
        slow = true; type("jazz"); page.look(clock); assertEquals("not at every letter", 0, urls.size); assertEquals("Searching…", page.note); assertEquals(300L, page.wakeAt(clock))
        settle(); assertEquals(NEVER, page.wakeAt(clock)); assertEquals("Searching…", page.note)
        answers[Stations.search("jazz")] = (1..9).map { station("Jazz $it") }; waiting.single().run(); page.look(clock)
        assertEquals(listOf(Stations.search("jazz")), urls); assertEquals("the best five", 5, page.list.rows.size)
        answers[Stations.search("jazzx")] = emptyList(); type("x"); page.look(clock); assertEquals("they stay until there are others", 5, page.list.rows.size)
        settle(); waiting.last().run(); page.look(clock); assertEquals(0, page.list.rows.size); assertEquals("No stations found", page.note)
        repeat(5) { page.press(Pad.B, now = clock) }; page.look(clock); assertEquals("Type to search stations by name.", page.note)
    }

    @Test fun `a search that fails says so`() {
        down = true; type("a"); settle(); assertEquals("Couldn’t reach Radio Browser", page.note); assertEquals(0, page.list.rows.size)
    }

    @Test fun `right and Y lead to the results, left and B back`() {
        val typing = listOf("A" to "Type", "B" to "Delete", "X" to "Space"); val go = "Start" to "Search"
        assertEquals(typing + go, page.hints); assertFalse(page.press(Pad.Y))
        type("g"); settle(); assertEquals(typing + ("Y" to "To results") + go, page.hints)
        assertTrue("from the last key of a row", page.press(Pad.RIGHT)); assertTrue(page.onResults)
        assertEquals(listOf("A" to "Play", "Y" to "Save", "B" to "Keyboard", "L1/R1" to "Tabs"), page.hints)
        page.press(Pad.DOWN, Pad.A); assertEquals("listen Kiosk of 3", asked.last); page.press(Pad.Y); assertEquals("Saved Kiosk", asked.last); assertEquals("Y" to "Remove", page.hints[1])
        page.press(Pad.B); assertFalse(page.onResults); assertEquals("g", page.query)
        page.press(Pad.Y); assertTrue(page.onResults); page.press(Pad.LEFT); assertFalse(page.onResults)
        page.press(Pad.Y); online = false; page.look(clock); assertFalse("offline there are none", page.onResults); assertEquals(typing, page.hints); assertFalse(page.press(Pad.Y))
    }

    @Test fun `when the next search finds nothing, you're back on the keyboard`() {
        type("g"); settle(); answers[Stations.search("gx")] = emptyList(); type("x"); page.press(Pad.Y); assertTrue(page.onResults)
        settle(); assertEquals("No stations found", page.note); assertFalse(page.onResults); page.press(Pad.B); assertEquals("B deletes again", "g", page.query)
    }

    @Test fun `START searches instead of opening what plays, once there's something to search for`() {
        assertTrue(page.claims(Pad.B)); assertFalse(page.claims(Pad.START)); assertFalse(page.claims(Pad.SELECT))
        type("ab"); assertTrue(page.claims(Pad.START)); page.press(Pad.START); assertEquals("ab", (asked.pages.single() as Results).query)
        settle(); page.press(Pad.Y); assertFalse("from the results it opens what plays", page.claims(Pad.START)); page.press(Pad.B)
        online = false; assertFalse(page.claims(Pad.START))
    }

    @Test fun `the results have a page of their own`() {
        val r = Results(air, "kiosk"); assertEquals(3, r.list.rows.size); assertEquals(Stations.search("kiosk"), urls.last())
        assertEquals(listOf("A" to "Play", "Y" to "Save", "B" to "Edit search", "L1/R1" to "Tabs"), r.hints)
        assertFalse(r.press(Pad.X)); r.press(Pad.A); assertEquals("listen Nada of 3", asked.last)
        down = true; val none = Results(air, "nothing"); assertEquals("Couldn’t reach Radio Browser", none.note); assertEquals(listOf("X" to "Retry", "B" to "Edit search", "L1/R1" to "Tabs"), none.hints)
        down = false; answers[Stations.search("nothing")] = emptyList(); assertTrue(none.press(Pad.X)); assertEquals("No stations found", none.note); assertEquals(listOf("B" to "Edit search", "L1/R1" to "Tabs"), none.hints)
    }

    /* The keyboard */

    private val keys = Keys()
    private fun walk(vararg p: Pad) = p.map { keys.move(it, 0) }.last()

    @Test fun `the keyboard's edges`() {
        assertEquals('a', keys.press()); assertFalse(walk(Pad.LEFT)); assertFalse(walk(Pad.UP)); walk(Pad.RIGHT, Pad.DOWN); assertEquals('i', keys.press())
        repeat(5) { walk(Pad.RIGHT) }; assertEquals('n', keys.press()); assertFalse(walk(Pad.RIGHT))
    }

    @Test fun `from the last letters down to the wide keys and back up`() {
        val down = "9'-&.,!".map { ch -> keys.go(ch); walk(Pad.DOWN); keys.press() }
        assertEquals(listOf(' ', ' ', ' ', '\b', '\n', '\n', '\n'), down); assertFalse(walk(Pad.DOWN)); assertFalse(walk(Pad.RIGHT))
        assertEquals(listOf('\'', '&', ','), listOf(' ', '\b', '\n').map { ch -> keys.go(ch); walk(Pad.UP); keys.press() })
    }

    @Test fun `a long query shows its end`() {
        assertEquals("abc", tail("abc", 3f) { it.length.toFloat() }); assertEquals("…cd", tail("abcd", 3f) { it.length.toFloat() }); assertNull(null)
    }
}
