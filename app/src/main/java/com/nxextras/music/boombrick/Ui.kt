package com.nxextras.music.boombrick

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import java.nio.ByteBuffer
import java.text.BreakIterator
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sqrt

/*
 * The drawing kit, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/ui/context.go, internal/ui/raster,
 * internal/ui/text, internal/ui/widgets/background.go and art.go.
 */

/** The sheet everything is laid out on. The Hammer Pro's screen has a quarter more dots each way. */
const val W = 819.2f
const val H = 614.4f

enum class Face(val file: String) {
    OUTFIT("Outfit-Regular"), OUTFIT_BOLD("Outfit-SemiBold"), FIGTREE("Figtree-Regular"), FIGTREE_BOLD("Figtree-SemiBold"), FIGTREE_ITALIC("Figtree-Italic")
}

/** A face at a size. [even] makes all figures equally wide, so that a running time stands still. */
data class Type(val face: Face, val size: Float, val even: Boolean = false)

object Types {
    val TITLE = Type(Face.OUTFIT_BOLD, 44f)
    val HEADING = Type(Face.OUTFIT_BOLD, 34f)
    val TAB = Type(Face.OUTFIT_BOLD, 30f)
    val BODY = Type(Face.FIGTREE, 28f)
    val META = Type(Face.FIGTREE, 22f)
    val EVEN = Type(Face.FIGTREE, 22f, even = true)
    val SMALL = Type(Face.FIGTREE, 20f)
}

/** What the line at the top shows. [battery] is -1 when there is none. */
class Status(val time: String = "", val song: String = "", val online: Boolean = true, val device: String = "", val battery: Int = -1)

/** What stands for an album, an artist or a station: its cover, and a pattern made from its [name] where there is none (yet). */
class Art(val name: String, val cover: CoverOf? = null, val letter: Boolean = false)

/** What lies behind a page: light from the corner, from behind the cover, none, or from above in gold. */
enum class Ground { TAB, PLAYING, FLAT, STATE }

/** A picture ready to be drawn with round corners. [since] is when it came, for fading it in. */
class Picture(val bmp: Bitmap, val since: Long = 0) {
    internal val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
}

/** What a page draws with. Everything is in units of the sheet ([W] by [H]). One for the whole player, used by the screen's thread only. */
class Ui(ctx: Context, val covers: Covers) {
    lateinit var c: Canvas; private set
    var now = 0L; private set
    var status = Status()
    /** The tabs there are. */
    var names = listOf<String>()
    var accent = Accent.GOLD; private set
    /** How much of what's drawn covers what's below: a page that slides in fades in with it. */
    var alpha = 1f
    /** Something is still fading in, so there has to be another picture. */
    var busy = false; private set
    /** The words on the page, for TalkBack. */
    val said = ArrayList<String>()

    private var scale = 1.25f
    private var left = 0f; private var top = 0f         // what's left over at the sides, on a screen of another shape
    private var loose = 0                               // inside something that grows or slides: no rounding to whole dots
    private var from = Accent.GOLD; private var to = Accent.GOLD; private var part = 1f

    /** Changes the colours of everything. */
    fun look(l: Look) { Theme.look = l; lights.evictAll(); veil.shader = veilOf() }

    fun frame(canvas: Canvas, w: Float, h: Float, at: Long, fade: AccentFade, what: () -> Unit) {
        c = canvas; now = at; alpha = 1f; busy = false; said.clear()
        val k = min(w / W, h / H)
        if (k != scale) { scale = k; masks.evictAll(); drawn.evictAll() }
        left = round((w - W * k) / 2) / k; top = round((h - H * k) / 2) / k
        accent = fade.at(at); from = fade.from; to = fade.to; part = fade.part(at)
        val n = c.save()
        c.scale(k, k); c.translate(left, top)
        what()
        c.restoreToCount(n)
    }

    /* ------------------------------------------------------------------------------------------ moving, clipping */

