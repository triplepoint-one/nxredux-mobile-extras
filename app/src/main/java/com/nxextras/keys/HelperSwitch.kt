package com.nxextras.keys

import android.app.Activity
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nxextras.music.nx.NxOverlay
import com.nxextras.ui.SetEnd
import com.nxextras.ui.SetRow

/** The row that switches the helper on and off, the same on Lights and on Shortcuts. */
class HelperSwitch(private val a: Activity, private val ov: NxOverlay, private val changed: () -> Unit) {
    /** Switched on in Android. */
    var on by mutableStateOf(false); private set
    /** Really running: it takes a moment to start. */
    var up by mutableStateOf(false); private set
    private val ui = Handler(Looper.getMainLooper())

    fun look() { on = Helper.on(a); up = Helper.running(a) }
    /** The page is going away: nobody's left to tell. */
    fun stop() { ui.removeCallbacksAndMessages(null) }

    fun row(header: String?) = SetRow("Helper", when {
        on && !up -> "Starting"
        on -> "Runs in the background. Android calls it an accessibility service"
        else -> "For shortcuts, battery lights and following the picture"
    }, SetEnd.Toggle(on), header, a = ::press)

    private fun press() {
        look()
        if (on) { set(false); return }
        ov.confirm("Switch the helper on?", "Android shows it every button before your game gets it. That's how F1 and F2 work inside games. It looks at the picture only while Lights follows it, keeps nothing and sends nothing.") { set(true) }
    }

    private fun set(want: Boolean) {
        if (!Helper.canSwitch(a)) { ov.toast(if (want) "Pick NX Extras helper on Android's page" else "Switch it off on Android's page"); Helper.openSettings(a); return }
        Helper.switch(a, want)
        wait(want, 25)
    }

    private fun wait(want: Boolean, tries: Int) {
        look()
        if (up == want || tries == 0) { changed(); return }
        ui.postDelayed({ wait(want, tries - 1) }, 200)
    }
}
