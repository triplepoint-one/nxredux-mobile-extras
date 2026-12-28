package com.nxextras.music

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/*
 * The equaliser and the volume levelling of the Boombrick style, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0):
 * internal/audio/eq.go and gain.go, internal/eq/eq.go, internal/library/tags.go.
 */

object Equaliser {
    /** The middle of each band, in Hz. */
    val BANDS = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
    /** The most a band goes up or down, in dB. */
    const val MAX = 12
    const val CUSTOM = "Custom"
    val FLAT = List(BANDS.size) { 0 }

    class Preset(val name: String, vararg curve: Int) { val curve: List<Int> = curve.toList() }
    val PRESETS = listOf(
        Preset("Flat", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        Preset("Bass", 6, 5, 4, 2, 0, 0, 0, 0, 0, 0),
        Preset("Treble", 0, 0, 0, 0, 0, 0, 2, 4, 5, 6),
        Preset("Vocal", -2, -2, -1, 1, 3, 3, 2, 1, 0, -1),
        Preset("Loudness", 5, 4, 2, 0, -1, -1, 0, 2, 4, 5),
        Preset("Rock", 4, 3, 2, 0, -1, -1, 1, 2, 3, 4),
        Preset("Pop", -1, 0, 2, 3, 3, 2, 0, -1, -1, -1),
        Preset("Electronic", 5, 4, 1, 0, -2, -1, 0, 2, 4, 5),
        Preset("Jazz", 3, 2, 1, 2, -1, -1, 0, 1, 2, 3),
        Preset("Classical", 4, 3, 2, 1, -1, -1, 0, 2, 3, 4),
    )
}

/** What the equaliser is set to for one output: a preset, or your own curve, which is kept while a preset is on. */
data class EqSetting(val preset: String = "Flat", val custom: List<Int> = Equaliser.FLAT) {
    val curve: List<Int> get() = Equaliser.PRESETS.firstOrNull { it.name == preset }?.curve ?: custom

    /** The next or the previous preset, round and round, with your own curve after the last. */
    fun step(d: Int): EqSetting {
        val names = Equaliser.PRESETS.map { it.name } + Equaliser.CUSTOM
        return copy(preset = names[Math.floorMod(names.indexOf(preset) + d, names.size)])
    }

    /** One band moved, starting from the curve that plays now: that makes it your own. Null when it's at its end. */
    fun withBand(band: Int, d: Int): EqSetting? {
        val to = curve[band] + d
        if (abs(to) > Equaliser.MAX) return null
        return EqSetting(Equaliser.CUSTOM, curve.toMutableList().also { it[band] = to })
    }

    override fun toString() = if (custom == Equaliser.FLAT) preset else preset + ";" + custom.joinToString(",")

    companion object {
        /** Reads what [toString] wrote. An unknown preset is flat, and so is a curve that can't be read. */
        fun parse(text: String): EqSetting {
            val name = text.substringBefore(';')
            val curve = text.substringAfter(';', "").split(',').map { it.trim().toIntOrNull() }
            return EqSetting(
                name.takeIf { n -> n == Equaliser.CUSTOM || Equaliser.PRESETS.any { it.name == n } } ?: "Flat",
                if (curve.size == Equaliser.BANDS.size && null !in curve) curve.map { it!!.coerceIn(-Equaliser.MAX, Equaliser.MAX) } else Equaliser.FLAT)
        }
    }
}

/** One band's filter: the peaking filter of the RBJ cookbook, one octave wide, already divided by a0. */
private class Peak(f: Double, db: Double, private val rate: Int) {
    val b0: Double; val b1: Double; val b2: Double; val a2: Double
    init {
        val a = 10.0.pow(db / 40); val w = 2 * PI * f / rate; val alpha = sin(w) / (2 * 1.41); val a0 = 1 + alpha / a
        b0 = (1 + alpha * a) / a0; b1 = -2 * cos(w) / a0; b2 = (1 - alpha * a) / a0; a2 = (1 - alpha / a) / a0
    }