    inline fun clip(x: Float, y: Float, w: Float, h: Float, what: () -> Unit) { val n = c.save(); c.clipRect(x, y, x + w, y + h); what(); c.restoreToCount(n) }
    /** Everything in [what] [k] times as large, seen from ([x], [y]). */
    inline fun scaled(x: Float, y: Float, k: Float, what: () -> Unit) { if (k == 1f) { what(); return }; val n = open(); c.scale(k, k, x, y); what(); shut(n) }
    /** Everything in [what] moved to the right and faded, as a page on its way in. */
    inline fun layer(a: Float, dx: Float, what: () -> Unit) { val was = alpha; val n = open(); alpha = was * a; c.translate(dx, 0f); what(); shut(n); alpha = was }
    /** Everything in [what] exactly where it's told to be, between two dots if need be: for what creeps along. */
    inline fun loose(what: () -> Unit) { val n = open(); what(); shut(n) }
    @PublishedApi internal fun open(): Int { loose++; return c.save() }
    @PublishedApi internal fun shut(n: Int) { loose--; c.restoreToCount(n) }

    /** The nearest whole dot, so that edges are sharp. */
    private fun dot(v: Float) = if (loose > 0) v else round(v * scale) / scale
    private fun tint(col: Int): Int = if (alpha >= 1) col else ((col ushr 24) * max(alpha, 0f) + .5f).toInt() shl 24 or (col and 0xffffff)

    /* --------------------------------------------------------------------------------------------------- shapes */

    private val flat = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val soft = Paint(Paint.FILTER_BITMAP_FLAG)      // no smooth edges here: pieces next to each other would show a seam
    private val box = RectF()

    fun fill(x: Float, y: Float, w: Float, h: Float, col: Int) {
        flat.color = tint(col)
        val l = dot(x); val t = dot(y)
        c.drawRect(l, t, max(dot(x + w), l + 1 / scale), max(dot(y + h), t + 1 / scale), flat)
    }

    /** The whole width of the screen, past the sheet's own edges. */
    fun band(y: Float, h: Float, col: Int) = fill(-left, y, W + 2 * left, if (y + h >= H) h + top else h, col)

    fun round(x: Float, y: Float, w: Float, h: Float, r: Float, col: Int) {
        flat.color = tint(col); box.set(dot(x), dot(y), dot(x + w), dot(y + h)); c.drawRoundRect(box, r, r, flat)
    }

    /** A line [wide] units thick around a shape, [off] units away from its edge. Less than 0 is inside. */
    fun ring(x: Float, y: Float, w: Float, h: Float, r: Float, off: Float, wide: Float, col: Int) {
        line.color = tint(col); line.strokeWidth = wide
        val o = off + wide / 2
        box.set(dot(x) - o, dot(y) - o, dot(x + w) + o, dot(y + h) + o); c.drawRoundRect(box, max(r + o, 0f), max(r + o, 0f), line)
    }

    /** A pane of glass: lit from above, with an edge that catches the light. [k] is how much of it there is, [col] what it's lit in. */
    fun glass(x: Float, y: Float, w: Float, h: Float, r: Float, k: Float, col: Int = if (Theme.look.light) -1 else Theme.PAPER) {
        if (k <= 0) return
        val l = dot(x); val t = dot(y); val b = dot(y + h); val light = Theme.look.light
        fun down(top: Double, bottom: Double) = LinearGradient(0f, t, 0f, b, tint(faded(col, top * k)), tint(faded(col, bottom * k)), Shader.TileMode.CLAMP)
        box.set(l, t, dot(x + w), b)
        pane.style = Paint.Style.FILL; pane.shader = if (light) down(.80, .45) else down(.16, .05); c.drawRoundRect(box, r, r, pane)
        box.inset(.6f, .6f)
        pane.style = Paint.Style.STROKE; pane.strokeWidth = 1.2f; pane.shader = if (light) down(1.0, .5) else down(.62, .14); c.drawRoundRect(box, r - .6f, r - .6f, pane)
    }
    private val pane = Paint(Paint.ANTI_ALIAS_FLAG).apply { isDither = true }

