package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Movement and lists, with the cases of Boombrick's own tests (internal/ui/anim, internal/ui/views). */
class MotionTest {
    @Test fun `it eases to its target and rests there`() {
        val m = Motion(); assertTrue(m.done(0)); assertEquals(0f, m.at(0), 0f)
        m.to(10f, 1000, 100)
        assertEquals(0f, m.at(1000), 0f); assertEquals("fast first", 8.75f, m.at(1050), .001f); assertEquals(10f, m.at(1100), 0f)
        assertFalse(m.done(1099)); assertTrue(m.done(1100)); assertEquals(0f, m.at(900), 0f)
        m.to(10f, 5000, 100); assertTrue("already there", m.done(5000))
    }
    @Test fun `a change of mind goes on from where it is`() {
        val m = Motion(); m.to(10f, 0, 100); m.to(0f, 50, 100)
        assertEquals(8.75f, m.at(50), .001f); assertEquals(0f, m.at(150), 0f)
        m.set(5f); assertEquals(5f, m.at(150), 0f); m.to(6f, 200, 100); m.shift(10f); assertEquals(15f, m.at(200), 0f); assertEquals(16f, m.at(300), 0f); assertEquals(16f, m.target, 0f)
    }
    @Test fun `slow at both ends`() {
        assertEquals(.5f, inOut(.5f), .001f); assertEquals(.0625f, inOut(.25f), .001f); assertEquals(1f, inOut(1f), 0f)
    }
}

class GridTest {
    private fun grid(n: Int) = Grid(cols = 3, cellW = 100f, cellH = 100f, gapX = 10f, gapY = 10f, pad = 5f, viewH = 250f).also { it.setCount(n) }

    @Test fun `the pad moves through rows and columns`() {
        val g = grid(8)         // 0 1 2 / 3 4 5 / 6 7
        for ((p, ok, at) in listOf(Triple(Pad.LEFT, false, 0), Triple(Pad.UP, false, 0), Triple(Pad.RIGHT, true, 1), Triple(Pad.RIGHT, true, 2), Triple(Pad.RIGHT, false, 2),
            Triple(Pad.DOWN, true, 5), Triple(Pad.DOWN, true, 7), Triple(Pad.DOWN, false, 7), Triple(Pad.UP, true, 4), Triple(Pad.LEFT, true, 3), Triple(Pad.A, false, 3))) {
            assertEquals("$p", ok, g.move(p, 0)); assertEquals("$p", at, g.focus)
        }
    }
    @Test fun `it scrolls no further than it has to`() {
        val g = grid(30)
        g.setFocus(9, 0); assertEquals(3 * 110 + 100 + 10 - 250f, g.scrollTo, 0f)
        g.setFocus(0, 0); assertEquals(0f, g.scrollTo, 0f)
        assertTrue(g.moving(60)); assertFalse(g.moving(120))
    }
    @Test fun `only what shows is drawn, the focused one last`() {
        val g = grid(30); g.setFocus(4, 0)
        val drawn = ArrayList<Int>(); val strength = HashMap<Int, Float>()
        g.draw(120, 0f, 0f) { i, _, _, k -> drawn += i; strength[i] = k }
        assertEquals(4, drawn.last()); assertTrue(drawn.all { it <= 11 }); assertEquals(1f, strength[4]!!, 0f); assertEquals(0f, strength[0]!!, 0f)
        g.setActive(false, 200); g.draw(400, 0f, 0f) { i, _, _, k -> strength[i] = k }; assertEquals("focus is elsewhere", 0f, strength[4]!!, 0f)
    }
    @Test fun `a shorter list keeps the focus inside`() {
        val g = grid(10); g.setFocus(9, 0); g.setCount(4); assertEquals(3, g.focus)
        g.setCount(0); assertEquals(0, g.focus); assertFalse(g.move(Pad.DOWN, 0)); g.draw(0, 0f, 0f) { _, _, _, _ -> throw AssertionError("nothing to draw") }
    }
    @Test fun `it scrolls back when there turns out to be more room`() {
        val g = Grid(cols = 3, cellW = 100f, cellH = 100f, gapX = 10f, gapY = 10f, pad = 5f, viewH = 0f).also { it.setCount(9, 8) }
        g.viewH = 250f; assertEquals("the last row is at the bottom", 80f, g.scrollTo, 0f)
        g.viewH = 400f; assertEquals("everything fits", 0f, g.scrollTo, 0f)
    }
    @Test fun `new rows above don't move the focused one on screen`() {
        val g = Grid(cols = 1, cellW = 100f, cellH = 80f, pad = 10f, viewH = 300f); g.setCount(20)
        repeat(6) { g.move(Pad.DOWN, 0) }
        var before = 0f; g.draw(1000, 0f, 0f) { i, _, y, _ -> if (i == 6) before = y }
        g.setCount(25, 9); assertEquals(9, g.focus)
        g.draw(1000, 0f, 0f) { i, _, y, k -> if (i == 9) { assertEquals(before, y, 0f); assertEquals(1f, k, 0f) } }
        g.setFocus(10, 1000); g.setCount(26, 11)
        g.draw(1060, 0f, 0f) { i, _, _, k -> if (i == 11) assertEquals("and what's half way in stays half way in", .875f, k, .001f) }
        val end = Grid(cols = 3, cellW = 100f, cellH = 100f, pad = 0f, viewH = 300f); end.setCount(9); end.setCount(4, 7)
        assertEquals(3, end.focus); assertEquals(0f, end.scrollTo, 0f)
    }
}
