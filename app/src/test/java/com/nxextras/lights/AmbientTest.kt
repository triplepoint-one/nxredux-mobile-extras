package com.nxextras.lights

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbientTest {
    private val w = 64
    private val h = 48
    private fun picture(at: (Int, Int) -> Int) = IntArray(w * h) { 0xFF000000.toInt() or at(it % w, it / w) }
    private fun r(c: Int) = c shr 16 and 255
    private fun g(c: Int) = c shr 8 and 255
    private fun b(c: Int) = c and 255

    @Test fun eachSideGoesByItsOwnHalf() {
        val p = picture { x, _ -> if (x < w / 2) 0xD02010 else 0x1030D0 }
        val left = colourOf(p, w, h, 0f, .5f); val right = colourOf(p, w, h, .5f, 1f)
        assertTrue("left is red: %06X".format(left), r(left) > 180 && g(left) < 60 && b(left) < 60)
        assertTrue("right is blue: %06X".format(right), b(right) > 180 && r(right) < 60)
    }

    @Test fun aBlackPictureIsDarkAndNoCrash() {
        assertEquals(0, colourOf(picture { _, _ -> 0 }, w, h, 0f, 1f))
        assertEquals("nothing to look at", 0, colourOf(IntArray(0), 0, 0, 0f, 1f))
    }

    @Test fun colourBeatsGrey() {
        val p = picture { x, y -> if (x in 20..30 && y in 10..30) 0x00C040 else 0x808080 }
        val c = colourOf(p, w, h, 0f, 1f)
        assertTrue("green wins: %06X".format(c), g(c) > r(c) + 60 && g(c) > b(c) + 40)
    }

    @Test fun aGreyPictureStaysWhite() {
        val c = colourOf(picture { _, _ -> 0xB0B0B0 }, w, h, 0f, 1f)
        assertTrue("%06X".format(c), r(c) == g(c) && g(c) == b(c) && r(c) > 60)
    }

    @Test fun aDarkSceneGivesDimmerLights() {
        val bright = colourOf(picture { _, _ -> 0xF02020 }, w, h, 0f, 1f)
        val dim = colourOf(picture { _, _ -> 0x300606 }, w, h, 0f, 1f)
        assertTrue("%06X %06X".format(bright, dim), r(dim) in 20..(r(bright) / 2))
    }

    @Test fun changesComeSoftly() {
        assertEquals(0x800000, ease(0x000000, 0xFF0000, .5f) and 0xFF0000)
        assertEquals(0x112233, ease(0x112233, 0x112233, .3f))
        assertEquals(0xFFFFFF, ease(0, 0xFFFFFF, 1f))
        var c = 0
        repeat(40) { c = ease(c, 0x0A0B0C, .5f) }
        assertEquals("it does arrive", 0x0A0B0C, c)
    }
}
