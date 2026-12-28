package com.nxextras.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sleep timer: it fades out over ten seconds, then pauses (internal/player/sleep.go). */
class SleepTimerTest {
    private class Deck : SleepDeck {
        override var playing = true
        override var live = false
        override var leftMs = 200_000L
        override var lastOfAlbum = false
        var volume = 1f; var held = false; var cued = 0
        override fun volume(v: Float) { volume = v }
        override fun pause() { playing = false }
        override fun holdAtEnd(on: Boolean) { held = on }
        override fun cueNext() { cued++ }
    }

    private val deck = Deck()
    private var now = 1_000_000L
    private val timer = SleepTimer(deck) { now }
    /** Lets time go by, asking the timer as often as it wants to be asked. */
    private fun pass(ms: Long) {
        val end = now + ms
        while (now < end) {
            val step = timer.tick().coerceIn(1, end - now)
            now += step
            if (deck.playing) deck.leftMs -= step
        }
        timer.tick()
    }

    @Test fun `minutes run out in a fade, then the music pauses at its old volume`() {
        timer.set(Sleep.MIN15)
        assertEquals(15 * 60_000L, timer.leftMs)
        pass(15 * 60_000L - 10_001)
        assertEquals(Sleep.MIN15, timer.mode); assertEquals(1f, deck.volume)
        pass(5_001)
        assertEquals("spent once the fade is on", Sleep.OFF, timer.mode)
        assertEquals("it falls slowly first, then quickly", .25f, deck.volume, .02f); assertTrue(deck.playing)
        pass(5_001)
        assertFalse(deck.playing); assertEquals(1f, deck.volume)
    }

    @Test fun `a button during the fade plays on`() {
        timer.set(Sleep.MIN30)
        pass(30 * 60_000L - 4_000)
        assertTrue(deck.volume < .25f)
        assertTrue("it was for the timer", timer.act())
        assertEquals(1f, deck.volume)
        pass(60_000)
        assertTrue(deck.playing); assertEquals(1f, deck.volume)
        assertFalse("nothing to stop now", timer.act())
    }

    @Test fun `set again it starts again, and off is off`() {
        timer.set(Sleep.MIN15); pass(10 * 60_000L)
        timer.set(Sleep.MIN60); assertEquals(60 * 60_000L, timer.leftMs)
        pass(20 * 60_000L); assertTrue(deck.playing)
        timer.set(Sleep.OFF); pass(60 * 60_000L)
        assertTrue(deck.playing); assertEquals(0, timer.leftMs)
    }

    @Test fun `with nothing playing there is nothing to stop`() {
        deck.playing = false
        timer.set(Sleep.MIN15); pass(16 * 60_000L)
        assertEquals(Sleep.OFF, timer.mode); assertEquals(1f, deck.volume)
        deck.playing = true; pass(60_000)
        assertTrue(deck.playing)
    }

    @Test fun `end of track fades this one out and waits on the next`() {
        timer.set(Sleep.SONG)
        pass(100_000); assertTrue("it must not run on", deck.held); assertEquals(1f, deck.volume)
        pass(95_000); assertEquals("it falls slowly first, then quickly", .25f, deck.volume, .02f)
        deck.playing = false; timer.songEnded()
        assertEquals(1, deck.cued); assertEquals(Sleep.OFF, timer.mode)
        assertEquals(1f, deck.volume); assertFalse(deck.held)
    }

    @Test fun `end of album lets the album play on until its last song`() {
        timer.set(Sleep.ALBUM)
        pass(195_000); assertFalse(deck.held); assertEquals(1f, deck.volume)
        deck.leftMs = 100_000; deck.lastOfAlbum = true
        pass(95_000); assertTrue(deck.held); assertEquals("it falls slowly first, then quickly", .25f, deck.volume, .02f)
        deck.lastOfAlbum = false                    // another song of this album was added
        pass(100); assertFalse(deck.held); assertEquals(1f, deck.volume)
    }

    @Test fun `play during the fade at the end turns the timer off`() {
        timer.set(Sleep.SONG)
        assertFalse("not fading yet", timer.act()); assertEquals(Sleep.SONG, timer.mode)
        pass(195_000)
        assertTrue(timer.act())
        assertEquals(Sleep.OFF, timer.mode); assertEquals(1f, deck.volume); assertFalse(deck.held)
    }

    @Test fun `a station has no end to wait for`() {
        deck.live = true
        timer.set(Sleep.SONG); assertEquals(Sleep.OFF, timer.mode)
        timer.set(Sleep.MIN15); assertEquals(Sleep.MIN15, timer.mode)
        assertFalse(timer.stationStarted()); assertEquals(Sleep.MIN15, timer.mode)
        deck.live = false; timer.set(Sleep.ALBUM); deck.live = true
        assertTrue("worth a word on screen", timer.stationStarted()); assertEquals(Sleep.OFF, timer.mode)
        assertFalse(deck.held)
    }

    @Test fun `paused by hand during the fade, the volume is back for next time`() {
        timer.set(Sleep.MIN15); pass(15 * 60_000L - 3_000)
        deck.playing = false
        pass(100)
        assertEquals(1f, deck.volume)
        deck.playing = true; pass(20_000); assertTrue(deck.playing)
    }

    @Test fun `with no timer set there is nothing to ask for`() {
        assertTrue(timer.tick() >= 1000)
        timer.set(Sleep.MIN15); assertTrue(timer.tick() <= 1000)
    }
}
