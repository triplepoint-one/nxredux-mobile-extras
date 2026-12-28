package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import kotlin.math.max
import kotlin.math.min

/* Rewind and fast-forward, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/screens/seek.go. */

/** How far one press goes, in ms. */
const val STEP = 10_000L

/**
 * L2 goes back and R2 goes on: ten seconds at a press. Held down, the time shown runs on, faster after two seconds, while
 * the music plays where it was. Letting go jumps there, once. When the song changes meanwhile, nothing jumps.
 */
class Scrub(private val song: () -> Any?, private val position: () -> Long, private val length: () -> Long,
            private val seek: (Long) -> Unit, private val held: (Pad) -> Boolean) {
    private var down: Pad? = null
    private var since = 0L; private var from = 0L; private var end = 0L; private var of: Any? = null

    /** Whether the time runs by itself now. */
    val active: Boolean get() { down?.let { if (!held(it)) down = null }; return down != null && end > 0 }

    /** True when the button did something here. */
    fun onPad(e: PadEvent, now: Long): Boolean {
        if (e.pad != Pad.L2 && e.pad != Pad.R2) return false
        if (e.repeat) return e.pad == down
        if (!e.down) {
            if (e.pad != down) return false
            val to = target(now)
            down = null
            if (to != null && song() == of) seek(to)
            return true
        }
        down = null
        of = song() ?: return false
        end = length()
        from = if (e.pad == Pad.L2) max(position() - STEP, 0) else (position() + STEP).let { if (end > 0) min(it, end) else it }
        seek(from)
        down = e.pad; since = now
        return true
    }

    /** The time to show: [ms], or where the held button has got to. */
    fun shown(ms: Long, now: Long): Long {
        if (!active) return ms
        if (song() != of) { down = null; return ms }
        return target(now) ?: ms
    }

    private fun target(now: Long): Long? {
        val h = now - since - WAIT
        if (down == null || end <= 0 || h <= 0) return null
        val slow = min(h, SLOW)
        val d = slow * 20 + (h - slow) * 60
        return if (down == Pad.L2) max(from - d, 0) else min(from + d, end)
    }

    private companion object { const val WAIT = 400L; const val SLOW = 2000L }
}
