package com.nxextras.music.boombrick

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The colours, with the reference values of Boombrick's own tests (internal/theme/color_test.go). */
class ThemeTest {
    private fun rgb(r: Int, g: Int, b: Int) = (255 shl 24) or (r shl 16) or (g shl 8) or b
    private fun near(what: String, want: Int, got: Int) {
        for (s in listOf(24, 16, 8, 0)) assertTrue("$what: ${want.toUInt().toString(16)} is ${got.toUInt().toString(16)}", abs((want shr s and 255) - (got shr s and 255)) <= 1)
    }
    private fun picture(vararg part: Pair<Int, Double>) = IntArray(48 * 48).also { px ->
        var i = 0; for ((c, share) in part) { val n = (share * px.size).toInt(); repeat(n) { if (i < px.size) px[i++] = c } }
        while (i < px.size) px[i++] = part.last().first
    }

    @Test fun `into Oklab and back`() {
        for ((c, want) in listOf(rgb(255, 0, 0) to Triple(.62796, .25768, 29.2339), rgb(0, 0, 255) to Triple(.45201, .31321, 264.052), rgb(0xe1, 0xad, 0x66) to Triple(.78076, .10760, 73.7245))) {
            val o = Oklab.of(c)
            assertEquals(want.first, o.l, 1e-4); assertEquals(want.second, o.chroma, 1e-4); assertEquals(want.third, o.hue, .01)
            near("back again", c, o.argb())
        }
        assertEquals(.59987, Oklab.of(rgb(128, 128, 128)).l, 1e-4); assertEquals(0.0, Oklab.of(rgb(128, 128, 128)).chroma, 1e-4)
        near("salmon", rgb(255, 161, 137), oklch(.80, .12, 35.0).argb())
        near("its glow", rgb(94, 35, 20), oklch(.34, .09, 35.0).argb())
        near("blue", rgb(152, 188, 255), oklch(.80, .12, 265.0).argb())
        near("warm dark", rgb(58, 43, 22), oklch(.30, .04, 75.0).argb())
        assertEquals("14 percent", 36, oklch(.8, .1, 0.0).argb(.14) ushr 24)
    }

    @Test fun `an accent is never too pale and never too loud`() {
        near("colour", rgb(255, 161, 137), Accent.of(35.0, .12).color); near("glow", rgb(94, 35, 20), Accent.of(35.0, .12).glow)
        near("a pale cover still gives a colour", rgb(225, 177, 164), Accent.of(35.0, .03).color)
        near("a loud one is held back", oklch(.80, .14, 35.0).argb(), Accent.of(35.0, .3).color)
        assertEquals(0xffe1ad66.toInt(), Accent.GOLD.color); assertEquals(36, Accent.GOLD.tint ushr 24)
    }

    @Test fun `the main colour of a cover`() {
        val blue = rgb(0, 0, 255); val red = rgb(255, 0, 0); val grey = rgb(128, 128, 128)
        fun hue(px: IntArray) = Accent.main(px)
        assertEquals(264.05, hue(picture(blue to 1.0))!!.first, .1); assertEquals(.31321, hue(picture(blue to 1.0))!!.second, 1e-3)
        assertNull("grey has none", hue(picture(grey to 1.0)))
        assertEquals("the larger part wins", 264.05, hue(picture(blue to .7, red to .3))!!.first, .1)
        assertNull("a red dot on grey doesn't count", hue(picture(red to .02, grey to .98)))
        assertNull("what you can see through doesn't count", hue(picture((blue and 0xffffff) to 1.0)))
        assertEquals("a hue around zero isn't split", 0.0, hue(picture(oklch(.6, .2, 357.0).argb() to .5, oklch(.6, .2, 3.0).argb() to .5))!!.first.let { if (it > 180) it - 360 else it }, 2.0)
    }

    @Test fun `one accent turns into the next in 600 ms`() {
        val a = Accent.of(35.0, .12); val b = Accent.of(265.0, .12); val c = Accent.of(150.0, .12)
        val f = AccentFade(a)
        assertEquals(a, f.at(0)); assertTrue(!f.moving(0))
        f.set(b, 1000)
        assertTrue(f.moving(1300)); assertNotEquals(a.color, f.at(1300).color); assertNotEquals(b.color, f.at(1300).color)
        assertEquals(a to b, f.from to f.to); assertEquals(.5f, f.part(1300), .01f)
        assertEquals(b, f.at(1600)); assertTrue(!f.moving(1600))
        f.set(a, 2000); f.set(c, 2100); assertEquals("hardly begun: it starts from the old one", b, f.from)
        f.set(a, 3000); f.set(c, 3500); assertEquals("nearly there: from the one it was going to", a, f.from)
    }

    @Test fun `a cover for what has none is always the same one`() {
        val p = Placeholder.of("Copper Season")
        assertEquals(p, Placeholder.of("Copper Season")); assertNotEquals(p, Placeholder.of("Afterhours"))
        assertEquals("C", p.letter); assertTrue(p.hue in 0.0..359.0); assertTrue(p.kind in 0..3)
        assertEquals("É", Placeholder.of("école").letter); assertEquals("7", Placeholder.of("(7 days)").letter); assertEquals("", Placeholder.of("...").letter)
        // FNV-1a of "a" is e40c292c
        assertEquals(0xe40c292cL % 360, Placeholder.of("a").hue.toLong()); assertEquals((0xe40c292cL / 360 % 4).toInt(), Placeholder.of("a").kind)
    }
}
