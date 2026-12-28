package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import kotlin.math.ceil

/* The keyboard on the screen and the query it writes, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/ui/widgets/keyboard.go and internal/screens/query.go. */

private const val KEY = 44f
private const val GAP = 8f
private const val FIELD = 46f
const val KEYS_WIDE = 7 * KEY + 6 * GAP
private const val PART = (KEYS_WIDE - 2 * GAP) / 5
private val LETTERS = listOf("abcdefg", "hijklmn", "opqrstu", "vwxyz01", "2345678", "9'-&.,!")
/** Space, Backspace and Search, twice, once and twice as wide. */
private const val WIDE = " \b\n"
/** From the last letters to the wide key below them, and from there to the letter above its middle. */
private val DOWN_TO = listOf(0, 0, 0, 1, 2, 2, 2)
private val UP_TO = listOf(1, 3, 5)
private val TEXT = Type(Face.FIGTREE, 24f)

class Keys {
    private var row = 0; private var col = 0
    private var active = true
    private val strength = List(7 * 7) { Motion(if (it == 0) 1f else 0f) }
    private val at get() = strength[row * 7 + col]

    /** What A does: a letter, a space, \b to delete, \n to search. */
    fun press(): Char = if (row == 6) WIDE[col] else LETTERS[row][col]

    private fun to(r: Int, c: Int, now: Long): Boolean {
        at.to(0f, now, Ms.FOCUS); row = r; col = c
        if (active) at.to(1f, now, Ms.FOCUS)
        return true
    }
    internal fun go(ch: Char) { val r = LETTERS.indexOfFirst { ch in it }; if (r >= 0) to(r, LETTERS[r].indexOf(ch), 0) else to(6, WIDE.indexOf(ch), 0) }

    /** False at an edge. */
    fun move(p: Pad, now: Long): Boolean = when (p) {
        Pad.LEFT -> col > 0 && to(row, col - 1, now)
        Pad.RIGHT -> col < (if (row == 6) 2 else 6) && to(row, col + 1, now)
        Pad.UP -> row > 0 && if (row == 6) to(5, UP_TO[col], now) else to(row - 1, col, now)
        Pad.DOWN -> row < 6 && if (row == 5) to(6, DOWN_TO[col], now) else to(row + 1, col, now)
        else -> false
    }
    /** Whether the focus is on the keys, or on something beside them. */
    fun setActive(on: Boolean, now: Long) { active = on; at.to(if (on) 1f else 0f, now, Ms.FOCUS) }
    fun moving(now: Long) = strength.any { !it.done(now) }

    /** The field with [query] in it, and the keys below. */
    fun draw(u: Ui, x: Float, y: Float, query: String) {
        u.ring(x, y, KEYS_WIDE, FIELD, FIELD / 2, -1.5f, 1.5f, faded(u.accent.color, .7))
        u.icon("search", 22f, x + 16, y + (FIELD - 22) / 2, Theme.INK2)
        val tx = x + 48
        val end = tx + u.text(tail(query, KEYS_WIDE - 72) { u.width(it, TEXT) }, TEXT, tx, u.mid(TEXT, y, FIELD), Theme.PAPER)
        u.fill(end + 2, y + (FIELD - 24) / 2, 2f, 24f, u.accent.color)
        val top = y + FIELD + 12
        for (r in LETTERS.indices) for (c in 0..6) {
            val kx = x + c * (KEY + GAP); val ky = top + r * (KEY + GAP)
            key(u, kx, ky, KEY, r * 7 + c, false)
            u.textMid(LETTERS[r].substring(c, c + 1), TEXT, kx + KEY / 2, u.mid(TEXT, ky, KEY), Theme.PAPER)
        }
        val ky = top + 6 * (KEY + GAP); var kx = x
        for (c in 0..2) {
            val w = if (c == 1) PART else 2 * PART
            key(u, kx, ky, w, 42 + c, c == 2)
            if (c < 2) u.icon(if (c == 0) "space" else "backspace", 24f, kx + (w - 24) / 2, ky + (KEY - 24) / 2, Theme.PAPER)
            else {
                val l = kx + (w - 30 - u.width("Search", TEXT)) / 2
                u.icon("search", 22f, l, ky + (KEY - 22) / 2, u.accent.color); u.text("Search", TEXT, l + 30, u.mid(TEXT, ky, KEY), u.accent.color)
            }
            kx += w + GAP
        }
    }

    private fun key(u: Ui, x: Float, y: Float, w: Float, i: Int, lit: Boolean) {
        val k = strength[i].at(u.now)
        if (k < 1) u.ring(x, y, w, KEY, 9f, -1.5f, 1.5f, if (lit) faded(u.accent.color, 1.0 - k) else Theme.paper(.20 * (1 - k)))
        if (k <= 0) return
        if (Theme.look.glass) u.pane(x, y, w, KEY, 9f, k) else u.round(x, y, w, KEY, 9f, faded(u.accent.color, .14 * k))
        u.ring(x, y, w, KEY, 9f, -2f, 2f, faded(u.accent.color, k.toDouble()))
    }
}

/** The end of [query] that fits into [w], so that what's being typed stays in view. */
fun tail(query: String, w: Float, width: (String) -> Float): String {
    var s = query
    if (width(s) <= w) return s
    while (s.isNotEmpty()) { s = s.substring(s.offsetByCodePoints(0, 1)); if (width("…$s") <= w) break }
    return "…$s"
}

private val QUERY = Type(Face.FIGTREE, 26f)
const val QUERY_HIGH = 52f
/** What was searched for, over the results. */
fun Ui.query(s: String, x: Float, y: Float, most: Float) {
    val t = fit(s, QUERY, most - 68); val w = ceil(68 + width(t, QUERY))
    ring(x, y, w, QUERY_HIGH, QUERY_HIGH / 2, -1.5f, 1.5f, Theme.paper(.30))
    icon("search", 22f, x + 16, y + (QUERY_HIGH - 22) / 2, Theme.INK2)
    text(t, QUERY, x + 48, mid(QUERY, y, QUERY_HIGH), Theme.PAPER)
}
