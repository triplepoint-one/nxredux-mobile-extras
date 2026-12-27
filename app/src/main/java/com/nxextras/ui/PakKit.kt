package com.nxextras.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import kotlin.math.ceil

/*
 * Apostrophe (MIT, Kevin Vranken / Helaas) + PakKit (MIT, Eric Reinsmidt) on an Android canvas: the UI layer that
 * Nimbus and NextFeed are built on. Same 1024x768 metrics as on the Brick (device scale 3, padding 5), the same font
 * tiers, and the same screens: hints, loading, progress, message, confirm, menu, list, detail and keyboard. In C each
 * screen is a blocking loop; here each is a [PkScreen] on a [PkHost] stack, and the app continues in callbacks.
 */

/**
 * A font's hhea vertical metrics in font units. Used when a pak draws with a font whose metrics differ from the file
 * we bundle: NextFeed ships no font, so Apostrophe falls back to NextUI's system font1.ttf (Rounded Mplus 1c Bold,
 * hhea 1075/-320, line gap 90). Its Latin outlines are the ones in the Nerd Font build we bundle (hhea 1120/-365).
 */
class PkVMetrics(val ascender: Int, val descender: Int, val lineGap: Int, val upem: Int = 1000) {
    companion object { val NEXTUI_FONT1 = PkVMetrics(1075, 320, 90) }
}

/** One Apostrophe font tier, with SDL_ttf's metrics (ascent and TTF_FontHeight rounded up as FreeType does). */
class PkFont(face: Typeface, val px: Int, vm: PkVMetrics? = null) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = px.toFloat(); isSubpixelText = true }
    val ascent: Int
    val h: Int
    val lineSkip: Int
    init {
        if (vm != null) {
            val k = px.toDouble() / vm.upem
            ascent = ceil(vm.ascender * k).toInt()
            h = ceil((vm.ascender + vm.descender) * k).toInt()
            lineSkip = ceil((vm.ascender + vm.descender + vm.lineGap) * k).toInt()
        } else {
            val fm = paint.fontMetrics
            ascent = ceil(-fm.ascent).toInt()
            h = ceil(fm.descent - fm.ascent).toInt()
            lineSkip = ceil(fm.descent - fm.ascent + fm.leading).toInt()
        }
    }
    fun w(s: String): Int = if (s.isEmpty()) 0 else ceil(paint.measureText(s)).toInt()
}

/** ap_theme. Defaults are Apostrophe's: white pill with black text. */
class PkTheme(
    var background: Int = PkTheme.rgb(0, 0, 0),
    var text: Int = PkTheme.rgb(255, 255, 255),
    var hint: Int = PkTheme.rgb(255, 255, 255),
    var highlight: Int = PkTheme.rgb(255, 255, 255),
    var highlightedText: Int = PkTheme.rgb(0, 0, 0),
    var accent: Int = PkTheme.rgb(0x9B, 0x22, 0x57),
) {
    companion object {
        fun rgb(r: Int, g: Int, b: Int, a: Int = 255): Int = (a shl 24) or (r shl 16) or (g shl 8) or b
        fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a shl 24)
    }
}

enum class PkAlign { LEFT, CENTER, RIGHT }

/** The drawing half of Apostrophe at 1024x768. */
class Pk(val theme: PkTheme, fontAsset: String, vm: PkVMetrics? = null) {
    val sw = 1024
    val sh = 768
    val pad = ds(5)
    fun ds(v: Int) = v * 3   // AP_DS: device_scale 3 on 1024x768

    private val face = NxFonts.typeface(fontAsset) ?: Typeface.DEFAULT
    val xl = PkFont(face, 24 * 3, vm)
    val large = PkFont(face, 16 * 3, vm)
    val medium = PkFont(face, 14 * 3, vm)
    val small = PkFont(face, 12 * 3, vm)
    val tiny = PkFont(face, 10 * 3, vm)
    val micro = PkFont(face, 7 * 3, vm)

    lateinit var c: Canvas
    private val fill = Paint()
    private val aaFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val img = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    fun background() = c.drawColor(theme.background)

    fun text(f: PkFont, s: String, x: Int, y: Int, color: Int): Int {
        if (s.isEmpty()) return 0
        f.paint.color = color
        c.drawText(s, x.toFloat(), (y + f.ascent).toFloat(), f.paint)
        return f.w(s)
    }

