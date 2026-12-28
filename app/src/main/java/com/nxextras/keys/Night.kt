package com.nxextras.keys

import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/** How the console was before night mode, in its own numbers, so that exactly that comes back. */
data class Before(val volume: Int, val muted: Boolean, val brightness: Int, val auto: Boolean, val warmOn: Boolean, val warmth: Int)

/**
 * What Fn does: a quiet, dim, warm console with its lights off, and everything back afterwards. Only what's set on the
 * page is touched. What was there before is noted down first, so a crash or a restart in between loses nothing.
 */
class NightMode(private val c: Console) {
    interface Console {
        fun now(): Before
        fun volume(steps: Int, muted: Boolean)
        fun brightness(value: Int, auto: Boolean)
        fun warm(on: Boolean, warmth: Int)
        fun lightsOff(off: Boolean)
        fun volumeOf(percent: Int): Int
        fun warmthOf(strength: Int): Int
        /** Keeps a note until the next start; null throws it away. */
        fun keep(text: String?)
        fun kept(): String?
        fun buzz(times: Int)
    }

    /** The old values of what night mode has changed. */
    private data class Note(val volume: Pair<Int, Boolean>? = null, val brightness: Pair<Int, Boolean>? = null, val warm: Pair<Boolean, Int>? = null, val lights: Boolean = false) {
        val empty get() = volume == null && brightness == null && warm == null && !lights
        fun encode() = buildString {
            volume?.let { appendLine("volume=${it.first},${it.second}") }
            brightness?.let { appendLine("brightness=${it.first},${it.second}") }
            warm?.let { appendLine("warm=${it.second},${it.first}") }
            if (lights) appendLine("lights=1,true")
        }
        companion object {
            fun decode(s: String): Note {
                val m = s.lines().mapNotNull { l ->
                    val v = l.substringAfter('=', "").split(',')
                    val n = v[0].toIntOrNull(); val b = v.getOrNull(1)?.toBooleanStrictOrNull()
                    if (n == null || b == null) null else l.substringBefore('=') to (n to b)
                }.toMap()
                return Note(m["volume"], m["brightness"], m["warm"]?.let { it.second to it.first }, "lights" in m)
            }
        }
    }

    private var note = Note()
    val on: Boolean get() = !note.empty

    fun set(want: Boolean, n: NightConfig) {
        val was = on
        if (!want || !n.any) {
            if (!was) return
            putBack(Note()); c.buzz(1)
            return
        }
        val now = c.now()
        val new = Note(
            volume = n.volume?.let { note.volume ?: (now.volume to now.muted) },
            brightness = n.brightness?.let { note.brightness ?: (now.brightness to now.auto) },
            warm = n.warm?.let { note.warm ?: (now.warmOn to now.warmth) },
            lights = n.lightsOff)
        putBack(new)
        n.volume?.let { p -> if (p == 0) c.volume(now.volume, true) else c.volume(c.volumeOf(p), false) }
        n.brightness?.let { c.brightness(brightnessValue(it), false) }
        n.warm?.let { c.warm(true, c.warmthOf(it)) }
        if (n.lightsOff) c.lightsOff(true)
        if (!was) c.buzz(2)
    }

    /** After a start of ours: carries on if Fn is still on, puts everything back if it isn't. */
    fun recover(stillOn: Boolean) {
        note = c.kept()?.let { Note.decode(it) } ?: return
        if (note.empty) c.keep(null)
        else if (!stillOn) putBack(Note())
        else if (note.lights) c.lightsOff(true)
    }

    /** Gives back what [next] no longer holds, and notes down the rest. */
    private fun putBack(next: Note) {
        val old = note
        note = next
        c.keep(if (next.empty) null else next.encode())
        if (next.volume == null) old.volume?.let { c.volume(it.first, it.second) }
        if (next.brightness == null) old.brightness?.let { c.brightness(it.first, it.second) }
        if (next.warm == null) old.warm?.let { c.warm(it.first, it.second) }
        if (!next.lights && old.lights) c.lightsOff(false)
    }
}

/** Eyes see brightness on a curve: this is about what Android's own slider does. */
fun brightnessValue(percent: Int): Int = (1 + 254 * (percent.coerceIn(0, 100) / 100.0).pow(2.2)).roundToInt()

/** Percent as steps of the volume. Anything above 0 can be heard. */
fun volumeSteps(percent: Int, most: Int): Int = if (percent <= 0) 0 else max(1, (percent.coerceAtMost(100) * most / 100.0).roundToInt())

/** Warmth as a colour temperature: the stronger, the lower. */
fun kelvin(strength: Int, warmest: Int, coolest: Int): Int = coolest - (coolest - warmest) * strength.coerceIn(0, 100) / 100
