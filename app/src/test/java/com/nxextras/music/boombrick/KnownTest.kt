package com.nxextras.music.boombrick

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Answers that take a while: asked for as often as a page draws, looked for once. */
class KnownTest {
    private val jobs = ArrayDeque<Runnable>()
    private fun work() { while (jobs.isNotEmpty()) jobs.removeFirst().run() }
    private var now = 1000L; private var changes = 0
    private val asked = ArrayList<String>()
    private var answer: (String) -> String = { it.uppercase() }
    private val k = Known<String, String>({ jobs += it }, { it.run() }, 3, { changes++ }, { if (it == null) 30 else 600 }, { now }) { asked += it; answer(it) }

    @Test fun `the answer comes later, and is looked for once`() {
        assertNull(k.get("a")); assertNull(k.get("a")); assertEquals(1, jobs.size); assertEquals(0, changes)
        work(); assertEquals(1, changes); assertEquals("A", k.get("a")); now += 599; assertEquals("A", k.get("a")); assertTrue(jobs.isEmpty())
    }
    @Test fun `an old answer stays until the new one is there`() {
        k.get("a"); work(); now += 600; answer = { "new" }
        assertEquals("A", k.get("a")); work(); assertEquals("new", k.get("a")); assertEquals(listOf("a", "a"), asked)
    }
    @Test fun `what failed is tried again after its own time`() {
        k.get("a"); work(); now += 600; answer = { throw OutOfMemoryError() }
        k.get("a"); work(); assertEquals("the last good answer stays", "A", k.get("a")); assertTrue(k.failed("a")); assertEquals(2, changes)
        now += 29; k.get("a"); assertTrue(jobs.isEmpty()); now += 1; k.get("a"); assertEquals(1, jobs.size)
        answer = { "ok" }; work(); assertEquals("ok", k.get("a")); assertFalse(k.failed("a"))
    }
    @Test fun `trying again at once doesn't touch what's good`() {
        k.get("a"); work(); answer = { error("no") }; k.get("b"); work()
        assertTrue(k.failed("b")); k.retry(); assertFalse("it reads as being looked for", k.failed("b"))
        k.get("a"); assertTrue(jobs.isEmpty()); k.get("b"); assertEquals(1, jobs.size)
    }
    @Test fun `only what was asked for last is remembered`() {
        for (s in listOf("a", "b", "c")) k.get(s); work(); k.get("a"); k.get("d"); work()
        asked.clear(); k.get("a"); k.get("c"); k.get("d"); work(); assertTrue(asked.isEmpty())
        k.get("b"); work(); assertEquals(listOf("b"), asked)
    }
    @Test fun `an answer still on its way when all is forgotten lands nowhere`() {
        k.get("a"); k.clear(); work(); assertNull(k.get("a")); work(); assertEquals("A", k.get("a"))
    }
    @Test fun `the newest job goes first`() {
        val e = newestFirst(1); val hold = CountDownLatch(1); val started = CountDownLatch(1); val done = CountDownLatch(3); val order = java.util.Collections.synchronizedList(ArrayList<Int>())
        e.execute { started.countDown(); hold.await() }; started.await(5, TimeUnit.SECONDS)
        for (i in 1..3) e.execute { order += i; done.countDown() }
        hold.countDown(); assertTrue(done.await(5, TimeUnit.SECONDS)); assertEquals(listOf(3, 2, 1), order)
    }
}
