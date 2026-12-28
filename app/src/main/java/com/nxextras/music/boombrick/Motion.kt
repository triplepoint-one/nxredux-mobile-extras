package com.nxextras.music.boombrick

/* Movement, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/ui/anim. */

/** How long things take, in ms. */
object Ms { const val FOCUS = 120L; const val PAGE = 180L; const val COVER = 150L; const val LINE = 250L; const val DIALOG = 150L }

/** Fast at first, then it settles. */
fun out(t: Float): Float { val r = 1 - t; return 1 - r * r * r }

/** Slow at both ends. */
fun inOut(t: Float): Float { if (t < .5f) return 4 * t * t * t; val r = 2 - 2 * t; return 1 - r * r * r / 2 }

/** A number on its way to another one. It rests at 0 until it's sent somewhere. */
class Motion(at: Float = 0f) {
    private var from = at; private var start = 0L; private var ms = 0L
    var target = at; private set

    fun set(x: Float) { from = x; target = x; ms = 0 }

    /** Sends it to [x] from wherever it is. */
    fun to(x: Float, now: Long, ms: Long) {
        if (x == target) return
        from = at(now); target = x; start = now; this.ms = ms
    }

    /** What it measures has moved underneath it: so does all of this, without starting again. */
    fun shift(d: Float) { from += d; target += d }

    fun at(now: Long): Float = when {
        done(now) -> target
        now < start -> from
        else -> from + (target - from) * out((now - start).toFloat() / ms)
    }

    fun done(now: Long) = ms == 0L || now >= start + ms
}
