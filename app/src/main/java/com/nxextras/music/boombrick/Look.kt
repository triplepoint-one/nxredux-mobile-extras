package com.nxextras.music.boombrick

import kotlin.math.floor

/**
 * A colour theme. [covers]: what's chosen takes its colour from the cover of what plays, otherwise it's always [plain].
 * [glass]: panes of smoky glass instead of Boombrick's thick rings. [key] is for the A button, the settings and warnings.
 */
class Look(
    val id: String, val name: String, val about: String, val plain: Accent, val covers: Boolean = false, val glass: Boolean = true, val light: Boolean = false,
    val ground: Int = grey(0x0c), val raised: Int = grey(0x1b), val lifted: Int = grey(0x26),
    val paper: Int = grey(0xf4), val ink2: Int = grey(0xcf), val ink3: Int = grey(0xa3), val ink4: Int = grey(0x5a),
    val key: Int = plain.color, val scrim: Int = 0x99000000.toInt(), val hints: Int = 0x66000000, val badge: Int = grey(0),
) {
    /** A grey cover, or none, leaves the theme's own colour. */
    fun accent(cover: Accent?): Accent = if (!covers || cover == null || cover == Accent.GOLD) plain else cover

    /** The colours of a drawn cover: the theme's own, a little lighter or darker from name to name. The original draws them in every colour. */
    fun dress(p: Placeholder): Dress {
        if (!glass) return Dress(p.hue)
        val own = Oklab.of(plain.color); val shade = (p.hue / 359 - .5) * .16
        return if (own.chroma < .01) Dress(0.0, 0.0, shade) else Dress(own.hue + (p.hue / 359 - .5) * 16, .6, shade, .35)
    }

    companion object {
        private fun grey(v: Int) = 255 shl 24 or v * 0x010101
        private val WHITE = Accent(0.0, grey(0xff), grey(0x34))
        private fun of(hue: Double, chroma: Double, glow: Double = .05) = Accent.of(hue, chroma).copy(glow = oklch(.30, glow, hue).argb())

        val all = listOf(
            Look("smoke", "Smoke", "Black to white. The covers bring the colour", WHITE),
            Look("cover", "Cover", "Smoke, lit in the colour of what plays", WHITE, covers = true),
            Look("amber", "Amber", "Smoke by lamplight", of(75.0, .12)),
            Look("ember", "Ember", "Smoke over a fire", of(42.0, .14)),
            Look("moss", "Moss", "Smoke in the woods", of(140.0, .10)),
            Look("plum", "Plum", "Smoke, late at night", of(330.0, .10)),
            Look("daylight", "Daylight", "White to black, for outside", Accent(0.0, grey(0x14), grey(0xff)), light = true,
                ground = grey(0xe4), raised = grey(0xfa), lifted = grey(0xff), paper = grey(0x14), ink2 = grey(0x3a), ink3 = grey(0x58), ink4 = grey(0xa8),
                scrim = 0x66000000, hints = 0x66ffffff, badge = grey(0xff)),
            Look("boombrick", "Boombrick", "The warm dark and gold of the original", Accent.GOLD, covers = true, glass = false,
                ground = 0xff171514.toInt(), raised = 0xff22201e.toInt(), lifted = 0xff2a2422.toInt(),
                paper = 0xfff3f2f2.toInt(), ink2 = 0xffd7d3d3.toInt(), ink3 = 0xffbab6b6.toInt(), ink4 = 0xff605d5d.toInt(),
                scrim = 0x990a0908.toInt(), hints = 0x8c0a0908.toInt(), badge = 0xff0a0908.toInt()),
        )
        fun of(id: String): Look = all.firstOrNull { it.id == id } ?: all[0]
    }
}

/** Colours for a drawn cover: [light] is added, [strength] multiplies, and [spread] is how much of a turn is left. */
class Dress(private val hue: Double, private val strength: Double = 1.0, private val light: Double = 0.0, private val spread: Double = 1.0) {
    fun color(l: Double, chroma: Double, turn: Double = 0.0): Int = oklch(l + light, chroma * strength, hue + turn * spread).argb()
}

/** Smoke that stands still: soft noise, pushed around by more of it. */
class Smoke {
    private fun dot(x: Int, y: Int): Float {
        var h = x * 374761393 + y * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xffff) / 65535f
    }
    private fun noise(x: Float, y: Float): Float {
        val i = floor(x).toInt(); val j = floor(y).toInt(); val u = soft(x - i); val v = soft(y - j)
        val a = dot(i, j); val b = dot(i + 1, j); val c = dot(i, j + 1); val d = dot(i + 1, j + 1)
        return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v
    }
    private fun soft(t: Float) = t * t * (3 - 2 * t)
    private fun cloud(x: Float, y: Float): Float { var s = 0f; var a = .6f; var f = 1f; repeat(3) { s += a * noise(x * f, y * f); a *= .42f; f *= 2.03f }; return s / .958f }

    /** How thick it is at ([x], [y]), both from 0 to 1 across the screen. */
    fun at(x: Float, y: Float): Float {
        val px = 2.2f * x + 7; val py = 1.9f * y + 3
        val qx = cloud(px, py); val qy = cloud(px + 5.2f, py + 1.3f)
        return soft(((cloud(px + 1.6f * qx, py + 1.6f * qy) - .2f) / .6f).coerceIn(0f, 1f))
    }
}
