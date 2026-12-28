package com.nxextras.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NightTest {
    private val day = Before(volume = 9, muted = false, brightness = 140, auto = false, warmOn = false, warmth = 3339)

    /** A console that remembers what was done to it. Volume has 15 steps, brightness 255, warmth is in kelvin. */
    private inner class Fake : NightMode.Console {
        var state = day
        var note: String? = null
        val log = ArrayList<String>()
        var lights = false
        override fun now() = state
        override fun volume(steps: Int, muted: Boolean) { log += "volume"; state = state.copy(volume = steps, muted = muted) }
        override fun brightness(value: Int, auto: Boolean) { log += "brightness"; state = state.copy(brightness = value, auto = auto) }
        override fun warm(on: Boolean, warmth: Int) { log += "warm"; state = state.copy(warmOn = on, warmth = warmth) }
        override fun lightsOff(off: Boolean) { log += "lights"; lights = off }
        override fun volumeOf(percent: Int) = volumeSteps(percent, 15)
        override fun warmthOf(strength: Int) = kelvin(strength, 2596, 4082)
        override fun keep(text: String?) { note = text }
        override fun kept() = note
        override fun buzz(times: Int) { log += "buzz$times" }
    }

    private val c = Fake()
    private val all = NightConfig(volume = 0, lightsOff = true, brightness = 5, warm = 100)

    @Test fun onAndOffPutsEverythingBack() {
        val n = NightMode(c)
        n.set(true, all)
        assertEquals(Before(volume = 9, muted = true, brightness = brightnessValue(5), auto = false, warmOn = true, warmth = 2596), c.state)
        assertTrue(c.lights); assertTrue(n.on)
        n.set(false, all)
        assertEquals(day, c.state)
        assertFalse(c.lights); assertFalse(n.on)
        assertNull("nothing is left behind", c.note)
    }

    @Test fun onlyWhatWasSetIsTouched() {
        NightMode(c).set(true, NightConfig(brightness = 20))
        assertEquals(listOf("brightness", "buzz2"), c.log)
        c.log.clear()
        NightMode(c).recover(false)
        assertEquals(listOf("brightness"), c.log)
        assertEquals(day, c.state)
    }

    @Test fun aLoweredVolumeIsNotMute() {
        NightMode(c).set(true, NightConfig(volume = 20))
        assertEquals(3, c.state.volume); assertFalse(c.state.muted)
    }

    @Test fun mutedBeforeStaysMutedAfter() {
        c.state = c.state.copy(muted = true)
        val n = NightMode(c)
        n.set(true, NightConfig(volume = 20)); assertFalse(c.state.muted)
        n.set(false, NightConfig(volume = 20)); assertEquals(day.copy(muted = true), c.state)
    }

    @Test fun automaticBrightnessComesBack() {
        c.state = c.state.copy(auto = true)
        val n = NightMode(c)
        n.set(true, all); assertFalse(c.state.auto)
        n.set(false, all); assertTrue(c.state.auto)
    }

    @Test fun twiceOnKeepsTheFirstBefore() {
        val n = NightMode(c)
        n.set(true, all); n.set(true, all); n.set(false, all)
        assertEquals(day, c.state)
        assertEquals("one buzz pattern each way", listOf("buzz2", "buzz1"), c.log.filter { it.startsWith("buzz") })
    }

    @Test fun changingTheSettingsWhileItsOnTakesEffectAndStillGoesBack() {
        val n = NightMode(c)
        n.set(true, NightConfig(brightness = 5))
        n.set(true, NightConfig(brightness = 30, volume = 0))
        assertEquals(brightnessValue(30), c.state.brightness); assertTrue(c.state.muted)
        n.set(true, NightConfig(volume = 0))
        assertEquals("taken out of night mode, so it's back", 140, c.state.brightness)
        n.set(false, NightConfig(volume = 0))
        assertEquals(day, c.state)
    }

    @Test fun aCrashInBetweenLosesNothing() {
        NightMode(c).set(true, all)
        c.log.clear(); c.lights = false
        val after = NightMode(c)              // a new start
        after.recover(true)
        assertTrue(after.on)
        assertEquals("the lights are the only thing a new start doesn't know about", listOf("lights"), c.log)
        assertTrue(c.lights)
        after.set(false, all)
        assertEquals(day, c.state)
    }

    @Test fun switchedBackWhileWeWereGone() {
        NightMode(c).set(true, all)
        NightMode(c).recover(false)
        assertEquals(day, c.state)
        assertNull(c.note)
    }

    @Test fun aSpoiltNoteIsThrownAwayAndNothingIsTouched() {
        c.note = "volume=abc"
        NightMode(c).recover(false)
        assertEquals(day, c.state)
        assertNull(c.note)
    }

    @Test fun offWithoutOnDoesNothing() {
        NightMode(c).set(false, all)
        assertTrue(c.log.isEmpty())
    }

    @Test fun nothingSetUpMeansNothingHappens() {
        val n = NightMode(c)
        n.set(true, NightConfig()); n.set(false, NightConfig())
        assertTrue("not even a buzz", c.log.isEmpty())
        assertEquals(day, c.state)
    }

    @Test fun percentToTheConsolesOwnSteps() {
        assertEquals(1, brightnessValue(0)); assertEquals(255, brightnessValue(100))
        assertTrue("half looks like half, so it's far below 128", brightnessValue(50) in 45..70)
        for (p in 0 until 100) assertTrue(brightnessValue(p + 1) >= brightnessValue(p))
        assertEquals(0, volumeSteps(0, 15)); assertEquals(1, volumeSteps(1, 15)); assertEquals(15, volumeSteps(100, 15)); assertEquals(8, volumeSteps(50, 15))
        assertEquals(4082, kelvin(0, 2596, 4082)); assertEquals(2596, kelvin(100, 2596, 4082))
    }
}
