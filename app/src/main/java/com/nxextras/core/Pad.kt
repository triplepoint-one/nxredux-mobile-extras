package com.nxextras.core

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf

/** The handheld's buttons, as every tool reads them. A key the device sends under another name maps onto these. */
enum class Pad { UP, DOWN, LEFT, RIGHT, A, B, X, Y, L1, R1, L2, R2, START, SELECT, MENU;

    companion object {
        fun from(keyCode: Int): Pad? = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> UP
            KeyEvent.KEYCODE_DPAD_DOWN -> DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> RIGHT
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> A
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DEL -> B
            KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_X -> X
            KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_Y -> Y
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_Q -> L1
            KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_E -> R1
            KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_1 -> L2
            KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_3 -> R2
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_S -> START
            KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_TAB -> SELECT
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_M -> MENU
            else -> null
        }
    }
}

/** One button event. [repeat]: the key is held and the system is auto-repeating it. [heldMs]: how long it has been down. */
data class PadEvent(val pad: Pad, val down: Boolean, val repeat: Boolean, val heldMs: Long)

/**
 * Routes button events to the screen on top. Screens register with [PadHandler]; the last one registered (the
 * screen drawn on top) gets each event first and returns true when it used it.
 */
class PadRouter {
    private val handlers = ArrayList<(PadEvent) -> Boolean>()
    /** See every event before the handlers (and can't consume it): e.g. the music player's idle timer. */
    val observers = ArrayList<(PadEvent) -> Unit>()
    private val downAt = LongArray(Pad.entries.size)
    private val down = BooleanArray(Pad.entries.size)
    /** Whether a button is down right now. */
    fun held(p: Pad) = down[p.ordinal]

    fun push(h: (PadEvent) -> Boolean) { handlers.add(h) }
    fun remove(h: (PadEvent) -> Boolean) { handlers.remove(h) }

    fun onKey(e: KeyEvent): Boolean {
        val pad = Pad.from(e.keyCode) ?: return false
        val now = e.eventTime
        down[pad.ordinal] = e.action == KeyEvent.ACTION_DOWN
        val ev = when (e.action) {
            KeyEvent.ACTION_DOWN -> {
                if (e.repeatCount == 0) downAt[pad.ordinal] = now
                PadEvent(pad, true, e.repeatCount > 0, now - downAt[pad.ordinal])
            }
            KeyEvent.ACTION_UP -> PadEvent(pad, false, false, now - downAt[pad.ordinal])
            else -> return false
        }
        for (o in observers.toList()) o(ev)
        for (i in handlers.indices.reversed()) if (handlers[i](ev)) return true
        return true   // every pad key belongs to the tool; never let the system act on B as Back by itself
    }
}

val LocalPad = staticCompositionLocalOf { PadRouter() }

/** Gives [onEvent] this screen's button events while it is in the composition. */
@Composable
fun PadHandler(router: PadRouter, onEvent: (PadEvent) -> Boolean) {
    val current = rememberUpdatedState(onEvent)
    DisposableEffect(router) {
        val h: (PadEvent) -> Boolean = { current.value(it) }
        router.push(h)
        onDispose { router.remove(h) }
    }
}

/** Presses only: a first press or an auto-repeat while held. */
inline fun PadEvent.pressed(block: (Pad) -> Boolean): Boolean = if (down) block(pad) else false
