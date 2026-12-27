package com.nxextras.ui

import android.content.Context
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.TextUnit
import java.io.File

/** NX Redux Mobile's palette (NxTheme.kt): black ground, #D8D8D8 ink, #999 hint grey, the White accent pill. */
object NxColors {
    val bg = Color(0xFF000000)
    val ink = Color(0xFFD8D8D8)
    val hint = Color(0xFF999999)
    val accent = Color(0xFFE4E4E7)
    val onAccent = Color(0xFF000000)
    val teal = Color(0xFF2DD4BF)
    val nxTeal = Color(0xFF006666)
    val inkDim = ink.copy(alpha = 0.38f)
}

/**
 * Fonts. MiSans (NX Redux's font) is fetched at build time into assets/fonts and is never committed. The pak fonts
 * (Barlow, Doto, Space) are OFL and ship in assets/fonts.
 */
object NxFonts {
    var misans: FontFamily = FontFamily.SansSerif; private set
    private val cache = HashMap<String, FontFamily>()
    private val typefaces = HashMap<String, Typeface>()
    private lateinit var app: Context

    fun load(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        misans = family("MiSans-Semibold.ttf") ?: FontFamily(Typeface.create("sans-serif-medium", Typeface.NORMAL))
    }

    fun typeface(name: String): Typeface? = typefaces.getOrPut(name) {
        try { Typeface.createFromAsset(app.assets, "fonts/$name") } catch (e: Exception) { return null }
    }

    fun family(name: String): FontFamily? = cache[name] ?: typeface(name)?.let { FontFamily(it).also { f -> cache[name] = f } }
    fun familyOr(name: String): FontFamily = family(name) ?: misans

    fun cacheDir(): File = app.cacheDir
}

val NxListPitch: Dp = 32.5.dp
val NxInset: Dp = 14.dp

data class NxRow(val label: String, val secondary: String? = null, val iconTag: String? = null, val dim: Boolean = false)

/** The NX page: a 14sp grey title on top, content in the middle, the button-hint bar at the bottom. */
@Composable
fun NxPage(title: String, hints: List<Pair<String, String>>, right: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(NxColors.bg)) {
        Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = NxInset), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = NxColors.hint, fontFamily = NxFonts.misans, fontSize = 14.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (right != null) Text(right, color = NxColors.hint, fontFamily = NxFonts.misans, fontSize = 14.sp)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        NxHintBar(hints)
    }
}

/** NX's hint bar: a round glyph disc per button and its word in the hint grey, right-aligned like NX Redux. */
@Composable
fun NxHintBar(hints: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(40.dp).padding(horizontal = NxInset), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End) {
        hints.forEachIndexed { i, (key, word) ->
            if (i > 0) Spacer(Modifier.width(14.dp))
            NxGlyph(key)
            Spacer(Modifier.width(6.dp))
            Text(word.uppercase(), color = NxColors.hint, fontFamily = NxFonts.misans, fontSize = 10.8.sp, maxLines = 1)
        }
    }
}

@Composable
fun NxGlyph(key: String) {
    val wide = key.length > 1
    Box(Modifier.height(18.dp).let { if (wide) it.background(NxColors.ink, RoundedCornerShape(9.dp)).padding(horizontal = 6.dp)
        else it.width(18.dp).background(NxColors.ink, CircleShape) }, contentAlignment = Alignment.Center) {
        Text(key, color = NxColors.bg, fontFamily = NxFonts.misans, fontSize = if (wide) 8.sp else 11.sp, maxLines = 1)
    }
}

/**
 * NX's pill list: rows at the NX pitch, bold labels at 62% of it, the accent pill gliding to the selected row (NX
 * Redux's 80 ms glide). Scrolls a page at a time like NX Redux, keeping the selection in view.
 */
@Composable
fun NxList(rows: List<NxRow>, selected: Int, modifier: Modifier = Modifier, icon: (@Composable (NxRow, Boolean) -> Unit)? = null) {
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val visible = maxOf(1, (maxHeight / NxListPitch).toInt())
        val rowH = maxHeight / visible
        val first = remember(rows) { intArrayOf(0) }
        if (selected < first[0]) first[0] = selected
        if (selected >= first[0] + visible) first[0] = selected - visible + 1
        first[0] = first[0].coerceIn(0, maxOf(0, rows.size - visible))
        val top = first[0]
        val pillY = remember { Animatable(0f) }
        val target = (selected - top).toFloat()
        LaunchedEffect(target) { pillY.animateTo(target, tween(80)) }
        val label = (NxListPitch.value * 0.62f).sp
        val endPad = maxWidth * 0.044f
        if (rows.isNotEmpty() && selected in rows.indices) {
            val lit = rows[selected]
            Box(Modifier.offset(y = rowH * pillY.value).padding(start = 4.dp).height(rowH)
                .background(NxColors.accent, RoundedCornerShape(rowH / 2))
                .padding(horizontal = NxInset - 4.dp), contentAlignment = Alignment.CenterStart) {
                // Sized by the lit row's own words so the pill hugs them as in NX Redux.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) { icon(lit, true); Spacer(Modifier.width(8.dp)) }
                    Text(lit.label, color = Color.Transparent, fontFamily = NxFonts.misans, fontSize = label, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 0.dp))
                    if (lit.secondary != null) Text("  " + lit.secondary, color = Color.Transparent, fontSize = label * 0.8f, maxLines = 1)
                }
            }
        }
        Column {
            for (i in top until minOf(rows.size, top + visible)) {
                val row = rows[i]
                val on = i == selected && pillY.value == target
                val ink = if (on) NxColors.onAccent else if (row.dim) NxColors.hint else NxColors.ink
                Row(Modifier.height(rowH).fillMaxWidth().padding(start = NxInset, end = endPad),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) { icon(row, on); Spacer(Modifier.width(8.dp)) }
                    Text(row.label, color = ink, fontFamily = NxFonts.misans, fontSize = label, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (row.secondary != null) Text("  " + row.secondary, color = if (on) NxColors.onAccent.copy(alpha = .55f) else NxColors.hint,
                        fontFamily = NxFonts.misans, fontSize = label * 0.8f, maxLines = 1)
                }
            }
        }
        if (rows.isEmpty()) Text("Nothing here", color = NxColors.hint, fontFamily = NxFonts.misans, fontSize = 16.sp,
            modifier = Modifier.align(Alignment.Center))
    }
}

