package com.nxextras.music

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StylePickerTest {
    private val styles = listOf("nx", "classic", "cassette", "boombrick")
    private val done = ArrayList<String>()

    private fun open(inUse: String = "nx") = StylePicker(styles, inUse, take = { done += "take $it" }, close = { done += "close" })
    private fun StylePicker.press(p: Pad, repeat: Boolean = false) = onPad(PadEvent(p, down = true, repeat = repeat, heldMs = 0))
    private fun StylePicker.letGo(p: Pad) = onPad(PadEvent(p, down = false, repeat = false, heldMs = 0))

    @Test fun opensOnTheStyleInUse() {
        assertEquals(2, open("cassette").at)
        assertEquals("one that's no longer there", 0, open("gone").at)
    }

    @Test fun lookingThroughChangesNothing() {
        val p = open()
        for (b in listOf(Pad.RIGHT, Pad.RIGHT, Pad.LEFT, Pad.DOWN, Pad.UP, Pad.R1, Pad.L1)) { p.press(b); p.letGo(b) }
        assertEquals(1, p.at)
        assertTrue("$done", done.isEmpty())
    }

    @Test fun goesRoundAtTheEnds() {
        val p = open()
        p.press(Pad.LEFT); assertEquals(3, p.at)
        p.press(Pad.RIGHT); assertEquals(0, p.at)
    }

    @Test fun aHeldButtonStopsAtTheEnd() {
        val p = open()
        p.press(Pad.RIGHT); repeat(9) { p.press(Pad.RIGHT, repeat = true) }
        assertEquals(3, p.at)
        p.press(Pad.LEFT); repeat(9) { p.press(Pad.LEFT, repeat = true) }
        assertEquals(0, p.at)
    }

    @Test fun aTakesTheOneInFront() {
        val p = open()
        p.press(Pad.RIGHT); p.press(Pad.A)
        assertEquals(listOf("take classic", "close"), done)
    }

    @Test fun aOnTheOneInUseOnlyCloses() {
        val p = open("classic")
        p.press(Pad.RIGHT); p.press(Pad.LEFT); p.press(Pad.A)
        assertEquals(listOf("close"), done)
    }

    @Test fun bAndMenuGoBackWithNothingTaken() {
        for (b in listOf(Pad.B, Pad.MENU)) {
            done.clear()
            val p = open()
            p.press(Pad.RIGHT); p.press(b)
            assertEquals("$b", listOf("close"), done)
        }
    }

    @Test fun theAThatOpenedThePageTakesNothing() {
        val p = open()
        repeat(5) { p.press(Pad.A, repeat = true) }
        p.letGo(Pad.A)
        assertTrue("$done", done.isEmpty())
    }

    @Test fun noButtonReachesTheStyleUnderneath() {
        for (b in Pad.entries) { val p = open(); assertTrue("$b down", p.press(b)); assertTrue("$b held", p.press(b, repeat = true)); assertTrue("$b up", p.letGo(b)) }
    }
}
