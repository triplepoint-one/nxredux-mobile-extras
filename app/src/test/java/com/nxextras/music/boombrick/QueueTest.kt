package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.music.Deck
import com.nxextras.music.DeckTest
import com.nxextras.music.Station
import com.nxextras.music.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The queue's page (internal/screens/queue/queue_test.go). */
class QueueTest {
    private val reel = DeckTest.Fake()
    private val deck = Deck(reel, { 0L }, { true }, {})
    private fun what(i: Int): Now {
        val s = reel.items[i]
        return if (reel.live(i)) Now(station = Station(s.drop(1), "http://$s", country = "India"))
        else Now(Track(1, "/m/$s.flac", s.substringAfter('/'), "Odalys", "Rust", 1, "Odalys", 1, 1, 2020, 231_000, 1, "", 0), length = 231_000)
    }
    private val page = Queue({ deck }, { reel }, ::what) { if (reel.count == 0) Now() else what(reel.at) }
    private fun press(vararg p: Pad) = p.map { page.onPad(PadEvent(it, true, false, 0), 0) }.last()
    private val next get() = page.rows.map { it.title }
    private fun play(at: Int = 0) = deck.play(listOf("Rust/1", "Rust/2", "Rust/3", "Rust/4", "Rust/5"), at)

    @Test fun `it lists what follows, numbered`() {
        play(1)
        assertEquals(listOf("3", "4", "5"), next); assertEquals(listOf("1", "2", "3"), page.rows.map { it.number })
        assertEquals("3:51", page.rows[0].time); assertEquals("Odalys", page.rows[0].about)
        assertEquals("5 tracks · 19 min", page.about)
        assertEquals(listOf("A" to "Play now", "X" to "Move", "Y" to "Remove", "B" to "Back"), page.hints)
    }

    @Test fun `mixed songs are listed as they play`() {
        play(); reel.own = intArrayOf(0, 4, 2, 1, 3); reel.version++
        assertEquals(listOf("5", "3", "2", "4"), next)
        press(Pad.DOWN, Pad.A); assertEquals(2, reel.at); assertEquals(listOf("2", "4"), next)
    }

    @Test fun `A plays a song and what follows it is listed from the top`() {
        play(); press(Pad.DOWN, Pad.DOWN); assertEquals(2, page.focus)
        assertFalse("once per press", page.onPad(PadEvent(Pad.A, true, true, 500), 0)); assertEquals(0, reel.at)
        press(Pad.A); assertEquals(3, reel.at); assertEquals(listOf("5"), next); assertEquals(0, page.focus)
    }

    @Test fun `Y takes a song out`() {
        play(); press(Pad.DOWN, Pad.Y); assertEquals(listOf("2", "4", "5"), next); assertEquals(1, page.focus); assertEquals(4, reel.count)
        press(Pad.DOWN, Pad.Y); assertEquals("the choice stays on the list", 1, page.focus)
    }

    @Test fun `X lifts a song, A drops it somewhere else`() {
        play(); press(Pad.X)
        assertEquals(listOf("A" to "Drop here", UPDOWN to "Move", "B" to "Cancel"), page.hints)
        assertFalse(press(Pad.UP)); press(Pad.DOWN, Pad.DOWN)
        assertEquals("the page shows it", listOf("3", "4", "2", "5"), next); assertEquals("the queue waits", "Rust/2", reel.items[1]); assertEquals(2, page.focus)
        assertFalse("nothing else works meanwhile", press(Pad.Y))
        press(Pad.A)
        assertEquals(listOf("Rust/1", "Rust/3", "Rust/4", "Rust/2", "Rust/5"), reel.items); assertEquals(listOf("3", "4", "2", "5"), next); assertEquals(2, page.focus)
    }

    @Test fun `B puts a lifted song back, and so does opening the page again`() {
        play(); press(Pad.DOWN, Pad.X, Pad.DOWN)
        assertTrue(page.back()); assertEquals(listOf("2", "3", "4", "5"), next); assertEquals(1, page.focus)
        assertFalse("then B closes the page", page.back())
        press(Pad.X, Pad.DOWN); page.opened(); assertEquals(listOf("2", "3", "4", "5"), next); assertEquals(1, page.focus)
    }

    @Test fun `a queue that changes meanwhile keeps the lifted one from being dropped in the wrong place`() {
        play(); press(Pad.X, Pad.DOWN); deck.remove(4); reel.version++
        press(Pad.A); assertEquals(listOf("2", "3", "4"), next)
    }
    @Test fun `a lifted song goes no further than the ends`() {
        play(); assertFalse(press(Pad.X, Pad.UP)); assertTrue(press(Pad.DOWN, Pad.DOWN, Pad.DOWN)); assertFalse(press(Pad.DOWN)); press(Pad.A); assertEquals(listOf("3", "4", "5", "2"), next)
    }
    @Test fun `a song that begins meanwhile keeps the lifted one from being dropped in the wrong place`() {
        play(); press(Pad.X, Pad.DOWN); reel.at = 1
        assertEquals("the page keeps its own order", listOf("3", "2", "4", "5"), next)
        press(Pad.A); assertEquals(listOf("Rust/1", "Rust/2", "Rust/3", "Rust/4", "Rust/5"), reel.items); assertEquals(listOf("3", "4", "5"), next)
    }

    @Test fun `the choice stays on its song as the queue goes on`() {
        play(); press(Pad.DOWN, Pad.DOWN); reel.at = 1
        assertEquals(listOf("3", "4", "5"), next); assertEquals("still 4", 1, page.focus)
        reel.at = 4; assertEquals(emptyList<String>(), next); assertEquals(0, page.focus)
        reel.at = 3; assertEquals(0, page.focus)
    }

    @Test fun `stations have no length`() {
        deck.play(listOf("~Nada", "~Kiosk"), 0)
        assertEquals("Live", page.rows[0].time); assertEquals("India", page.rows[0].about); assertEquals("2 tracks", page.about)
    }

    @Test fun `with nothing to follow there's only the way back`() {
        assertEquals(listOf("B" to "Back"), page.hints); assertFalse(press(Pad.A)); assertFalse(press(Pad.X))
        play(4); assertEquals(listOf("B" to "Back"), page.hints); assertEquals("5 tracks · 19 min", page.about)
    }
}
