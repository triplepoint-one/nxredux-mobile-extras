package com.nxextras.lights

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LedTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var root: File
    private val log = ArrayList<String>()

    /** The same files the console has, in a plain folder. */
    @Before fun console() {
        root = tmp.newFolder("led_anim")
        val zones = listOf("f1", "f2", "l", "r", "lr", "m", "rear")
        for (z in zones) {
            File(root, "effect_$z").writeText("1\n")
            File(root, "effect_rgb_hex_$z").writeText("00FF33 \n")
            File(root, "effect_duration_$z").writeText("500\n")
            File(root, "effect_cycles_$z").writeText("1\n")
        }
        for ((f, v) in listOf("max_scale" to 42, "max_scale_f1f2" to 14, "max_scale_lr" to 30, "max_scale_rear" to 60, "effect_enable" to 1))
            File(root, f).writeText("$v\n")
    }

    private fun driver() = LedDriver(root) { name, value -> log += "$name=$value"; File(root, name).writeText(value) }
    private fun now(name: String) = File(root, name).readText().trim()

    @Test fun brightnessStaysWithinTrimuisOwnMaximum() {
        assertEquals(60, Group.BAR.scale(100))
        assertEquals(46, Group.KEYS.scale(100))
        assertEquals(100, Group.STICKS.scale(100))
        assertEquals(100, Group.TRIGGERS.scale(100))
        assertEquals(100, Group.STICKS.scale(250))
        assertEquals(0, Group.BAR.scale(0))
        assertEquals("the lowest step still glows", 1, Group.KEYS.scale(1))
        assertEquals(30, Group.BAR.scale(50))
    }

    @Test fun effectIsWrittenLastBecauseItStartsTheRest() {
        driver().show(Zone.STICKS, Effect.BREATHE, 0xFF8000, 1200, 50)
        assertEquals(listOf("max_scale_lr=50\n", "effect_cycles_lr=-1\n", "effect_duration_lr=1200\n", "effect_rgb_hex_lr=FF8000 \n", "effect_lr=2\n"), log)
    }

    @Test fun brightnessZeroStopsTheEffectToo() {
        driver().show(Zone.BAR, Effect.BREATHE, 0xFF8000, 1200, 0)
        assertEquals("0", now("max_scale"))
        assertEquals("0", now("effect_m"))
    }

    @Test fun darkTurnsAZoneOff() {
        driver().dark(Zone.TRIGGERS)
        assertEquals("0", now("max_scale_rear"))
        assertEquals("0", now("effect_rear"))
    }

    @Test fun paintFadesToAColour() {
        driver().paint(Zone.STICK_L, 0x123456, 300)
        assertEquals(listOf("effect_cycles_l=1\n", "effect_duration_l=300\n", "effect_rgb_hex_l=123456 \n", "effect_l=1\n"), log)
    }

    @Test fun aColourKeepsAllItsZeros() {
        val d = driver()
        for (rgb in listOf(0x00000A, 0, 0xFFFFFF, 0xF00BA4)) d.paint(Zone.BAR, rgb, 66)
        assertEquals(listOf("00000A ", "000000 ", "FFFFFF ", "F00BA4 "), log.filter { "rgb" in it }.map { it.substringAfter('=').trimEnd('\n') })
    }

    @Test fun lightsThatWereSwitchedOffElsewhereComeOn() {
        File(root, "effect_enable").writeText("0\n")
        driver().show(Zone.BAR, Effect.STATIC, 0xFFFFFF, 500, 100)
        assertEquals("1", now("effect_enable"))
    }

    @Test fun whatWasThereComesBack() {
        File(root, "effect_m").writeText("2\n"); File(root, "effect_rgb_hex_rear").writeText("FF0000 \n")
        val before = root.listFiles()!!.associate { it.name to it.readText().trim() }
        val d = driver()
        val saved = d.snapshot()
        for (z in listOf(Zone.STICKS, Zone.BAR, Zone.TRIGGERS, Zone.KEY1, Zone.KEY2)) d.show(z, Effect.BLINK3, 0x0000FF, 100, 100)
        log.clear()
        d.restore(saved)
        for (f in listOf("max_scale", "max_scale_f1f2", "max_scale_lr", "max_scale_rear", "effect_enable") +
            listOf("f1", "f2", "lr", "m", "rear").flatMap { listOf("effect_$it", "effect_rgb_hex_$it", "effect_duration_$it", "effect_cycles_$it") })
            assertEquals(f, before[f], now(f))
        val effects = log.indices.filter { log[it].matches(Regex("effect_(f1|f2|lr|m|rear)=.*\n")) }
        assertEquals("effects come after everything else", (log.size - effects.size until log.size).toList(), effects)
    }

    @Test fun thePageCanDrawTrimuisLights() {
        File(root, "effect_m").writeText("0\n")
        File(root, "effect_rgb_hex_rear").writeText("FF8000 \n"); File(root, "effect_rear").writeText("2\n"); File(root, "effect_duration_rear").writeText("1500 \n")
        val z = driver().now()
        assertEquals(ZoneLook(Effect.LINEAR, 0x00FF33, 500, 30), z[Zone.STICKS])
        assertEquals("a stopped one is dark", 0, z.getValue(Zone.BAR).brightness)
        assertEquals(ZoneLook(Effect.BREATHE, 0xFF8000, 1500, 60), z[Zone.TRIGGERS])
        assertEquals("14 of 46", 30, z.getValue(Zone.KEY1).brightness)
        File(root, "effect_enable").writeText("0\n")
        assertTrue("switched off as a whole", driver().now().values.all { it.brightness == 0 })
        assertTrue("reading changes nothing", log.isEmpty())
    }

    @Test fun aDeviceWithoutTheseLightsIsLeftAlone() {
        val none = LedDriver(File(tmp.root, "nothing here"))
        assertFalse(none.available)
        none.show(Zone.BAR, Effect.STATIC, 0xFFFFFF, 500, 100)
        none.dark(Zone.BAR)
        none.restore(mapOf("max_scale" to "42"))
        assertTrue(none.snapshot().isEmpty())
        assertFalse("nothing was made", File(tmp.root, "nothing here").exists())
    }

    @Test fun onlyFilesOfTheDriverAreEverWritten() {
        driver().restore(mapOf("../outside" to "1", "enable" to "7", "max_scale" to "42"))
        assertEquals(listOf("max_scale=42\n"), log)
    }
}
