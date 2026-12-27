package com.nxextras.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * Dot (MIT, evolver79: github.com/evolver79/nextui-dotui, pinned b1c4d06), the shared look of the Kino, Musicdisk,
 * Tuner and Speed paks, on an Android canvas at the Brick's 1024x768 (the Hammer's own size). The tokens and every
 * position are the C library's. The ground and the glass cards (sheen, rim, blurred shadow) are rendered per pixel
 * exactly as dot.c does and cached; text is placed with SDL_ttf's ascent/descent, so lines sit where they do on the
 * Brick. Only the parts the Speed pak uses are here (no posters, chips, toggles or sliders).
 */
object DotT {
    // colour
    const val GROUND_HI = 0x5b5b5b; const val GROUND_MID = 0x424242; const val GROUND_LO = 0x333333
    const val CARD = 0x0f0f10; const val GLASS = 0x0e1013; const val GLASS_A = 235
    const val ON_GROUND = 0xf2f2f0; const val RAISED = 0x1f1f20; const val TRACK = 0x444444
    const val LINE = 0x3a3a3a; const val PAPER = 0xededeb; const val INK = 0x111111
    const val TEXT = 0xf2f2f0; const val LABEL = 0x9d9d9a; const val DIM = 0x7a7a77
    const val ACCENT_SPEED = 0xbf7bff
    const val GOOD = 0x4fd18b; const val WARN = 0xf2b544; const val CRITICAL = 0xff6b61; const val INFO = 0x6fa8ff
    const val SERIES_1 = 0x6fa8ff
    // space and shape
    const val W = 1024; const val H = 768
    const val MARGIN = 40; const val GAP = 16; const val PAD = 24
    const val R_CARD = 30; const val R_ROW = 26
    const val ROW_H = 96; const val KEY = 62; const val PILL_H = 60; const val OPT_H = 64
    const val DOT_R = 4; const val DOT_PITCH = 18
    const val HEADER_Y = 34; const val CONTENT_TOP = 96; const val DOCK_H = 104
    const val DOCK_Y = H - DOCK_H; const val CONTENT_BOTTOM = DOCK_Y - 24; const val CONTENT_W = W - 2 * MARGIN
    const val OPT_PITCH = 72
    const val FADE_MS = 200
}

class DotTheme(val hi: Int, val mid: Int, val lo: Int, val accent: Int) {
    companion object { val SPEED = DotTheme(0x5a5287, 0x423a6a, 0x332c54, DotT.ACCENT_SPEED) }   // violet
}

enum class DotStyle(val font: String, val px: Int, val lh: Float, val track: Float, val upper: Boolean) {
    DISPLAY_XL("Doto-Black.ttf", 92, 1f, 0f, false), DISPLAY_L("Doto-Black.ttf", 70, 1f, 0f, false),
    DISPLAY_M("Doto-Black.ttf", 52, 1f, 0f, false), TITLE("Geist-SemiBold.ttf", 40, 1.15f, 0f, false),
    BODY("Geist-Medium.ttf", 32, 1.2f, 0f, false), BODY_S("Geist-Medium.ttf", 28, 1.3f, 0f, false),
    LABEL_T("GeistMono-Medium.ttf", 28, 1f, .08f, true), VALUE("GeistMono-Medium.ttf", 28, 1f, 0f, false),
    UI("Geist-Medium.ttf", 30, 1.2f, 0f, false), CHIP_T("Geist-Medium.ttf", 28, 1.2f, 0f, false),
    SMALL("Geist-Medium.ttf", 26, 1.2f, 0f, false), KEY_T("GeistMono-Medium.ttf", 26, 1f, 0f, false),
    KEY_WIDE("GeistMono-Medium.ttf", 24, 1f, .04f, false), PILL_MONO("GeistMono-Medium.ttf", 24, 1f, .08f, true),
    PANEL_T("GeistMono-Medium.ttf", 26, 1f, .1f, true), VALUE_L("GeistMono-Medium.ttf", 32, 1f, 0f, false),
}

enum class DotAlign { LEFT, CENTER, RIGHT }

class DotHint(val key: String, val text: String)

class Dot(private var theme: DotTheme) {
    lateinit var c: Canvas
    /** The fade of everything drawn (dot_toast lowers it for its pill). */
    var alpha = 255
    val accent get() = theme.accent

