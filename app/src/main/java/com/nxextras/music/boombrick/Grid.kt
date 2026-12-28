package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import kotlin.math.max
import kotlin.math.min

/* Lists and grids, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/ui/views/grid.go. */

/**
 * Cells in rows, one of them in focus. It scrolls no further than it has to. [pad] is the room above the first row and
 * around the one in focus, for the ring it gets.
 */
class Grid(val cols: Int, var cellW: Float, var cellH: Float, val gapX: Float = 0f, val gapY: Float = 0f, val pad: Float, viewH: Float) {
    /** How much of it shows. With more room it scrolls back, so that nothing stays empty below. */
    var viewH = viewH
        set(v) { if (v != field) { field = v; keepIn() } }
    var count = 0; private set
    var focus = 0; private set
    private var active = true
    private val scroll = Motion()
    private val strength = HashMap<Int, Motion>()       // of the cells that have had the focus lately
    val scrollTo: Float get() = scroll.target
    private val rowH get() = cellH + gapY

    /**
     * There are [n] cells now, and what was in focus is cell [at]. It stays where it is on the screen, whatever came or
     * went above it.
     */
    fun setCount(n: Int, at: Int = focus) {
        val f = at.coerceIn(0, max(n - 1, 0))
        if (f != focus) {
            val k = strength[focus]
            strength.clear()
            if (k != null && at in 0 until n) strength[f] = k
            scroll.shift(top(f) - top(focus))
            focus = f
        }
        count = n
        if (active) k(f).let { if (it.target != 1f) it.set(1f) }
        keepIn()
    }

    private fun keepIn() { val s = scroll.target.coerceIn(0f, end()); if (s != scroll.target) scroll.set(s) }

    /** Whether the focus is in here, or on something beside it. */
    fun setActive(on: Boolean, now: Long) { active = on; k(focus).to(if (on) 1f else 0f, now, Ms.FOCUS) }

    fun setFocus(i: Int, now: Long) {
        if (i !in 0 until count || i == focus) return
        k(focus).to(0f, now, Ms.FOCUS)
        focus = i
        if (active) k(i).to(1f, now, Ms.FOCUS)
        val t = top(i); val b = t + cellH + 2 * pad; val s = scroll.target
        scroll.to(if (t < s) t else if (b > s + viewH) b - viewH else s, now, Ms.FOCUS)
        strength.entries.removeAll { it.key != focus && it.value.target == 0f && it.value.done(now) }
    }

    /** False when there is nothing that way. Down from the last full row goes to the last cell of all. */
    fun move(p: Pad, now: Long): Boolean {
        if (count == 0) return false
        val f = focus
        setFocus(when (p) {
            Pad.LEFT -> if (f % cols == 0) return false else f - 1
            Pad.RIGHT -> if (f % cols == cols - 1 || f + 1 >= count) return false else f + 1
            Pad.UP -> if (f < cols) return false else f - cols
            Pad.DOWN -> if (f / cols == (count - 1) / cols) return false else min(f + cols, count - 1)
            else -> return false
        }, now)
        return true
    }

    fun moving(now: Long) = !scroll.done(now) || strength.values.any { !it.done(now) }

    /** Gives [cell] every cell that shows, its corner and how much it's in focus (0 to 1). The one in focus comes last, so that its glow lies on top. */
    inline fun draw(now: Long, x: Float, top: Float, cell: (i: Int, x: Float, y: Float, k: Float) -> Unit) {
        for (i in showing(now)) cell(i, x + i % cols * (cellW + gapX), top + yOf(i, now), kOf(i, now))
    }

    @PublishedApi internal fun showing(now: Long): List<Int> {
        if (count == 0) return emptyList()
        val s = scroll.at(now)
        val all = max(((s - pad) / rowH).toInt(), 0) * cols until min((((s + viewH) / rowH).toInt() + 1) * cols, count)
        return if (focus in all) all.filter { it != focus } + focus else all.toList()
    }
    @PublishedApi internal fun yOf(i: Int, now: Long) = pad + top(i) - scroll.at(now)
    @PublishedApi internal fun kOf(i: Int, now: Long) = strength[i]?.at(now) ?: 0f

    private fun top(i: Int) = i / cols * rowH
    private fun end() = if (count == 0) 0f else max(0f, top(count - 1) + cellH + 2 * pad - viewH)
    private fun k(i: Int) = strength.getOrPut(i) { Motion() }
}
