package com.nxextras.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nxextras.core.Pad
import com.nxextras.core.PadEvent

/** What stands at the right end of a [SetRow]. */
sealed interface SetEnd {
    data object None : SetEnd
    /** A word in ink, with an arrow when A leads somewhere. */
    data class Value(val text: String, val opens: Boolean = false) : SetEnd
    data class Toggle(val on: Boolean) : SetEnd
    /** All options side by side, the chosen one lit. */
    data class Choice(val options: List<String>, val index: Int) : SetEnd
    /** [track] are the colours along it, for choosing one. */
    data class Slider(val part: Float, val text: String, val track: List<Int> = emptyList()) : SetEnd
    /** A word between two arrows, for lists too long to show side by side. */
    data class Flip(val text: String, val dots: List<Int> = emptyList()) : SetEnd
    data class Dotted(val rgb: List<Int>, val text: String = "") : SetEnd
    /** Colours to choose from, on a line of their own under the label. */
    data class Swatches(val rgb: List<Int>, val index: Int, val extra: Int? = null) : SetEnd
}

/** One line of a settings page. [a] is what A does, [step] what left (-1) and right (+1) do. */
class SetRow(val label: String, val about: String? = null, val end: SetEnd = SetEnd.None, val header: String? = null,
             val dim: Boolean = false, val icon: ImageBitmap? = null, val step: ((Int) -> Unit)? = null, val a: (() -> Unit)? = null)

/** Moves through [rows] and works the chosen one. False when the button isn't for the list. */
fun setPad(e: PadEvent, rows: List<SetRow>, sel: Int, onSelect: (Int) -> Unit): Boolean {
    if (!e.down) return false
    val r = rows.getOrNull(sel)
    when (e.pad) {
        Pad.UP -> if (sel > 0) onSelect(sel - 1) else if (!e.repeat) onSelect(rows.lastIndex)
        Pad.DOWN -> if (sel < rows.lastIndex) onSelect(sel + 1) else if (!e.repeat) onSelect(0)
        Pad.LEFT -> r?.step?.invoke(-1)
        Pad.RIGHT -> r?.step?.invoke(1)
        Pad.A -> if (!e.repeat) { val a = r?.a; if (a != null) a() else r?.step?.invoke(1) }
        else -> return false
    }
    return true
}

private val EDGE = 23.dp

/**
 * A page in the look of NX Redux Mobile's own settings: the way here at the top left, rows with a grey line of
 * explanation, the chosen row tinted, buttons at the bottom left. [top] stays put above the rows.
 */
@Composable
fun SetPage(path: List<String>, rows: List<SetRow>, selected: Int, hints: List<Pair<String, String>>, accent: Color = NxColors.accent,
            right: String? = null, scroll: ScrollState, top: (@Composable () -> Unit)? = null) {
    val ys = remember(path) { mutableStateMapOf<Int, IntArray>() }
    // A page that has just opened starts where it should. Only after that does the list slide.
    val open = remember(path) { if (selected == 0) scroll.dispatchRawDelta(-scroll.value.toFloat()); booleanArrayOf(selected == 0) }
    LaunchedEffect(path, selected, ys[selected]?.get(1), scroll.maxValue, scroll.viewportSize) {
        val slide = open[0]
        val (y, h) = ys[selected]?.let { it[0] to it[1] } ?: return@LaunchedEffect
        val room = scroll.viewportSize
        if (room <= 0) return@LaunchedEffect
        open[0] = true
        // Half a row more than needed, so that there's always a glimpse of what comes next.
        val want = when {
            selected == 0 -> 0
            y - h / 2 < scroll.value -> y - h / 2
            y + h + h / 2 > scroll.value + room -> y + h + h / 2 - room
            else -> return@LaunchedEffect
        }
        val to = want.coerceIn(0, scroll.maxValue)
        if (slide) scroll.animateScrollTo(to, tween(110)) else scroll.scrollTo(to)
    }
    Column(Modifier.fillMaxSize().background(NxColors.bg)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(start = EDGE, end = EDGE, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            path.forEachIndexed { i, p ->
                if (i > 0) Text(" / ", color = NxColors.hint.copy(alpha = .7f), fontSize = 15.sp)
                val last = i == path.lastIndex
                Text(p, color = if (last) NxColors.ink else NxColors.hint.copy(alpha = .7f), fontSize = 15.sp, modifier = if (last) Modifier.weight(1f) else Modifier)
            }
            if (right != null) Text(right, color = NxColors.hint, fontSize = 13.sp)
        }
        if (top != null) top()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 11.dp)) {
                rows.forEachIndexed { i, r ->
                    Box(Modifier.onPlaced { c -> val n = intArrayOf(c.positionInParent().y.toInt(), c.size.height); if (ys[i]?.contentEquals(n) != true) ys[i] = n }) {
                        Column {
                            if (r.header != null) Text(r.header, color = accent, fontSize = 13.5.sp,
                                modifier = Modifier.padding(start = 12.dp, top = if (i == 0) 4.dp else 20.dp, bottom = 8.dp))
                            SetLine(r, i == selected, accent)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            // More below or above fades out, as in NX Redux.
            if (scroll.value < scroll.maxValue) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(22.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, NxColors.bg))))
            if (scroll.value > 0) Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(14.dp)
                .background(Brush.verticalGradient(listOf(NxColors.bg, Color.Transparent))))
        }
        SetHints(hints)
    }
}

