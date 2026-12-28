package com.nxextras.music.boombrick

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The colours, and the one a cover gives the whole screen, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0):
 * internal/theme, internal/app/accent.go, internal/ui/widgets/art.go.
 */

/** A colour in Björn Ottosson's Oklab, where halfway between two colours also looks like halfway. */
class Oklab(val l: Double, val a: Double, val b: Double) {
    val chroma: Double get() = hypot(a, b)
    /** In degrees, from 0 up to 360. */
    val hue: Double get() = (atan2(b, a) * 180 / PI).let { if (it < 0) it + 360 else it }

    /** The nearest colour a screen can show, as Android writes it. */
    fun argb(alpha: Double = 1.0): Int {
        val x = (l + .3963377774 * a + .2158037573 * b).pow(3)
        val y = (l - .1055613458 * a - .0638541728 * b).pow(3)
        val z = (l - .0894841775 * a - 1.2914855480 * b).pow(3)
        return part(alpha) shl 24 or
            (part(encode(4.0767416621 * x - 3.3077115913 * y + .2309699292 * z)) shl 16) or
            (part(encode(-1.2684380046 * x + 2.6097574011 * y - .3413193965 * z)) shl 8) or
            part(encode(-.0041960863 * x - .7034186147 * y + 1.7076147010 * z))
    }

    fun mix(to: Oklab, t: Double) = Oklab(l + (to.l - l) * t, a + (to.a - a) * t, b + (to.b - b) * t)

    companion object {
        /** The same for a colour as Android writes it. How much it covers is left out. */
        fun of(argb: Int): Oklab {
            val r = LINEAR[argb shr 16 and 255]; val g = LINEAR[argb shr 8 and 255]; val b = LINEAR[argb and 255]
            val x = cbrt(.4122214708 * r + .5363325363 * g + .0514459929 * b)
            val y = cbrt(.2119034982 * r + .6806995451 * g + .1073969566 * b)
            val z = cbrt(.0883024619 * r + .2817188376 * g + .6299787005 * b)
            return Oklab(.2104542553 * x + .7936177850 * y - .0040720468 * z, 1.9779984951 * x - 2.4285922050 * y + .4505937099 * z,
                .0259040371 * x + .7827717662 * y - .8086757660 * z)
        }

        private val LINEAR = DoubleArray(256) { val x = it / 255.0; if (x <= .04045) x / 12.92 else ((x + .055) / 1.055).pow(2.4) }
        private fun encode(v: Double): Double { val x = v.coerceIn(0.0, 1.0); return if (x <= .0031308) x * 12.92 else 1.055 * x.pow(1 / 2.4) - .055 }
        private fun part(x: Double) = (x.coerceIn(0.0, 1.0) * 255).roundToInt()
    }
}

/** The same colours by lightness, chroma and hue in degrees. */
fun oklch(l: Double, c: Double, h: Double) = Oklab(l, c * cos(h * PI / 180), c * sin(h * PI / 180))

/** [argb] covering [a] of what's below, from 0 to 1. */
fun faded(argb: Int, a: Double): Int = (a.coerceIn(0.0, 1.0) * 255).roundToInt() shl 24 or (argb and 0xffffff)

/** The colours of the [look] that's on. */
object Theme {
    var look = Look.all[0]
    val GROUND get() = look.ground
    val RAISED get() = look.raised
    val LIFTED get() = look.lifted
    val PAPER get() = look.paper
    val INK2 get() = look.ink2
    val INK3 get() = look.ink3
    val INK4 get() = look.ink4
    /** Gold in Boombrick: the A button, the settings, and what's wrong. */
    val KEY get() = look.key
    /** Behind a dialog, and under the progress on a cover. */
    val SCRIM get() = look.scrim
    val HINTS get() = look.hints
    val BADGE get() = look.badge
    val DANGER get() = if (look.light) RED_DARK else RED
    private val RED = oklch(.78, .11, 25.0).argb()
    private val RED_DARK = oklch(.50, .15, 25.0).argb()

    /** Hairlines, outlines and dimmed words. */
    fun paper(a: Double) = faded(PAPER, a)
}

/** The colours the screen takes from the cover of what plays: [color] for all that's chosen, [glow] for the light behind it. */
data class Accent(val hue: Double, val color: Int, val glow: Int) {
    /** Behind the chosen row. */
    val tint: Int get() = faded(color, .14)

    fun mix(to: Accent, t: Double) = Accent(to.hue, mix(color, to.color, t), mix(glow, to.glow, t))

    companion object {
        /** For a grey cover, or none. */
        val GOLD = Accent(75.0, 0xffe1ad66.toInt(), oklch(.30, .04, 75.0).argb())

        fun of(hue: Double, chroma: Double) = Accent(hue, oklch(.80, chroma.coerceIn(.06, .14), hue).argb(), oklch(.34, min(chroma, .09), hue).argb())

        private fun mix(a: Int, b: Int, t: Double) = Oklab.of(a).mix(Oklab.of(b), t).argb()

        /**
         * The hue most of a picture has and how strong it is, or null for a grey one. Hues are counted in steps of ten
         * degrees, each together with its two neighbours, so that one on the edge of a step isn't split. [px] are samples
         * from all over the picture.
         */
        fun main(px: IntArray): Pair<Double, Double>? {
            val n = 36
            val count = IntArray(n); val strong = DoubleArray(n); val x = DoubleArray(n); val y = DoubleArray(n)
            var all = 0
            for (p in px) {
                if (p ushr 24 < 128) continue
                all++
                val c = Oklab.of(p); val s = c.chroma
                if (s <= .04) continue
                val i = (c.hue / 10).toInt() % n
                count[i]++; strong[i] += s; x[i] += c.a / s; y[i] += c.b / s
            }
            fun around(i: Int) = listOf((i + n - 1) % n, i, (i + 1) % n)
            val best = (0 until n).maxByOrNull { i -> around(i).sumOf { count[it] } }!!
            val votes = around(best).sumOf { count[it] }
            if (votes == 0 || votes * 100 < all * 3) return null
            return Oklab(0.0, around(best).sumOf { x[it] }, around(best).sumOf { y[it] }).hue to around(best).sumOf { strong[it] } / votes
        }
    }
}

/** Takes the screen from one accent to the next in 600 ms. */
class AccentFade(first: Accent) {
    var from = first; private set
    var to = first; private set
    private var start = 0L
    private var running = false

    /** A change of mind starts from whichever of the two was nearer, because the backgrounds of those are ready. */
    fun set(a: Accent, now: Long) {
        if (a == to) return
        if (along(now) >= .5f) from = to
        to = a; start = now; running = true
    }

    private fun along(now: Long) = if (running) ((now - start) / 600f).coerceIn(0f, 1f) else 1f
    fun moving(now: Long) = along(now) < 1
    /** How far it is, from 0 to 1, slow at both ends. */
    fun part(now: Long): Float = inOut(along(now))

    fun at(now: Long): Accent {
        if (moving(now)) return if (from == to) to else from.mix(to, part(now).toDouble())
        from = to; running = false
        return to
    }
}

/** A cover for what has none: one of four patterns in a colour, both always the same for the same name. */
data class Placeholder(val hue: Double, val kind: Int, val letter: String) {
    companion object {
        fun of(name: String): Placeholder {
            val v = name.toByteArray().fold(0x811c9dc5L) { h, b -> (h xor (b.toLong() and 255)) * 16777619 and 0xffffffff }
            val c = name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: ""
            return Placeholder((v % 360).toDouble(), (v / 360 % 4).toInt(), c)
        }
    }
}