    private class Font(face: Typeface, px: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = px.toFloat(); isSubpixelText = true }
        val asc: Int        // TTF_FontAscent: the ascender rounded up
        val fh: Int         // TTF_FontAscent - TTF_FontDescent
        init {
            val fm = paint.fontMetrics
            asc = ceil(-fm.ascent).toInt()
            fh = asc + floor(fm.descent).toInt()
        }
    }
    private val fonts = DotStyle.entries.associateWith { Font(NxFonts.typeface(it.font) ?: Typeface.DEFAULT, it.px) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f }
    private val img = Paint(Paint.FILTER_BITMAP_FLAG)
    private val rf = RectF()

    fun setTheme(t: DotTheme) { theme = t }

    // ------------------------------------------------------------------------------------------------ text

    fun lineH(st: DotStyle) = (st.lh * st.px + .5f).toInt()

    private fun charW(f: Font, ch: String) = Math.round(f.paint.measureText(ch))
    private fun tracked(st: DotStyle) = (st.track * st.px + .5f).toInt()

    private fun measure(st: DotStyle, s: String): Int {
        val f = fonts.getValue(st)
        if (st.track == 0f) return Math.round(f.paint.measureText(s))
        val tr = tracked(st)
        var w = 0; var i = 0
        while (i < s.length) { val n = Character.charCount(s.codePointAt(i)); w += charW(f, s.substring(i, i + n)) + tr; i += n }
        return w
    }

    /** prep: uppercase when the style says so, then cut with an ellipsis to fit maxw. */
    private fun prep(st: DotStyle, s: String, maxw: Int): String {
        val buf = if (st.upper) s.uppercase() else s
        if (maxw <= 0 || measure(st, buf) <= maxw) return buf
        var len = buf.length
        var tmp = buf
        while (len > 0) {
            len = buf.offsetByCodePoints(len, -1)
            while (len > 0 && buf[len - 1] == ' ') len--
            tmp = buf.substring(0, len) + "…"
            if (measure(st, tmp) <= maxw) break
        }
        return tmp
    }

    fun textW(st: DotStyle, s: String) = measure(st, prep(st, s, 0))

    private fun drawRun(st: DotStyle, s: String, x: Int, top: Int, rgb: Int) {
        val f = fonts.getValue(st)
        f.paint.color = argb(rgb, 255)
        val base = (top + f.asc).toFloat()
        if (st.track == 0f) { c.drawText(s, x.toFloat(), base, f.paint); return }
        val tr = tracked(st)
        var px = x; var i = 0
        while (i < s.length) {
            val n = Character.charCount(s.codePointAt(i)); val ch = s.substring(i, i + n)
            c.drawText(ch, px.toFloat(), base, f.paint)
            px += charW(f, ch) + tr; i += n
        }
    }

    /** text_c: the glyph box centred on cy. Returns the drawn width. */
    fun textC(st: DotStyle, s: String, x: Int, cy: Int, rgb: Int, align: DotAlign = DotAlign.LEFT, maxw: Int = 0): Int {
        val t = prep(st, s, maxw)
        val w = measure(st, t)
        val dx = when (align) { DotAlign.CENTER -> x - w / 2; DotAlign.RIGHT -> x - w; else -> x }
        if (t.isNotEmpty()) drawRun(st, t, dx, cy - fonts.getValue(st).fh / 2, rgb)
        return w
    }

    /** dot_text: y is the top of the style's CSS line box. */
    fun text(st: DotStyle, s: String, x: Int, y: Int, rgb: Int, align: DotAlign = DotAlign.LEFT, maxw: Int = 0) =
        textC(st, s, x, y + lineH(st) / 2, rgb, align, maxw)

    // ------------------------------------------------------------------------------------------------ shapes

    private fun argb(rgb: Int, a: Int) = ((a * alpha / 255) shl 24) or (rgb and 0xFFFFFF)

    fun rect(x: Int, y: Int, w: Int, h: Int, r: Int, rgb: Int, a: Int = 255) {
        if (w <= 0 || h <= 0) return
        fill.color = argb(rgb, a)
        rf.set(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat())
        if (r <= 0) c.drawRect(rf, fill) else c.drawRoundRect(rf, r.toFloat(), r.toFloat(), fill)
    }
    fun circle(cx: Int, cy: Int, r: Int, rgb: Int) = rect(cx - r, cy - r, 2 * r, 2 * r, r, rgb)
    fun adot(x: Int, y: Int, rgb: Int) = rect(x, y, 14, 14, 7, rgb)

    /** A glass row: translucent body and a light hairline rim. */
    private fun glass(x: Int, y: Int, w: Int, h: Int, r: Int) {
        rect(x, y, w, h, r, DotT.GLASS, DotT.GLASS_A)
        ring.color = argb(0xffffff, 34)
        rf.set(x + .5f, y + .5f, x + w - .5f, y + h - .5f)
        c.drawRoundRect(rf, r - .5f, r - .5f, ring)
    }

    // --- per-pixel textures, as dot.c bakes them --------------------------------------------------------------

    private val bitmaps = HashMap<String, Bitmap>()

    private fun clampf(v: Float, a: Float, b: Float) = if (v < a) a else if (v > b) b else v
    private fun sdRrect(px: Float, py: Float, x: Float, y: Float, w: Float, h: Float, r: Float): Float {
        val qx = abs(px - (x + w / 2)) - (w / 2 - r); val qy = abs(py - (y + h / 2)) - (h / 2 - r)
        val ox = max(qx, 0f); val oy = max(qy, 0f)
        return sqrt(ox * ox + oy * oy) + min(max(qx, qy), 0f) - r
    }
    private fun cov(px: Float, py: Float, x: Float, y: Float, w: Float, h: Float, r: Float) =
        clampf(.5f - sdRrect(px, py, x, y, w, h, r), 0f, 1f)

    /** Straight-alpha "over" of one colour at coverage a. */
    private fun over(dst: Int, rgb: Int, a: Float): Int {
        if (a <= 0f) return dst
        val da = (dst ushr 24) / 255f; val oa = a + da * (1 - a)
        var o = 0
        for (sh in 0 until 24 step 8) {
            val cc = ((rgb shr sh and 255) * a + (dst shr sh and 255) * da * (1 - a)) / oa
            o = o or ((cc + .5f).toInt() shl sh)
        }
        return o or ((oa * 255 + .5f).toInt() shl 24)
    }

    /** Box blur of an alpha plane, three passes per axis (close to a Gaussian of sigma). */
    private fun blur(a: FloatArray, w: Int, h: Int, sigma: Float) {
        val rad = (sqrt(12 * sigma * sigma / 3 + 1) / 2).toInt()
        if (rad < 1) return
        val tmp = FloatArray(max(w, h))
        for (pass in 0 until 6) {
            val horiz = pass < 3; val len = if (horiz) w else h; val lines = if (horiz) h else w; val step = if (horiz) 1 else w
            for (l in 0 until lines) {
                val base = if (horiz) l * w else l
                var sum = 0f
                for (i in -rad..rad) if (i in 0 until len) sum += a[base + i * step]
                for (i in 0 until len) {
                    tmp[i] = sum / (2 * rad + 1)
                    val add = i + rad + 1; val sub = i - rad
                    if (add < len) sum += a[base + add * step]
                    if (sub >= 0) sum -= a[base + sub * step]
                }
                for (i in 0 until len) a[base + i * step] = tmp[i]
            }
        }
    }

    private val SHADOW_PAD = 46

    /** tex_card: glass body with a sheen at the top, a light rim, and the guide's shadow (0 10px 24px .28). */
    private fun cardBitmap(w: Int, h: Int, r: Int): Bitmap = bitmaps.getOrPut("card:$w:$h:$r") {
        val p = SHADOW_PAD; val ww = w + 2 * p; val hh = h + 2 * p
        val a = FloatArray(ww * hh)
        for (y in 0 until hh) for (x in 0 until ww)
            a[y * ww + x] = .28f * cov(x + .5f, y + .5f, p.toFloat(), (p + 10).toFloat(), w.toFloat(), h.toFloat(), r.toFloat())
        blur(a, ww, hh, 12f)
        val px = IntArray(ww * hh)
        for (y in 0 until hh) {
            val t = clampf((y - p) / h.toFloat(), 0f, 1f)
            for (x in 0 until ww) {
                val fx = x + .5f; val fy = y + .5f
                val inn = cov(fx, fy, p.toFloat(), p.toFloat(), w.toFloat(), h.toFloat(), r.toFloat())
                val rim = inn - cov(fx, fy, p + 1.5f, p + 1.5f, w - 3f, h - 3f, r - 1.5f)
                var o = 0
                o = over(o, 0x000000, a[y * ww + x] * (1 - inn))
                o = over(o, DotT.GLASS, inn * DotT.GLASS_A / 255f)
                o = over(o, 0xffffff, inn * clampf(.07f * (1 - t / .45f), 0f, 1f))
                o = over(o, 0xffffff, rim * (.22f - .14f * t))
                px[y * ww + x] = o
            }
        }
        Bitmap.createBitmap(px, ww, hh, Bitmap.Config.ARGB_8888)
    }

    fun card(x: Int, y: Int, w: Int, h: Int) {
        img.alpha = alpha
        c.drawBitmap(cardBitmap(w, h, DotT.R_CARD), (x - SHADOW_PAD).toFloat(), (y - SHADOW_PAD).toFloat(), img)
    }

    /** dot_ground: CSS radial-gradient(120% 90% at top left, hi, mid 70%, lo) with a 4x4 ordered dither. */
    fun ground() {
        val g = bitmaps.getOrPut("ground:${theme.hi}:${theme.mid}:${theme.lo}") {
            val bayer = arrayOf(intArrayOf(0, 8, 2, 10), intArrayOf(12, 4, 14, 6), intArrayOf(3, 11, 1, 9), intArrayOf(15, 7, 13, 5))
            val rx = DotT.W * 1.2f; val ry = DotT.H * .9f
            val px = IntArray(DotT.W * DotT.H)
            for (y in 0 until DotT.H) for (x in 0 until DotT.W) {
                val dx = (x + .5f) / rx; val dy = (y + .5f) / ry; val t = sqrt(dx * dx + dy * dy)
                val a = if (t < .7f) theme.hi else theme.mid; val b = if (t < .7f) theme.mid else theme.lo
                val u = if (t < .7f) t / .7f else clampf((t - .7f) / .3f, 0f, 1f)
                val dith = (bayer[y and 3][x and 3] / 16f - .5f) * 3
                var o = 0xff000000.toInt()
                for (sh in 0 until 24 step 8) {
                    val av = (a shr sh and 255).toFloat(); val bv = (b shr sh and 255).toFloat()
                    o = o or (clampf(av + (bv - av) * u + dith + .5f, 0f, 255f).toInt() shl sh)
                }
                px[y * DotT.W + x] = o
            }
            Bitmap.createBitmap(px, DotT.W, DotT.H, Bitmap.Config.ARGB_8888)
        }
        img.alpha = alpha
        c.drawBitmap(g, 0f, 0f, img)
    }

    // ------------------------------------------------------------------------------------------------ components

    fun header(crumb: String?, count: String?) {
        val col = DotT.ON_GROUND
        val room = DotT.W - 2 * DotT.MARGIN
        // the title is always whole. If there isn't room for both, the text on the right is cut short
        val title = if (crumb != null) minOf(textW(DotStyle.LABEL_T, crumb), room) else 0
        if (crumb != null) text(DotStyle.LABEL_T, crumb, DotT.MARGIN, 30, col, DotAlign.LEFT, room)
        if (count != null) text(DotStyle.LABEL_T, count, DotT.W - DotT.MARGIN, 30, col, DotAlign.RIGHT, room - title - 40)
    }

    /** List row (h 96): sub = second line, meta = right-aligned value. */
    fun row(x: Int, y: Int, w: Int, name: String, sub: String?, meta: String?, focus: Boolean) {
        if (focus) rect(x, y, w, DotT.ROW_H, DotT.R_ROW, DotT.PAPER) else glass(x, y, w, DotT.ROW_H, DotT.R_ROW)
        val tx = x + 24; var right = x + w - 24; val cy = y + DotT.ROW_H / 2
        if (!meta.isNullOrEmpty()) right -= textC(DotStyle.VALUE, meta, right, cy, if (focus) 0x333333 else DotT.LABEL, DotAlign.RIGHT) + 18
        val nc = if (focus) DotT.INK else DotT.TEXT
        if (sub != null) {
            textC(DotStyle.BODY, name, tx, y + 32, nc, DotAlign.LEFT, right - tx)
            textC(DotStyle.SMALL, sub, tx, y + 68, if (focus) 0x444444 else DotT.LABEL, DotAlign.LEFT, right - tx)
        } else textC(DotStyle.BODY, name, tx, cy, nc, DotAlign.LEFT, right - tx)
    }

    private fun keyW(key: String): Int = if (key.toByteArray().size > 1) textW(DotStyle.KEY_WIDE, key) + 40 else DotT.KEY

    /** dot_key: off 1 disabled, 2+ on dark glass. Returns the width. */
    fun key(x: Int, y: Int, key: String, primary: Boolean, off: Int): Int {
        val w = keyW(key); val cy = y + DotT.KEY / 2
        val bg = if (primary) DotT.PAPER else if (off != 0) DotT.RAISED else DotT.CARD
        val fg = if (primary) DotT.INK else if (off == 1) DotT.DIM else DotT.TEXT
        if (!primary && off >= 2) rect(x, y, w, DotT.KEY, DotT.KEY / 2, 0xffffff, 40) else rect(x, y, w, DotT.KEY, DotT.KEY / 2, bg)
        textC(if (key.toByteArray().size > 1) DotStyle.KEY_WIDE else DotStyle.KEY_T, key, x + w / 2, cy, fg, DotAlign.CENTER)
        return w
    }

    fun pill(x0: Int, y: Int, s: String, adot: Boolean, mono: Boolean, align: DotAlign): Int {
        val st = if (mono) DotStyle.PILL_MONO else DotStyle.UI
        val w = 48 + (if (adot) 28 else 0) + textW(st, s)
        val x = when (align) { DotAlign.RIGHT -> x0 - w; DotAlign.CENTER -> x0 - w / 2; else -> x0 }
        rect(x, y, w, DotT.PILL_H, DotT.PILL_H / 2, DotT.CARD, 219)
        var tx = x + 24
        if (adot) { adot(tx, y + (DotT.PILL_H - 14) / 2, theme.accent); tx += 28 }
        textC(st, s, tx, y + DotT.PILL_H / 2, DotT.TEXT)
        return w
    }

    fun toast(s: String, a: Float) {
        val keep = alpha
        alpha = (clampf(a, 0f, 1f) * keep).toInt()
        pill(DotT.W / 2, DotT.DOCK_Y - 92, s, true, false, DotAlign.CENTER)
        alpha = keep
    }

    /** dot_progress: a row of dots, lit up to frac (h 24). */
    fun progress(x: Int, y: Int, w: Int, frac: Float) {
        val lit = clampf(frac, 0f, 1f) * w
        var i = 0
        while (i * DotT.DOT_PITCH + DotT.DOT_PITCH / 2 + DotT.DOT_R <= w) {
            val cc = i * DotT.DOT_PITCH + DotT.DOT_PITCH / 2f
            circle(x + cc.toInt(), y + 12, DotT.DOT_R, if (cc <= lit) DotT.TEXT else DotT.TRACK)
            i++
        }
    }

    /** Option row inside a padded card: label left, value right. */
    fun opt(x: Int, y: Int, w: Int, label: String, value: String?) {
        val vw = if (value != null) textW(DotStyle.VALUE, value) else 0
        textC(DotStyle.UI, label, x, y + DotT.OPT_H / 2, DotT.TEXT, DotAlign.LEFT, w - vw - 24)
        if (value != null) textC(DotStyle.VALUE, value, x + w, y + DotT.OPT_H / 2, 0xa9a9a6, DotAlign.RIGHT)
    }

    /** Padded card with a heading; returns the y where its content starts. */
    fun panel(x: Int, y: Int, w: Int, h: Int, label: String?): Int {
        card(x, y, w, h)
        if (label == null) return y + DotT.PAD
        text(DotStyle.PANEL_T, label, x + 30, y + DotT.PAD, DotT.LABEL, DotAlign.LEFT, w - 60)
        return y + DotT.PAD + 26 + 20
    }

    /** The dock: full-bleed dark glass along the bottom with up to four hints, the first one primary. */
    fun dock(hints: List<DotHint>) {
        val h = hints.take(4); val n = h.size
        rect(0, DotT.DOCK_Y, DotT.W, DotT.H - DotT.DOCK_Y, 0, DotT.GLASS, 140)
        var total = 0; val cy = DotT.DOCK_Y + DotT.DOCK_H / 2
        var gap = 44; val room = DotT.W - 2 * DotT.MARGIN - 48
        for (k in h) total += keyW(k.key) + 14 + textW(DotStyle.UI, k.text)
        if (n > 1 && total + gap * (n - 1) > room) gap = max(20, (room - total) / (n - 1))
        total += gap * (n - 1)
        var x = DotT.W / 2 - total / 2
        h.forEachIndexed { i, k ->
            x += key(x, cy - DotT.KEY / 2, k.key, i == 0, 3) + 14
            x += textC(DotStyle.UI, k.text, x, cy, DotT.TEXT) + gap
        }
    }
}