    /** ap_draw_text_ellipsized: cut at the widest prefix that fits with "...", trailing spaces dropped. */
    fun textEllipsized(f: PkFont, s: String, x: Int, y: Int, color: Int, maxW: Int): Int {
        if (s.isEmpty()) return 0
        if (maxW <= 0 || f.w(s) <= maxW) return text(f, s, x, y, color)
        val ell = f.w("...")
        if (ell >= maxW) { clip(x, y, maxW, f.h) { text(f, s, x, y, color) }; return f.w(s) }
        val target = maxW - ell
        var lo = 0; var hi = s.length; var best = 0
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            var safe = mid
            if (safe in 1 until s.length && Character.isLowSurrogate(s[safe])) safe--
            if (f.w(s.substring(0, safe)) <= target) { best = safe; lo = mid + 1 } else hi = mid - 1
        }
        while (best > 0 && s[best - 1] == ' ') best--
        return text(f, s.substring(0, best) + "...", x, y, color)
    }

    /** ap_draw_text_wrapped's line breaking: greedy by words, "\n" breaks, a blank line keeps its height. */
    fun wrapLines(f: PkFont, s: String, maxW: Int): List<String?> {
        val out = ArrayList<String?>()   // null = an explicit blank line (advance only)
        var i = 0
        while (i < s.length) {
            if (s[i] == '\n') { out.add(null); i++; continue }
            var bestBreak = -1
            var p = i
            while (true) {
                var we = p
                while (we < s.length && s[we] != ' ' && s[we] != '\n') we++
                if (f.w(s.substring(i, we)) > maxW && bestBreak >= 0) break
                bestBreak = we
                if (we < s.length && s[we] == '\n') break
                if (we >= s.length) break
                p = we + 1
            }
            if (bestBreak < 0 || bestBreak == i) bestBreak = s.length
            out.add(s.substring(i, bestBreak))
            i = if (bestBreak < s.length && (s[bestBreak] == ' ' || s[bestBreak] == '\n')) bestBreak + 1 else bestBreak
        }
        return out
    }

    fun textWrapped(f: PkFont, s: String, x: Int, y: Int, maxW: Int, color: Int, align: PkAlign = PkAlign.LEFT): Int {
        if (s.isEmpty() || maxW <= 0) return 0
        var cy = y
        for (line in wrapLines(f, s, maxW)) {
            if (!line.isNullOrEmpty()) {
                val tw = f.w(line)
                val dx = when (align) { PkAlign.CENTER -> x + (maxW - tw) / 2; PkAlign.RIGHT -> x + maxW - tw; else -> x }
                text(f, line, dx, cy, color)
            }
            cy += f.lineSkip
        }
        return cy - y
    }

    fun wrappedHeight(f: PkFont, s: String, maxW: Int): Int =
        if (s.isEmpty() || maxW <= 0) 0 else wrapLines(f, s, maxW).size * f.lineSkip

    fun rect(x: Int, y: Int, w: Int, h: Int, color: Int) {
        if (w <= 0 || h <= 0) return
        fill.color = color
        c.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), fill)
    }

    /** ap_draw_pill: round caps of radius h/2 with a straight middle. */
    fun pill(x: Int, y: Int, w: Int, h: Int, color: Int) {
        if (w <= 0 || h <= 0) return
        aaFill.color = color
        val r = h / 2f
        c.drawRoundRect(RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()), r, r, aaFill)
    }

    fun roundedRect(x: Int, y: Int, w: Int, h: Int, r: Int, color: Int) {
        aaFill.color = color
        val rr = minOf(r, h / 2, w / 2).toFloat()
        c.drawRoundRect(RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()), rr, rr, aaFill)
    }

    fun circle(cx: Int, cy: Int, r: Int, color: Int) {
        aaFill.color = color
        c.drawCircle(cx + 0.5f, cy + 0.5f, r + 0.5f, aaFill)
    }

    fun image(b: Bitmap?, x: Int, y: Int, w: Int, h: Int) {
        if (b == null) return
        c.drawBitmap(b, null, Rect(x, y, x + w, y + h), img)
    }

    inline fun clip(x: Int, y: Int, w: Int, h: Int, block: () -> Unit) {
        c.save()
        c.clipRect(x, y, x + w, y + h)
        block()
        c.restore()
    }

    /** pakkit_draw_hints: "B: Back" pairs from the left, the last one right-aligned. */
    fun hints(vararg hs: Pair<String, String>) {
        if (hs.isEmpty()) return
        val f = tiny
        val y = sh - f.h - pad
        var x = pad * 2
        for (i in 0 until hs.size - 1) {
            val s = if (hs[i].second.isEmpty()) hs[i].first else "${hs[i].first}: ${hs[i].second}"
            x += text(f, s, x, y, theme.hint) + pad * 3
        }
        val last = "${hs.last().first}: ${hs.last().second}"
        text(f, last, sw - f.w(last) - pad * 2, y, theme.hint)
    }

    /** pakkit_draw_toggle_hl. Returns its width. */
    fun toggle(x: Int, y: Int, on: Boolean, highlighted: Boolean = false): Int {
        val h = small.h
        val w = h * 2
        val knob = h - pad
        val kp = pad / 2
        val track = when {
            highlighted && on -> theme.highlightedText
            highlighted -> PkTheme.withAlpha(theme.highlightedText, 80)
            on -> theme.highlight
            else -> PkTheme.withAlpha(theme.hint, 80)
        }
        pill(x, y, w, h, track)
        val kc = if (highlighted) theme.highlight else PkTheme.rgb(255, 255, 255)
        val kx = if (on) x + w - knob - kp else x + kp
        circle(kx + knob / 2, y + kp + knob / 2, knob / 2, kc)
        return w
    }

    /** pakkit_draw_tabs. Returns where content starts. */
    fun tabs(labels: List<String>, active: Int): Int {
        val f = small
        val tabH = f.h + pad * 3
        val tabY = pad
        val tabW = (sw - pad * 4 - pad * (labels.size - 1)) / labels.size
        var tx = pad * 2
        labels.forEachIndexed { i, l ->
            val sel = i == active
            pill(tx, tabY, tabW, tabH, if (sel) theme.highlight else PkTheme.withAlpha(theme.hint, 40))
            text(f, l, tx + (tabW - f.w(l)) / 2, tabY + (tabH - f.h) / 2, if (sel) theme.highlightedText else theme.hint)
            tx += tabW + pad
        }
        val dy = tabY + tabH + pad
        rect(pad * 3, dy, sw - pad * 6, 1, theme.hint)
        return dy + pad * 2
    }
}

