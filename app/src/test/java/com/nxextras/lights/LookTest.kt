package com.nxextras.lights

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LookTest {
    private val ember = Look("Mine", Zone.LOOK.associateWith { ZoneLook(Effect.BREATHE, 0xFF5A1E, 2400, 60) })

    @Test fun aLookSurvivesBeingSaved() {
        val l = ember.with(Zone.BAR, ZoneLook(Effect.STATIC, 0x00FF33, 0, 5))
        assertEquals(l, Look.decode(l.encode()))
    }

    @Test fun namesKeepTheirOddCharacters() {
        for (n in listOf("Roe's = best", "a|b;c", "semi;colon", "Größe 5 %", "tab\there", "two\nlines")) {
            val l = ember.copy(name = n)
            assertEquals(n, Look.decode(l.encode())?.name)
            assertFalse("one look is one line", l.encode().contains('\n'))
        }
    }

    @Test fun aBrokenLookIsRefusedAndAnUnfinishedOneIsFilledUp() {
        assertNull(Look.decode(""))
        assertNull(Look.decode("nonsense"))
        val half = Look.decode(ember.encode().substringBefore(";rear"))
        assertNotNull(half)
        assertEquals(ember[Zone.STICKS], half!![Zone.STICKS])
        assertEquals("a missing zone gets a value instead of a crash", Zone.LOOK.toSet(), half.zones.keys)
    }

    @Test fun numbersFromAHandEditedFileAreKeptInRange() {
        val z = Look.decode("X;lr:9,FFFFFFFFF,99999,900")!![Zone.STICKS]
        assertEquals(Effect.STATIC, z.effect)
        assertEquals(4900, z.speed)
        assertEquals(100, z.brightness)
        assertTrue(z.rgb in 0..0xFFFFFF)
    }

    @Test fun selectAndStartShareOneBrightness() {
        val l = ember.with(Zone.KEY1, ember[Zone.KEY1].copy(brightness = 25))
        assertEquals(25, l[Zone.KEY2].brightness)
        assertEquals("only the brightness is shared", 0xFF5A1E, l.with(Zone.KEY1, l[Zone.KEY1].copy(rgb = 1))[Zone.KEY2].rgb)
    }

    @Test fun allZonesAtOnce() {
        val l = ember.all { it.copy(rgb = 0x0000FF) }
        assertTrue(l.zones.values.all { it.rgb == 0x0000FF && it.effect == Effect.BREATHE })
    }

    @Test fun builtInLooksAreComplete() {
        assertTrue(BUILT_IN.size >= 8)
        assertEquals("every name once", BUILT_IN.size, BUILT_IN.map { it.name }.toSet().size)
        for (l in BUILT_IN) { assertEquals(Zone.LOOK.toSet(), l.zones.keys); assertEquals(l, Look.decode(l.encode())) }
    }

    @Test fun settingsStartWithNothingChanged() {
        val c = LightsConfig()
        assertFalse(c.mine)
        assertFalse(c.dark)
        assertEquals(React.NOTHING, c.react)
        assertEquals(BUILT_IN[0], c.look)
    }

    @Test fun settingsSurviveBeingSaved() {
        val c = LightsConfig(mine = true, dark = true, current = "Two; or = so", saved = listOf(ember.copy(name = "One"), ember.copy(name = "Two; or = so")),
            react = React.MUSIC, charge = Charge.ALWAYS, low = false, info = mapOf(Group.BAR to 45, Group.KEYS to 0, Group.STICKS to 5, Group.TRIGGERS to 100),
            sleep = Sleep.STAY)
        assertEquals(c, LightsConfig.decode(c.encode()))
    }

    @Test fun aCutShortSettingsFileFallsBackLineByLine() {
        val c = LightsConfig(mine = true, current = "Mine", saved = listOf(ember), react = React.PICTURE)
        val cut = c.encode().lines().filterNot { it.startsWith("saved=") || it.startsWith("info=") }.joinToString("\n") + "\nreact=SOMETHING\nmine\ninfo=max_scale:x,what:3,max_scale_lr:20"
        val d = LightsConfig.decode(cut)
        assertTrue(d.mine)
        assertEquals("its look is gone, so the first one shows", BUILT_IN[0], d.look)
        assertEquals(React.NOTHING, d.react)
        assertEquals(20, d.info[Group.STICKS])
        assertEquals(LightsConfig().info[Group.BAR], d.info[Group.BAR])
        assertEquals(LightsConfig(), LightsConfig.decode(""))
    }

    @Test fun flippingThroughTheLooks() {
        val c = LightsConfig(saved = listOf(ember))
        val names = c.looks.map { it.name }
        assertEquals(BUILT_IN.map { it.name } + "Mine", names)
        var d = c
        val seen = ArrayList<String>()
        repeat(names.size) { seen += d.look.name; d = d.step(1) }
        assertEquals(names, seen)
        assertEquals("once round and back", c.look, d.look)
        assertEquals("Mine", c.step(-1).look.name)
        assertEquals("a name nobody knows counts as the first", names[1], c.copy(current = "gone").step(1).look.name)
    }

    @Test fun changingABuiltInLookMakesAnOwnOne() {
        val c = LightsConfig().edit { it.with(Zone.BAR, it[Zone.BAR].copy(rgb = 7)) }
        assertEquals("My look 1", c.look.name)
        assertTrue(c.own)
        assertEquals(7, c.look[Zone.BAR].rgb)
        assertEquals("the rest is as it was", BUILT_IN[0][Zone.STICKS], c.look[Zone.STICKS])
        val d = c.edit { it.with(Zone.BAR, it[Zone.BAR].copy(rgb = 8)) }
        assertEquals("the next change stays in it", 1, d.saved.size)
        assertEquals(8, d.look[Zone.BAR].rgb)
        assertEquals("nothing changed, nothing made", LightsConfig(), LightsConfig().edit { it })
        assertEquals("My look 2", d.copy(current = BUILT_IN[1].name).edit { it.all { z -> z.copy(rgb = 1) } }.look.name)
    }

    @Test fun namingAndDeleting() {
        val c = LightsConfig(current = "Mine", saved = listOf(ember, ember.copy(name = "Other")))
        assertEquals("Friday", c.rename("  Friday ").look.name)
        assertEquals(listOf("Friday", "Other"), c.rename("Friday").saved.map { it.name })
        assertEquals("an empty name changes nothing", c, c.rename("  "))
        assertEquals("a name that's taken gets a number", "Other 2", c.rename("Other").look.name)
        assertEquals("a built-in name too", BUILT_IN[0].name + " 2", c.rename(BUILT_IN[0].name).look.name)
        assertEquals("its own name is fine", c, c.rename("Mine"))
        assertEquals("built-in looks keep their names", LightsConfig(), LightsConfig().rename("X"))
        val d = c.delete()
        assertEquals(listOf("Other"), d.saved.map { it.name })
        assertEquals(BUILT_IN[0], d.look)
        assertEquals("built-in looks can't go", LightsConfig(), LightsConfig().delete())
    }

    @Test fun aCopyIsYours() {
        val c = LightsConfig().duplicate()
        assertEquals(BUILT_IN[0].name + " 2", c.look.name); assertTrue(c.own)
        assertEquals(BUILT_IN[0].zones, c.look.zones)
        assertEquals(BUILT_IN[0].name + " 2 2", c.duplicate().look.name)
        assertEquals("choosing by name", BUILT_IN[4], c.choose(BUILT_IN[4].name).look)
        assertEquals("a name that isn't there changes nothing", c, c.choose("gone"))
    }
}