    /** Light around a shape, none inside it. */
    fun glow(x: Float, y: Float, w: Float, h: Float, r: Float, spread: Float, blur: Float, col: Int) {
        val m = mask(Mask(0f, 0f, r, spread, blur)); val out = reach(spread, blur) / scale; val n = m.width / 2
        // One corner and its mirror images are all there is: the sides are alike all along and get stretched.
        val l = x - out; val t = y - out; val rr = x + w + out; val b = y + h + out
        val ex = min(n / scale, (rr - l) / 2); val ey = min(n / scale, (b - t) / 2)
        val sx = (ex * scale).toInt(); val sy = (ey * scale).toInt()
        soft.color = tint(col)
        val xs = floatArrayOf(l, l + ex, rr - ex, rr); val ys = floatArrayOf(t, t + ey, b - ey, b)
        val us = intArrayOf(0, sx, n, n + 1, m.width - sx, m.width); val vs = intArrayOf(0, sy, n, n + 1, m.height - sy, m.height)
        for (j in 0..2) for (i in 0..2) {
            if (i == 1 && j == 1 || xs[i + 1] <= xs[i] || ys[j + 1] <= ys[j]) continue
            cut.set(us[2 * i], vs[2 * j], us[2 * i + 1], vs[2 * j + 1]); box.set(xs[i], ys[j], xs[i + 1], ys[j + 1])
            c.drawBitmap(m, cut, box, soft)
        }
    }

    /** A soft shadow of a shape. */
    fun shadow(x: Float, y: Float, w: Float, h: Float, r: Float, blur: Float, col: Int) {
        val m = mask(Mask(w, h, r, 0f, blur)); val out = reach(0f, blur) / scale
        soft.color = tint(col); box.set(x - out, y - out, x + w + out, y + h + out)
        c.drawBitmap(m, null, box, soft)
    }

    private val cut = Rect()
    private data class Mask(val w: Float, val h: Float, val r: Float, val spread: Float, val blur: Float)
    private val masks = object : LruCache<Mask, Bitmap>(4 shl 20) { override fun sizeOf(k: Mask, v: Bitmap) = v.byteCount }
    private fun reach(spread: Float, blur: Float) = ceil((spread + blur) * scale) + 1