/** One full-screen PakKit loop. */
abstract class PkScreen {
    lateinit var host: PkHost
    open fun onPress(b: Pad, repeated: Boolean) {}
    open fun onFrame() {}
    abstract fun draw(pk: Pk)
    fun close() = host.pop(this)
}

/**
 * The screen stack and Apostrophe's input: the top screen gets each press, and a held button repeats after 300 ms
 * every 100 ms (AP_INPUT_REPEAT_DELAY / RATE), whatever the system's own key repeat does.
 */
class PkHost(val pk: Pk) {
    val stack = ArrayList<PkScreen>()
    private val nextRepeat = LongArray(Pad.entries.size) { -1L }
    var repeatDelay = 300L
    var repeatRate = 100L
    val top: PkScreen? get() = stack.lastOrNull()

    fun push(s: PkScreen) { s.host = this; stack.add(s) }
    fun pop(s: PkScreen) { stack.remove(s) }
    fun replace(old: PkScreen, new: PkScreen) {
        new.host = this
        val i = stack.indexOf(old)
        if (i >= 0) stack[i] = new else stack.add(new)
    }

    fun onPad(e: PadEvent): Boolean {
        if (e.repeat) return true
        val i = e.pad.ordinal
        if (e.down) {
            nextRepeat[i] = SystemClock.uptimeMillis() + repeatDelay
            top?.onPress(e.pad, false)
        } else nextRepeat[i] = -1L
        return true
    }

    fun releaseAll() { nextRepeat.fill(-1L) }

    fun frame(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        for (p in Pad.entries) {
            val t = nextRepeat[p.ordinal]
            if (t in 0..now) {
                nextRepeat[p.ordinal] = maxOf(t + repeatRate, now - repeatRate + 1)
                top?.onPress(p, true)
            }
        }
        top?.onFrame()
        pk.c = c
        pk.background()
        top?.draw(pk)
    }
}

/** pakkit_scroll_state with its smooth step (PAKKIT_SCROLL_SMOOTH_FACTOR 0.15 per frame). */
class PkScroll {
    var y = 0
    var target = 0
    var max = 0
    fun input(dir: Int, step: Int = STEP) { target = (target + dir * step).coerceIn(0, max) }
    fun animate() {
        val diff = target - y
        if (diff == 0) return
        var s = (diff * 0.15f).toInt()
        if (s == 0) s = if (diff > 0) 1 else -1
        y += s
    }
    fun update(contentH: Int, viewH: Int) {
        max = maxOf(0, contentH - viewH)
        if (target > max) target = max
        if (y > max) y = max
    }
    fun reset() { y = 0; target = 0; max = 0 }
    companion object { const val STEP = 85 }
}

