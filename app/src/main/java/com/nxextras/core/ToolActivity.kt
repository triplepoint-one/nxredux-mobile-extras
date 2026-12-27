package com.nxextras.core

import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.nxextras.ui.NxFonts

/**
 * Base for every NX Extras tool: full screen like NX Redux Mobile, driven by the pad. Each tool is its own launcher
 * entry, so NX lists it as a separate row in Tools; Home always returns to NX because NX is the home screen.
 */
abstract class ToolActivity : ComponentActivity() {
    val pad = PadRouter()

    @Composable
    abstract fun Content()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NxFonts.load(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideBars()
        setContent { CompositionLocalProvider(LocalPad provides pad) { Content() } }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    private fun hideBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (Pad.from(event.keyCode) != null) return pad.onKey(event)
        return super.dispatchKeyEvent(event)
    }

    private val trigDown = BooleanArray(2)

    /**
     * L2/R2 on a pad whose triggers are analog only (an axis, no key): pressed past 60%, released under 40%, sent to
     * the tools as the L2/R2 key. A pad that has L2/R2 keys sends those, and its axes are left alone.
     */
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val joy = event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.isFromSource(InputDevice.SOURCE_GAMEPAD)
        val dev = event.device
        if (joy && dev != null && event.action == MotionEvent.ACTION_MOVE) {
            fun trig(i: Int, code: Int, vararg axes: Int) {
                if (dev.hasKeys(code)[0]) return
                val v = axes.maxOf { event.getAxisValue(it) }
                val down = if (trigDown[i]) v > 0.4f else v > 0.6f
                if (down == trigDown[i]) return
                trigDown[i] = down
                pad.onKey(KeyEvent(event.downTime, event.eventTime, if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP,
                    code, 0, 0, event.deviceId, 0, 0, InputDevice.SOURCE_GAMEPAD))
            }
            trig(0, KeyEvent.KEYCODE_BUTTON_L2, MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE)
            trig(1, KeyEvent.KEYCODE_BUTTON_R2, MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS)
        }
        return super.dispatchGenericMotionEvent(event)
    }

    /** Leave the tool and go back to NX, as MENU does in the Brick paks. */
    fun exitTool() { moveTaskToBack(true) }
}