/** Moves a list selection like NX Redux: up/down wrap, left/right jump a page. Returns the new index. */
fun listStep(index: Int, count: Int, delta: Int, wrap: Boolean = true): Int {
    if (count <= 0) return 0
    val n = index + delta
    return when {
        wrap && (delta == 1 || delta == -1) -> ((n % count) + count) % count
        else -> n.coerceIn(0, count - 1)
    }
}

/**
 * A fixed logical canvas (e.g. 1024x768 for the Brick paks, 320x240 for Trimpod) scaled to fill the screen, so a
 * pak's pixel layout carries over unchanged. On the Hammer (1024x768) the 1024x768 canvas is drawn 1:1.
 */
@Composable
fun LogicalCanvas(w: Float, h: Float, bg: Color = Color.Black, modifier: Modifier = Modifier, draw: DrawScope.() -> Unit) {
    Canvas(modifier.fillMaxSize().background(bg)) {
        val s = minOf(size.width / w, size.height / h)
        val ox = (size.width - w * s) / 2f
        val oy = (size.height - h * s) / 2f
        withTransform({ translate(ox, oy); scale(s, s, Offset.Zero) }) { draw() }
    }
}

fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** NX text: MiSans Semibold, one line with an ellipsis unless told otherwise. */
@Composable
fun Text(text: String, modifier: Modifier = Modifier, color: Color = NxColors.ink, fontSize: TextUnit = 16.sp,
         fontFamily: FontFamily? = NxFonts.misans, maxLines: Int = 1, overflow: TextOverflow = TextOverflow.Ellipsis,
         fontWeight: FontWeight? = null, textAlign: androidx.compose.ui.text.style.TextAlign = androidx.compose.ui.text.style.TextAlign.Unspecified) =
    BasicText(text, modifier, TextStyle(color = color, fontSize = fontSize, fontFamily = fontFamily, fontWeight = fontWeight, textAlign = textAlign),
        overflow = overflow, maxLines = maxLines)

/**
 * Draws one line of text on a [LogicalCanvas] at a size in logical pixels (an SDL_ttf point size), top-left at
 * (x, y) like an SDL blit. [anchor] 0 = left, 0.5 = centred, 1 = right-aligned on x. [boxH] > 0 centres the line
 * vertically in a box of that height starting at y. Returns the drawn width.
 */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStr(
    m: androidx.compose.ui.text.TextMeasurer, s: String, x: Float, y: Float, px: Float, color: Color,
    family: FontFamily = NxFonts.misans, anchor: Float = 0f, maxW: Float = Float.POSITIVE_INFINITY, boxH: Float = 0f,
    letterSpacing: Float = 0f, weight: FontWeight? = null,
): Float {
    if (s.isEmpty()) return 0f
    val lay = measureStr(m, s, px, color, family, maxW, letterSpacing, weight)
    val top = if (boxH > 0f) y + (boxH - lay.size.height) / 2f else y
    drawText(lay, topLeft = Offset(x - lay.size.width * anchor, top))
    return lay.size.width.toFloat()
}

fun androidx.compose.ui.graphics.drawscope.DrawScope.measureStr(
    m: androidx.compose.ui.text.TextMeasurer, s: String, px: Float, color: Color = Color.White,
    family: FontFamily = NxFonts.misans, maxW: Float = Float.POSITIVE_INFINITY, letterSpacing: Float = 0f, weight: FontWeight? = null,
): androidx.compose.ui.text.TextLayoutResult {
    val toSp = 1f / (density * fontScale)
    val style = TextStyle(color = color, fontSize = (px * toSp).sp, fontFamily = family, fontWeight = weight,
        letterSpacing = (letterSpacing * toSp).sp,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false))
    val c = if (maxW.isFinite()) androidx.compose.ui.unit.Constraints(maxWidth = maxOf(1, maxW.toInt())) else androidx.compose.ui.unit.Constraints()
    return m.measure(s, style, overflow = TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = c)
}

/** The width a line takes, for layouts that place things after text (SDL's TTF_SizeUTF8). */
fun androidx.compose.ui.graphics.drawscope.DrawScope.strW(m: androidx.compose.ui.text.TextMeasurer, s: String, px: Float,
    family: FontFamily = NxFonts.misans, letterSpacing: Float = 0f): Float =
    if (s.isEmpty()) 0f else measureStr(m, s, px, family = family, letterSpacing = letterSpacing).size.width.toFloat()