/** pakkit_loading: centred wrapped text, no input. */
open class PkLoading(var message: String = "Loading...") : PkScreen() {
    override fun draw(pk: Pk) {
        val maxW = pk.sw - pk.pad * 8
        val h = pk.wrappedHeight(pk.small, message, maxW)
        pk.textWrapped(pk.small, message, pk.pad * 4, (pk.sh - h) / 2, maxW, pk.theme.text, PkAlign.CENTER)
    }
}

/** pakkit_progress. Update [current]/[total]/[message] from the app. */
class PkProgress(var message: String, var current: Int = 0, var total: Int = 0) : PkScreen() {
    override fun draw(pk: Pk) {
        val t = pk.theme; val pad = pk.pad
        val cy = pk.sh / 2
        if (message.isNotEmpty()) {
            val maxW = pk.sw - pad * 8
            val h = pk.wrappedHeight(pk.small, message, maxW)
            pk.textWrapped(pk.small, message, pad * 4, cy - h - pad * 3, maxW, t.text, PkAlign.CENTER)
        }
        val bw = pk.sw - pad * 12; val bh = pk.ds(8); val bx = (pk.sw - bw) / 2
        pk.rect(bx, cy, bw, bh, PkTheme.withAlpha(t.hint, 60))
        if (total > 0 && current > 0) pk.rect(bx, cy, minOf(bw, current * bw / total), bh, t.highlight)
        if (total > 0) {
            val s = "$current / $total"
            pk.text(pk.tiny, s, (pk.sw - pk.tiny.w(s)) / 2, cy + bh + pad * 2, t.hint)
        }
    }
}

/** pakkit_message: A or B dismisses. */
class PkMessage(private val message: String, private val button: String = "OK", private val onDone: () -> Unit = {}) : PkScreen() {
    override fun onPress(b: Pad, repeated: Boolean) {
        if (!repeated && (b == Pad.A || b == Pad.B)) { close(); onDone() }
    }
    override fun draw(pk: Pk) {
        val maxW = pk.sw - pk.pad * 8
        val h = pk.wrappedHeight(pk.small, message, maxW)
        pk.textWrapped(pk.small, message, pk.pad * 4, (pk.sh - h) / 2, maxW, pk.theme.text, PkAlign.CENTER)
        val hint = "A: $button"
        pk.text(pk.tiny, hint, (pk.sw - pk.tiny.w(hint)) / 2, pk.sh - pk.tiny.h - pk.pad, pk.theme.hint)
    }
}

/** pakkit_confirm: A confirms, B cancels. */
class PkConfirm(private val message: String, private val confirm: String = "Confirm", private val cancel: String = "Cancel",
                private val onResult: (Boolean) -> Unit) : PkScreen() {
    override fun onPress(b: Pad, repeated: Boolean) {
        if (repeated) return
        if (b == Pad.A) { close(); onResult(true) } else if (b == Pad.B) { close(); onResult(false) }
    }
    override fun draw(pk: Pk) {
        val maxW = pk.sw - pk.pad * 8
        val h = pk.wrappedHeight(pk.small, message, maxW)
        pk.textWrapped(pk.small, message, pk.pad * 4, (pk.sh - h) / 2, maxW, pk.theme.text, PkAlign.CENTER)
        pk.hints("B" to cancel, "A" to confirm)
    }
}

/**
 * pakkit_menu. [items] is read every frame, so a label like "Units: °F" follows the setting. With [stay] the menu
 * remains under whatever [onSelect] opens (the C apps loop back into the same menu); B always closes it.
 */
