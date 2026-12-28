package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.music.EqSetting
import com.nxextras.music.Outlet
import com.nxextras.music.Output
import com.nxextras.music.Sleep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Writes down what the menu and the settings do. */
private class Knobs : Controls {
    val done = ArrayList<String>(); val pages = ArrayList<Page>()
    override var sleep = Sleep.OFF; override var sleepLeft = 0L
    override fun sleep(m: Sleep) { sleep = m; sleepLeft = m.minutes * 60_000L }
    override var live = false; override var playing = false
    override var levelling = true; override var look = "smoke"
    private val off = HashSet<Extra>()
    override fun on(x: Extra) = x !in off
    override fun switch(x: Extra, on: Boolean) { if (on) off -= x else off += x; done += "${x.name} $on" }
    override val hunting = "Looking for Kind of Blue"
    override var outlet = Outlet(Output.SPEAKER, "Speaker")
    val curves = HashMap<Output, EqSetting>()
    override fun curve(o: Output) = curves[o] ?: EqSetting()
    override fun curve(o: Output, s: EqSetting) { curves[o] = s }
    override fun screenOff() { done += "dark" }
    override fun leave() { done += "leave" }
    override fun quit() { done += "quit" }
    override fun queue() { done += "queue" }
    override fun style() { done += "style" }
    override var songs: Int? = 1204
    override fun rescan() { done += "rescan"; songs = null }
    override fun open(p: Page) { pages += p }
    override fun say(s: String) { done += s }
    override val card = Card3("SD card", 64L shl 30, 24L shl 30, 10L shl 30)
    override val version = "NX Extras 1.1.0"; override val device = "TrimUI Hammer Pro"
}

/** The menu, the settings and the equaliser (internal/screens/quickmenu, settings and equaliser). */
class SettingsTest {
    private val c = Knobs()
    private val eq = EqPage(c)
    private val waiting = ArrayList<Runnable>()
    private var parts = mutableListOf(3L shl 20, 1L shl 20)
    private val space = Space(listOf(Space.Part("Covers", { parts[0] }, { parts[0] = 0 }, { c.done += "covers again" }), Space.Part("Lyrics", { parts[1] }, { parts[1] = 0 }, {})), { waiting += it }, { it.run() }, {})
    private val set = Settings(c, eq, space).also { it.opened() }
    private val menu = QuickMenu(c, eq, set).also { it.open(0) }
    private val names get() = menu.rows.map { it.label }

    /* The words of the sleep timer */

    @Test fun `what the sleep timer says`() {
        assertEquals("Off", sleepWords(Sleep.OFF, 0)); assertEquals("End of album", sleepWords(Sleep.ALBUM, 0))
        assertEquals("30 min · 18:22 left", sleepWords(Sleep.MIN30, 18 * 60_000L + 22_000)); assertEquals("part of a second is a whole one", "15 min · 0:01 left", sleepWords(Sleep.MIN15, 1)); assertEquals("60 min · 60:00 left", sleepWords(Sleep.MIN60, 3_600_000))
    }

    @Test fun `stepping the sleep timer goes round, and past the ends a station doesn't have`() {
        assertEquals(Sleep.MIN15, sleepAfter(Sleep.OFF, 1, false)); assertEquals(Sleep.ALBUM, sleepAfter(Sleep.OFF, -1, false)); assertEquals(Sleep.OFF, sleepAfter(Sleep.ALBUM, 1, false)); assertEquals(Sleep.SONG, sleepAfter(Sleep.MIN60, 1, false))
        assertEquals(Sleep.OFF, sleepAfter(Sleep.MIN60, 1, true)); assertEquals(Sleep.MIN60, sleepAfter(Sleep.OFF, -1, true))
    }

    /* The menu */

    @Test fun `the menu's lines, with one more while music plays`() {
        assertEquals(listOf("Sleep timer", "Screen off", "Queue", "Equaliser", "Settings", "Quit"), names); assertEquals("Off", menu.rows[0].value); assertEquals("Flat", menu.rows[3].value)
        c.playing = true; assertEquals("not while it's open", 6, menu.rows.size); menu.open(0); assertEquals("Play in background", names[2]); assertEquals(7, names.size)
    }

    @Test fun `every line has a picture`() {
        c.playing = true; menu.open(0); for (r in menu.rows + set.rows + Integrations(c).rows) assertTrue("${r.label}: ${r.icon}", Icons.has(r.icon))
    }

