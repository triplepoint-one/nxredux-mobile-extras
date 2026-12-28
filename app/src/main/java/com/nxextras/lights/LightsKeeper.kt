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
    private val looks = OneAtATime(patience = 2000)
    private var thumb: Thumb? = null
    private var misses = 0

    /** [force] writes everything again, for when TrimUI may have set its own lights in between. */
    fun reload(force: Boolean = false) { h.post { c = Shared.lights(service); update(force) } }
    fun battery(charging: Boolean, full: Boolean, percent: Int) { h.post { s = s.copy(charging = charging, full = full, percent = percent); update() } }
    fun screen(on: Boolean, done: () -> Unit = {}) { h.post { s = s.copy(screenOn = on); update(force = on); done() } }
    fun night(on: Boolean) { h.post { s = s.copy(night = on); update() } }

    /** The Lights page shows [look] while it's being made; null shows the chosen one. */
    fun preview(look: Look?, ms: Long) { h.post { draft = look; previewUntil = if (ms > 0) SystemClock.uptimeMillis() + ms else 0; update() } }

    /** The helper is being switched off: the look stays, everything that needs the helper ends. */
    fun stop() {
        h.post { h.removeCallbacksAndMessages(null); forgetThumb(); c = Shared.lights(service); engine.show(alone(c), c.look, c.info); thread.quitSafely() }
    }

    private fun showing() = decide(c, s.copy(preview = previewUntil > 0))

    private fun update(force: Boolean = false) {
        engine.show(showing(), draft ?: c.look, c.info, force)
        if (showing() != Show.Picture) forgetThumb()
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
        val ask = looks.ask(SystemClock.uptimeMillis()) ?: return
        service.takeScreenshot(Display.DEFAULT_DISPLAY, { h.post(it) }, object : AccessibilityService.TakeScreenshotCallback {
            override fun onFailure(errorCode: Int) { looks.answered(ask) }
            override fun onSuccess(r: AccessibilityService.ScreenshotResult) {
                val px = r.hardwareBuffer.use { b ->
                    if (!looks.answered(ask) || showing() != Show.Picture) return
                    val hw = Bitmap.wrapHardwareBuffer(b, r.colorSpace) ?: return
                    (small(hw) ?: whole(hw)).also { hw.recycle() }
                } ?: return
                engine.picture(colourOf(px, W, H, 0f, .5f), colourOf(px, W, H, .5f, 1f))
            }
        })
    }

    private fun small(hw: Bitmap): IntArray? {
        if (misses >= 3) return null
        val px = try { (thumb ?: Thumb(W, H).also { thumb = it }).of(hw) } catch (e: RuntimeException) { null }
        if (px == null) { misses++; forgetThumb() } else misses = 0
        return px
    }

    private fun forgetThumb() { thumb?.close(); thumb = null }

    /** The long way round, for a graphics chip that can't do the short one: fetch all of it and shrink it here. */
    private fun whole(hw: Bitmap): IntArray? {
        val sw = hw.copy(Bitmap.Config.ARGB_8888, false) ?: return null
        val small = Bitmap.createScaledBitmap(sw, W, H, true)
        return IntArray(W * H).also { small.getPixels(it, 0, W, 0, 0, W, H); if (small !== sw) sw.recycle(); small.recycle() }
    }

    private companion object { const val W = 64; const val H = 48; const val MUSIC_GONE = 1500L }
}

/**
 * One question at a time, for answers that may never come: Android sometimes loses a screenshot on the way. After
 * [patience] milliseconds it may be asked again, and the old answer doesn't count any more.
 */
class OneAtATime(private val patience: Long) {
    private var number = 0
    private var since = 0L
    private var open = false

    /** The number of the question, or null while the last one can still be answered. */
    fun ask(now: Long): Int? {
        if (open && now - since < patience) return null
        open = true; since = now
        return ++number
    }

    /** Whether this is the answer that's being waited for. */
    fun answered(ask: Int): Boolean = (open && ask == number).also { if (it) open = false }
}
