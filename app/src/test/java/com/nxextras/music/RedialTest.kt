package com.nxextras.music

import com.nxextras.music.Redial.Do
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What happens when a station's stream breaks. The times are the original's. */
class RedialTest {
    private var now = 1_000_000L
    private var online = true
    private val r = Redial({ now }, { online })

    /** Asks every half second for [s] seconds and collects what was to be done, with the second it came in. */
    private fun run(s: Double, flows: Boolean, down: Boolean = false): List<Pair<Double, Do>> {
        val out = ArrayList<Pair<Double, Do>>(); val from = now
        while (now - from < s * 1000) { now += 500; r.tick(flows, down).let { if (it != Do.NOTHING) out += (now - from) / 1000.0 to it } }
        return out
    }

    @Test fun `a station that never plays is given up on after 15 seconds`() {
        r.started(); assertTrue(r.opening)
        assertEquals(listOf(15.0 to Do.FAILED), run(60.0, flows = false))
        assertFalse("nothing is being opened any more", r.opening)
    }

    @Test fun `a station that refuses is given up on at once`() {
        r.started(); assertEquals(listOf(0.5 to Do.FAILED), run(5.0, flows = false, down = true))
    }

    @Test fun `while it plays there is nothing to do`() {
        r.started(); assertEquals(emptyList<Any>(), run(300.0, flows = true)); assertFalse(r.opening); assertFalse(r.stalled)
    }

    @Test fun `after a drop it waits longer from try to try, and gives up after two minutes`() {
        r.started(); run(60.0, flows = true)
        val did = run(200.0, flows = false, down = true)
        // 1, 2, 4, 8, 16 and then every 30 seconds, and each begins when the one before has failed
        assertEquals(listOf(1.5, 4.0, 8.5, 17.0, 33.5, 64.0, 94.5), did.dropLast(1).map { it.first })
        assertTrue(did.dropLast(1).all { it.second == Do.CONNECT })
        assertEquals(120.0 to Do.LOST, did.last())
    }

    @Test fun `it says so after a second without sound, and stops saying it when the sound is back`() {
        r.started(); run(10.0, flows = true)
        now += 500; r.tick(flows = false, down = false); assertFalse(r.stalled)
        now += 500; r.tick(flows = false, down = false); assertTrue(r.stalled)
        now += 500; r.tick(flows = true, down = false); assertFalse(r.stalled)
    }

    @Test fun `a stream that goes quiet without ending counts as dropped after 15 seconds`() {
        r.started(); run(60.0, flows = true)
        assertEquals(listOf(16.0 to Do.CONNECT), run(17.0, flows = false))
    }

    @Test fun `a try that hangs is given 15 seconds too`() {
        r.started(); run(60.0, flows = true)
        assertEquals(1.5 to Do.CONNECT, run(1.5, flows = false, down = true).single())
        assertEquals("15 for the try, then 2 of waiting", listOf(17.0 to Do.CONNECT), run(18.0, flows = false))
    }

    @Test fun `half a minute of sound starts the waits over, less doesn't`() {
        r.started(); run(60.0, flows = true)
        run(1.5, flows = false, down = true); run(10.0, flows = true)
        assertEquals("the second wait", 2.5, run(4.0, flows = false, down = true).first().first, 0.0)
        run(30.5, flows = true)
        assertEquals("the first wait again", 1.5, run(2.0, flows = false, down = true).first().first, 0.0)
    }

    @Test fun `without a connection it doesn't try, but the time runs`() {
        r.started(); run(60.0, flows = true); online = false
        assertEquals(listOf(120.0 to Do.LOST), run(200.0, flows = false, down = true))
    }

    @Test fun `when it was stopped it stays stopped`() {
        r.started(); run(60.0, flows = true); r.stopped()
        assertEquals(emptyList<Any>(), run(200.0, flows = false, down = true)); assertFalse(r.stalled); assertFalse(r.opening)
    }
}
