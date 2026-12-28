package com.nxextras.lights

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * The colour a light should have for the part of a picture between [from] and [to] (0 is its left edge, 1 its right
 * one). Colourful parts count more than grey ones, or every game with a sky full of clouds would end up white. A dark
 * scene gives a dim light, a black one none.
 */
fun colourOf(px: IntArray, w: Int, h: Int, from: Float, to: Float): Int {
    if (w <= 0 || h <= 0 || px.size < w * h) return 0
    val x0 = (from * w).toInt().coerceIn(0, w - 1); val x1 = (to * w).roundToInt().coerceIn(x0 + 1, w)
    var r = 0.0; var g = 0.0; var b = 0.0; var sum = 0.0; var light = 0.0
    for (y in 0 until h) for (x in x0 until x1) {
        val p = px[y * w + x]
        val pr = p shr 16 and 255; val pg = p shr 8 and 255; val pb = p and 255
        val hi = max(pr, max(pg, pb)); val lo = min(pr, min(pg, pb))
        val k = .02 + (hi - lo) / 255.0
        r += pr * k; g += pg * k; b += pb * k; sum += k; light += hi
    }
    r /= sum; g /= sum; b /= sum
    val top = max(r, max(g, b))
    if (top < 3) return 0
    // Small lights wash colours out, so most of the grey in them goes.
    val grey = min(r, min(g, b)) * .7
    val scene = (light / (h * (x1 - x0)) / 255).coerceIn(.0, 1.0).pow(.7)
    val k = 255 * (.12 + .88 * scene) / (top - grey)
    fun c(v: Double) = ((v - grey) * k).roundToInt().coerceIn(0, 255)
    return c(r) shl 16 or (c(g) shl 8) or c(b)
}

/** One step from [old] to [new]; always at least one, so that it arrives. */
fun ease(old: Int, new: Int, amount: Float): Int {
    fun c(shift: Int): Int {
        val a = old shr shift and 255; val d = (new shr shift and 255) - a
        if (d == 0) return a
        val s = (d * amount).roundToInt()
        return a + if (s == 0) d.sign else s
    }
    return c(16) shl 16 or (c(8) shl 8) or c(0)
}
