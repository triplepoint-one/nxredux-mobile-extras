package com.nxextras.keys

import com.nxextras.keys.FKey.F1
import com.nxextras.keys.FKey.F2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PressesTest {
    private val f1 = 59; private val f2 = 60
    private val a = 96; private val b = 97; private val r1 = 103; private val start = 108; private val menu = 110
    private val jobs = HashSet<Gesture>()
    private val fired = ArrayList<Gesture>()
    private var t = 10_000L
    private val p = Presses { it in jobs }

    private fun jobs(vararg g: Gesture) { jobs.clear(); jobs += g }

    /** Lets [ms] go by, ringing whenever the next look is due. */
    private fun pass(ms: Long) {
        val end = t + ms
        while (true) { val w = p.next() ?: break; if (w > end) break; t = w; p.tick(t)?.let { fired += it } }
        t = end
    }
    /** A key as Android gives it: F1 and F2 have no name there, only their number on the wire. True when it's taken. */
    private fun key(k: Int, down: Boolean, repeat: Boolean = false): Boolean {
        val f = k == f1 || k == f2
        val r = p.key(if (f) 0 else k, if (f) k else 300 + k, down, repeat, t)
        r.fire?.let { fired += it }
        return r.taken
    }
    private fun tap(k: Int, ms: Long = 60): Boolean { val d = key(k, true); pass(ms); val u = key(k, false); assertEquals("down and up go the same way", d, u); return d }

    @Test fun withoutAJobNothingIsTaken() {
        for (k in listOf(f1, f2, a, start)) assertFalse(tap(k))
        pass(2000)
        assertTrue(fired.isEmpty())
    }

    @Test fun oneKeyWithAJobLeavesTheOtherAlone() {
        jobs(Gesture(F1, Way.PRESS))
        assertTrue(tap(f1)); assertFalse(tap(f2)); assertFalse(tap(a))
        assertEquals(listOf(Gesture(F1, Way.PRESS)), fired)
    }

    @Test fun aLonePressFiresTheMomentTheKeyGoesDown() {
        jobs(Gesture(F1, Way.PRESS))
        key(f1, true)
        assertEquals(1, fired.size)
        pass(3000); key(f1, false); pass(1000)
        assertEquals("and only once, however long it's held", 1, fired.size)
    }

    @Test fun pressAndHold() {
        jobs(Gesture(F1, Way.PRESS), Gesture(F1, Way.HOLD))
        tap(f1, 100)
        assertEquals(listOf(Gesture(F1, Way.PRESS)), fired)
        fired.clear()
        key(f1, true); pass(400); assertTrue(fired.isEmpty())
        pass(100); assertEquals("while it's still held", listOf(Gesture(F1, Way.HOLD)), fired)
        key(f1, false); pass(1000)
        assertEquals(1, fired.size)
    }

    @Test fun pressAndTwice() {
        jobs(Gesture(F1, Way.PRESS), Gesture(F1, Way.TWICE))
        tap(f1); assertTrue("it may become two", fired.isEmpty())
        pass(400); assertEquals(listOf(Gesture(F1, Way.PRESS)), fired)
        fired.clear()
        tap(f1); pass(100); tap(f1); pass(1000)
        assertEquals(listOf(Gesture(F1, Way.TWICE)), fired)
        fired.clear()
        repeat(3) { tap(f1); pass(80) }; pass(1000)
        assertEquals("three are two and one", listOf(Gesture(F1, Way.TWICE), Gesture(F1, Way.PRESS)), fired)
    }

    @Test fun onlyTwiceHasAJob() {
        jobs(Gesture(F1, Way.TWICE))
        assertTrue(tap(f1)); pass(1000)
        assertTrue(fired.isEmpty())
        tap(f1); pass(100); tap(f1)
        assertEquals(listOf(Gesture(F1, Way.TWICE)), fired)
    }

    @Test fun onlyHoldHasAJob() {
        jobs(Gesture(F1, Way.HOLD))
        tap(f1); pass(1000); assertTrue(fired.isEmpty())
        key(f1, true); pass(500); assertEquals(1, fired.size); key(f1, false)
    }

    @Test fun aPairTakesTheButtonAwayFromTheGame() {
        jobs(Gesture(F1, Way.PRESS), Gesture(F1, Way.A))
        key(f1, true); pass(50)
        assertTrue(tap(a)); pass(50); key(f1, false); pass(1000)
        assertEquals("the press on its own doesn't count any more", listOf(Gesture(F1, Way.A)), fired)
        assertFalse("without F1 it's the game's button again", tap(a))
    }

    @Test fun aPairCanBeRepeatedWhileTheKeyIsHeld() {
        jobs(Gesture(F1, Way.R1), Gesture(F1, Way.HOLD))
        key(f1, true); repeat(4) { pass(100); tap(r1) }; pass(2000); key(f1, false)
        assertEquals("and holding on for the pair isn't a hold", List(4) { Gesture(F1, Way.R1) }, fired)
    }

    @Test fun aButtonWithoutAJobGoesToTheGameEvenWhileF1IsHeld() {
        jobs(Gesture(F1, Way.A))
        key(f1, true); assertFalse(tap(b)); assertFalse(tap(start)); key(f1, false)
        assertTrue(fired.isEmpty())
    }

    @Test fun f1LetGoFirstNeverLeavesAButtonStuck() {
        jobs(Gesture(F1, Way.A))
        key(f1, true); pass(50)
        assertTrue(key(a, true)); key(f1, false); pass(50)
        assertTrue("its release is ours too", key(a, false))
        assertFalse(tap(a))
    }

    @Test fun aButtonHeldBeforeF1StaysTheGames() {
        jobs(Gesture(F1, Way.A))
        assertFalse(key(a, true)); key(f1, true); pass(50)
        assertFalse("the game saw it go down, so it sees it come up", key(a, false))
        key(f1, false)
        assertTrue(fired.isEmpty())
    }

    @Test fun repeatsAreSwallowedWithTheirKey() {
        jobs(Gesture(F1, Way.PRESS), Gesture(F1, Way.A))
        key(f1, true); assertTrue(key(f1, true, repeat = true)); key(a, true); assertTrue(key(a, true, repeat = true)); key(a, false); key(f1, false)
        assertEquals(1, fired.size)
        assertFalse(key(b, true)); assertFalse(key(b, true, repeat = true)); assertFalse(key(b, false))
    }

    @Test fun withMenuHeldF1AndF2BelongToTheGame() {
        jobs(Gesture(F1, Way.PRESS), Gesture(F1, Way.TWICE), Gesture(F1, Way.HOLD), Gesture(F1, Way.A), Gesture(F2, Way.PRESS))
        assertFalse(key(menu, true)); pass(100)
        assertFalse(tap(f1)); pass(100); assertFalse(tap(f1)); pass(1000); assertFalse(tap(f2)); pass(1000)
        assertFalse(key(f1, true)); pass(800); assertFalse(tap(a)); assertFalse(key(menu, false))
        assertFalse("its release goes the way its press went", key(f1, false)); pass(1000)
        assertTrue(fired.isEmpty())
        assertTrue("without MENU they're ours again", tap(f1)); pass(1000)
        assertEquals(listOf(Gesture(F1, Way.PRESS)), fired)
    }

    @Test fun menuPressedAfterF1ChangesNothing() {
        jobs(Gesture(F1, Way.PRESS), Gesture(F1, Way.HOLD))
        assertTrue(key(f1, true)); pass(100); assertFalse(key(menu, true)); assertTrue(key(f1, false)); assertFalse(key(menu, false))
        assertEquals(listOf(Gesture(F1, Way.PRESS)), fired)
    }

    @Test fun aMenuReleaseWeNeverSawIsForgotten() {
        jobs(Gesture(F1, Way.PRESS))
        key(menu, true); p.reset()
        assertTrue(tap(f1))
        assertEquals(1, fired.size)
    }

    @Test fun bothKeysAtOnceDoTheirOwnThing() {
        jobs(Gesture(F1, Way.HOLD), Gesture(F2, Way.PRESS), Gesture(F2, Way.TWICE), Gesture(F2, Way.A))
        key(f1, true); pass(50); key(f2, true); pass(50); key(a, true); pass(50); key(a, false); key(f2, false); pass(500); key(f1, false)
        assertEquals(setOf(Gesture(F1, Way.HOLD), Gesture(F2, Way.A)), fired.toSet())
        assertEquals(2, fired.size)
    }

    @Test fun namesAndroidMayGiveTheseKeysCountToo() {
        jobs(Gesture(F1, Way.PRESS))
        val r = p.key(131, 0, true, false, t)      // KEYCODE_F1
        assertTrue(r.taken); assertEquals(Gesture(F1, Way.PRESS), r.fire)
        assertEquals(FKey.F2, FKey.of(132, 0)); assertEquals(FKey.F2, FKey.of(0, 60)); assertNull(FKey.of(0, 61))
        assertNull("a real key with this number on another keyboard is none of ours", FKey.of(29, 59))
    }

    @Test fun startingInTheMiddleOfAPressIsHarmless() {
        jobs(Gesture(F1, Way.PRESS), Gesture(F1, Way.TWICE))
        assertFalse(key(f1, false)); pass(1000)
        assertTrue(fired.isEmpty())
        key(f1, true); p.reset(); pass(1000)
        assertTrue("after a reset nothing is left over", fired.isEmpty())
        assertTrue("but its release still belongs to us", key(f1, false))
    }

    @Test fun heldButtonsAreKnownUntilTheyAreLetGo() {
        assertFalse(p.held)
        key(a, true); assertTrue(p.held)
        key(a, true, repeat = true); key(start, true); key(a, false); assertTrue("START is still down", p.held)
        key(start, false); assertFalse(p.held)
        jobs(Gesture(F1, Way.PRESS)); key(f1, true); assertTrue(p.held); key(f1, false); assertFalse(p.held)
        key(b, true); p.reset(); assertFalse("nothing is seen any more after that", p.held)
    }

    /** Android lets go of every held button when the listening stops, so a car would lose its speed in the middle of a race. */
    @Test fun listeningNeverStopsWhileAButtonIsHeld() {
        assertTrue(listen(want = true, now = false, held = false))
        assertTrue(listen(want = true, now = true, held = true))
        assertTrue("wait until it's let go", listen(want = false, now = true, held = true))
        assertFalse(listen(want = false, now = true, held = false))
        assertFalse("and never start for that reason", listen(want = false, now = false, held = true))
    }
}
