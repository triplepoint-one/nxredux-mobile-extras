package com.nxextras.music

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which output is in use, and what the equaliser is set to for it (internal/platform/output.go, internal/eq/control.go). */
class OutputsTest {
    private val speaker = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER to "Hammer"
    private fun of(vararg d: Pair<Int, String>) = Outputs.pick(d.toList())

    @Test fun `bluetooth goes before headphones, and those before the speaker`() {
        assertEquals(Outlet(Output.SPEAKER, "Speaker"), of(speaker))
        assertEquals(Outlet(Output.SPEAKER, "Speaker"), of())
        for (t in listOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_LINE_ANALOG))
            assertEquals("type $t", Outlet(Output.HEADPHONES, "Headphones"), of(speaker, t to "h2w"))
        for (t in listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER))
            assertEquals("type $t", Outlet(Output.BLUETOOTH, "Kitchen"), of(AudioDeviceInfo.TYPE_WIRED_HEADPHONES to "h2w", speaker, t to " Kitchen "))
    }

    @Test fun `a bluetooth device without a name is just Bluetooth, and the one for calls doesn't count`() {
        assertEquals("Bluetooth", of(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to "").name)
        assertEquals(Output.SPEAKER, of(speaker, AudioDeviceInfo.TYPE_BLUETOOTH_SCO to "Car").kind)
    }

    @Test fun `every output keeps a setting of its own`() {
        assertEquals(3, Output.entries.map { it.key }.toSet().size)
        assertEquals("eq.speaker", Output.SPEAKER.key)
    }
}