    @Test fun `left and right set the sleep timer, and so does A`() {
        menu.press(Pad.RIGHT, Pad.RIGHT); assertEquals(Sleep.MIN30, c.sleep); menu.press(Pad.LEFT, Pad.A); assertEquals(Sleep.MIN30, c.sleep)
        assertEquals("30 min · 30:00 left", menu.rows[0].value); assertTrue(menu.rows[0].active); assertTrue(menu.isOpen)
        c.sleepLeft = 1_100_500; assertEquals("the next second", 501L, menu.wakeAt(1)); c.sleep = Sleep.SONG; assertEquals(NEVER, menu.wakeAt(1))
        c.live = true; c.sleep = Sleep.MIN60; menu.press(Pad.RIGHT); assertEquals(Sleep.OFF, c.sleep)
    }

    @Test fun `what each line does`() {
        fun line(n: Int): Boolean { menu.open(0); repeat(n) { menu.press(Pad.DOWN) }; val left = menu.press(Pad.LEFT); menu.press(Pad.A); return left }
        c.playing = true
        assertFalse(line(1)); assertFalse(menu.isOpen); line(2); line(3); assertFalse(menu.isOpen); line(6); assertEquals(listOf("dark", "leave", "queue", "quit"), c.done)
        line(4); assertSame(eq, c.pages.last()); line(5); assertSame(set, c.pages.last()); assertFalse(menu.isOpen)
        menu.open(0); assertFalse(menu.press(Pad.UP)); repeat(6) { menu.press(Pad.DOWN) }; assertFalse(menu.press(Pad.DOWN))
    }

    @Test fun `B and MENU close it, and it fades`() {
        for (p in listOf(Pad.B, Pad.MENU)) { menu.open(0); menu.press(p, now = 500); assertFalse(menu.isOpen); assertTrue(menu.visible(560)); assertFalse(menu.visible(650)) }
        assertEquals(listOf(SIDEWAYS to "Change", "B" to "Close"), menu.also { it.open(0) }.hints); menu.press(Pad.DOWN); assertEquals("A" to "Turn off", menu.hints[0])
    }

    /* The settings */

    private fun row(name: String): Int = set.rows.indexOfFirst { it.label == name }.also { assertTrue(name, it >= 0) }
    private fun to(name: String) { set.opened(); repeat(row(name)) { set.press(Pad.DOWN) } }

    @Test fun `the settings' lines and what they're set to`() {
        assertEquals(listOf("Theme" to "Smoke", "Player style" to "Boombrick", "Integrations" to "3 of 3 on", "Storage" to "24.0 GB free", "Rescan library" to "1,204 songs", "Sleep timer" to "Off", "Volume levelling" to "On", "Equaliser" to "Flat"), set.rows.map { it.label to it.value })
        assertFalse(set.press(Pad.UP)); assertFalse("nothing to choose here", set.press(Pad.RIGHT)); repeat(7) { assertTrue(set.press(Pad.DOWN)) }; assertFalse(set.press(Pad.DOWN))
        assertEquals("NX Extras 1.1.0 · TrimUI Hammer Pro · SD card 64.0 GB", set.foot)
    }

    @Test fun `the sleep timer opens into its choices`() {
        to("Sleep timer"); assertEquals(listOf("A" to "Change", "B" to "Back"), set.hints); set.press(Pad.A); assertEquals(listOf(SIDEWAYS to "Choose", "A" to "Done"), set.hints)
        assertFalse("it ends here", set.press(Pad.LEFT)); set.press(Pad.RIGHT); assertEquals(Sleep.MIN15, c.sleep); repeat(5) { set.press(Pad.RIGHT) }; assertEquals(Sleep.ALBUM, c.sleep); assertFalse(set.press(Pad.RIGHT))
        assertTrue("B folds it first", set.back()); assertFalse(set.back()); assertFalse("folded", set.press(Pad.LEFT))
        set.press(Pad.A, Pad.DOWN); assertFalse("moving on folds it too", set.back())
        c.live = true; c.sleep = Sleep.MIN60; set.press(Pad.UP, Pad.A); assertFalse("a station has no end", set.press(Pad.RIGHT)); assertEquals(Sleep.MIN60, c.sleep)
        set.opened(); assertEquals("it starts at the top", listOf("A" to "Open", "B" to "Back"), set.hints)
    }