@Composable
fun SetHints(hints: List<Pair<String, String>>) {
    Row(Modifier.fillMaxWidth().height(48.dp).padding(start = EDGE, end = EDGE, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        for ((key, word) in hints) {
            Box(Modifier.heightIn(min = 16.dp).let { if (key.length > 1) it.background(GLYPH, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 1.dp)
                else it.size(16.dp).background(GLYPH, CircleShape) }, contentAlignment = Alignment.Center) {
                Text(key, color = NxColors.bg, fontSize = 9.sp)
            }
            Spacer(Modifier.width(7.dp))
            if (word.isEmpty()) continue       // two buttons for one word
            Text(word.uppercase(), color = GLYPH, fontSize = 11.5.sp)
            Spacer(Modifier.width(24.dp))
        }
    }
}

private val GLYPH = Color(0xFF7C7C7C)

@Composable
private fun SetLine(r: SetRow, on: Boolean, accent: Color) {
    val ink = if (r.dim) NxColors.ink.copy(alpha = .42f) else NxColors.ink
    Column(Modifier.fillMaxWidth().padding(vertical = 2.5.dp)
        .let { if (on) it.background(accent.copy(alpha = .16f), RoundedCornerShape(11.dp)) else it }
        .heightIn(min = 50.dp).padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (r.icon != null) { Image(r.icon, null, Modifier.size(30.dp).clip(CircleShape)); Spacer(Modifier.width(12.dp)) }
            Column(Modifier.weight(1f)) {
                Text(r.label, color = ink, fontSize = 16.sp)
                if (r.about != null) Text(r.about, color = NxColors.hint.copy(alpha = if (r.dim) .6f else .9f), fontSize = 13.sp, maxLines = 2)
            }
            if (r.end !is SetEnd.Swatches && r.end != SetEnd.None) { Spacer(Modifier.width(14.dp)); Box(Modifier.alpha(if (r.dim) .45f else 1f)) { End(r.end, on, accent) } }
        }
        if (r.end is SetEnd.Swatches) { Spacer(Modifier.height(8.dp)); SwatchLine(r.end) }
    }
}

