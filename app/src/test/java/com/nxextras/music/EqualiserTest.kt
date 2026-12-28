package com.nxextras.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin

/** The sound side of the equaliser. The values are Boombrick's own (internal/audio/eq_test.go). */
class EqualiserTest {
    private val rate = 48000
    private val chunk = 1024
    private val bass = curve(6, 5, 4, 2, 0, 0, 0, 0, 0, 0)
    private val treble = curve(0, 0, 0, 0, 0, 0, 2, 4, 5, 6)
    private val rock = curve(4, 3, 2, 0, -1, -1, 1, 2, 3, 4)
    private val loud = curve(5, 4, 2, 0, -1, -1, 0, 2, 4, 5)

    private fun curve(vararg g: Int) = EqFilters.of(g.toList(), rate)
    private fun one(band: Int, db: Int) = EqFilters.of(List(10) { if (it == band) db else 0 }, rate)!!
    private fun db(f: Double) = 20 * log10(f)
    private fun sine(f: Double, a: Double, start: Int, n: Int = chunk) = FloatArray(2 * n) { (a * sin(2 * PI * f * (start + it / 2) / rate)).toFloat() }
    private fun loudest(b: FloatArray) = b.maxOf { abs(it) }.toDouble()
    private fun steepest(b: FloatArray) = (2 until b.size step 2).maxOf { abs(b[it] - b[it - 2]) }.toDouble()

    /** A sine through the stage in pieces, one wanted curve for each piece. */
    private fun run(s: EqStage, f: Double, a: Double, want: List<EqFilters?>): FloatArray =
        want.flatMapIndexed { c, q -> sine(f, a, c * chunk).also { s.process(it, chunk, q) }.asList() }.toFloatArray()

    @Test fun `a band raises its own centre by what it says`() {
        for ((i, f) in Equaliser.BANDS.withIndex()) assertEquals("$f Hz", 6.0, db(one(i, 6).bandAt(i, f)), 0.01)
        assertTrue("two octaves away it's well under half", db(one(5, 12).bandAt(5, 4000.0)) < 3)
    }

    @Test fun `a flat curve needs no filters and changes nothing`() {
        assertNull(EqFilters.of(Equaliser.FLAT, rate))
        val buf = sine(1000.0, .5, 0); val want = buf.copyOf()
        EqStage(rate, 2).process(buf, chunk, null)
        assertTrue(buf.contentEquals(want))
    }

    @Test fun `the sound is lowered first by the highest point of the curve`() {
        assertEquals(6.0, one(5, 6).headroom, .05)
        assertTrue("neighbours add up", EqFilters.of(List(10) { if (it == 4 || it == 5) 6 else 0 }, rate)!!.headroom > 6.5)
        assertEquals("a curve that only cuts", 0.0, EqFilters.of(List(10) { -6 }, rate)!!.headroom, 0.0)
        assertTrue("a band past the limit is held", one(3, 40).headroom <= 12.1)
    }

    @Test fun `a boost stands out against the rest and nothing gets louder than it came in`() {
        fun out(f: Double) = run(EqStage(rate, 2), f, .25, List(20) { one(5, 6) }).let { loudest(it.copyOfRange(it.size / 2, it.size)) }
        val centre = out(1000.0); val far = out(12000.0)
        assertEquals(6.0, db(centre / far), .2)
        assertEquals(.25, centre, .005)
    }

    @Test fun `boosts don't clip`() {
        val curves = mapOf("bass" to bass!!, "all up" to EqFilters.of(List(10) { 12 }, rate)!!,
            "zig-zag" to EqFilters.of(List(10) { if (it % 2 == 0) 12 else -12 }, rate)!!)
        for ((name, q) in curves) for (f in Equaliser.BANDS.toList() + listOf(40.0, 90.0, 700.0, 3000.0, 11000.0)) {
            val out = run(EqStage(rate, 2), f, 1.0, List(30) { q })
            assertTrue("$name at $f Hz", loudest(out.copyOfRange(out.size / 2, out.size)) <= 1.001)
        }
    }

    @Test fun `switching curves on, over and off doesn't click`() {
        val s = EqStage(rate, 2)
        val seq = List(4) { null } + List(8) { bass } + List(8) { treble } + List(30) { null } + List(4) { bass } + List(30) { null }
        assertTrue(steepest(run(s, 100.0, .5, seq)) <= .02)
        assertTrue("after the last one the stage rests", s.idle)
    }

    @Test fun `switching never clips, and neither does a seek`() {
        fun both(c: Int) = sine(50.0, .5, c * chunk).also { a -> sine(9000.0, .5, c * chunk).forEachIndexed { i, v -> a[i] += v } }
        fun feed(s: EqStage, from: Int, want: List<EqFilters?>) = want.withIndex().maxOf { (i, q) -> both(from + i).let { s.process(it, chunk, q); loudest(it) } }
        assertTrue(feed(EqStage(rate, 2), 0, listOf(null, bass, treble, loud, null, loud, bass)) <= 1.02)
        for (q in listOf(bass, rock, loud)) {
            val s = EqStage(rate, 2)
            feed(s, 0, List(10) { q })
            s.reset(q)
            assertTrue(feed(s, 10, List(4) { q }) <= 1.02)
        }
    }

