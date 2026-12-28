package com.nxextras.music.boombrick

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** The colour themes: ours, and Boombrick's own. */
class LookTest {
    private val red = Accent.of(25.0, .12)

    /** How far apart two colours are for the eye, from 1 to 21 (WCAG 2.2). */
    private fun contrast(a: Int, b: Int): Double {
        fun lum(c: Int) = listOf(16 to .2126, 8 to .7152, 0 to .0722).sumOf { (s, k) -> val v = (c shr s and 255) / 255.0; k * if (v <= .04045) v / 12.92 else ((v + .055) / 1.055).pow(2.4) }
        val x = lum(a) + .05; val y = lum(b) + .05
        return max(x, y) / min(x, y)
    }

    @Test fun `our dark look comes first, and Boombrick's own is one of the choices`() {
        assertEquals("smoke", Look.all.first().id); assertTrue("several to choose from", Look.all.size >= 6)
        assertEquals("nobody knows this one", "smoke", Look.of("plaid").id); assertEquals("daylight", Look.of("daylight").id)
        assertEquals(Look.all.size, Look.all.map { it.id }.toSet().size); assertEquals(Look.all.size, Look.all.map { it.name }.toSet().size)
        Look.of("boombrick").run { assertEquals(0xffe1ad66.toInt(), plain.color); assertEquals(0xff171514.toInt(), ground); assertFalse(glass); assertTrue(covers) }
        assertEquals("mostly dark", 1, Look.all.count { it.light })
    }

    @Test fun `words can be read in all of them`() {
        for (l in Look.all) for (behind in listOf(l.ground, l.raised, l.lifted)) {
            fun over(least: Double, c: Int, what: String) = contrast(c, behind).let { assertTrue("${l.name}, $what: $it", it >= least) }
            over(12.0, l.paper, "words"); over(7.0, l.ink2, "times"); over(4.5, l.ink3, "small words"); over(4.5, l.accent(null).color, "what's chosen")
            over(4.5, l.accent(red).color, "with a red cover")
        }
    }

    @Test fun `the label on a cover can be read, whatever the cover`() {
        fun over(below: Int, c: Int, a: Double) = 255 shl 24 or listOf(16, 8, 0).sumOf { s -> ((c shr s and 255) * a + (below shr s and 255) * (1 - a)).toInt() shl s }
        for (l in Look.all) for (cover in listOf(0xff000000.toInt(), 0xffffffff.toInt())) {
            val behind = over(cover, l.badge, ON_COVER)
            contrast(over(behind, l.paper, ON_LABEL), behind).let { assertTrue("${l.name}: $it", it >= 4.5) }
        }
    }

    @Test fun `none of them is blue`() {
        for (l in Look.all) for (c in listOf(l.ground, l.raised, l.lifted, l.plain.color, l.plain.glow)) Oklab.of(c).let { assertTrue("${l.name}: ${it.hue}", it.chroma < .01 || it.hue !in 200.0..300.0) }
        for (l in Look.all) if (l.glass) for (c in listOf(l.ground, l.raised, l.lifted, l.paper, l.ink2, l.ink3)) assertTrue("${l.name} goes from black to white", Oklab.of(c).chroma < .004)
    }

    @Test fun `the cover only colours the screen where it should`() {
        assertEquals("black and white stays that", Look.of("smoke").plain, Look.of("smoke").accent(red))
        assertEquals(red, Look.of("cover").accent(red)); assertEquals("a grey cover, or none", Look.of("cover").plain, Look.of("cover").accent(Accent.GOLD))
        assertEquals(Look.of("cover").plain, Look.of("cover").accent(null))
        assertEquals(red, Look.of("boombrick").accent(red)); assertEquals(Accent.GOLD, Look.of("boombrick").accent(null))
        for (l in Look.all) if (!l.covers) assertEquals(l.plain, l.accent(red))
    }

    @Test fun `smoke is soft, uneven and always the same`() {
        val s = Smoke(); val n = 64
        val v = Array(n) { y -> FloatArray(n) { x -> s.at(x / (n - 1f), y / (n - 1f)) } }
        val all = v.flatMap { it.toList() }
        assertTrue(all.all { it in 0f..1f }); assertTrue("thick here and thin there", all.max() - all.min() > .5f)
        for (y in 0 until n) for (x in 1 until n) assertTrue("no hard edge at $x, $y", abs(v[y][x] - v[y][x - 1]) < .2f)
        assertEquals(s.at(.3f, .7f), Smoke().at(.3f, .7f), 0f)
    }

    /** What [Look.dress] makes of the lightness, strength and turn a pattern asks for. */
    private fun colours(l: Look, name: String) = l.dress(Placeholder.of(name)).let { d -> listOf(d.color(.46, .12), d.color(.84, .096, 25.0), d.color(.62, .12, -15.0), d.color(.56, .12, 40.0)) }
    private val names = (1..400).map { "Album $it" }

    @Test fun `a drawn cover wears the colours of the theme`() {
        for (l in Look.all) if (l.glass) for (n in names) for (c in colours(l, n)) Oklab.of(c).let {
            assertTrue("${l.name}, $n: never blue, ${it.hue}", it.chroma < .01 || it.hue !in 200.0..300.0)
            if (Oklab.of(l.plain.color).chroma < .01) assertTrue("${l.name} brings no colour of its own", it.chroma < .01)
            else assertTrue("${l.name}: ${it.hue} is near ${l.plain.hue}", it.chroma > .02 && kotlin.math.abs((it.hue - l.plain.hue + 540) % 360 - 180) < 32)
        }
    }

    @Test fun `drawn covers still differ from each other`() {
        for (l in Look.all) assertTrue(l.name, names.map { colours(l, it) }.toSet().size > 12)
    }

    @Test fun `the original keeps its own drawn covers`() {
        val p = Placeholder.of("Copper Season"); val d = Look.of("boombrick").dress(p)
        assertEquals(oklch(.46, .12, p.hue).argb(), d.color(.46, .12)); assertEquals(oklch(.84, .096, p.hue + 25).argb(), d.color(.84, .096, 25.0))
    }
}
