package com.nxextras.lights

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class LevelsTest {
    private val buf = ByteBuffer.allocate(Levels.SIZE)
    private val music = Levels(buf)
    private val helper = Levels(buf)     // the other process sees the same bytes

    @Test fun nothingWrittenMeansNothingPlaying() {
        assertEquals(-1f, helper.at(1000), 0f)
        assertFalse(helper.wanted(1000))
    }

    @Test fun aLevelShowsWhenItIsHeardAndNotWhenItIsDecoded() {
        music.playing(true, 1000)
        // The player fills its half second of buffer at once: ten pieces of 50 ms arrive within a few milliseconds.
        for (i in 0 until 10) music.write(i / 10f, 50f, 1000L + i, 500)
        assertEquals(0f, helper.at(1010), .001f)
        assertEquals(.2f, helper.at(1120), .001f)
        assertEquals(.9f, helper.at(1480), .001f)
        assertEquals("then silence", -1f, helper.at(1600), 0f)
    }

    @Test fun aFullBufferIsNeverPutFurtherAheadThanItIs() {
        music.playing(true, 0)
        for (i in 0 until 40) music.write(.5f, 50f, 0, 500)
        music.write(1f, 50f, 0, 500)
        assertEquals(1f, helper.at(500), .001f)
    }

    @Test fun pauseAndResumeKeepTheRestInStep() {
        music.playing(true, 1000)
        for (i in 0 until 10) music.write(i / 10f, 50f, 1000, 500)
        music.playing(false, 1200)
        assertEquals("paused is not playing", -1f, helper.at(1250), 0f)
        music.playing(true, 9200)      // eight seconds later the buffer goes on where it was
        assertEquals(.4f, helper.at(9210), .001f)
        assertEquals(.9f, helper.at(9470), .001f)
        music.write(.35f, 50f, 9210, 500)
        assertEquals(.35f, helper.at(9510), .001f)
    }

    @Test fun skippingForgetsWhatWasWaiting() {
        music.playing(true, 1000)
        for (i in 0 until 10) music.write(.7f, 50f, 1000, 500)
        music.clear()
        assertEquals(-1f, helper.at(1100), 0f)
        music.write(.3f, 50f, 1110, 500)
        assertEquals(.3f, helper.at(1120), .001f)
    }

    @Test fun musicOnlyWorksForTheLightsWhenAsked() {
        helper.want(5000)
        assertTrue(music.wanted(5000))
        assertTrue(music.wanted(6900))
        assertFalse(music.wanted(9000))
    }

    @Test fun moreMusicThanSlotsJustGoesRound() {
        music.playing(true, 0)
        var t = 0L
        repeat(1000) { music.write(.5f, 25f, t, 500); t += 25 }
        assertEquals(.5f, helper.at(t), .001f)
    }

    /** A drum on every half second has to move the lights, and at any volume. */
    private fun beats(volume: Float): Pair<Float, Float> {
        val got = ArrayList<Float>()
        val b = Beat { level, _ -> got += level }
        for (i in 0 until 48000 * 6) {
            val t = i / 48000.0
            val hit = t % .5
            val drum = if (hit < .12) sin(2 * PI * 70 * t) * (1 - hit / .12) else 0.0
            val hiss = sin(2 * PI * 6000 * t) * .1
            b.feed(((drum + hiss) * volume).toFloat(), 48000)
        }
        val late = got.drop(got.size / 2)
        return late.max() to late.min()
    }

    @Test fun theBeatMovesTheLights() {
        val (hi, lo) = beats(.8f)
        assertTrue("high $hi, low $lo", hi > .8f && lo < .25f)
    }

    @Test fun aQuietSongPulsesToo() {
        val (hi, lo) = beats(.06f)
        assertTrue("high $hi, low $lo", hi > .8f && lo < .25f)
    }

    /** The same six seconds as [beats], in the quality of the file. */
    private fun levels(rate: Int): Pair<List<Float>, Float> {
        val got = ArrayList<Float>(); var time = 0f
        val b = Beat { level, ms -> got += level; time += ms }
        for (i in 0 until rate * 6) {
            val t = i / rate.toDouble(); val hit = t % .5
            val drum = if (hit < .12) sin(2 * PI * 70 * t) * (1 - hit / .12) else 0.0
            b.feed(((drum + sin(2 * PI * 6000 * t) * .1) * .8).toFloat(), rate)
        }
        return got to time
    }

    @Test fun aSongMovesTheLightsTheSameWayInAnyQuality() {
        val (cd, _) = levels(48000)
        for (rate in listOf(22050, 44100, 96000, 192000)) {
            val (got, time) = levels(rate)
            assertEquals("$rate Hz: every moment has its level", 6000f, time, 30f)
            // The moments don't line up to the millisecond, so the one before and the one after count too.
            for (i in cd.indices) {
                val near = (i * 25 / (time / got.size)).toInt().let { got.subList((it - 1).coerceAtLeast(0), (it + 2).coerceAtMost(got.size)) }
                assertEquals("$rate Hz after ${i * 25} ms", cd[i], near.minBy { abs(it - cd[i]) }, .12f)
            }
        }
    }

    @Test fun silenceStaysDark() {
        val got = ArrayList<Float>()
        val b = Beat { level, _ -> got += level }
        repeat(48000) { b.feed(0f, 48000) }
        assertTrue(got.isNotEmpty())
        assertEquals(0f, got.max(), 0f)
    }
}
