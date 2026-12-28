package com.nxextras.keys

import android.view.KeyEvent

/**
 * Whether to go on asking Android for the buttons: [want] says there's a reason to, [now] whether they're coming in.
 * Android lets go of every held button when the listening starts or stops. In a race that would be the accelerator, so
 * it never stops while something is [held].
 */
fun listen(want: Boolean, now: Boolean, held: Boolean): Boolean = want || now && held

/**
 * Turns presses into gestures. Android asks about every key before the app in front gets it, so the rule is: a key is
 * taken only when it has a job, and its release goes the same way as its press. Nothing here waits: when time matters
 * (hold, press twice) [next] says when to call [tick].
 *
 * While MENU is held, F1 and F2 belong to the app in front. NX Redux has shortcuts of its own on MENU and another key,
 * for save states and the like, and that way it can have F1 and F2 for them without losing ours.
 */
class Presses(private val has: (Gesture) -> Boolean) {
    /** [taken]: the app in front doesn't get this key. [fire]: do this now. */
    class Answer(val taken: Boolean, val fire: Gesture? = null)

    private class State { var down = false; var ours = false; var used = false; var downAt = 0L; var upAt = NEVER; var second = false }

    private val keys = FKey.entries.associateWith { State() }
    private val taken = HashSet<Int>()      // buttons whose press was taken, until they're let go
    private val pressed = HashSet<Pair<Int, Int>>()
    private var menu = false

    /** Something is being held right now, whoever it belongs to. */
    val held: Boolean get() = pressed.isNotEmpty()

    fun key(code: Int, scan: Int, down: Boolean, repeat: Boolean, at: Long): Answer {
        if (down) pressed += code to scan else pressed -= code to scan
        if (code == KeyEvent.KEYCODE_BUTTON_MODE || code == KeyEvent.KEYCODE_MENU) menu = down
        val f = FKey.of(code, scan) ?: return button(code, down, repeat)
        val s = keys.getValue(f)
        if (down && !repeat) return press(f, s, at)
        if (down) return Answer(s.ours)
        val ours = s.ours
        val wasDown = s.down
        s.down = false; s.ours = false
        if (!ours || !wasDown || s.used) return Answer(ours)
        s.used = true
        return when {
            has(Gesture(f, Way.TWICE)) -> { s.used = false; s.upAt = at; Answer(true) }
            has(Gesture(f, Way.PRESS)) -> Answer(true, Gesture(f, Way.PRESS))
            else -> Answer(true)
        }
    }

    private fun press(f: FKey, s: State, at: Long): Answer {
        s.down = true
        s.ours = !menu && Way.entries.any { has(Gesture(f, it)) }
        if (!s.ours) return Answer(false)
        s.downAt = at
        if (s.upAt != NEVER && has(Gesture(f, Way.TWICE))) {
            s.upAt = NEVER; s.used = true
            return Answer(true, Gesture(f, Way.TWICE))
        }
        s.upAt = NEVER
        // With no other job to wait for, a press counts the moment the key goes down.
        s.used = has(Gesture(f, Way.PRESS)) && Way.entries.none { it != Way.PRESS && has(Gesture(f, it)) }
        return Answer(true, if (s.used) Gesture(f, Way.PRESS) else null)
    }

    private fun button(code: Int, down: Boolean, repeat: Boolean): Answer {
        if (!down) return Answer(taken.remove(code))
        if (repeat) return Answer(code in taken)
        val way = Way.withButton(code) ?: return Answer(false)
        val (f, s) = keys.entries.firstOrNull { it.value.ours && has(Gesture(it.key, way)) } ?: return Answer(false)
        s.used = true
        taken += code
        return Answer(true, Gesture(f, way))
    }

    /** Time passed: a hold that's long enough, or a press that didn't become two. */
    fun tick(at: Long): Gesture? {
        for ((f, s) in keys) {
            if (s.down && s.ours && !s.used && has(Gesture(f, Way.HOLD)) && at - s.downAt >= HOLD_MS) { s.used = true; return Gesture(f, Way.HOLD) }
            if (s.upAt != NEVER && at - s.upAt >= TWICE_MS) { s.upAt = NEVER; if (has(Gesture(f, Way.PRESS))) return Gesture(f, Way.PRESS) }
        }
        return null
    }

    /** When [tick] is due, if at all. */
    fun next(): Long? = keys.mapNotNull { (f, s) ->
        when {
            s.upAt != NEVER -> s.upAt + TWICE_MS
            s.down && s.ours && !s.used && has(Gesture(f, Way.HOLD)) -> s.downAt + HOLD_MS
            else -> null
        }
    }.minOrNull()

    /** Forgets a gesture that's under way. Keys that are down still have their release taken. */
    fun reset() { menu = false; pressed.clear(); for (s in keys.values) { s.used = true; s.upAt = NEVER } }

    companion object {
        const val HOLD_MS = 450L
        const val TWICE_MS = 280L
        private const val NEVER = Long.MIN_VALUE
    }
}
