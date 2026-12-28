package com.nxextras.lights

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * How loud the bass of our own Music is, moment by moment, on its way from the player to the lights. Both sides look at
 * the same few bytes: the player in the app's process and the helper in its own. The player decodes sound up to half a
 * second before it's heard, so every level carries the time it belongs to.
 */
class Levels(private val b: ByteBuffer) {
    /** The helper asks for levels every so often; without that Music doesn't bother. */
    fun want(now: Long) { b.putLong(WANTED, now + 2000) }
    fun wanted(now: Long) = b.getLong(WANTED).let { now < it && it <= now + 2000 }

    fun playing(on: Boolean, now: Long) {
        if (on == (b.getInt(PLAYING) == 1)) return
        if (!on) b.putLong(PAUSED, now)
        else if (b.getLong(PAUSED) > 0) {
            // What was left in the player's buffer comes later by as long as the pause was.
            val p = b.getLong(PAUSED); val late = now - p
            for (i in 0 until SLOTS) { val a = slot(i); if (b.getLong(a) + b.getInt(a + 8) > p) b.putLong(a, b.getLong(a) + late) }
            if (b.getLong(END) > p) b.putLong(END, b.getLong(END) + late)
        }
        b.putInt(PLAYING, if (on) 1 else 0)
    }

    /** A level for the next [ms] milliseconds of sound. [ahead] is how much sound the player holds at most. */
    fun write(level: Float, ms: Float, now: Long, ahead: Int) {
        val start = min(max(b.getLong(END), now), now + ahead)
        val i = b.getInt(NEXT).mod(SLOTS); val a = slot(i); val len = max(1, ms.toInt())
        b.putLong(a, start); b.putInt(a + 8, len); b.putFloat(a + 12, level)
        b.putLong(END, start + len)
        b.putInt(NEXT, i + 1)
    }

    /** Skipping or seeking throws the player's buffer away. */
    fun clear() { for (i in 0 until SLOTS) b.putLong(slot(i), -1L shl 40); b.putLong(END, 0) }

    /** The level that's heard now, or -1 when nothing plays. */
    fun at(now: Long): Float {
        if (b.getInt(PLAYING) != 1) return -1f
        val next = b.getInt(NEXT)
        for (k in 1..SLOTS) {
            val a = slot((next - k).mod(SLOTS)); val s = b.getLong(a); val len = b.getInt(a + 8)
            if (len > 0 && now >= s && now <= s + len) return b.getFloat(a + 12)
        }
        return -1f
    }

    private fun slot(i: Int) = HEAD + i * 16

    companion object {
        private const val SLOTS = 96
        private const val PLAYING = 0
        private const val NEXT = 4
        private const val WANTED = 8
        private const val PAUSED = 16
        private const val END = 24
        private const val HEAD = 32
        const val SIZE = HEAD + SLOTS * 16
    }
}

/**
 * Listens for the beat: keeps only the low notes and compares each moment with how loud the song has been lately. Low
 * notes need no fine resolution, so it takes a few samples at once, more of them the finer the file is.
 */
class Beat(private val out: (level: Float, ms: Float) -> Unit) {
    private var rate = 0
    private var few = 1
    private var k = 0f
    private var sum = 0f; private var inSum = 0
    private var low1 = 0f; private var low2 = 0f
    private var peak = 0f
    private var n = 0
    private var ref = 0f
    private var level = 0f

    fun feed(sample: Float, rate: Int) {
        if (rate != this.rate) {
            this.rate = rate; few = max(1, rate / ENOUGH); k = (2 * PI * 140 * few / rate).toFloat()
            sum = 0f; inSum = 0
        }
        sum += sample
        if (++inSum < few) return
        low1 += k * (sum / few - low1); low2 += k * (low1 - low2)
        n += few; sum = 0f; inSum = 0
        peak = max(peak, abs(low2))
        if (n < rate / CHUNKS) return
        val ms = n * 1000f / rate
        // The loudest bass of the last seconds counts as full. Below a whisper it isn't music.
        ref = max(peak, ref * .994f)
        val now = if (ref < .001f) 0f else ((peak / ref - .15f) / .8f).coerceIn(0f, 1f)
        level = if (now > level) now else max(now, level - .08f)
        out(level, ms)
        n = 0; peak = 0f
    }

    private companion object { const val CHUNKS = 40; const val ENOUGH = 8000 }
}