    /** What the filter does to a tone of [f] Hz, as a factor. a1 is the same as b1. */
    fun at(f: Double): Double {
        val w = 2 * PI * f / rate
        val c1 = cos(w); val s1 = -sin(w); val c2 = cos(2 * w); val s2 = -sin(2 * w)
        return hypot(b0 + b1 * c1 + b2 * c2, b1 * s1 + b2 * s2) / hypot(1 + b1 * c1 + a2 * c2, b1 * s1 + a2 * s2)
    }
}

/**
 * A curve made ready to play at one sample rate: its filters, and how far the sound has to come down before them so
 * that no boost takes it past full scale. Never changed once made; a new curve is a new one.
 */
class EqFilters private constructor(curve: List<Int>, rate: Int) {
    private val bands = Equaliser.BANDS.mapIndexed { i, f ->
        // A band the file has no room for (above 0.45 of its rate) stays flat. Boombrick always plays at 48 kHz, we play the file's own rate.
        if (f < rate * .45) Peak(f, curve[i].coerceIn(-Equaliser.MAX, Equaliser.MAX).toDouble(), rate) else Peak(1000.0, 0.0, rate)
    }
    /** b0, b1, b2, a2 of every band in a row, for the loop that runs over the samples. */
    internal val c = DoubleArray(bands.size * 4) { bands[it / 4].run { when (it % 4) { 0 -> b0; 1 -> b1; 2 -> b2; else -> a2 } } }
    /** The factor the sound is lowered by first: never above 1. */
    internal val pre: Double
    init {
        fun gain(f: Double) = bands.fold(1.0) { g, b -> g * b.at(f) }
        val top = (0 until 128).map { 20 * 1000.0.pow(it / 127.0) } + Equaliser.BANDS.toList()
        pre = 1 / max(top.filter { it < rate / 2.0 }.maxOf(::gain), 1.0)
    }
    /** The same in dB: the highest point of the whole curve, or 0 when it only cuts. */
    val headroom: Double get() = abs(20 * log10(pre))
    fun bandAt(i: Int, f: Double): Double = bands[i].at(f)

    companion object {
        /** Null for a flat curve: there is nothing to do. */
        fun of(curve: List<Int>, rate: Int): EqFilters? = if (curve.all { it == 0 }) null else EqFilters(curve, rate)
        internal fun flat(rate: Int) = EqFilters(Equaliser.FLAT, rate)
    }
}

/**
 * Runs a curve over the sound, piece by piece. The filters keep their state from one piece to the next and across
 * songs that follow without a gap, and a new curve comes in without a click: the sound is lowered over one piece, and
 * where it has to come down, the new filters wait until it has.
 */
class EqStage(rate: Int, private val channels: Int) {
    private val flat = EqFilters.flat(rate)
    private val drainFrames = rate / 4          // how long a curve that was switched off rings out
    private var on: EqFilters? = null
    private var pre = 1.0
    private var drain = 0
    private val n = Equaliser.BANDS.size
    private val state = DoubleArray(n * channels * 4)      // x1, x2, y1, y2 per band and channel
    private val last = DoubleArray(channels * 2)           // the last two samples written, per channel

    /** Nothing runs: what comes in goes out as it is. */
    val idle: Boolean get() = on == null

    /** Runs [want] over the first [frames] frames of [buf], in place. Null is flat. */
    fun process(buf: FloatArray, frames: Int, want: EqFilters?) {
        var target = -1.0
        if (want == null) {
            if (on != null && (on !== flat || drain == 0)) { on = flat; drain = drainFrames }
        } else if (want !== on) {
            if (on == null) { start(); on = flat }
            drain = 0
            if (want.pre >= pre) on = want else target = want.pre
        }
        val q = on
        if (q == null || frames == 0) { keep(buf, frames); return }
        if (target < 0) target = q.pre
        val c = q.c; val st = state
        val step = (target - pre) / frames
        var g = pre; var i = 0
        repeat(frames) {
            g += step
            for (ch in 0 until channels) {
                var x = buf[i] * g
                var s = ch * n * 4; var k = 0
                repeat(n) {
                    val b1 = c[k + 1]
                    val y = c[k] * x + b1 * st[s] + c[k + 2] * st[s + 1] - b1 * st[s + 2] - c[k + 3] * st[s + 3]
                    st[s + 1] = st[s]; st[s] = x; st[s + 3] = st[s + 2]; st[s + 2] = y
                    x = y; s += 4; k += 4
                }
                buf[i++] = x.toFloat()
            }
        }
        pre = target
        if (drain > 0) { drain -= frames; if (drain <= 0) { on = null; drain = 0 } }
        for (j in st.indices) if (abs(st[j]) < 1e-20) st[j] = 0.0       // numbers this small only slow the chip down
        keep(buf, frames)
    }

