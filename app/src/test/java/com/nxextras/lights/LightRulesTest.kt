package com.nxextras.lights

import org.junit.Assert.assertEquals
import org.junit.Test

class LightRulesTest {
    private val cfg = LightsConfig(mine = true, charge = Charge.ALWAYS, low = true, sleep = Sleep.OFF)
    private val day = Status(charging = false, full = false, percent = 80, screenOn = true, night = false, music = false)

    @Test fun nothingIsTouchedBeforeMyLightsAreOn() {
        for (s in listOf(day, day.copy(charging = true), day.copy(percent = 3), day.copy(music = true)))
            assertEquals(Show.Theirs, decide(cfg.copy(mine = false, react = React.MUSIC), s))
    }

    @Test fun theSwitchAndNightModeWorkWithTrimuisLightsToo() {
        assertEquals(Show.Dark, decide(cfg.copy(mine = false, dark = true), day))
        assertEquals(Show.Dark, decide(cfg.copy(mine = false), day.copy(night = true)))
    }

    @Test fun switchedOffStaysOffWhenTheCableGoesIn() {
        assertEquals(Show.Dark, decide(cfg.copy(dark = true), day.copy(charging = true)))
        assertEquals(Show.Dark, decide(cfg.copy(dark = true), day.copy(percent = 4)))
        assertEquals(Show.Dark, decide(cfg, day.copy(night = true, charging = true)))
    }

    @Test fun charging() {
        assertEquals(Show.Info(Info.CHARGING), decide(cfg, day.copy(charging = true)))
        assertEquals(Show.Info(Info.FULL), decide(cfg, day.copy(charging = true, full = true, percent = 100)))
        assertEquals("charging beats low battery", Show.Info(Info.CHARGING), decide(cfg, day.copy(charging = true, percent = 5)))
        assertEquals(Show.Own, decide(cfg.copy(charge = Charge.OFF), day.copy(charging = true)))
    }

    @Test fun chargingOnlyWithTheScreenOff() {
        val c = cfg.copy(charge = Charge.SCREEN_OFF)
        assertEquals(Show.Own, decide(c, day.copy(charging = true)))
        assertEquals(Show.Info(Info.CHARGING), decide(c, day.copy(charging = true, screenOn = false)))
    }

    @Test fun lowBattery() {
        val want = mapOf(20 to Show.Own, 19 to Show.Info(Info.LOW), 10 to Show.Info(Info.LOW), 9 to Show.Info(Info.CRITICAL), 0 to Show.Info(Info.CRITICAL))
        for ((p, w) in want) assertEquals("$p %", w, decide(cfg, day.copy(percent = p)))
        assertEquals(Show.Own, decide(cfg.copy(low = false), day.copy(percent = 3)))
        assertEquals("a screen that's off isn't worth a warning", Show.Dark, decide(cfg, day.copy(percent = 3, screenOn = false)))
    }

    @Test fun screenOff() {
        assertEquals(Show.Dark, decide(cfg, day.copy(screenOn = false)))
        assertEquals(Show.Own, decide(cfg.copy(sleep = Sleep.STAY), day.copy(screenOn = false)))
    }

    @Test fun thePageShowsTheLookItIsEditing() {
        assertEquals(Show.Own, decide(cfg.copy(react = React.MUSIC), day.copy(charging = true, music = true, preview = true)))
        assertEquals(Show.Own, decide(cfg, day.copy(percent = 4, preview = true)))
        assertEquals("lights that are off stay off", Show.Dark, decide(cfg.copy(dark = true), day.copy(preview = true)))
    }

    @Test fun musicAndPicture() {
        assertEquals(Show.Music, decide(cfg.copy(react = React.MUSIC), day.copy(music = true)))
        assertEquals("nothing plays, so the look is back", Show.Own, decide(cfg.copy(react = React.MUSIC), day))
        assertEquals(Show.Picture, decide(cfg.copy(react = React.PICTURE), day))
        assertEquals(Show.Own, decide(cfg.copy(react = React.PICTURE, sleep = Sleep.STAY), day.copy(screenOn = false)))
        assertEquals("music goes on with the screen off", Show.Music, decide(cfg.copy(react = React.MUSIC, sleep = Sleep.STAY), day.copy(screenOn = false, music = true)))
        assertEquals("a warning comes first", Show.Info(Info.LOW), decide(cfg.copy(react = React.PICTURE), day.copy(percent = 12)))
    }
}