    @Test fun `it looks for new songs, once at a time`() {
        fun value() = set.rows[row("Rescan library")].value
        to("Rescan library"); assertEquals("A" to "Rescan", set.hints[0]); assertTrue(set.press(Pad.A)); assertEquals("Scanning…", value()); assertEquals(listOf("B" to "Back"), set.hints)
        assertFalse("it's busy", set.press(Pad.A)); assertFalse(set.hold(Pad.A)); assertEquals(listOf("rescan"), c.done)
        c.songs = 1; assertEquals("1 song", value()); assertFalse("holding A doesn't start another", set.hold(Pad.A)); c.songs = 0; assertEquals("0 songs", value())
    }

    @Test fun `volume levelling and the pages`() {
        to("Volume levelling"); assertEquals("A" to "Switch", set.hints[0]); set.press(Pad.A); assertFalse(c.levelling); assertEquals("Off", set.rows[row("Volume levelling")].value); set.press(Pad.A); assertTrue(c.levelling)
        to("Equaliser"); set.press(Pad.A); assertSame(eq, c.pages.last()); to("Player style"); set.press(Pad.A); assertEquals("style", c.done.last())
        to("Theme"); set.press(Pad.A); assertTrue(c.pages.last() is Themes); to("Integrations"); set.press(Pad.A); assertTrue(c.pages.last() is Integrations); to("Storage"); set.press(Pad.A); assertTrue(c.pages.last() is Storage)
    }

    /* The themes */

    @Test fun `looking through the themes changes nothing until A`() {
        c.look = "moss"; val t = Themes(c); t.opened(); assertEquals("it starts on the one that's on", "moss", t.chosen.id)
        assertTrue(t.press(Pad.UP)); assertEquals("amber", t.chosen.id); assertEquals("moss", c.look); t.press(Pad.LEFT); assertEquals("smoke", Look.of("").id); assertEquals("moss", c.look)
        val want = t.chosen.id; assertEquals(listOf("A" to "Use it", "B" to "Back"), t.hints); t.press(Pad.A); assertEquals(want, c.look); assertEquals(listOf("B" to "Back"), t.hints); assertFalse("it's on already", t.press(Pad.A))
        assertFalse(t.back())
    }

    /* What comes from the internet */

    @Test fun `names of songs only leave when you say so`() { assertEquals(listOf(Extra.RADIO), Extra.entries.filter { it.first }) }
    @Test fun `each integration has a switch`() {
        val p = Integrations(c); assertEquals(listOf("Radio", "Missing covers", "Missing lyrics"), p.rows.map { it.label }); assertEquals("On", p.rows[1].value); assertEquals("a line that is on says what it does", listOf(Extra.RADIO.about, "Looking for Kind of Blue", Extra.WORDS.about), p.rows.map { it.about })
        p.press(Pad.DOWN, Pad.A); assertEquals("COVERS false", c.done.last()); assertEquals("Off", p.rows[1].value); assertEquals("and one that is off says where it would ask", Extra.COVERS.about, p.rows[1].about); assertEquals("2 of 3 on", set.rows[row("Integrations")].value)
        assertFalse(p.hold(Pad.A)); p.press(Pad.A); assertEquals("COVERS true", c.done.last()); p.press(Pad.DOWN); assertFalse(p.press(Pad.DOWN))
    }

    /* The card */

    private fun work() { while (waiting.isNotEmpty()) waiting.removeAt(0).run() }

    @Test fun `the storage page measures, asks and clears`() {
        val p = Storage(c, space); p.opened(); assertEquals(listOf("Covers" to "Measuring…", "Lyrics" to "Measuring…"), p.sizes); work(); assertEquals(listOf("Covers" to "3.0 MB", "Lyrics" to "1.0 MB"), p.sizes)
        assertEquals("40.0 GB used · 24.0 GB free of 64.0 GB", c.card.summary); assertEquals(listOf("Music 10.0 GB", "Other 30.0 GB", "Free 24.0 GB"), c.card.legend)
        assertFalse(p.claims(Pad.START)); p.press(Pad.A); assertTrue("nothing opens over a question", listOf(Pad.START, Pad.SELECT, Pad.MENU, Pad.B).all(p::claims)); assertEquals(listOf("A" to "Clear", "B" to "Cancel"), p.hints)
        p.press(Pad.RIGHT); assertEquals(listOf("A" to "Cancel", "B" to "Cancel"), p.hints); p.press(Pad.A); work(); assertEquals("nothing cleared", 3L shl 20, parts[0]); assertFalse(p.claims(Pad.START))
        p.press(Pad.A, Pad.B); work(); assertEquals(3L shl 20, parts[0])
        p.press(Pad.A, Pad.A); assertEquals("Measuring…", p.sizes[0].second); work(); assertEquals(listOf("covers again", "Freed 4.0 MB"), c.done); assertEquals("0 KB", p.sizes[0].second)
    }

