package com.nxextras.music

import kotlin.math.max
import kotlin.math.min

/* Keeping a radio station's stream alive, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/radio/live.go. */

/**
 * Watches a station's stream and says when to connect again. One that never played is given 15 seconds. One that did play is
 * tried again after 1 second, 2, 4 and so on up to 30, for two minutes at most. The waits start over once it has played for
 * half a minute, so that a station that keeps breaking off is asked less and less often.
 */
class Redial(private val now: () -> Long, private val online: () -> Boolean) {
    enum class Do { NOTHING, CONNECT, FAILED, LOST }

    private var on = false
    private var from = 0L           // when the last connection was asked for
    private var heard = 0L          // when there was sound last; 0 when there hasn't been any
    private var since = 0L          // when the sound that's playing now began; 0 while there is none
    private var tries = 0
    private var next = 0L           // when to try again; 0 while a connection is up or being made

    /** It was asked to play and hasn't yet. */
    val opening: Boolean get() = on && heard == 0L
    /** It did play, and there has been no sound for a second. */
    val stalled: Boolean get() = on && heard > 0 && since == 0L && now() - heard >= 1000

    fun started() { on = true; from = now(); heard = 0; since = 0; tries = 0; next = 0 }
    fun stopped() { on = false }

    /** To be asked twice a second. [flows]: sound is coming out. [down]: the stream has ended, or couldn't be opened. */
    fun tick(flows: Boolean, down: Boolean): Do {
        val t = now()
        if (!on) return Do.NOTHING
        if (flows) {
            if (since == 0L) since = t
            if (t - since >= STEADY) tries = 0
            heard = t; next = 0
            return Do.NOTHING
        }
        since = 0
        if (heard == 0L) return if (down || t - from >= OPEN) end(Do.FAILED) else Do.NOTHING
        if (t - heard >= GIVE_UP) return end(Do.LOST)
        if (next == 0L) {
            if (down || t - max(heard, from) >= OPEN) again(t)
        } else if (t >= next) {
            if (!online()) again(t) else { next = 0; from = t; return Do.CONNECT }
        }
        return Do.NOTHING
    }

    private fun again(t: Long) { next = t + min(1000L shl min(tries, 5), 30_000); tries++ }
    private fun end(d: Do): Do { on = false; return d }

    private companion object { const val OPEN = 15_000L; const val GIVE_UP = 120_000L; const val STEADY = 30_000L }
}
