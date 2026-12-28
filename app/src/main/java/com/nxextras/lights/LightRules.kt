package com.nxextras.lights

/** Why the battery has the lights. */
enum class Info { CHARGING, FULL, LOW, CRITICAL }

/** What the lights should be doing. */
sealed interface Show {
    /** TrimUI's own lights, untouched. */
    data object Theirs : Show
    data object Dark : Show
    data class Info(val why: com.nxextras.lights.Info) : Show
    data object Music : Show
    data object Picture : Show
    /** The look that's chosen on the page. */
    data object Own : Show
}

/**
 * How the console is doing. [night]: Fn is on and turns the lights off. [music]: our own Music is playing.
 * [preview]: the Lights page is open, so what's being chosen has to be seen.
 */
data class Status(val charging: Boolean, val full: Boolean, val percent: Int, val screenOn: Boolean, val night: Boolean, val music: Boolean,
                  val preview: Boolean = false)

/** NX Redux's order on the Brick Pro, with one difference: lights that were switched off stay off, whatever the battery says. */
fun decide(c: LightsConfig, s: Status): Show = when {
    c.dark || s.night -> Show.Dark
    !c.mine -> Show.Theirs
    s.preview -> Show.Own
    s.charging && (c.charge == Charge.ALWAYS || c.charge == Charge.SCREEN_OFF && !s.screenOn) -> Show.Info(if (s.full) Info.FULL else Info.CHARGING)
    c.low && !s.charging && s.screenOn && s.percent < CRITICAL -> Show.Info(Info.CRITICAL)
    c.low && !s.charging && s.screenOn && s.percent < LOW -> Show.Info(Info.LOW)
    !s.screenOn && c.sleep == Sleep.OFF -> Show.Dark
    c.react == React.MUSIC && s.music -> Show.Music
    c.react == React.PICTURE && s.screenOn -> Show.Picture
    else -> Show.Own
}

/** What a look does with nobody watching the battery, the screen or the music. */
fun alone(c: LightsConfig): Show =
    decide(c.copy(react = React.NOTHING), Status(charging = false, full = false, percent = 100, screenOn = true, night = false, music = false))

private const val LOW = 20
private const val CRITICAL = 10

/** The battery's lights: NX Redux's colours. */
fun infoLook(why: Info): ZoneLook = when (why) {
    Info.CHARGING -> ZoneLook(Effect.BREATHE, 0x00FF00, 3000)
    Info.FULL -> ZoneLook(Effect.STATIC, 0x00FF00, 500)
    Info.LOW -> ZoneLook(Effect.INTERVAL, 0xFF3300, 3000)
    Info.CRITICAL -> ZoneLook(Effect.INTERVAL, 0xFF0000, 1500)
}