    @Test fun `sizes from before the last look aren't shown`() {
        val p = Storage(c, space); p.opened(); p.opened(); waiting.removeAt(0).run(); assertEquals("Measuring…", p.sizes[0].second); work(); assertEquals("3.0 MB", p.sizes[0].second)
    }

    /* The equaliser */

    @Test fun `up and down move a band and make the curve your own`() {
        eq.opened(); assertFalse(eq.press(Pad.LEFT)); eq.press(Pad.RIGHT, Pad.UP, Pad.UP); eq.press(Pad.LEFT, Pad.DOWN)
        assertEquals(EqSetting("Custom", listOf(-1, 2, 0, 0, 0, 0, 0, 0, 0, 0)), c.curve(Output.SPEAKER)); assertEquals("Custom", eq.preset); assertEquals(listOf("−1", "+2", "0"), eq.gains.take(3))
        repeat(20) { eq.hold(Pad.UP) }; assertEquals("+12", eq.gains[0]); assertFalse("no further", eq.press(Pad.UP)); repeat(9) { eq.press(Pad.RIGHT) }; assertFalse(eq.press(Pad.RIGHT))
        assertFalse(eq.press(Pad.A)); eq.opened(); eq.press(Pad.DOWN); assertEquals("it starts at the first band", "+11", eq.gains[0])
    }

    @Test fun `L2 and R2 step through the presets`() {
        eq.opened(); eq.press(Pad.R2); assertEquals("Bass", eq.preset); assertEquals("+6", eq.gains[0]); assertFalse(eq.hold(Pad.R2)); eq.press(Pad.L2, Pad.L2); assertEquals("Custom", eq.preset); assertEquals("Custom", set.rows[row("Equaliser")].value)
    }

    @Test fun `it follows the output, and says so`() {
        c.curves[Output.BLUETOOTH] = EqSetting("Vocal"); eq.opened(); eq.look(); assertTrue(c.done.isEmpty())
        c.outlet = Outlet(Output.BLUETOOTH, "Buds"); eq.look(); eq.look(); assertEquals(listOf("Now editing Buds"), c.done); assertEquals("Vocal", eq.preset)
        eq.press(Pad.R2); assertEquals("Loudness", c.curve(Output.BLUETOOTH).preset); assertNull(c.curves[Output.SPEAKER])
    }

    /* The dark screen */

    @Test fun `with the screen off only the music's buttons work, and any other turns it on`() {
        val done = ArrayList<String>(); val d = Dark({ done += "prev" }, { done += "play" }, { done += "next" })
        fun tap(p: Pad): Boolean { d.onPad(com.nxextras.core.PadEvent(p, true, false, 0)); d.onPad(com.nxextras.core.PadEvent(p, true, true, 500)); d.onPad(com.nxextras.core.PadEvent(p, false, false, 0)); return d.on }
        d.on = true; assertTrue(tap(Pad.L1)); assertTrue(tap(Pad.A)); assertTrue(tap(Pad.R1)); assertEquals(listOf("prev", "play", "next"), done); assertFalse(tap(Pad.B)); assertEquals(3, done.size)
        fun send(p: Pad, down: Boolean, repeat: Boolean = false) = d.onPad(com.nxextras.core.PadEvent(p, down, repeat, 0))
        assertFalse("the screen is on: the pages get the buttons", send(Pad.A, true)); d.on = true
        assertTrue(send(Pad.DOWN, true)); assertFalse(d.on); assertTrue("held on, it still does nothing", send(Pad.DOWN, true, true)); assertTrue(send(Pad.DOWN, false)); assertFalse("the next press counts", send(Pad.DOWN, true))
        d.on = true; send(Pad.B, true); assertFalse("another button isn't held back", send(Pad.A, true))
    }
}
