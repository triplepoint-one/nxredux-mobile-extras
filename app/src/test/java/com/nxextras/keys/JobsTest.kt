package com.nxextras.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JobsTest {
    private val music = Job.Open("com.nxextras", "com.nxextras.music.MusicActivity", "Music")

    @Test fun everyJobSurvivesBeingSaved() {
        for (j in Do.entries.map { Job.Run(it) } + music + Job.Open("a.b", "a.b.C", "Name; with = odd | things, and\nlines"))
            assertEquals(j, Job.decode(j.encode()))
    }

    @Test fun nonsenseIsNoJob() {
        for (s in listOf("", "run:NOPE", "open:", "open:only.package", "what:ever", "NOTHING")) assertNull(s, Job.decode(s))
    }

    @Test fun settingsStartWithNoJobs() {
        val c = KeysConfig()
        assertTrue(c.jobs.isEmpty())
        assertTrue(c.inGames)
        assertEquals(NightConfig(), c.night)
        assertFalse("night mode changes nothing until it's set up", c.night.any)
    }

    @Test fun settingsSurviveBeingSaved() {
        val c = KeysConfig(
            jobs = mapOf(Gesture(FKey.F1, Way.PRESS) to music, Gesture(FKey.F2, Way.HOLD) to Job.Run(Do.LIGHTS), Gesture(FKey.F2, Way.L1) to Job.Run(Do.VOLUME_DOWN)),
            inGames = false, night = NightConfig(volume = 0, lightsOff = true, brightness = 1, warm = 60))
        assertEquals(c, KeysConfig.decode(c.encode()))
        val some = KeysConfig(night = NightConfig(warm = 30))
        assertEquals("unchanged stays unchanged", some, KeysConfig.decode(some.encode()))
    }

    @Test fun aBrokenLineCostsOnlyItself() {
        val c = KeysConfig(jobs = mapOf(Gesture(FKey.F1, Way.PRESS) to music, Gesture(FKey.F1, Way.HOLD) to Job.Run(Do.MUTE)))
        val text = c.encode().replace("F1.HOLD=", "F1.JUMP=") + "\nF9.PRESS=run:MUTE\nnightVolume=loud\nnightBrightness=900\nrubbish"
        val d = KeysConfig.decode(text)
        assertEquals(mapOf(Gesture(FKey.F1, Way.PRESS) to music), d.jobs)
        assertNull(d.night.volume)
        assertEquals("a number out of range is pulled back in", 100, d.night.brightness)
        assertEquals(KeysConfig(), KeysConfig.decode(""))
    }

    @Test fun settingAndClearing() {
        val g = Gesture(FKey.F1, Way.A)
        val c = KeysConfig().set(g, music)
        assertEquals(music, c.jobs[g])
        assertEquals(KeysConfig(), c.set(g, null))
    }
}
