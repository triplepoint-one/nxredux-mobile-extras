package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rewind and fast-forward with L2 and R2 (internal/screens/seek_test.go). */
class ScrubTest {
    private var song: Any? = "a"; private var length = 3_600_000L; private var at = 93_000L
    private val seeks = ArrayList<Long>()
    private var held = true
    private val s = Scrub(song = { song }, position = { at }, length = { length }, seek = { seeks += it; at = it }, held = { held })
    private fun press(p: Pad, now: Long) = s.onPad(PadEvent(p, true, false, 0), now)
    private fun letGo(p: Pad, now: Long) = s.onPad(PadEvent(p, false, false, 0), now)

    @Test fun `a tap jumps ten seconds at once`() {
        length = 222_000
        assertTrue(press(Pad.R2, 0)); letGo(Pad.R2, 100); press(Pad.L2, 1000); letGo(Pad.L2, 1100)
        assertEquals(listOf(103_000L, 93_000L), seeks)
        at = 4000; press(Pad.L2, 2000); assertEquals(0L, seeks.last()); letGo(Pad.L2, 2050)
        at = 220_000; press(Pad.R2, 3000); assertEquals("not past the end", 222_000L, seeks.last())
    }
    @Test fun `held it runs on and seeks once, when let go`() {
        press(Pad.R2, 0)
        assertEquals("not yet", 95_000L, s.shown(95_000, 300)); assertTrue(s.active)
        assertEquals(123_000L, s.shown(0, 1400)); assertEquals(143_000L, s.shown(0, 2400)); assertEquals("faster after two seconds", 203_000L, s.shown(0, 3400))
        assertTrue("held down it repeats, which means nothing here", s.onPad(PadEvent(Pad.R2, true, true, 900), 3400))
        assertEquals(listOf(103_000L), seeks)
        letGo(Pad.R2, 3400); assertEquals(listOf(103_000L, 203_000L), seeks); assertFalse(s.active); assertEquals(7L, s.shown(7, 4000))
    }
    @Test fun `it stops at both ends`() {
        length = 222_000
        press(Pad.R2, 0); assertEquals(222_000L, s.shown(0, 60_000)); letGo(Pad.R2, 60_000)
        press(Pad.L2, 120_000); assertEquals(0L, s.shown(9, 180_000))
    }
    @Test fun `without a length a tap still seeks`() {
        length = 0; press(Pad.R2, 0); assertFalse(s.active); assertEquals(5L, s.shown(5, 5000)); letGo(Pad.R2, 5000); assertEquals(1, seeks.size)
    }
    @Test fun `with nothing to seek in the buttons do nothing`() {
        song = null
        assertFalse(press(Pad.R2, 0)); assertFalse(letGo(Pad.R2, 10)); assertFalse(press(Pad.L1, 20)); assertTrue(seeks.isEmpty())
    }
    @Test fun `it's dropped when the button is let go elsewhere or the song changes`() {
        press(Pad.R2, 0); held = false; assertEquals(5L, s.shown(5, 3000)); assertFalse(s.active)
        held = true; press(Pad.R2, 5000); song = "b"; assertEquals(5L, s.shown(5, 8000)); letGo(Pad.R2, 8000); assertEquals(2, seeks.size)
        press(Pad.R2, 9000); song = "c"; letGo(Pad.R2, 12_000); assertEquals("nobody looked in between", 3, seeks.size)
    }
}
