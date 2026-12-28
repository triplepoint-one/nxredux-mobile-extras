package com.nxextras.lights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.nxextras.ui.NxColors
import com.nxextras.ui.drawStr
import kotlin.math.PI
import kotlin.math.cos

/** How bright an effect is [ms] after it began, as the page draws it. The driver does its own on the real lights. */
fun glow(l: ZoneLook, ms: Long): Float {
    val t = l.speed.coerceAtLeast(120)
    fun breath(x: Float) = ((1 - cos(2 * PI * x)) / 2).toFloat()
    fun blinks(n: Int): Float { val x = (ms % (t * 2L)) / (t * 2f) * (n + 1) * 2; return if (x < n * 2 && x.toInt() % 2 == 0) 1f else 0f }
    return when (l.effect) {
        Effect.LINEAR, Effect.STATIC -> 1f
        Effect.BREATHE -> breath((ms % t) / t.toFloat())
        Effect.INTERVAL -> ((ms % (t * 2L)) / t.toFloat()).let { if (it < 1) breath(it) else 0f }
        Effect.BLINK1 -> blinks(1)
        Effect.BLINK2 -> blinks(2)
        Effect.BLINK3 -> blinks(3)
    }
}

/**
 * The console's lights in a row, as they'd look: both sticks with SELECT and START between them, the bar on the back
 * and the triggers. [focus] is what's being changed, null for all of them.
 */
@Composable
fun LightStrip(zones: Map<Zone, ZoneLook>, focus: Zone? = null) {
    val moves = zones.values.any { it.brightness > 0 && it.effect != Effect.STATIC && it.effect != Effect.LINEAR }
    var now by remember { mutableLongStateOf(0L) }
    LaunchedEffect(zones, moves) { val t0 = withFrameMillis { it }; do now = withFrameMillis { it } - t0 while (moves) }
    val tm = rememberTextMeasurer()
    Canvas(Modifier.fillMaxWidth().height(92.dp).padding(horizontal = 23.dp)) {
        val u = size.width / 523f
        fun lit(z: Zone): Color {
            val l = zones[z] ?: ZoneLook(brightness = 0)
            if (l.brightness <= 0) return Color(0xFF242426)
            val k = (.35f + .65f * l.brightness / 100f) * glow(l, now)
            val c = Color(0xFF000000 or l.rgb.toLong())
            fun m(v: Float, floor: Float) = floor + (v - floor) * k
            return Color(m(c.red, .11f), m(c.green, .11f), m(c.blue, .115f))
        }
        fun halo(z: Zone, at: Offset, r: Float) {
            val l = zones[z] ?: return
            if (l.brightness <= 0) return
            val c = Color(0xFF000000 or l.rgb.toLong()).copy(alpha = .34f * (.3f + .7f * l.brightness / 100f) * glow(l, now) * fade(focus, z))
            drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), at, r), r, at)
        }
        val y = 38 * u
        fun name(z: Zone, x: Float) = drawStr(tm, NAMES.getValue(z), x * u, 74 * u, 10.5f * density, if (focus == null || focus == z) NxColors.hint else NxColors.hint.copy(alpha = .35f), anchor = .5f)
        for (x in listOf(34f, 200f)) {
            val c = Offset(x * u, y)
            halo(Zone.STICKS, c, 52 * u)
            val col = lit(Zone.STICKS).copy(alpha = fade(focus, Zone.STICKS))
            for (i in 0 until 4) drawArc(col, 45f + 90 * i + 8 - 45, 74f, false, Offset(c.x - 23 * u, c.y - 23 * u), Size(46 * u, 46 * u), style = Stroke(7 * u, cap = StrokeCap.Butt))
            drawCircle(Color(0xFF161617), 13 * u, c)
            name(Zone.STICKS, x)
        }
        fun pill(z: Zone, x: Float, w: Float, h: Float = 9f) {
            halo(z, Offset(x * u, y), w * 1.05f * u)
            drawRoundRect(lit(z).copy(alpha = fade(focus, z)), Offset((x - w / 2) * u, y - h / 2 * u), Size(w * u, h * u), CornerRadius(h / 2 * u))
        }
        pill(Zone.KEY1, 93f, 30f); name(Zone.KEY1, 93f)
        pill(Zone.KEY2, 141f, 30f); name(Zone.KEY2, 141f)
        for (i in 0 until 8) pill(Zone.BAR, 263f + 19 * i, 15f)
        name(Zone.BAR, 330f)
        for (i in 0 until 6) pill(Zone.TRIGGERS, 436f + 13 * i + (if (i > 2) 12 else 0), 9f)
        name(Zone.TRIGGERS, 474f)
    }
}

private fun DrawScope.fade(focus: Zone?, z: Zone) = if (focus == null || focus == z) 1f else .22f

/** What people call these lights. */
val NAMES = mapOf(Zone.STICKS to "Sticks", Zone.BAR to "Back bar", Zone.TRIGGERS to "Triggers", Zone.KEY1 to "SELECT", Zone.KEY2 to "START")
