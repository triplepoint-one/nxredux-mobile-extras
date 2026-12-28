package com.nxextras.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardWaitTest {
    private val nx = "com.nxredux.mobile"

    @Test fun onlyRightAfterARestart() {
        assertTrue(CardWait.cares(14_000, nx))
        assertTrue(CardWait.cares(179_999, nx))
        assertFalse(CardWait.cares(180_000, nx))
    }

    @Test fun onlyWhenNxReduxIsTheHomeScreen() {
        assertFalse(CardWait.cares(14_000, "com.android.launcher3"))
        assertFalse(CardWait.cares(14_000, null))
    }

    @Test fun aCardThatIsBeingCheckedIsOnItsWay() {
        for (s in listOf("unmounted", "checking")) assertEquals(s, Card.COMING, CardWait.card(listOf(s)))
    }

    @Test fun aCardThatCanBeReadIsReady() {
        for (s in listOf("mounted", "mounted_ro")) assertEquals(s, Card.READY, CardWait.card(listOf(s)))
    }

    @Test fun nothingToWaitForWithoutACard() {
        assertEquals(Card.NONE, CardWait.card(emptyList()))
        // A card that was there last week, one that's broken, one that was pulled out.
        for (s in listOf("unknown", "unmountable", "nofs", "removed", "bad_removal", "ejecting", "shared")) assertEquals(s, Card.NONE, CardWait.card(listOf(s)))
    }

    @Test fun withTwoTheSlowerOneCounts() {
        assertEquals(Card.COMING, CardWait.card(listOf("mounted", "checking")))
        assertEquals(Card.READY, CardWait.card(listOf("unknown", "mounted")))
    }

    @Test fun staysInFrontWhileTheCardIsComing() {
        assertTrue(CardWait.stay(Card.COMING, 0))
        assertTrue(CardWait.stay(Card.COMING, 19_999))
        assertFalse(CardWait.stay(Card.READY, 0))
        assertFalse(CardWait.stay(Card.NONE, 0))
    }

    @Test fun neverHoldsTheConsoleUpForLong() { assertFalse(CardWait.stay(Card.COMING, 20_000)) }

    @Test fun saysWhatItIsWaitingForWhenItTakesLonger() {
        assertFalse(CardWait.speak(1_499))
        assertTrue(CardWait.speak(1_500))
    }

    @Test fun nudgesOnlyTheHomeScreenAndOnlyWithTheCardThere() {
        assertTrue(CardWait.nudge(Card.READY, Front.HOME))
        assertFalse(CardWait.nudge(Card.READY, Front.GAME))
        assertFalse(CardWait.nudge(Card.COMING, Front.HOME))
        assertFalse(CardWait.nudge(Card.NONE, Front.HOME))
    }

    @Test fun neverNudgesOverSettingsOrOneOfOurTools() = assertFalse(CardWait.nudge(Card.READY, Front.TOOL))

    @Test fun standsInFrontOfNxReduxWheneverItShowsUpBeforeTheCard() {
        assertTrue(CardWait.hold(Card.COMING, Front.HOME, over = false))
        assertFalse(CardWait.hold(Card.READY, Front.HOME, over = false))
        assertFalse(CardWait.hold(Card.NONE, Front.HOME, over = false))
    }

    @Test fun holdsNothingElseUp() {
        assertFalse(CardWait.hold(Card.COMING, Front.TOOL, over = false))
        assertFalse(CardWait.hold(Card.COMING, Front.GAME, over = false))
    }

    @Test fun staysAwayOnceYouWentOnWithoutTheCard() = assertFalse(CardWait.hold(Card.COMING, Front.HOME, over = true))
}
