package com.nxextras.music

import com.nxextras.lights.Levels
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The sound on its way to the speaker, as the dancing bars and the lights get it. */
class SpectrumTapTest {
    private companion object { var now = 100_000L }   // there's one tap for all the tests, so time goes on between them
    private val silence = List(4) { 0 }

    @Before fun fresh() { SpectrumTap.clock = { now }; SpectrumTap.lights = null; SpectrumTap.flush(48000, 2, 2); now += 5000; piece(0..599); now += 5000 }
    @After fun away() { SpectrumTap.lights = null }

    /** Left and right differ, so that a page that sees [samples] sees the middle of both. */
    private fun piece(samples: IntRange) {
        val b = ByteBuffer.allocateDirect(samples.count() * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) { b.putShort((s + 7).toShort()); b.putShort((s - 7).toShort()) }
        b.flip(); SpectrumTap.handleBuffer(b); assertEquals("the player's buffer stays as it was", samples.count() * 4, b.remaining())
    }
    private fun look(): List<Int> { val out = FloatArray(SpectrumTap.WINDOW); SpectrumTap.latest(out); return out.map { Math.round(it * 32768f) } }

    @Test fun `a page sees the newest sound, both sides as one`() {
        look(); piece(1..700)
        assertEquals((189..700).toList(), look())
        now += 90; piece(701..710); assertEquals((199..710).toList(), look())
    }

    @Test fun `while no page looks nothing is kept`() {
        piece(1..700); assertEquals("nobody had asked for it", silence, look().takeLast(4))
        piece(701..1400); assertEquals("now somebody has", listOf(1397, 1398, 1399, 1400), look().takeLast(4))
        now += 900; piece(1..700); assertEquals("a slow page still counts", 700, look().last())
        now += 5000; piece(2000..2700); assertEquals("and one that comes back later sees no old sound", List(SpectrumTap.WINDOW) { 0 }, look())
    }

    @Test fun `the bars know that music arrives, looked at or not`() {
        val before = SpectrumTap.stamp; Thread.sleep(2); piece(1..700)
        assertTrue(SpectrumTap.stamp > before)
    }

    @Test fun `the lights get every beat while no page looks`() {
        val l = Levels(ByteBuffer.allocate(Levels.SIZE).order(ByteOrder.nativeOrder())); SpectrumTap.lights = l; l.playing(true, now); l.clear(); l.want(now)
        val b = ByteBuffer.allocateDirect(48000 * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 48000) { val v = (sin(2 * PI * 60 * i / 48000) * 20000).toInt().toShort(); b.putShort(v); b.putShort(v) }
        b.flip(); SpectrumTap.handleBuffer(b)
        assertTrue("loudest bass, brightest light: ${l.at(now + 200)}", l.at(now + 200) > .9f)
        assertEquals("and still nothing for the bars", silence, look().takeLast(4))
    }
}
