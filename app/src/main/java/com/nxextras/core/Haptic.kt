package com.nxextras.core

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** The paks' GPIO rumble pulses (ui_platform_haptic_pulse), on the handheld's vibration motor when it has one. */
class Haptic(ctx: Context) {
    private val vib: Vibrator? = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)
    val available = vib?.hasVibrator() == true
    var enabled = true
    private var nextAllowed = 0L

    fun pulse(ms: Long, cooldownMs: Long = 0) {
        if (!available || !enabled) return
        val now = SystemClock.uptimeMillis()
        if (now < nextAllowed) return
        nextAllowed = now + ms + cooldownMs
        try { vib?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) } catch (e: Exception) {}
    }
}
