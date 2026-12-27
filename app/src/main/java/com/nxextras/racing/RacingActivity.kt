package com.nxextras.racing

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.nxextras.core.LocalPad
import com.nxextras.core.Pad
import com.nxextras.core.PadHandler
import com.nxextras.core.ToolActivity
import com.nxextras.ui.LogicalCanvas
import kotlinx.coroutines.delay

/**
 * Racing: a port of RaceSlate (NEXT / CALENDAR / STANDINGS, results, venue history, profiles). Seasons are
 * downloaded the first time they are opened, back to 1950, and stay on the device after that.
 * Buttons are the pak's: L1/R1 page, D-pad move, A details, X toggle, Y refresh, L2/R2 season, SELECT favourite,
 * START settings, B close, MENU back to NX.
 * Test hooks like the pak's --now and --offline: intent extras "now" (UTC seconds; the clock keeps running from there) and "offline".
 */
class RacingActivity : ToolActivity() {
    private val rt by lazy { RacingRuntime(this) }
    private val render by lazy { RacingRender(this) }
    private var redraw by mutableIntStateOf(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyExtras(intent)
        redraw++
    }

    private fun applyExtras(i: Intent?) {
        i ?: return
        if (i.hasExtra("now")) rt.setNow(i.getLongExtra("now", 0L))
    }

    @Composable
    override fun Content() {
        remember {
            applyExtras(intent)
            rt.start(intent?.getBooleanExtra("offline", false) == true)
            0
        }
        PadHandler(LocalPad.current) { e ->
            if (!e.down) return@PadHandler true
            if (e.repeat && e.pad != Pad.UP && e.pad != Pad.DOWN) return@PadHandler true
            val a = when (e.pad) {
                Pad.UP -> Action.UP; Pad.DOWN -> Action.DOWN; Pad.LEFT -> Action.LEFT; Pad.RIGHT -> Action.RIGHT
                Pad.A -> Action.A; Pad.B -> Action.B; Pad.X -> Action.X; Pad.Y -> Action.Y
                Pad.L1 -> Action.L1; Pad.R1 -> Action.R1; Pad.L2 -> Action.L2; Pad.R2 -> Action.R2
                Pad.SELECT -> Action.SELECT; Pad.START -> Action.START; Pad.MENU -> Action.MENU
            }
            rt.onAction(a)
            if (rt.app.exitRequested) { rt.app.exitRequested = false; exitTool() }
            redraw++
            true
        }
        LaunchedEffect(Unit) {
            var second = rt.now()
            while (true) {
                delay(250)
                if (rt.poll()) redraw++
                if (rt.app.route == Route.NEXT && rt.now() != second) { second = rt.now(); redraw++ }
            }
        }
        LogicalCanvas(1024f, 768f, bg = Color(0xFF090A0D)) {
            if (redraw < 0) return@LogicalCanvas
            drawIntoCanvas { render.render(it.nativeCanvas, rt) }
        }
    }
}
