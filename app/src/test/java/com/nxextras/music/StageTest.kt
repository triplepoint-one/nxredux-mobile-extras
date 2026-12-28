package com.nxextras.music

import com.nxextras.music.Levelling.Gain
import com.nxextras.music.Levelling.Gains
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ShortBuffer
import kotlin.math.abs

/** What the sound goes through on its way out. */
class StageTest {
    private val s = Stage()
    private val loud = Gains(Gain(-10.0, 1.0), Gain(-4.0, 1.0))         // the song down by 6 dB, the album by nothing

    private fun run(vararg v: Int): IntArray {
        val out = ShortBuffer.allocate(v.size)
        s.process(ShortBuffer.wrap(ShortArray(v.size) { v[it].toShort() }), out)
        return IntArray(v.size) { out.get(it).toInt() }
    }
    private fun level(v: Int, n: Int = 4000) = IntArray(n) { v }

    @Test fun `with nothing on, the sound goes through as it is`() {
        s.configure(48000, 2); s.song(loud)
        val v = intArrayOf(0, 1, -1, 32767, -32768, 12345, -12345, 7)
        assertArrayEquals(v, run(*v))
    }

    @Test fun `levelling turns a loud song down from its first sample`() {
        s.level = true; s.configure(48000, 2); s.song(loud)
        val out = run(*level(10000))
        assertEquals(5012, out[0]); assertEquals(5012, out[3999])
    }

    @Test fun `one album in its order keeps its own differences`() {
        s.level = true; s.album = true; s.configure(48000, 2); s.song(loud)
        assertEquals(10000, run(*level(10000))[0])
    }

    @Test fun `the switch is heard at once, without a jump`() {
        s.configure(48000, 1); s.song(loud); run(*level(10000)); s.level = true
        val out = run(*level(10000))
        assertTrue("starts where it was", out[0] > 9990); assertEquals(5012, out.last())
        assertTrue("no step is large", (1 until out.size).all { abs(out[it] - out[it - 1]) <= 2 })
        assertEquals(5012, run(*level(10000))[0])
    }

    @Test fun `a song without values plays as it is`() {
        s.level = true; s.configure(48000, 2); s.song(Gains(null, null)); assertEquals(10000, run(*level(10000))[0])
    }

    @Test fun `nothing goes past full scale`() {
        s.curve = List(10) { 12 }; s.configure(48000, 1); s.song(Gains(null, null))
        val out = run(*IntArray(48000) { if (it / 24 % 2 == 0) 32767 else -32768 })
        assertTrue(out.all { it in -32768..32767 }); assertTrue("and it doesn't wrap round", (1 until 24).all { out[24000 + it] >= 0 })
    }

    @Test fun `the equaliser runs on from song to song`() {
        fun tone(from: Int, n: Int) = IntArray(n) { (8000 * kotlin.math.sin(2 * Math.PI * 62 * (from + it) / 48000)).toInt() }
        fun end(join: () -> Unit): IntArray {
            s.curve = Equaliser.PRESETS[1].curve; s.configure(48000, 1); s.jump(); s.song(Gains(null, null)); run(*tone(0, 4800))
            join(); return run(*tone(4800, 480))
        }
        assertArrayEquals(end {}, end { s.song(Gains(null, null)) })
    }

    @Test fun `after a jump nothing of the old place rings on`() {
        s.curve = Equaliser.PRESETS[1].curve; s.configure(48000, 1); s.song(Gains(null, null)); run(*level(20000))
        s.jump(); s.song(Gains(null, null))
        assertArrayEquals(level(0, 100), run(*level(0, 100)))
    }

    @Test fun `another rate gets its own filters`() {
        s.curve = List(10) { if (it == 5) 12 else 0 }
        for (rate in listOf(44100, 96000)) {        // from the first sample on, though it's another song that just follows
            s.configure(rate, 1); s.song(Gains(null, null))
            // 1 kHz is the curve's highest point, so it comes out as loud as it came in
            val out = run(*IntArray(rate) { (8000 * kotlin.math.sin(2 * Math.PI * 1000 * it / rate)).toInt() })
            val top = out.drop(rate / 2).max()
            assertTrue("$rate: $top", top in 7000..8050)
        }
    }
}
