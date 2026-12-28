package com.nxextras.keys

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import com.nxextras.core.Shared

/** Night mode's hands: volume, screen and Android's Night Light. Without a permission that part simply stays as it is. */
class NightConsole(private val ctx: Context, private val lights: (off: Boolean) -> Unit) : NightMode.Console {
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private val cr = ctx.contentResolver

    override fun now() = Before(
        volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC), muted = audio.isStreamMute(AudioManager.STREAM_MUSIC),
        brightness = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128),
        auto = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
        warmOn = Settings.Secure.getInt(cr, WARM_ON, 0) == 1, warmth = Settings.Secure.getInt(cr, WARMTH, kelvinDefault))

    override fun volume(steps: Int, muted: Boolean) {
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, steps, 0)
            if (audio.isStreamMute(AudioManager.STREAM_MUSIC) != muted)
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (muted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0)
        } catch (e: SecurityException) { /* Do Not Disturb can forbid it */ }
    }

    override fun brightness(value: Int, auto: Boolean) {
        if (!Settings.System.canWrite(ctx)) return
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, if (auto) 1 else 0)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, value)
    }

    override fun warm(on: Boolean, warmth: Int) {
        if (!canWarm(ctx)) return
        Settings.Secure.putInt(cr, WARMTH, warmth)
        Settings.Secure.putInt(cr, WARM_ON, if (on) 1 else 0)
    }

    override fun lightsOff(off: Boolean) = lights(off)
    override fun volumeOf(percent: Int) = volumeSteps(percent, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
    override fun warmthOf(strength: Int) = kelvin(strength, system("config_nightDisplayColorTemperatureMin", 2596), system("config_nightDisplayColorTemperatureMax", 4082))
    override fun keep(text: String?) = Shared.write(ctx, NOTE, text)
    override fun kept(): String? = Shared.read(ctx, NOTE)
    override fun buzz(times: Int) = buzz(ctx, times)

    private val kelvinDefault get() = system("config_nightDisplayColorTemperatureDefault", 2850)
    @SuppressLint("DiscouragedApi")
    private fun system(name: String, def: Int): Int {
        val id = Resources.getSystem().getIdentifier(name, "integer", "android")
        return if (id == 0) def else try { Resources.getSystem().getInteger(id) } catch (e: Resources.NotFoundException) { def }
    }

    companion object {
        private const val NOTE = "night-before.txt"
        private const val WARM_ON = "night_display_activated"
        private const val WARMTH = "night_display_color_temperature"

        fun canWarm(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

        fun buzz(ctx: Context, times: Int) {
            val v = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
                else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)
            if (v?.hasVibrator() != true) return
            val beat = LongArray(times * 2) { if (it == 0) 0 else if (it % 2 == 1) 45 else 110 }
            try { v.vibrate(VibrationEffect.createWaveform(beat, -1)) } catch (e: Exception) {}
        }
    }
}