open class PkMenu(private val title: String, private val items: () -> List<String>, initial: Int = 0,
                  private val stay: Boolean = false, private val onBack: () -> Unit = {},
                  private val onSelect: (Int) -> Unit) : PkScreen() {
    var cursor = initial
    private var scroll = 0

    override fun onPress(b: Pad, repeated: Boolean) {
        val n = items().size
        when (b) {
            Pad.B -> if (!repeated) { close(); onBack() }
            Pad.A -> if (!repeated && n > 0) { if (!stay) close(); onSelect(cursor) }
            Pad.UP -> { cursor--; if (cursor < 0) cursor = n - 1 }
            Pad.DOWN -> { cursor++; if (cursor >= n) cursor = 0 }
            else -> {}
        }
    }

    override fun draw(pk: Pk) {
        val list = items()
        if (cursor >= list.size) cursor = maxOf(0, list.size - 1)
        val pad = pk.pad; val t = pk.theme
        val itemH = pk.small.h + pad * 3
        val titleH = pk.medium.h + pad * 3 + 1 + pad * 3
        val hintH = pk.tiny.h + pad * 2
        val visible = maxOf(1, (pk.sh - pad * 3 - titleH - hintH - pad) / itemH)
        if (cursor < scroll) scroll = cursor
        if (cursor >= scroll + visible) scroll = cursor - visible + 1
        var y = pad * 3
        pk.text(pk.medium, title, pad * 3, y, t.hint)
        y += pk.medium.h + pad * 3
        pk.rect(pad * 3, y, pk.sw - pad * 6, 1, t.hint)
        y += pad * 3
        val top = y
        pk.clip(0, top, pk.sw, visible * itemH) {
            for (i in scroll until minOf(list.size, scroll + visible)) {
                val py = top + (i - scroll) * itemH
                val ty = py + (itemH - pk.small.h) / 2
                if (i == cursor) {
                    pk.pill(pad * 2, py, pk.sw - pad * 4, itemH, t.highlight)
                    pk.text(pk.small, list[i], pad * 4, ty, t.highlightedText)
                } else pk.text(pk.small, list[i], pad * 4, ty, t.text)
            }
        }
        pk.hints("B" to "Back", "A" to "Select")
    }
}

class PkItem(val label: String, val sublabel: String? = null, val thumbnail: Bitmap? = null)

enum class PkAction { BACK, SELECTED, SECONDARY, TERTIARY, QUATERNARY }

/**
 * pakkit_list: one or two lines per row, optional thumbnails, a scrollbar past one screen, extra buttons and a
 * multiselect mode where A toggles. [onAction] gets the action and the cursor; with [stay] the list remains open.
 */
