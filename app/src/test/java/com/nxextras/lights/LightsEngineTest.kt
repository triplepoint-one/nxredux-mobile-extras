package com.nxextras.lights

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LightsEngineTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var root: File
    private val log = ArrayList<String>()
    private var note: String? = null
    private val info = Group.entries.associateWith { 40 }
    private val look = Look("L", Zone.LOOK.associateWith { ZoneLook(Effect.BREATHE, 0xFF8040, 2000, 60) })

    @Before fun console() {
        root = tmp.newFolder("led_anim")
        for (z in listOf("f1", "f2", "l", "r", "lr", "m", "rear"))
            for ((f, v) in listOf("effect_$z" to "1", "effect_rgb_hex_$z" to "00FF33 ", "effect_duration_$z" to "500", "effect_cycles_$z" to "1")) File(root, f).writeText("$v\n")
        for ((f, v) in listOf("max_scale" to 42, "max_scale_f1f2" to 14, "max_scale_lr" to 30, "max_scale_rear" to 60, "effect_enable" to 1)) File(root, f).writeText("$v\n")
    }

    /** A new start of the helper: nothing remembered except the note on disk. */
    private fun engine() = LightsEngine(LedDriver(root) { n, v -> log += "$n=${v.trim()}"; File(root, n).writeText(v) }, object : LightsEngine.Note {
        override fun read() = note
        override fun write(text: String?) { note = text }
    })
    private fun now(name: String) = File(root, name).readText().trim()
    private fun all() = root.listFiles()!!.filter { !it.name.matches(Regex(".*_[lr]")) }.associate { it.name to it.readText().trim() }
    private fun rgb(zone: String) = now("effect_rgb_hex_$zone").toInt(16)

    @Test fun trimuisLightsAreLeftAlone() {
        val e = engine()
        e.show(Show.Theirs, look, info); e.show(Show.Theirs, look, info, force = true)
        assertTrue(log.isEmpty()); assertNull(note)
    }

    @Test fun whatWasThereIsNotedDownFirstAndComesBack() {
        val before = all(); val e = engine()
        e.show(Show.Own, look, info)
        assertEquals("FF8040", now("effect_rgb_hex_m")); assertEquals("60", now("max_scale_rear"))
        assertTrue(note!!.contains("max_scale_rear=60"))
        e.show(Show.Theirs, look, info)
        assertEquals(before, all()); assertNull("and the note is gone", note)
    }

    @Test fun aRestartInBetweenKeepsTheFirstNote() {
        val before = all()
        engine().show(Show.Own, look, info)
        engine().show(Show.Dark, look, info)
        engine().show(Show.Theirs, look, info)
        assertEquals(before, all())
    }

    @Test fun darkAndBack() {
        val e = engine()
        e.show(Show.Own, look, info); e.show(Show.Dark, look, info)
        for (g in Group.entries) assertEquals("0", now(g.file))
        for (z in Zone.LOOK) assertEquals("0", now("effect_${z.id}"))
        e.show(Show.Own, look, info)
        assertEquals("60", now("max_scale_lr")); assertEquals("2", now("effect_lr"))
    }

    @Test fun nothingIsWrittenTwiceUnlessAsked() {
        val e = engine()
        e.show(Show.Own, look, info); log.clear()
        e.show(Show.Own, look, info)
        assertTrue(log.isEmpty())
        File(root, "effect_rgb_hex_m").writeText("00FF33 \n")       // TrimUI set its own look again, after a restart for example
        e.show(Show.Own, look, info, force = true)
        assertEquals("FF8040", now("effect_rgb_hex_m"))
    }

    @Test fun changingOneZoneLeavesTheOthersBreathing() {
        val e = engine()
        e.show(Show.Own, look, info); log.clear()
        e.show(Show.Own, look.with(Zone.BAR, look[Zone.BAR].copy(rgb = 0x0000FF)), info)
        assertEquals(listOf("effect_rgb_hex_m=0000FF", "effect_m=2"), log)
    }

    @Test fun batteryLightsHaveTheirOwnBrightness() {
        val e = engine()
        e.show(Show.Info(Info.CHARGING), look, info + (Group.STICKS to 0))
        assertEquals("00FF00", now("effect_rgb_hex_m")); assertEquals("${Group.BAR.scale(40)}", now("max_scale"))
        assertEquals("0", now("max_scale_lr")); assertEquals("a zone at zero stays off", "0", now("effect_lr"))
    }

    @Test fun musicPulsesInTheColoursOfTheLook() {
        val e = engine(); val quiet = look.with(Zone.TRIGGERS, look[Zone.TRIGGERS].copy(brightness = 0))
        e.show(Show.Music, quiet, info)
        e.pulse(1f); assertEquals(0xFF8040, rgb("m")); assertEquals(0xFF8040, rgb("lr"))
        log.clear()
        e.pulse(0f); assertTrue("%06X".format(rgb("m")), (rgb("m") shr 16) in 1..40)
        assertFalse("a zone that's off in the look stays off", log.any { "rear" in it })
        log.clear()
        e.pulse(0f); assertTrue("the same level again writes nothing", log.isEmpty())
    }

    @Test fun eachStickFollowsItsSideOfThePicture() {
        val e = engine()
        e.show(Show.Picture, look, info)
        repeat(12) { e.picture(0xFF0000, 0x0000FF) }
        assertEquals(0xFF0000, rgb("l")); assertEquals(0x0000FF, rgb("r"))
        assertEquals("the bar mixes both", 0x7F007F, rgb("m"))
        assertEquals("brightness is the look's", "60", now("max_scale_lr"))
        log.clear()
        e.show(Show.Own, look, info)
        val l = log.indexOf("effect_l=0"); val r = log.indexOf("effect_r=0"); val both = log.indexOf("effect_lr=2")
        assertTrue("single sticks stop before the pair starts: $log", l >= 0 && r >= 0 && both > l && both > r)
    }

    @Test fun withoutTheHelperOnlyTheLookAndTheSwitchCount() {
        val c = LightsConfig(mine = true, react = React.MUSIC, charge = Charge.ALWAYS)
        assertEquals(Show.Own, alone(c)); assertEquals(Show.Dark, alone(c.copy(dark = true))); assertEquals(Show.Theirs, alone(c.copy(mine = false)))
    }

    @Test fun aSpoiltNoteStillGivesBackWhatItCan() {
        note = "max_scale=42\nrubbish\neffect_m=1\n"
        engine().show(Show.Theirs, look, info)
        assertEquals("42", now("max_scale")); assertNull(note)
    }
}