    @Test fun `a flat curve rings out, then the stage rests`() {
        val s = EqStage(rate, 2)
        run(s, 100.0, .5, List(4) { EqFilters.of(List(10) { b -> if (b < 2) 9 else 0 }, rate) })
        run(s, 100.0, .5, listOf(null))
        assertTrue("not at once", !s.idle)
        run(s, 100.0, .5, List(rate / 4 / chunk + 1) { null })
        assertTrue(s.idle)
        run(s, 100.0, .5, listOf(null, bass))          // wanted for one piece only
        run(s, 100.0, .5, List(rate / 4 / chunk + 1) { null })
        assertTrue(s.idle)
    }

    @Test fun `after a reset nothing of the old sound rings on`() {
        val s = EqStage(rate, 2)
        repeat(20) { s.process(sine(45.0, .8, it * chunk), chunk, bass) }
        s.reset(bass)
        repeat(8) { val quiet = FloatArray(2 * chunk); s.process(quiet, chunk, bass); assertEquals(0.0, loudest(quiet), 0.0) }
    }

    @Test fun `a band above what the file holds is left out`() {
        val q = EqFilters.of(List(10) { 6 }, 22050)!!
        val s = EqStage(22050, 1)
        var top = 0.0       // once it has settled, as above
        repeat(60) { c -> val b = FloatArray(chunk) { (sin(2 * PI * 440 * (c * chunk + it) / 22050)).toFloat() }; s.process(b, chunk, q); if (c > 30) top = maxOf(top, loudest(b)) }
        assertTrue("stays a sound, not a howl: $top", top in .9..1.001)
    }

    @Test fun `mono and surround go through the same filters`() {
        val one = EqStage(rate, 1); val many = EqStage(rate, 6)
        repeat(4) { p ->        // the first piece only lowers the sound, the filters start with the second
            val mono = FloatArray(chunk) { (.5 * sin(2 * PI * 100 * (p * chunk + it) / rate)).toFloat() }
            val six = FloatArray(chunk * 6) { mono[it / 6] }
            one.process(mono, chunk, bass); many.process(six, chunk, bass)
            for (i in 0 until chunk) for (c in 0 until 6) assertEquals(mono[i], six[i * 6 + c], 1e-6f)
        }
    }
}

/** The setting: presets, the curve you set yourself, and how they're kept (internal/eq/eq_test.go). */
class EqSettingTest {
    private val mine = listOf(0, 0, 3, 0, 0, 0, 0, 0, 0, -12)

    @Test fun `the presets, in their order`() {
        assertEquals(listOf("Flat", "Bass", "Treble", "Vocal", "Loudness", "Rock", "Pop", "Electronic", "Jazz", "Classical"), Equaliser.PRESETS.map { it.name })
        assertTrue(Equaliser.PRESETS.all { p -> p.curve.size == 10 && p.curve.all { it in -12..12 } })
        assertEquals(listOf(6, 5, 4, 2, 0, 0, 0, 0, 0, 0), EqSetting("Bass").curve)
    }

    @Test fun `a setting is written down and read back`() {
        for ((s, text) in listOf(EqSetting("Flat") to "Flat", EqSetting("Bass") to "Bass",
            EqSetting("Custom", mine) to "Custom;0,0,3,0,0,0,0,0,0,-12", EqSetting("Rock", mine) to "Rock;0,0,3,0,0,0,0,0,0,-12")) {
            assertEquals(text, s.toString())
            assertEquals(s, EqSetting.parse(text))
        }
    }

    @Test fun `what can't be read is flat`() {
        assertEquals(EqSetting("Flat"), EqSetting.parse(""))
        assertEquals(EqSetting("Flat"), EqSetting.parse("Loud!"))
        assertEquals(EqSetting("Custom"), EqSetting.parse("Custom;1,2"))
        assertEquals(EqSetting("Custom"), EqSetting.parse("Custom;1,2,x,0,0,0,0,0,0,0"))
        assertEquals(EqSetting("Custom", listOf(12, 0, 0, 0, 0, 0, 0, 0, 0, -12)), EqSetting.parse("Custom;40,0,0,0,0,0,0,0,0,-40"))
        assertEquals(Equaliser.FLAT, EqSetting("Custom").curve)
    }

    @Test fun `stepping goes round, with your own curve last`() {
        for ((from, step, to) in listOf(Triple("Flat", 1, "Bass"), Triple("Classical", 1, "Custom"), Triple("Custom", 1, "Flat"),
            Triple("Flat", -1, "Custom"), Triple("Custom", -1, "Classical"))) assertEquals(EqSetting(to, mine), EqSetting(from, mine).step(step))
    }

    @Test fun `moving a band makes the curve your own`() {
        assertEquals(EqSetting("Custom", listOf(6, 5, 4, 2, 1, 0, 0, 0, 0, 0)), EqSetting("Bass", mine).withBand(4, 1))
        val top = EqSetting("Custom", listOf(12, 0, 0, 0, 0, 0, 0, 0, 0, 0))
        assertNull("already at the top", top.withBand(0, 1))
        assertEquals(11, top.withBand(0, -1)!!.custom[0])
    }
}
