package com.nxextras.core

import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nxextras.ui.NxColors
import com.nxextras.ui.NxFonts
import com.nxextras.ui.NxPage
import com.nxextras.ui.Text

/**
 * Button check, for the first install on a new handheld: shows each button the tools read as it is pressed, the
 * Android key behind it, and any key the tools don't use. Not in the launcher; the install script opens it
 * (install.sh --check-buttons) and reads the same events from the log (tag NXX-pad).
 * Hold START and SELECT together to leave.
 */
class PadCheckActivity : ToolActivity() {
    private val held = mutableStateMapOf<Pad, Boolean>()
    private val seen = mutableStateMapOf<Pad, String>()
    private val others = mutableStateListOf<String>()
    private var device by mutableStateOf("")
    private var sticks by mutableStateOf("")
    /** How long the last presses took from the button to here, in milliseconds. */
    private var late by mutableStateOf(emptyList<Long>())

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        pad.observers += { e ->
            if (!e.repeat) {
                held[e.pad] = e.down
                if (e.down && e.pad !in seen) seen[e.pad] = "axis"
                Log.i(TAG, "pad ${e.pad} ${if (e.down) "down" else "up"}")
                if (held[Pad.START] == true && held[Pad.SELECT] == true) finish()
            }
        }
        Log.i(TAG, "open")
    }

    override fun onStop() { super.onStop(); finish() }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val name = KeyEvent.keyCodeToString(event.keyCode)
            late = (late + (SystemClock.uptimeMillis() - event.eventTime)).takeLast(20)
            device = event.device?.name ?: ""
            val p = Pad.from(event.keyCode)
            if (p != null) seen[p] = name.removePrefix("KEYCODE_")
            else if (name !in others) others.add(0, name)
            Log.i(TAG, "raw $name -> ${p ?: "unused"} scan=${event.scanCode} dev='${device}' late=${late.last()}")
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK) && event.action == MotionEvent.ACTION_MOVE) {
            fun f(a: Int) = "%+.1f".format(event.getAxisValue(a))
            sticks = "Left stick ${f(MotionEvent.AXIS_X)} ${f(MotionEvent.AXIS_Y)}   Right stick ${f(MotionEvent.AXIS_Z)} ${f(MotionEvent.AXIS_RZ)}" +
                "   L2 ${f(MotionEvent.AXIS_LTRIGGER)}/${f(MotionEvent.AXIS_BRAKE)}   R2 ${f(MotionEvent.AXIS_RTRIGGER)}/${f(MotionEvent.AXIS_GAS)}" +
                "   Hat ${f(MotionEvent.AXIS_HAT_X)} ${f(MotionEvent.AXIS_HAT_Y)}"
        }
        return super.dispatchGenericMotionEvent(event)
    }

    @Composable
    override fun Content() {
        val rows = listOf(
            listOf(Pad.L2, Pad.L1, Pad.R1, Pad.R2),
            listOf(Pad.UP, Pad.DOWN, Pad.LEFT, Pad.RIGHT),
            listOf(Pad.Y, Pad.X, Pad.B, Pad.A),
            listOf(Pad.SELECT, Pad.START, Pad.MENU),
        )
        NxPage("Button check", listOf("START" to "+", "SELECT" to "hold both to finish"), right = "${seen.size} of ${Pad.entries.size}") {
            Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Press every button once. The ones you've pressed turn white.", color = NxColors.hint, fontSize = 13.sp)
                for (r in rows) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (p in r) Tile(p, Modifier.weight(1f))
                    repeat(4 - r.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(4.dp))
                Text(if (device.isEmpty()) "Controller: (press a button)" else "Controller: $device. A press gets here in %.0f ms".format(late.average()), color = NxColors.hint, fontSize = 12.sp)
                Text(if (others.isEmpty()) "Other keys: none" else "Other keys (not used by the tools): " + others.joinToString("  ") { it.removePrefix("KEYCODE_") },
                    color = NxColors.hint, fontSize = 12.sp, maxLines = 2)
                if (sticks.isNotEmpty()) Text(sticks, color = NxColors.hint, fontSize = 12.sp)
            }
        }
    }

    @Composable
    private fun Tile(p: Pad, m: Modifier) {
        val on = held[p] == true
        val key = seen[p]
        val shape = RoundedCornerShape(10.dp)
        Box(m.height(62.dp).let {
            when {
                on -> it.background(NxColors.accent, shape)
                key != null -> it.border(2.dp, NxColors.ink, shape)
                else -> it.border(1.dp, NxColors.inkDim, shape)
            }
        }, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(p.name, fontFamily = NxFonts.misans, fontSize = 18.sp,
                    color = if (on) NxColors.onAccent else if (key != null) NxColors.ink else NxColors.inkDim)
                Text(key ?: "not pressed", fontSize = 10.sp, color = if (on) NxColors.onAccent else NxColors.hint)
            }
        }
    }

    companion object { const val TAG = "NXX-pad" }
}
