package com.nxextras.music

import java.nio.ShortBuffer

/**
 * What the sound goes through on its way out in the Boombrick style: first the volume levelling, then the equaliser. The
 * settings may change at any time and from any thread. Everything else belongs to the thread that plays.
 */
class Stage {
    /** Volume levelling is on. */
    @Volatile var level = false
    /** What plays is one album in its own order, so its songs keep their differences. */
    @Volatile var album = false
    /** The equaliser's bands, in dB. */
    @Volatile var curve: List<Int> = Equaliser.FLAT

    private var rate = 48000; private var channels = 2
    private var eq = EqStage(rate, channels)
    private var made: List<Int>? = null; private var filters: EqFilters? = null     // the curve made ready to play
    private var gains = Levelling.Gains(null, null)
    private var gain = 1.0
    private var jumped = false
    private var buf = FloatArray(0)

    fun configure(rate: Int, channels: Int) {
        if (rate == this.rate && channels == this.channels) return
        this.rate = rate; this.channels = channels
        eq = EqStage(rate, channels); made = null; jumped = true
    }

    /** Another song starts with the next piece of sound, or the same one from somewhere else. */
    fun song(g: Levelling.Gains) {
        gains = g; gain = wanted()
        if (jumped) eq.reset(filters())
        jumped = false
    }

    /** What comes next doesn't follow on what was there: nothing may ring on into it. */
    fun jump() { jumped = true }

    private fun wanted() = if (level) Levelling.factor(gains, album) else 1.0
    private fun filters(): EqFilters? { val c = curve; if (c != made) { made = c; filters = EqFilters.of(c, rate) }; return filters }

    /** Takes all of [from] and puts it into [to]. */
    fun process(from: ShortBuffer, to: ShortBuffer) {
        val n = from.remaining(); val want = wanted(); val f = filters()
        if (gain == 1.0 && want == 1.0 && f == null && eq.idle) {
            // Nothing to do. The equaliser gets to know how it ends, so that it can come in without a click later.
            val end = 2 * channels
            if (n >= end) { size(end); for (i in 0 until end) buf[i] = from.get(from.limit() - end + i).toFloat(); eq.process(buf, 2, null) }
            to.put(from)
            return
        }
        size(n)
        val frames = n / channels; val step = if (frames > 0) (want - gain) / frames else 0.0
        var i = 0
        for (k in 1..frames) { val g = (gain + step * k).toFloat(); repeat(channels) { buf[i++] = from.get() * g } }
        gain = want
        eq.process(buf, frames, f)
        for (j in 0 until i) to.put(Math.round(buf[j]).coerceIn(-32768, 32767).toShort())
    }

    private fun size(n: Int) { if (buf.size < n) buf = FloatArray(n) }
}