    /** Forgets the sound so far, for a new place in the song: nothing old rings on into it. */
    fun reset(want: EqFilters?) {
        state.fill(0.0); last.fill(0.0)
        on = want; drain = 0; pre = want?.pre ?: 1.0
    }

    /** Sets every filter as if it had been running flat all along, so that switching on makes no jump. */
    private fun start() {
        pre = 1.0
        for (ch in 0 until channels) for (b in 0 until n) {
            val s = (ch * n + b) * 4
            state[s] = last[ch * 2]; state[s + 1] = last[ch * 2 + 1]; state[s + 2] = last[ch * 2]; state[s + 3] = last[ch * 2 + 1]
        }
    }

    private fun keep(buf: FloatArray, frames: Int) {
        if (frames == 0) return
        for (ch in 0 until channels) {
            last[ch * 2 + 1] = if (frames > 1) buf[(frames - 2) * channels + ch].toDouble() else last[ch * 2]
            last[ch * 2] = buf[(frames - 1) * channels + ch].toDouble()
        }
    }
}

/** An album as the player tells them apart. */
data class AlbumKey(val artist: String, val album: String)

/**
 * Volume levelling: quiet and loud songs at one volume, from the ReplayGain values some programs write into the files.
 * Files without them play as they are.
 */
object Levelling {
    /** How far to turn a song up or down, in dB, and its loudest sample (1 is full scale, 0 when it isn't known). */
    data class Gain(val db: Double, val peak: Double)
    data class Gains(val song: Gain?, val album: Gain?)

    /** Tags count from -18 LUFS, which is quiet for a small speaker. This brings everything to -14. */
    private const val LIFT = 4.0
    private const val LIMIT = 60.0

    fun read(tags: Map<String, String>): Gains {
        val t = tags.entries.associate { it.key.lowercase() to it.value.trim() }
        fun scope(s: String): Gain? {
            val plain = t["replaygain_${s}_gain"]?.lowercase()?.removeSuffix("db")?.trim()?.toDoubleOrNull()?.takeIf { abs(it) <= LIMIT }
            // Opus files count in 256ths of a dB from -23 LUFS.
            val db = plain ?: t["r128_${s}_gain"]?.toIntOrNull()?.let { it / 256.0 + 5 }?.takeIf { abs(it) <= LIMIT } ?: return null
            return Gain(db, t["replaygain_${s}_peak"]?.toDoubleOrNull()?.takeIf { it >= 0 && it.isFinite() } ?: 0.0)
        }
        return Gains(scope("track"), scope("album"))
    }

    /** What to multiply the sound with. A song is never raised past full scale, and not at all when its peak isn't known. */
    fun factor(g: Gain?): Double {
        if (g == null) return 1.0
        val k = 10.0.pow((g.db + LIFT) / 20); val peak = if (g.peak > 0) g.peak else 1.0
        return if (peak * k > 1) 1 / peak else k
    }

    fun factor(g: Gains, wholeAlbum: Boolean): Double = factor(if (wholeAlbum) g.album ?: g.song else g.song)

    /** One album played in its own order keeps the differences between its songs. */
    fun wholeAlbum(queue: List<AlbumKey>, shuffled: Boolean): Boolean =
        !shuffled && queue.isNotEmpty() && queue[0].album.isNotEmpty() && queue.all { it == queue[0] }
}