open class PkList(
    private val title: String?, private val items: () -> List<PkItem>,
    private val hints: List<Pair<String, String>>,
    private val secondary: Pad? = null, private val tertiary: Pad? = null, private val quaternary: Pad? = null,
    initial: Int = 0, private val multiselect: Boolean = false, private val minSelected: Int = 0,
    private val stay: Boolean = false,
    private val onAction: (PkAction, Int) -> Unit,
) : PkScreen() {
    var cursor = initial
    private var scroll = 0
    val selections = HashSet<Int>()

    override fun onPress(b: Pad, repeated: Boolean) {
        val n = items().size
        fun finish(a: PkAction) { if (!stay || a == PkAction.BACK) close(); onAction(a, cursor) }
        when (b) {
            Pad.B -> if (!repeated) { close(); onAction(PkAction.BACK, -1) }
            Pad.A -> if (!repeated && n > 0) {
                if (multiselect) { if (!selections.remove(cursor)) selections.add(cursor) } else finish(PkAction.SELECTED)
            }
            Pad.UP -> if (n > 0) { cursor--; if (cursor < 0) cursor = n - 1 }
            Pad.DOWN -> if (n > 0) { cursor++; if (cursor >= n) cursor = 0 }
            else -> if (!repeated) {
                if (b == secondary) { if (!multiselect || minSelected <= 0 || selections.size >= minSelected) finish(PkAction.SECONDARY) }
                if (b == tertiary) finish(PkAction.TERTIARY)
                if (b == quaternary) finish(PkAction.QUATERNARY)
            }
        }
    }

    override fun draw(pk: Pk) {
        val list = items()
        val n = list.size
        if (cursor >= n) cursor = maxOf(0, n - 1)
        val pad = pk.pad; val t = pk.theme
        val thumbs = list.any { it.thumbnail != null }
        val subs = list.any { it.sublabel != null }
        val lineH = pk.small.h; val tinyH = pk.tiny.h
        val twoLine = lineH + tinyH + pad
        val thumbSize = if (thumbs) pk.ds(42) else 0
        val thumbPad = if (thumbs) pad * 2 else 0
        val contentH = when { thumbs -> maxOf(thumbSize, twoLine); subs -> twoLine; else -> lineH }
        // Nimbus and NextFeed pin PakKit ec85bfa, where a plain row is TTF_FontHeight(small) + 3 pads; the
        // thumbnail and sublabel rows (content + 2 pads) came later.
        val itemH = if (thumbs || subs) contentH + pad * 2 else lineH + pad * 3
        val titleH = pk.medium.h + pad * 3 + 1 + pad * 3
        val hintH = tinyH + pad * 2
        val areaH = pk.sh - titleH - hintH - pad
        val visible = maxOf(1, areaH / itemH)
        if (cursor < scroll) scroll = cursor
        if (cursor >= scroll + visible) scroll = cursor - visible + 1

        var y = pad * 3
        if (title != null) { pk.text(pk.medium, title, pad * 3, y, t.hint); y += pk.medium.h + pad * 3 }
        pk.rect(pad * 3, y, pk.sw - pad * 6, 1, t.hint)
        y += pad * 3
        val top = y
        pk.clip(0, top, pk.sw, areaH) {
            for (i in scroll until minOf(n, scroll + visible)) {
                val iy = top + (i - scroll) * itemH
                val sel = i == cursor
                val fg = if (sel) t.highlightedText else t.text
                if (sel) pk.pill(pad * 2, iy, pk.sw - pad * 4, itemH, t.highlight)
                val toggleW = if (multiselect) pk.small.h * 2 + pad * 2 else 0
                var tx = pad * 4
                var maxW = pk.sw - pad * 8 - toggleW
                val it = list[i]
                if (it.thumbnail != null) {
                    pk.image(it.thumbnail, pad * 3, iy + (itemH - thumbSize) / 2, thumbSize, thumbSize)
                    tx = pad * 3 + thumbSize + thumbPad
                    maxW = pk.sw - tx - pad * 4 - toggleW
                }
                if (it.sublabel != null) {
                    val ly = iy + (itemH - (lineH + tinyH + pad)) / 2
                    pk.textEllipsized(pk.small, it.label, tx, ly, fg, maxW)
                    pk.textEllipsized(pk.tiny, it.sublabel, tx, ly + lineH + pad, if (sel) t.highlightedText else t.hint, maxW)
                } else pk.textEllipsized(pk.small, it.label, tx, iy + (itemH - lineH) / 2, fg, maxW)
                if (multiselect) pk.toggle(pk.sw - pad * 4 - pk.small.h * 2, iy + (itemH - pk.small.h) / 2, i in selections, sel)
            }
        }
        if (n > visible) {
            val bx = pk.sw - pad * 2
            val th = maxOf(pad * 2, visible * areaH / n)
            val ty = top + scroll * (areaH - th) / (n - visible)
            pk.rect(bx, top, 3, areaH, PkTheme.withAlpha(t.hint, 80))
            pk.rect(bx, ty, 3, th, PkTheme.withAlpha(t.hint, 160))
        }
        if (hints.isNotEmpty()) pk.hints(*hints.toTypedArray())
    }
}

/** pakkit_detail_screen: title, subtitle, key/value rows and credits, scrolled with up/down. */
class PkDetail(private val title: String?, private val subtitle: String?, private val info: List<Pair<String, String>>,
               private val credits: List<String>, private val onBack: () -> Unit = {}) : PkScreen() {
    private val scroll = PkScroll()
    override fun onPress(b: Pad, repeated: Boolean) {
        when (b) {
            Pad.B -> if (!repeated) { close(); onBack() }
            Pad.UP -> scroll.input(-1)
            Pad.DOWN -> scroll.input(1)
            else -> {}
        }
    }
    override fun onFrame() = scroll.animate()
    override fun draw(pk: Pk) {
        val pad = pk.pad; val t = pk.theme
        val footerH = pk.tiny.h + pad * 2
        val top = pad
        val ch = pk.sh - footerH - top
        var y = top - scroll.y
        pk.clip(0, top, pk.sw, ch) {
            if (title != null) { pk.text(pk.large, title, pad * 3, y, t.text); y += pk.large.h + pad }
            if (subtitle != null) { pk.text(pk.small, subtitle, pad * 3, y, t.hint); y += pk.small.h + pad * 3 } else y += pad * 2
            pk.rect(pad * 3, y, pk.sw - pad * 6, 1, t.hint)
            y += pad * 3
            if (info.isNotEmpty()) {
                val vx = pad * 3 + pk.ds(80)
                for ((k, v) in info) {
                    pk.text(pk.small, k, pad * 3, y, t.hint)
                    pk.text(pk.small, v, vx, y, t.text)
                    y += pk.small.h + pad
                }
                y += pad * 2
                pk.rect(pad * 3, y, pk.sw - pad * 6, 1, t.hint)
                y += pad * 3
            }
            if (credits.isNotEmpty()) {
                credits.forEachIndexed { i, s ->
                    pk.text(pk.small, s, pad * 3, y, if (i == 0) t.text else t.hint)
                    y += pk.small.h + pad
                }
                y += pad * 2
            }
        }
        scroll.update(y + scroll.y - top, ch)
        pk.hints("B" to "Back")
    }
}

