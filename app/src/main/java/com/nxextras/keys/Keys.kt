package com.nxextras.keys

import android.view.KeyEvent

/**
 * The two keys on the console that games don't use. TrimUI's key layout gives them no Android name, so they arrive as
 * "unknown" with only their number on the wire. [name] is the code Android would use for them.
 */
enum class FKey(private val wire: Int, private val name_: Int) {
    F1(59, KeyEvent.KEYCODE_F1), F2(60, KeyEvent.KEYCODE_F2);

    companion object {
        fun of(code: Int, scan: Int): FKey? = entries.firstOrNull { code == it.name_ || code == KeyEvent.KEYCODE_UNKNOWN && scan == it.wire }
    }
}

/** The ways to press F1 or F2. The last six are a button pressed while F1 or F2 is held. */
enum class Way(val label: String, val button: Int = 0) {
    PRESS("Press"), HOLD("Hold"), TWICE("Press twice"),
    A("With A", KeyEvent.KEYCODE_BUTTON_A), B("With B", KeyEvent.KEYCODE_BUTTON_B), X("With X", KeyEvent.KEYCODE_BUTTON_X),
    Y("With Y", KeyEvent.KEYCODE_BUTTON_Y), L1("With L1", KeyEvent.KEYCODE_BUTTON_L1), R1("With R1", KeyEvent.KEYCODE_BUTTON_R1);

    companion object { fun withButton(code: Int): Way? = if (code == 0) null else entries.firstOrNull { it.button == code } }
}

data class Gesture(val key: FKey, val way: Way)
