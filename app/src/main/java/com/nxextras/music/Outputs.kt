package com.nxextras.music

import android.media.AudioDeviceInfo

/* Which output the sound comes out of, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/platform/output.go and internal/eq/control.go. */

/** The equaliser has a setting of its own for each, kept under [key]. */
enum class Output(val key: String) { SPEAKER("eq.speaker"), HEADPHONES("eq.headphones"), BLUETOOTH("eq.bluetooth") }

data class Outlet(val kind: Output, val name: String)

object Outputs {
    private val PLUGGED = setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_LINE_ANALOG)
    private val AIR = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER)

    /** Android's order: Bluetooth first, then whatever is plugged in, then the speaker. [devices]: their types and names. */
    fun pick(devices: List<Pair<Int, String>>): Outlet {
        devices.firstOrNull { it.first in AIR }?.let { return Outlet(Output.BLUETOOTH, it.second.trim().ifEmpty { "Bluetooth" }) }
        return if (devices.any { it.first in PLUGGED }) Outlet(Output.HEADPHONES, "Headphones") else Outlet(Output.SPEAKER, "Speaker")
    }
}