    /** How strong the light or the shadow is at every dot. Without a width it's the light: only the corners, two dots apart, and nothing inside. */
    private fun mask(k: Mask): Bitmap = masks.get(k) ?: run {
        val light = k.w == 0f; val down = if (light) 1f else 4f         // a shadow is so soft that a quarter of the dots will do
        val s = scale / down; val out = reach(k.spread, k.blur) / down; val r = k.r * s
        val w: Int; val h: Int
        if (light) { w = 2 * (out + ceil(r)).toInt() + 1; h = w } else { w = ceil(k.w * s + 2 * out).toInt(); h = ceil(k.h * s + 2 * out).toInt() }
        val hw = w / 2f - out; val hh = h / 2f - out; val sigma = k.blur * s / 2 * sqrt(2f)
        val a = ByteArray(w * h); var i = 0
        for (y in 0 until h) for (x in 0 until w) {
            val qx = abs(x + .5f - w / 2f) - (hw - r); val qy = abs(y + .5f - h / 2f) - (hh - r)
            val d = hypot(max(qx, 0f), max(qy, 0f)) + min(max(qx, qy), 0f) - r          // how far outside the shape, less than 0 inside
            val v = .5f * erfc((d - k.spread * s) / sigma) * if (light) (.5f + d).coerceIn(0f, 1f) else 1f
            a[i++] = (v * 255 + .5f).toInt().toByte()
        }
        Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8).also { it.copyPixelsFromBuffer(ByteBuffer.wrap(a)); masks.put(k, it) }
    }

    /** What a soft edge looks like: 2 far inside, 1 on the edge, 0 far outside. (Abramowitz and Stegun, 7.1.26) */
    private fun erfc(x: Float): Float {
        val t = 1 / (1 + .3275911f * abs(x))
        val y = ((((1.061405429f * t - 1.453152027f) * t + 1.421413741f) * t - .284496736f) * t + .254829592f) * t * exp(-x * x)
        return if (x < 0) 2 - y else y
    }

    fun icon(name: String, size: Float, x: Float, y: Float, col: Int, wide: Float = 2f, full: Boolean = false) {
        val n = c.save()
        c.translate(dot(x), dot(y)); c.scale(size / 24, size / 24)
        line.color = tint(col); line.strokeWidth = wide; if (full) line.style = Paint.Style.FILL_AND_STROKE
        c.drawPath(Icons.path(name), line)
        line.style = Paint.Style.STROKE
        c.restoreToCount(n)
    }

    /* ---------------------------------------------------------------------------------------------------- words */

    private val faces = Face.entries.associateWith { Typeface.createFromAsset(ctx.assets, "fonts/${it.file}.ttf") }
    /** How to write one [Type]. Heights are rounded up to whole dots of the Hammer's screen, so that the layout is the same on all others. */
    private inner class Pen(t: Type) {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = faces[t.face]; textSize = t.size; if (t.even) fontFeatureSettings = "tnum" }
        val up = ceil(-p.fontMetrics.ascent * 1.25f) / 1.25f
        val high = up + ceil(p.fontMetrics.descent * 1.25f) / 1.25f
    }
    private val pens = HashMap<Type, Pen>()
    private fun pen(t: Type) = pens.getOrPut(t) { Pen(t) }

    /** Writes [s] with the top of its line at [y] and says how wide it is. */
    fun text(s: String, t: Type, x: Float, y: Float, col: Int): Float {
        if (s.isEmpty()) return 0f
        val p = pen(t)
        p.p.color = tint(col)
        c.drawText(s, x, y + p.up, p.p)
        if (alpha >= 1) said += s
        return p.p.measureText(s)
    }
    fun textRight(s: String, t: Type, right: Float, y: Float, col: Int) { text(s, t, right - width(s, t), y, col) }
    fun textMid(s: String, t: Type, mid: Float, y: Float, col: Int) { text(s, t, mid - width(s, t) / 2, y, col) }
    fun width(s: String, t: Type): Float = pen(t).p.measureText(s)
    /** How high a line is, how far down in it the letters stand, and where it has to start to be in the middle of something. */
    fun high(t: Type) = pen(t).high
    fun base(t: Type) = pen(t).up
    fun mid(t: Type, y: Float, h: Float) = y + (h - high(t)) / 2

    private data class Cut(val s: String, val t: Type, val w: Int)
    private val fits = LruCache<Cut, String>(2000)
    /** [s], shortened with three dots where it's wider than [w]. Never cut inside a letter. */
    fun fit(s: String, t: Type, w: Float): String {
        val k = Cut(s, t, w.toInt())
        fits.get(k)?.let { return it }
        val p = pen(t).p
        val out = if (p.measureText(s) <= w) s else {
            val room = w - p.measureText("…")
            var n = if (room > 0) p.breakText(s, true, room, null) else 0
            BreakIterator.getCharacterInstance().run { setText(s); if (n in 1 until s.length && !isBoundary(n)) n = preceding(n) }
            s.take(n).trimEnd() + "…"
        }
        fits.put(k, out)
        return out
    }

    private val wraps = LruCache<Cut, List<String>>(64)
    /** [s] in lines no wider than [w]. */
    fun wrap(s: String, t: Type, w: Float): List<String> {
        val k = Cut(s, t, w.toInt())
        wraps.get(k)?.let { return it }
        val l = StaticLayout.Builder.obtain(s, 0, s.length, pen(t).p, w.toInt()).build()
        return (0 until l.lineCount).map { s.substring(l.getLineStart(it), l.getLineEnd(it)).trim() }.filter { it.isNotEmpty() }.also { wraps.put(k, it) }
    }

    private data class Lit(val s: String, val t: Type, val blur: Float)
    private val lits = object : LruCache<Lit, Bitmap>(4 shl 20) { override fun sizeOf(k: Lit, v: Bitmap) = v.byteCount }
    /** Light behind words written at the same place, [blur] wide. */
    fun textGlow(s: String, t: Type, x: Float, y: Float, blur: Float, col: Int) {
        if (s.isBlank()) return
        val p = pen(t); val pad = blur * 1.5f; val k = scale / 4
        val b = lits.get(Lit(s, t, blur)) ?: Bitmap.createBitmap(ceil((p.p.measureText(s) + 2 * pad) * k).toInt(), ceil((p.high + 2 * pad) * k).toInt(), Bitmap.Config.ALPHA_8).also {
            val q = Paint(p.p).apply { color = -1; maskFilter = BlurMaskFilter((blur / 2 - .5f) / .57735f, BlurMaskFilter.Blur.NORMAL) }
            Canvas(it).run { scale(k, k); drawText(s, pad, pad + p.up, q) }
            lits.put(Lit(s, t, blur), it)
        }
        soft.color = tint(col); box.set(x - pad, y - pad, x - pad + b.width / k, y - pad + b.height / k)
        c.drawBitmap(b, null, box, soft)
    }

    /* ------------------------------------------------------------------------------------- covers and backgrounds */

    fun art(a: Art, x: Float, y: Float, size: Float, r: Float) {
        val p = a.cover?.let { covers.get(it, ceil(size * scale).toInt()) }
        val k = if (p == null) 0f else ((now - p.since).toFloat() / Ms.COVER).coerceIn(0f, 1f)
        if (k < 1) { picture(pattern(a, size), x, y, size, r, 1f); ring(x, y, size, size, r, -.8f, .8f, 0x14ffffff) }
        if (p != null) picture(p, x, y, size, r, k)
        if (p != null && k < 1) busy = true
    }

    fun picture(p: Picture, x: Float, y: Float, size: Float, r: Float, a: Float) {
        val k = size / p.bmp.width; val n = c.save()
        c.translate(dot(x), dot(y)); c.scale(k, k)
        p.paint.alpha = (255 * a * alpha.coerceIn(0f, 1f) + .5f).toInt()
        c.drawRoundRect(0f, 0f, p.bmp.width.toFloat(), p.bmp.height.toFloat(), r / k, r / k, p.paint)
        c.restoreToCount(n)
    }

    private val drawn = object : LruCache<String, Picture>(12 shl 20) { override fun sizeOf(k: String, v: Picture) = v.bmp.byteCount }
    /** The cover of something that has none. */
    private fun pattern(a: Art, size: Float): Picture {
        val n = ceil(size * scale).toInt()
        val key = "${Theme.look.id} $n ${a.letter} ${a.name}"
        drawn.get(key)?.let { return it }
        val s = n.toFloat(); val f = Placeholder.of(a.name); val d = Theme.look.dress(f); val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); val cv = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun col(l: Double, ch: Double, turn: Double = 0.0) { p.color = d.color(l, ch, turn) }
        when (if (a.letter) 2 else f.kind) {
            0 -> {
                col(.46, .12); cv.drawPaint(p); col(.27, .096); cv.drawRect(0f, .64f * s, s, s, p)
                col(.84, .096, 25.0); cv.drawCircle(.68f * s, .36f * s, .21f * hypot(.68f, .64f) * s, p)
            }
            1 -> { col(.62, .12, 18.0); cv.drawPaint(p); col(.32, .12); for (i in 0..6) cv.drawRect(0f, s - (.15f * i + .11f) * s, s, s - .15f * i * s, p) }
            2 -> {
                col(.74, .12); cv.drawPaint(p); col(.62, .12, -15.0)
                cv.drawPath(Path().apply { moveTo(s, .2f * s); lineTo(s, s); lineTo(.2f * s, s); close() }, p)
                col(.26, .12); p.typeface = faces[Face.OUTFIT]; p.textSize = .9f * s
                val m = p.fontMetrics; cv.drawText(f.letter, .1f * s, 1.06f * s - .45f * s - (m.descent - m.ascent) / 2 - m.ascent, p)
            }
            else -> {
                val x = .42f * s; val y = .58f * s
                col(.30, .12); cv.drawRect(x, y, s, s, p); col(.56, .12, 40.0); cv.drawRect(0f, y, x, s, p)
                col(.76, .108); cv.drawRect(0f, 0f, x, y, p); col(.44, .12); cv.drawRect(x, 0f, s, y, p)
            }
        }
        return Picture(b).also { drawn.put(key, it) }
    }

    fun ground(g: Ground) {
        when {
            g == Ground.FLAT -> all(flat.apply { color = tint(Theme.GROUND) })
            g == Ground.STATE -> shade(g, Theme.look.plain, 1f)
            part < 1 -> { shade(g, from, 1f); shade(g, to, part) }
            else -> shade(g, to, 1f)
        }
        if (Theme.look.glass && g != Ground.FLAT) smoke(g)
    }
    private fun shade(g: Ground, a: Accent, k: Float) = all(lightOf(g, a).apply { alpha = (255 * k * this@Ui.alpha.coerceIn(0f, 1f) + .5f).toInt() })
    private fun all(p: Paint) = c.drawRect(-left, -top, W + left, H + top, p)

    /** Smoke over the light, thin enough to read through. It's made once, and grainy so that no steps show in it. */
    private fun smoke(g: Ground) {
        val b = smoke ?: Smoke().let { s ->
            val w = 1024; val h = 768; val step = 8; val across = w / step + 1; val grid = FloatArray(across * (h / step + 1)) { s.at(it % across * step / w.toFloat(), it / across * step / h.toFloat()) }
            val a = ByteArray(w * h); val rnd = java.util.Random(7)
            for (y in 0 until h) for (x in 0 until w) {
                val i = x / step; val j = y / step; val u = x % step / step.toFloat(); val v = y % step / step.toFloat(); val at = j * across + i
                val top = grid[at] + (grid[at + 1] - grid[at]) * u; val low = grid[at + across] + (grid[at + across + 1] - grid[at + across]) * u
                a[y * w + x] = ((top + (low - top) * v) * 235 + rnd.nextInt(20)).toInt().toByte()
            }
            Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8).also { it.copyPixelsFromBuffer(ByteBuffer.wrap(a)); smoke = it }
        }
        soft.color = tint(faded(Oklab.of(accent.glow).let { if (Theme.look.light) it.argb() else Oklab(.42, it.a * .8, it.b * .8).argb() }, if (g == Ground.PLAYING) .55 else .40))
        box.set(-left, -top, W + left, H + top); c.drawBitmap(b, null, box, soft)
    }
    private var smoke: Bitmap? = null

    private val lights = LruCache<Pair<Ground, Accent>, Paint>(8)
    /** A light that fades into the ground. The colours on the way are worked out here, because Android would mix them muddily. */
    private fun lightOf(g: Ground, a: Accent): Paint = lights.get(g to a) ?: run {
        val ground = Oklab.of(Theme.GROUND)
        val stops = when (g) {
            Ground.PLAYING -> if (Theme.look.glass) listOf(0f to Oklab.of(a.glow), .85f to ground) else listOf(0f to oklch(.36, .09, a.hue), .45f to oklch(.24, .05, a.hue), .85f to ground)
            else -> listOf(0f to Oklab.of(a.glow), .62f to ground)
        }
        val at = FloatArray(33) { it / 32f * stops.last().first }
        val cols = IntArray(33) { i ->
            val j = stops.indexOfLast { it.first <= at[i] }.coerceAtMost(stops.size - 2); val (p, x) = stops[j]; val (q, y) = stops[j + 1]
            x.mix(y, ((at[i] - p) / (q - p)).toDouble().coerceIn(0.0, 1.0)).argb()
        }
        Paint().apply {
            isDither = true
            shader = RadialGradient(0f, 0f, 1f, cols, at, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply {
                    when (g) {
                        Ground.PLAYING -> { setScale(.9f * W, 1.2f * H); postTranslate(.22f * W, .45f * H) }
                        Ground.STATE -> { setScale(1.3f * W, H); postTranslate(.5f * W, 0f) }
                        else -> setScale(1.3f * W, H)
                    }
                })
            }
            lights.put(g to a, this)
        }
    }

    private val drained = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) }) }
    private fun veilOf() = LinearGradient(0f, 0f, 0f, H, faded(Theme.GROUND, if (Theme.look.light) .78 else .55), faded(Theme.GROUND, if (Theme.look.light) .90 else .82), Shader.TileMode.CLAMP)
    private val veil = Paint().apply { shader = veilOf() }
    /** The cover of what plays, large and blurred, under a veil that keeps words readable. */
    fun backdrop(cover: CoverOf?): Boolean {
        val p = cover?.let { covers.blurred(it) } ?: return false
        val k = ((now - p.since).toFloat() / Ms.COVER).coerceIn(0f, 1f)
        if (k < 1) busy = true
        ground(Ground.FLAT)
        val paint = if (Theme.look.covers) soft else drained
        paint.color = -1; paint.alpha = (255 * .75f * k * alpha.coerceIn(0f, 1f) + .5f).toInt()
        val s = 1120f * max(1f, (W + 2 * left) / W)
        box.set(W / 2 - s / 2 - 9.6f, -208f, W / 2 + s / 2 - 9.6f, s - 208f); c.drawBitmap(p.bmp, null, box, paint)
        all(veil.apply { alpha = (255 * this@Ui.alpha.coerceIn(0f, 1f) + .5f).toInt() })
        if (Theme.look.glass) smoke(Ground.FLAT)
        return true
    }
}
