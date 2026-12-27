package com.nxextras.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlinx.coroutines.delay

/**
 * SDL2 / SDL_ttf drawing on an Android canvas, for the paks that draw their own 1024x768 frame. Text is placed by
 * its top edge (an SDL_ttf blit), widths are TTF_SizeUTF8, heights are TTF_FontHeight, and rects/lines cover the
 * same pixels as SDL_RenderFillRect / DrawRect / DrawLine.
 */
class SdlFont(face: Typeface, px: Float) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = px; isSubpixelText = true }
    val ascent = -paint.fontMetrics.ascent
    val height = (paint.fontMetrics.descent - paint.fontMetrics.ascent).toInt()
    fun w(s: String): Int = if (s.isEmpty()) 0 else paint.measureText(s).toInt()

    companion object {
        fun of(asset: String, px: Number) = SdlFont(NxFonts.typeface(asset) ?: Typeface.DEFAULT, px.toFloat())
    }
}

class Sdl {
    lateinit var c: Canvas
    private val fill = Paint()
    private val stroke = Paint().apply { style = Paint.Style.STROKE; strokeWidth = 1f }
    val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT }

    fun text(f: SdlFont, s: String, x: Int, y: Int, color: Int): Int {
        if (s.isEmpty()) return 0
        f.paint.color = color
        c.drawText(s, x.toFloat(), y + f.ascent, f.paint)
        return f.w(s)
    }
    fun textRight(f: SdlFont, s: String, x: Int, y: Int, color: Int) = text(f, s, x - f.w(s), y, color)
    fun textCenter(f: SdlFont, s: String, cx: Int, y: Int, color: Int) = text(f, s, cx - f.w(s) / 2, y, color)
    fun rect(x: Int, y: Int, w: Int, h: Int, color: Int) {
        if (w <= 0 || h <= 0) return
        fill.color = color; c.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), fill)
    }
    fun border(x: Int, y: Int, w: Int, h: Int, color: Int) {
        stroke.color = color; c.drawRect(x + 0.5f, y + 0.5f, x + w - 0.5f, y + h - 0.5f, stroke)
    }
    fun hline(x1: Int, x2: Int, y: Int, color: Int) = rect(minOf(x1, x2), y, abs(x2 - x1) + 1, 1, color)
    fun vline(x: Int, y1: Int, y2: Int, color: Int) = rect(x, minOf(y1, y2), 1, abs(y2 - y1) + 1, color)
    fun clear(color: Int) = c.drawColor(color)
    /** An anti-aliased ring segment (degrees: 0 = right, 90 = down, clockwise), like the paks' ui_draw_arc. */
    fun arc(cx: Int, cy: Int, radius: Int, thickness: Int, startDeg: Float, sweepDeg: Float, color: Int) {
        arcPaint.color = color; arcPaint.strokeWidth = thickness.toFloat()
        val r = radius.toFloat()
        if (abs(sweepDeg) >= 359.9f) c.drawCircle(cx + 0.5f, cy + 0.5f, r, arcPaint)
        else c.drawArc(RectF(cx + 0.5f - r, cy + 0.5f - r, cx + 0.5f + r, cy + 0.5f + r), startDeg, sweepDeg, false, arcPaint)
    }
    private fun abs(v: Int) = if (v < 0) -v else v
    private fun abs(v: Float) = if (v < 0) -v else v

    companion object {
        fun rgb(r: Int, g: Int, b: Int, a: Int = 255): Int = (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}

/**
 * A pak's whole screen: [draw] paints the w x h frame through [Sdl], scaled to fit. With [animate] the frame is
 * redrawn every display frame (the paks' 30-60 fps loops); otherwise when [version] changes or every [tickMs].
 */
@Composable
fun SdlScreen(w: Float = 1024f, h: Float = 768f, bg: Int = 0xFF000000.toInt(), animate: Boolean = false, tickMs: Long = 0,
              version: Int = 0, draw: Sdl.() -> Unit) {
    val sdl = remember { Sdl() }
    var frame by remember { mutableLongStateOf(0L) }
    if (animate) LaunchedEffect(Unit) { while (true) withFrameMillis { frame = it } }
    else if (tickMs > 0) LaunchedEffect(tickMs) { while (true) { delay(tickMs); frame++ } }
    LogicalCanvas(w, h, bg = Color(bg)) {
        if (frame < 0 || version < 0) return@LogicalCanvas
        drawIntoCanvas { sdl.c = it.nativeCanvas; sdl.draw() }
    }
}
