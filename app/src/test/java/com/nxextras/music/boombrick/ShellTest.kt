package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tabs, pages and the pages over them (internal/app/shell_test.go). */
class ShellTest {
    private open class P(val name: String) : Page {
        val got = ArrayList<Pad>(); var opened = 0; var usesBack = false; var claim: Pad? = null
        override fun onPad(e: PadEvent, now: Long): Boolean { if (e.down) got += e.pad; return true }
        override fun draw(u: Ui) {}
        override fun back(): Boolean = usesBack
        override fun claims(p: Pad) = p == claim
        override fun opened() { opened++ }
        override fun toString() = name
    }
    private class Menu : P("menu"), Sheet {
        override var isOpen = false; private set
        override fun open(now: Long) { isOpen = true }
        override fun visible(now: Long) = isOpen
        fun close() { isOpen = false }
    }
    private val home = P("home"); private val lib = P("library"); private val radio = P("radio")
    private val playing = P("playing"); private val queue = P("queue"); private val menu = Menu()
    private var canPlay = true
    private val s = Shell(listOf(home, lib, radio)).also {
        it.menu = menu
        it.over(Pad.START, playing) { canPlay }; it.over(Pad.SELECT, queue)
    }
    private fun press(p: Pad, now: Long = 0) = s.onPad(PadEvent(p, true, false, 0), now)
    private fun letGo(p: Pad, now: Long = 0) = s.onPad(PadEvent(p, false, false, 0), now)
    private fun tap(p: Pad, now: Long = 0) { press(p, now); letGo(p, now) }

    @Test fun `L1 and R1 go round the tabs`() {
        tap(Pad.R1); assertSame(lib, s.active); tap(Pad.R1); tap(Pad.R1); assertSame(home, s.active); tap(Pad.L1); assertSame(radio, s.active)
        s.shown = listOf(0, 1); assertSame("a tab that goes away leaves you at home", home, s.active)
        tap(Pad.L1); assertSame(lib, s.active); tap(Pad.R1); assertSame(home, s.active)
        s.shown = listOf(0); tap(Pad.R1); assertSame(home, s.active)
    }
    @Test fun `every tab keeps its pages, and B goes back one`() {
        val a = P("a"); val b = P("b")
        s.push(a, 0); assertTrue(s.moving(100)); assertFalse(s.moving(180)); s.push(b, 200); assertSame(b, s.active)
        tap(Pad.R1); assertSame(lib, s.active); tap(Pad.L1); assertSame(b, s.active)
        tap(Pad.B); assertSame(a, s.active); assertTrue("B went back, the page didn't get it", b.got.isEmpty()); tap(Pad.B); assertSame(home, s.active)
        tap(Pad.B); assertEquals("nothing left to go back to: the page may want it", listOf(Pad.B), home.got)
    }
    @Test fun `a page over the tabs opens and closes with its button`() {
        tap(Pad.START); assertSame(playing, s.active); assertEquals(1, playing.opened)
        press(Pad.R1); assertEquals("L1 and R1 are for the page now", listOf(Pad.R1), playing.got)
        tap(Pad.SELECT); assertSame("one takes the other's place", queue, s.active)
        tap(Pad.SELECT); assertSame(home, s.active); tap(Pad.START); tap(Pad.B); assertSame(home, s.active)
        canPlay = false; tap(Pad.START); assertSame("nothing to show", home, s.active)
    }
    @Test fun `a page laid over another one goes back to it as it was`() {
        val set = P("settings"); val eq = P("equaliser")
        tap(Pad.START); s.lay(set, 0); assertSame(set, s.active); s.lay(eq, 0); assertSame(eq, s.active)
        tap(Pad.B); assertSame(set, s.active); assertEquals("not opened again", 1, set.opened); tap(Pad.B); assertSame(playing, s.active); assertEquals(1, playing.opened); tap(Pad.B); assertSame(home, s.active)
        s.lay(set, 0); s.lay(eq, 0); s.lay(set, 0); assertSame("one that's there already comes forward", set, s.active); tap(Pad.B); assertSame(home, s.active)
        s.lay(set, 0); s.lay(set, 0); tap(Pad.B); assertSame(home, s.active)
        s.lay(set, 0); s.lay(eq, 0); tap(Pad.SELECT); assertSame("another button leaves them all", queue, s.active); tap(Pad.B); assertSame(home, s.active)
        s.lay(set, 0); s.lay(eq, 0); s.tab(1, 0); assertSame(lib, s.active)
    }
    @Test fun `it slides in over a tab, and is there at once in another one's place`() {
        tap(Pad.START, 0); assertTrue(s.moving(100)); assertFalse(s.moving(180))
        tap(Pad.SELECT, 1000); assertFalse("the tab doesn't flash up in between", s.moving(1000)); tap(Pad.SELECT, 2000); assertTrue(s.moving(2100))
    }
    @Test fun `a page that uses B itself keeps it`() {
        tap(Pad.SELECT); queue.usesBack = true; tap(Pad.B); assertSame(queue, s.active); queue.usesBack = false; tap(Pad.B); assertSame(home, s.active)
        home.claim = Pad.START; tap(Pad.START); assertSame(home, s.active); assertEquals(Pad.START, home.got.last())
    }
    @Test fun `MENU opens the menu when let go, unless it was half of something else`() {
        press(Pad.MENU); assertFalse(menu.isOpen); letGo(Pad.MENU); assertTrue(menu.isOpen)
        tap(Pad.START); assertEquals("the menu takes everything", listOf(Pad.START), menu.got); assertSame(home, s.active)
        menu.close(); press(Pad.MENU); press(Pad.DOWN); letGo(Pad.MENU); assertFalse(menu.isOpen)
        letGo(Pad.MENU); assertFalse("let go without a press", menu.isOpen)
    }
    @Test fun `a word on the screen comes and goes`() {
        s.toast("Added to queue", 1000)
        assertEquals(0f, s.toastAlpha(1000), 0f); assertEquals(.5f, s.toastAlpha(1075), .01f); assertEquals(1f, s.toastAlpha(2000), 0f); assertEquals(0f, s.toastAlpha(3500), 0f)
        assertTrue(s.moving(1050)); assertFalse(s.moving(2000)); assertEquals("draw again when it starts to go", 3350L, s.wakeAt(2000)); assertTrue(s.moving(3400))
        s.toast("Another", 2000); assertEquals("a new one takes over at full strength", 1f, s.toastAlpha(2000), 0f); assertEquals("Another", s.toast)
    }
    @Test fun `opening by hand, and going to another tab closes what lies over it`() {
        val eq = P("equaliser"); s.show(eq, 0); assertSame(eq, s.active); s.tab(1, 0); assertSame(lib, s.active)
        s.show(eq, 0); s.close(0); assertSame(lib, s.active)
    }
}