@Composable
private fun End(e: SetEnd, on: Boolean, accent: Color) {
    when (e) {
        is SetEnd.Value -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(e.text, color = NxColors.ink, fontSize = 13.5.sp)
            if (e.opens) { Spacer(Modifier.width(9.dp)); Chevron(1) }
        }
        is SetEnd.Toggle -> {
            val x by animateFloatAsState(if (e.on) 1f else 0f, tween(120), label = "toggle")
            Box(Modifier.size(49.dp, 27.dp).background(if (e.on) NxColors.nxTeal else Color(0xFF333335), CircleShape)) {
                Box(Modifier.offset(x = 3.dp + 22.dp * x, y = 3.dp).size(21.dp).background(if (e.on) accent else NxColors.ink, CircleShape))
            }
        }
        is SetEnd.Choice -> Row(Modifier.border(1.dp, Color(0xFF4A4A4A), CircleShape).padding(2.dp), verticalAlignment = Alignment.CenterVertically) {
            e.options.forEachIndexed { i, o ->
                val lit = i == e.index
                Box(Modifier.height(27.dp).let { if (lit) it.background(accent, CircleShape) else it }.padding(horizontal = 11.dp), contentAlignment = Alignment.Center) {
                    Text(o, color = if (lit) inkOn(accent) else NxColors.ink, fontSize = 11.8.sp)
                }
            }
        }
        is SetEnd.Slider -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(e.text, color = NxColors.ink, fontSize = 13.5.sp)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.size(150.dp, 21.dp), contentAlignment = Alignment.CenterStart) {
                if (e.track.isNotEmpty()) Box(Modifier.fillMaxWidth().height(8.dp).background(Brush.horizontalGradient(e.track.map { Color(0xFF000000 or it.toLong()) }), CircleShape))
                else {
                    Box(Modifier.fillMaxWidth().height(4.dp).background(Color(0xFF333335), CircleShape))
                    Box(Modifier.width(10.dp + 140.dp * e.part.coerceIn(0f, 1f)).height(4.dp).background(accent.copy(alpha = .85f), CircleShape))
                }
                Box(Modifier.offset(x = 134.dp * e.part.coerceIn(0f, 1f)).size(16.dp).background(if (on) accent else NxColors.ink, CircleShape))
            }
        }
        is SetEnd.Flip -> Row(verticalAlignment = Alignment.CenterVertically) {
            Chevron(-1, on); Spacer(Modifier.width(10.dp))
            if (e.dots.isNotEmpty()) { Dots(e.dots); Spacer(Modifier.width(9.dp)) }
            Text(e.text, color = NxColors.ink, fontSize = 13.5.sp)
            Spacer(Modifier.width(10.dp)); Chevron(1, on)
        }
        is SetEnd.Dotted -> Row(verticalAlignment = Alignment.CenterVertically) {
            if (e.text.isNotEmpty()) { Text(e.text, color = NxColors.hint, fontSize = 13.sp); Spacer(Modifier.width(12.dp)) }
            Dots(e.rgb)
        }
        else -> {}
    }
}

/** Black or white, whichever can be read on [c]. */
fun inkOn(c: Color): Color = if (c.red * .3f + c.green * .59f + c.blue * .11f > .45f) Color.Black else Color.White

@Composable
fun Dots(rgb: List<Int>) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { for (c in rgb) Box(Modifier.size(9.dp).background(Color(0xFF000000 or c.toLong()), CircleShape)) }
}

@Composable
private fun Chevron(to: Int, lit: Boolean = true) {
    Canvas(Modifier.size(6.dp, 11.dp).graphicsLayer(scaleX = to.toFloat())) {
        val w = 1.8.dp.toPx(); val c = NxColors.ink.copy(alpha = if (lit) .95f else .4f)
        drawLine(c, Offset(w / 2, w / 2), Offset(size.width - w / 2, size.height / 2), w, StrokeCap.Round)
        drawLine(c, Offset(size.width - w / 2, size.height / 2), Offset(w / 2, size.height - w / 2), w, StrokeCap.Round)
    }
}

@Composable
private fun SwatchLine(e: SetEnd.Swatches) {
    val all = e.rgb + listOfNotNull(e.extra)
    Row(horizontalArrangement = Arrangement.spacedBy(9.5.dp)) {
        all.forEachIndexed { i, rgb ->
            val lit = i == e.index
            Box(Modifier.size(31.dp).let { if (lit) it.border(2.dp, Color.White, CircleShape).padding(4.5.dp) else it }
                .background(Color(0xFF000000 or rgb.toLong()), CircleShape))
        }
    }
}
