package com.nxextras.lights

import kotlin.math.roundToInt

/**
 * Carries out what [decide] says. Only one engine is at work at a time: the helper's, or a page's own while there is
 * no helper. Before the first change it notes down TrimUI's lights, and [Show.Theirs] puts exactly those back.
 */
class LightsEngine(private val driver: LedDriver, private val note: Note) {
    /** A few lines that outlive a crash and a restart. */
    interface Note { fun read(): String?; fun write(text: String?) }

    private var shown: Show? = null
    private var zones: Map<Zone, ZoneLook> = emptyMap()
    private var left = 0
    private var right = 0
    private var level = -1

    val available: Boolean get() = driver.available

    /** [info] is the brightness of the battery's lights. [force]: somebody else may have changed the lights, so write all of it again. */
    fun show(s: Show, look: Look, info: Map<Group, Int>, force: Boolean = false) {
        if (s == Show.Theirs) { giveBack(); return }
        if (note.read() == null) note.write(driver.snapshot().entries.joinToString("\n") { "${it.key}=${it.value}" })
        val want = when (s) {
            is Show.Info -> infoLook(s.why).let { l -> Zone.LOOK.associateWith { z -> l.copy(brightness = info[z.group] ?: 50) } }
            Show.Dark -> emptyMap()
            else -> Zone.LOOK.associateWith { look[it] }
        }
        val all = force || s != shown
        if (!all && want == zones) return
        if (force) driver.forget()
        if (shown == Show.Picture && s != Show.Picture) { driver.stop(Zone.STICK_L); driver.stop(Zone.STICK_R) }
        when (s) {
            Show.Dark -> for (z in Zone.LOOK) driver.dark(z)
            Show.Music, Show.Picture -> { for (z in Zone.LOOK) driver.brightness(z.group, want.getValue(z).brightness); left = 0; right = 0; level = -1 }
            // A zone that stays as it is isn't started again, or everything would jump while one colour is being chosen.
            else -> for (z in Zone.LOOK) want.getValue(z).let { if (all || it != zones[z]) driver.show(z, it.effect, it.rgb, it.speed, it.brightness) }
        }
        shown = s; zones = want
    }

    /** One moment of music, from 0 (silence) to 1 (the loudest beat), in the colours of the look. */
    fun pulse(level: Float) {
        val step = (level.coerceIn(0f, 1f) * STEPS).roundToInt()
        if (shown != Show.Music || step == this.level) return
        this.level = step
        val k = FLOOR + (1 - FLOOR) * step / STEPS
        for (z in Zone.LOOK) paint(z, dim(zones.getValue(z).rgb, k), BEAT_MS)
    }

    /** The colours of the picture's two halves, a few times a second. */
    fun picture(left: Int, right: Int) {
        if (shown != Show.Picture) return
        val l = ease(this.left, left, .6f); val r = ease(this.right, right, .6f)
        if (l == this.left && r == this.right) return
        this.left = l; this.right = r
        val both = mix(l, r)
        for ((z, rgb) in listOf(Zone.STICK_L to l, Zone.STICK_R to r, Zone.KEY1 to l, Zone.KEY2 to r, Zone.BAR to both, Zone.TRIGGERS to both)) paint(z, rgb, PICTURE_MS)
    }

    private fun paint(z: Zone, rgb: Int, ms: Int) {
        val on = zones.entries.any { it.key.group == z.group && it.value.brightness > 0 }
        if (on) driver.paint(z, rgb, ms)
    }

    private fun giveBack() {
        shown = null; zones = emptyMap()
        val saved = note.read() ?: return
        driver.stop(Zone.STICK_L); driver.stop(Zone.STICK_R)
        driver.restore(saved.lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') })
        note.write(null)
    }

    private fun dim(rgb: Int, k: Float): Int {
        fun c(shift: Int) = ((rgb shr shift and 255) * k).roundToInt()
        return c(16) shl 16 or (c(8) shl 8) or c(0)
    }

    private fun mix(a: Int, b: Int): Int {
        fun c(shift: Int) = ((a shr shift and 255) + (b shr shift and 255)) / 2
        return c(16) shl 16 or (c(8) shl 8) or c(0)
    }

    companion object {
        /** How often [picture] is meant to be called, and so how long a fade takes. Android allows about three looks a second. */
        const val PICTURE_MS = 400
        const val BEAT_MS = 66
        private const val STEPS = 24
        private const val FLOOR = .06f
    }
}
