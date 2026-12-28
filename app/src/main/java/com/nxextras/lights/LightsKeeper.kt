package com.nxextras.lights

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Display
import com.nxextras.core.Shared
import kotlin.math.max
import kotlin.math.min

/**
 * Keeps the lights in step with the battery, the screen, night mode, music and the picture. It lives in the helper, on
 * a thread of its own, so a button never waits for a light.
 */
class LightsKeeper(private val service: AccessibilityService) {
    private val thread = HandlerThread("lights").apply { start() }
    private val h = Handler(thread.looper)
    private val engine = LightsEngine(LedDriver(), Shared.lightsNote(service))
    private val levels = Shared.levels(service)
    private var c = LightsConfig()
    private var s = Status(charging = false, full = false, percent = 100, screenOn = true, night = false, music = false)
    private var draft: Look? = null
    private var previewUntil = 0L
    private var heard = -MUSIC_GONE
    private var looking = false

    /** [force] writes everything again, for when TrimUI may have set its own lights in between. */
    fun reload(force: Boolean = false) { h.post { c = Shared.lights(service); update(force) } }
    fun battery(charging: Boolean, full: Boolean, percent: Int) { h.post { s = s.copy(charging = charging, full = full, percent = percent); update() } }
    fun screen(on: Boolean, done: () -> Unit = {}) { h.post { s = s.copy(screenOn = on); update(force = on); done() } }
    fun night(on: Boolean) { h.post { s = s.copy(night = on); update() } }

    /** The Lights page shows [look] while it's being made; null shows the chosen one. */
    fun preview(look: Look?, ms: Long) { h.post { draft = look; previewUntil = if (ms > 0) SystemClock.uptimeMillis() + ms else 0; update() } }

    /** The helper is being switched off: the look stays, everything that needs the helper ends. */
    fun stop() {
        h.post { h.removeCallbacksAndMessages(null); c = Shared.lights(service); engine.show(alone(c), c.look, c.info); thread.quitSafely() }
    }

    private fun showing() = decide(c, s.copy(preview = previewUntil > 0))

    private fun update(force: Boolean = false) {
        engine.show(showing(), draft ?: c.look, c.info, force)
        h.removeCallbacks(tick)
        tick.run()
    }

    /** Whatever has to happen again and again. With nothing to follow it doesn't run at all. */
    private val tick: Runnable = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            var next = Long.MAX_VALUE
            if (previewUntil > 0) {
                if (now >= previewUntil) { previewUntil = 0; draft = null; h.post { update() }; return }
                next = previewUntil - now
            }
            val listen = levels != null && c.react == React.MUSIC && decide(c, s.copy(music = true)) == Show.Music
            if (listen) {
                levels.want(now)
                val level = levels.at(now)
                if (level >= 0) heard = now
            }
            val music = listen && now - heard < MUSIC_GONE
            if (music != s.music) { s = s.copy(music = music); h.post { update() }; return }
            if (listen) next = min(next, if (music) LightsEngine.BEAT_MS.toLong() else 1000)
            when (showing()) {
                Show.Music -> engine.pulse(max(0f, levels?.at(now) ?: 0f))
                Show.Picture -> { look(); next = min(next, LightsEngine.PICTURE_MS.toLong()) }
                else -> {}
            }
            if (next != Long.MAX_VALUE) h.postDelayed(this, next)
        }
    }

    /** Takes the colours of the screen. The picture itself is gone again a moment later, it's never stored. */
    private fun look() {
        if (looking) return
        looking = true
        service.takeScreenshot(Display.DEFAULT_DISPLAY, { h.post(it) }, object : AccessibilityService.TakeScreenshotCallback {
            override fun onFailure(errorCode: Int) { looking = false }
            override fun onSuccess(r: AccessibilityService.ScreenshotResult) {
                looking = false
                val small = r.hardwareBuffer.use { b ->
                    val hw = Bitmap.wrapHardwareBuffer(b, r.colorSpace) ?: return
                    val sw = hw.copy(Bitmap.Config.ARGB_8888, false) ?: return
                    hw.recycle()
                    Bitmap.createScaledBitmap(sw, W, H, true).also { if (it !== sw) sw.recycle() }
                }
                val px = IntArray(W * H)
                small.getPixels(px, 0, W, 0, 0, W, H)
                small.recycle()
                engine.picture(colourOf(px, W, H, 0f, .5f), colourOf(px, W, H, .5f, 1f))
            }
        })
    }

    private companion object { const val W = 64; const val H = 48; const val MUSIC_GONE = 1500L }
}
