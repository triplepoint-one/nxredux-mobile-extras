package com.nxextras.music

/* The sleep timer, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/player/sleep.go. */

enum class Sleep(val label: String, val minutes: Int = 0) {
    OFF("Off"), MIN15("15 min", 15), MIN30("30 min", 30), MIN45("45 min", 45), MIN60("60 min", 60), SONG("End of track"), ALBUM("End of album");
    val atEnd: Boolean get() = this == SONG || this == ALBUM
}

/** What the timer needs from the player. */
interface SleepDeck {
    val playing: Boolean
    val live: Boolean               // a radio station: it has no end
    val leftMs: Long                // until the song ends
    val lastOfAlbum: Boolean        // nothing of the same album follows
    fun volume(v: Float)
    fun pause()
    fun holdAtEnd(on: Boolean)      // stop when the song ends, don't run on into the next
    fun cueNext()                   // go to the next song, paused
}

/**
 * Fades the music out over ten seconds and pauses it: after a while, or at the end of the song or the album, with the
 * next song ready. Any button that has to do with playing, pressed during the fade, plays on. Ask it with [tick]; it
 * says how soon it wants to be asked again.
 */
class SleepTimer(private val deck: SleepDeck, private val now: () -> Long) {
    var mode = Sleep.OFF; private set
    private var end = 0L            // when the time is up
    private var fading = 0L         // when the running fade ends; 0 when there is none
    private var endFade = false     // the end of this song is fading
    private var volume = 1f

    /** Until the music stops; 0 when no time is set. */
    val leftMs: Long get() = if (mode.minutes > 0) (end - now()).coerceAtLeast(0) else 0

    /** Sets the timer, or starts it again. A station has no end to wait for. */
    fun set(m: Sleep) {
        if (m.atEnd && deck.live) return
        clear()
        mode = m
        if (m.minutes > 0) end = now() + m.minutes * 60_000L
    }

    fun tick(): Long {
        if (fading > 0) return fade()
        if (mode.minutes > 0) {
            val left = end - now() - FADE
            if (left > 0) return left.coerceAtMost(1000)
            mode = Sleep.OFF
            if (!deck.playing) return 1000
            fading = end
            return fade()
        }
        if (mode.atEnd) {
            val here = mode == Sleep.SONG || deck.lastOfAlbum
            deck.holdAtEnd(here)
            val left = deck.leftMs
            endFade = here && deck.playing && left in 0..FADE
            level(if (endFade) gain(left) else 1f)
            return if (endFade) STEP else if (here) (left - FADE).coerceIn(STEP, 500) else 500
        }
        return 1000
    }

    private fun fade(): Long {
        val left = fading - now()
        if (!deck.playing || left <= 0) {
            fading = 0
            if (left <= 0) deck.pause()
            level(1f)
            return 1000
        }
        level(gain(left))
        return STEP
    }

    /** A button that has to do with playing. True when it came during the fade: it ends the fade, and the music plays on. */
    fun act(): Boolean {
        if (fading == 0L && !endFade) return false
        clear()
        return true
    }

    /** The song has ended and the player has stopped there, as [SleepDeck.holdAtEnd] asked. */
    fun songEnded() {
        if (!mode.atEnd) return
        clear()
        deck.cueNext()
    }

    /** A station started. True when that switched a timer off that was waiting for the end of something. */
    fun stationStarted(): Boolean {
        if (!mode.atEnd) return false
        clear()
        return true
    }

    private fun clear() {
        if (mode.atEnd) deck.holdAtEnd(false)
        mode = Sleep.OFF; fading = 0; endFade = false
        level(1f)
    }

    private fun level(v: Float) { if (v != volume) { volume = v; deck.volume(v) } }

    /** Slowly at first and quickly at the end: that is how a fade sounds even. */
    private fun gain(left: Long): Float { val g = (left.toFloat() / FADE).coerceIn(0f, 1f); return g * g }

    private companion object { const val FADE = 10_000L; const val STEP = 50L }
}
