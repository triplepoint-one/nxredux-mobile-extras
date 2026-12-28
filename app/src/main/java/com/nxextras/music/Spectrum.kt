package com.nxextras.music

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import com.nxextras.lights.Beat
import com.nxextras.lights.Levels
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The PCM tap: ExoPlayer hands every decoded buffer here on its way to the speaker (TeeAudioProcessor), so the
 * visualisers need no microphone permission. Keeps the latest window of mono samples.
 */
@OptIn(UnstableApi::class)
object SpectrumTap : TeeAudioProcessor.AudioBufferSink {
    const val WINDOW = 512
    private val ring = FloatArray(WINDOW * 4)
    private var write = 0
    @Volatile var sampleRate = 48000; private set
    private var channels = 2
    private var encoding = C.ENCODING_PCM_16BIT
    @Volatile var stamp = 0L; private set

    /** For lights that follow the music: gets the bass while the helper asks for it. [aheadMs]: how much sound waits in front of the speaker. */
    @Volatile var lights: Levels? = null
    @Volatile var aheadMs = 500
    private val beat = Beat { level, ms -> lights?.write(level, ms, SystemClock.uptimeMillis(), aheadMs) }

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        sampleRate = sampleRateHz; channels = maxOf(1, channelCount); this.encoding = encoding
        lights?.clear()
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        val b = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        listen = lights?.wanted(SystemClock.uptimeMillis()) == true
        synchronized(ring) {
            when (encoding) {
                C.ENCODING_PCM_FLOAT -> while (b.remaining() >= 4 * channels) {
                    var s = 0f; repeat(channels) { s += b.float }; put(s / channels)
                }
                C.ENCODING_PCM_16BIT -> while (b.remaining() >= 2 * channels) {
                    var s = 0f; repeat(channels) { s += b.short / 32768f }; put(s / channels)
                }
                else -> return
            }
            stamp = System.nanoTime()
        }
    }

    private var listen = false
    private fun put(v: Float) { ring[write] = v; write = (write + 1) % ring.size; if (listen) beat.feed(v, sampleRate) }

    /** The newest [WINDOW] samples, oldest first. */
    fun latest(out: FloatArray) = synchronized(ring) {
        var r = (write - WINDOW + ring.size) % ring.size
        for (i in 0 until WINDOW) { out[i] = ring[r]; r = (r + 1) % ring.size }
    }
}

/**
 * NX Redux's spectrum (musicplayer/spectrum.c) ported as is: a 512-point Hann FFT, 64 bars from 80 Hz to 16 kHz with
 * its 0.6 distribution curve, +1 dB per octave tilt, -60..0 dB range, 0.7 fall smoothing and 0.97 peak decay.
 */
class SpectrumAnalyzer(val bars: Int = 64) {
    val level = FloatArray(bars)
    val peak = FloatArray(bars)
    private val n = SpectrumTap.WINDOW
    private val hann = FloatArray(n) { (0.5 * (1 - cos(2 * PI * it / (n - 1)))).toFloat() }
    private val re = FloatArray(n); private val im = FloatArray(n); private val buf = FloatArray(n)
    private var rate = 0
    private val ranges = IntArray(bars + 1)
    private val comp = FloatArray(bars)

    private fun setup(sampleRate: Int) {
        rate = sampleRate
        val minF = 80f; val maxF = 16000f; val res = sampleRate.toFloat() / n
        val minBin = (minF / res).toInt(); val maxBin = minOf((maxF / res).toInt(), n / 2)
        for (i in 0..bars) {
            val t = (i.toFloat() / bars).pow(0.6f)
            ranges[i] = ((minF * (maxF / minF).pow(t)) / res).toInt().coerceIn(minBin, maxBin)
        }
        val octaves = log2(maxF / minF)
        for (i in 0 until bars) comp[i] = i.toFloat() / (bars - 1) * octaves
    }

    fun update(playing: Boolean) {
        if (!playing || System.nanoTime() - SpectrumTap.stamp > 500_000_000L) {
            for (i in 0 until bars) { level[i] *= 0.9f; peak[i] *= 0.97f }
            return
        }
        if (rate != SpectrumTap.sampleRate) setup(SpectrumTap.sampleRate)
        SpectrumTap.latest(buf)
        for (i in 0 until n) { re[i] = buf[i] * hann[i]; im[i] = 0f }
        fft(re, im)
        for (i in 0 until bars) {
            val s = ranges[i]; var e = ranges[i + 1]; if (e <= s) e = s + 1
            var sum = 0f; var c = 0
            var j = s
            while (j < e && j < n / 2 + 1) { sum += sqrt(re[j] * re[j] + im[j] * im[j]); c++; j++ }
            val db = 20f * log10((if (c > 0) sum / c else 0f) + 1e-10f) + comp[i]
            val v = ((db + 60f) / 60f).coerceIn(0f, 1f)
            level[i] = if (v > level[i]) v else level[i] * 0.7f + v * 0.3f
            peak[i] = if (level[i] > peak[i]) level[i] else peak[i] * 0.97f
        }
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) {
                    val ar = re[i + k]; val ai = im[i + k]
                    val br = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val bi = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k] = ar + br; im[i + k] = ai + bi
                    re[i + k + len / 2] = ar - br; im[i + k + len / 2] = ai - bi
                    val nr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }
}