/**
 * pakkit_keyboard: lower, upper and symbol pages, optional shortcut chips above, B deletes, Y cancels, START is
 * done, L1 toggles case and R1 symbols. [onResult] gets the text, or null when cancelled.
 */
class PkKeyboard(initial: String, private val prompt: String?, private val shortcuts: List<String> = emptyList(),
                 private val onResult: (String?) -> Unit) : PkScreen() {
    private val text = StringBuilder(initial)
    private var row = 0
    private var col = 0
    private var scActive = false
    private var scCol = 0
    private var page = 0  // 0 lower, 1 upper, 2 symbols

    private fun rows(p: Int = page) = when (p) { 1 -> UPPER; 2 -> SYMBOLS; else -> LOWER }

    private fun units(k: String) = when (k) { "Space" -> 4; "Shift", "abc", "Sym" -> 2; else -> 1 }

    /** pakkit__kb_key_geometry: x and width of a key on a 1024-wide screen. */
    private fun geom(rs: Array<Array<String>>, r: Int, c: Int): IntArray {
        val pad = 15; val gap = pad
        val keys = rs[r]
        val avail = 1024 - pad * 4
        val content = avail - gap * (keys.size - 1)
        var total = 0
        for (k in keys) if (k.isNotEmpty()) total += units(k)
        if (total == 0) total = 1
        val unit = content / total
        var kx = pad * 2
        for (cc in keys.indices) {
            val k = keys[cc]
            if (k.isEmpty()) continue
            var kw = unit * units(k)
            val last = (cc + 1 until keys.size).none { keys[it].isNotEmpty() }
            if (last) kw = (pad * 2 + avail) - kx
            if (cc == c) return intArrayOf(kx, kw)
            kx += kw + gap
        }
        return intArrayOf(pad * 2, unit)
    }

    private fun mapCol(from: Array<Array<String>>, fr: Int, fc: Int, to: Array<Array<String>>, tr: Int): Int {
        val g = geom(from, fr, fc)
        val cx = g[0] + g[1] / 2
        var best = 0; var bestD = Int.MAX_VALUE
        for (c in to[tr].indices) {
            if (to[tr][c].isEmpty()) continue
            val tg = geom(to, tr, c)
            val d = kotlin.math.abs(tg[0] + tg[1] / 2 - cx)
            if (d < bestD) { bestD = d; best = c }
        }
        return best
    }

    override fun onPress(b: Pad, repeated: Boolean) {
        var rs = rows()
        when (b) {
            Pad.START -> if (!repeated) { close(); onResult(text.toString()) }
            Pad.Y -> if (!repeated) { close(); onResult(null) }
            Pad.B -> if (text.isNotEmpty()) text.setLength(text.length - 1)
            Pad.UP -> when {
                scActive -> {}
                row == 0 && shortcuts.isNotEmpty() -> { scActive = true; if (scCol >= shortcuts.size) scCol = shortcuts.size - 1 }
                row > 0 -> { val o = row; row--; col = mapCol(rs, o, col, rs, row) }
            }
            Pad.DOWN -> when {
                scActive -> { scActive = false; row = 0; if (col >= rs[0].size) col = rs[0].size - 1 }
                row < 3 -> { val o = row; row++; col = mapCol(rs, o, col, rs, row) }
            }
            Pad.LEFT -> if (scActive) { scCol--; if (scCol < 0) scCol = shortcuts.size - 1 } else {
                col--
                while (col >= 0 && rs[row][col].isEmpty()) col--
                if (col < 0) { col = rs[row].size - 1; while (col > 0 && rs[row][col].isEmpty()) col-- }
            }
            Pad.RIGHT -> if (scActive) { scCol++; if (scCol >= shortcuts.size) scCol = 0 } else {
                col++
                while (col < rs[row].size && rs[row][col].isEmpty()) col++
                if (col >= rs[row].size) col = 0
            }
            Pad.A -> if (!repeated) {
                if (scActive && shortcuts.isNotEmpty()) { if (text.length + shortcuts[scCol].length < MAX) text.append(shortcuts[scCol]) }
                else {
                    val key = rs[row][col]
                    when (key) {
                        "Space" -> if (text.length + 1 < MAX) text.append(' ')
                        "Shift" -> { page = 1; rs = rows(); col = mapCol(rs, row, col, rs, row) }
                        "abc" -> { page = 0; rs = rows(); col = mapCol(rs, row, col, rs, row) }
                        "Sym" -> { page = 2; rs = rows(); col = mapCol(rs, row, col, rs, row) }
                        "" -> {}
                        else -> {
                            if (text.length + key.length < MAX) text.append(key)
                            if (page == 1 && key.length == 1) page = 0
                        }
                    }
                }
            }
            Pad.L1 -> page = when (page) { 0 -> 1; 1 -> 0; else -> page }
            Pad.R1 -> page = if (page == 2) 0 else 2
            else -> {}
        }
        rs = rows()
        if (row > 3) row = 3
        if (col >= rs[row].size) col = rs[row].size - 1
        while (col > 0 && rs[row][col].isEmpty()) col--
    }

    override fun draw(pk: Pk) {
        val pad = pk.pad; val t = pk.theme
        val rs = rows()
        var y = pad * 2
        if (!prompt.isNullOrEmpty()) { pk.text(pk.tiny, prompt, pad * 3, y, t.hint); y += pk.tiny.h + pad }
        val fieldH = pk.medium.h + pad * 2
        pk.rect(pad * 2, y, pk.sw - pad * 4, fieldH, PkTheme.withAlpha(t.hint, 40))
        pk.textEllipsized(pk.medium, "$text|", pad * 3, y + pad, t.text, pk.sw - pad * 6)
        y += fieldH + pad * 2
        if (shortcuts.isNotEmpty()) {
            val sh = pk.tiny.h + pad * 2
            var sx = pad * 2
            shortcuts.forEachIndexed { i, s ->
                val w = pk.tiny.w(s) + pad * 3
                val sel = scActive && i == scCol
                pk.rect(sx, y, w, sh, if (sel) t.highlight else PkTheme.withAlpha(t.hint, 60))
                pk.text(pk.tiny, s, sx + pad + pad / 2, y + pad, if (sel) t.highlightedText else t.text)
                sx += w + pad
            }
            y += sh + pad * 2
        }
        val gridH = pk.sh - y - pk.tiny.h - pad * 3
        val rowH = gridH / 4
        for (r in 0 until 4) {
            val ky = y + r * rowH
            for (c in rs[r].indices) {
                val key = rs[r][c]
                if (key.isEmpty()) continue
                val g = geom(rs, r, c)
                val kh = rowH - pad
                val sel = !scActive && r == row && c == col
                pk.rect(g[0], ky, g[1], kh, if (sel) t.highlight else PkTheme.withAlpha(t.hint, 40))
                pk.text(pk.small, key, g[0] + (g[1] - pk.small.w(key)) / 2, ky + (kh - pk.small.h) / 2,
                    if (sel) t.highlightedText else t.text)
            }
        }
        pk.hints("B" to "Delete", "Y" to "Cancel", "Start" to "Done")
    }

    companion object {
        const val MAX = 512   // PAKKIT_KB_MAX_TEXT
        private val LOWER = arrayOf(
            arrayOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            arrayOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            arrayOf("z", "x", "c", "v", "b", "n", "m", ".", "-", "@"),
            arrayOf("Shift", "Space", "Sym"))
        private val UPPER = arrayOf(
            arrayOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
            arrayOf("A", "S", "D", "F", "G", "H", "J", "K", "L"),
            arrayOf("Z", "X", "C", "V", "B", "N", "M", ".", "-", "@"),
            arrayOf("abc", "Space", "Sym"))
        private val SYMBOLS = arrayOf(
            arrayOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
            arrayOf("!", "#", "$", "%", "^", "&", "*", "(", ")"),
            arrayOf("-", "_", "=", "+", "/", ":", ";", "'", "\"", "?"),
            arrayOf(".", "Space", "abc"))
    }
}

/** ap_draw_circle-based page dots aren't PakKit, but both apps' headers use the same helper shape. */
fun Pk.dots(count: Int, active: Int, x: Int, y: Int, r: Int = ds(3)) {
    val sp = r * 4
    for (i in 0 until count) circle(x + i * sp, y + r, r, if (i == active) theme.text else PkTheme.withAlpha(theme.hint, 80))
}

