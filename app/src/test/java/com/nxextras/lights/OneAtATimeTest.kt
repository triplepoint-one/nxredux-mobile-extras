package com.nxextras.lights

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Asking for the picture on the screen, when an answer can be late or never come. */
class OneAtATimeTest {
    private val looks = OneAtATime(patience = 2000)

    @Test fun `while one picture is on its way, nobody asks for another`() {
        val first = looks.ask(1000)!!
        assertNull(looks.ask(1400)); assertNull(looks.ask(2999))
        assertTrue(looks.answered(first))
        assertNotNull(looks.ask(3000))
    }

    @Test fun `a lost answer costs two seconds and not the whole evening`() {
        looks.ask(1000)
        val again = looks.ask(3000)
        assertNotNull(again)
        assertNull(looks.ask(3400))
        assertTrue(looks.answered(again!!)); assertNotNull(looks.ask(3401))
    }

    @Test fun `an answer that comes after all doesn't count for the next question`() {
        val lost = looks.ask(1000)!!; val again = looks.ask(3000)!!
        assertFalse(looks.answered(lost))
        assertNull("the second one is still on its way", looks.ask(3400))
        assertTrue(looks.answered(again)); assertFalse("an answer counts once", looks.answered(again))
    }

    @Test fun `it works from the first moment after the console has started`() {
        assertEquals(true, looks.ask(0) != null); assertNull(looks.ask(400))
    }
}
