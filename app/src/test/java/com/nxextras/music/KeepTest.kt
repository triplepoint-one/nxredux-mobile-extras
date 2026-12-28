package com.nxextras.music

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The queue and the place in it, for the next time (internal/resume/resume.go). */
class KeepTest {
    /** Settings in memory, which count how often they're written. */
    private class Memory : SharedPreferences {
        val m = HashMap<String, Any?>(); var writes = 0
        override fun getAll() = m
        override fun getString(k: String?, d: String?) = m[k] as String? ?: d
        override fun getStringSet(k: String?, d: MutableSet<String>?) = d
        override fun getInt(k: String?, d: Int) = m[k] as Int? ?: d
        override fun getLong(k: String?, d: Long) = m[k] as Long? ?: d
        override fun getFloat(k: String?, d: Float) = d
        override fun getBoolean(k: String?, d: Boolean) = d
        override fun contains(k: String?) = k in m
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun edit() = object : SharedPreferences.Editor {
            override fun putString(k: String, v: String?) = also { m[k] = v }
            override fun putStringSet(k: String, v: MutableSet<String>?) = this
            override fun putInt(k: String, v: Int) = also { m[k] = v }
            override fun putLong(k: String, v: Long) = also { m[k] = v }
            override fun putFloat(k: String, v: Float) = this
            override fun putBoolean(k: String, v: Boolean) = this
            override fun remove(k: String) = also { m.remove(k) }
            override fun clear() = also { m.clear() }
            override fun commit() = true.also { writes++ }
            override fun apply() { writes++ }
        }
    }

    private val queue = Memory(); private val place = Memory()
    private var clock = 1000L
    private val keep = Keep(queue, place) { clock }
    private val reel = DeckTest.Fake().apply { items += listOf("Rust/1", "Rust/2", "Rust/3", "Rust/4", "Ember/1") }
    private val ids get() = List(reel.count) { reel.id(it) }

    @Test fun `the queue comes back where it was left`() {
        assertNull(keep.read())
        reel.at = 2; reel.ms = 61_000; keep.save(reel)
        val k = keep.read()!!
        assertEquals(ids, k.ids); assertEquals(2, k.at); assertEquals(61_000L, k.ms); assertNull(k.order); assertEquals(Repeat.OFF, k.repeat)
    }

    @Test fun `mixed songs come back in the same order`() {
        reel.order(intArrayOf(2, 0, 4, 1, 3)); reel.at = 4; reel.repeat = Repeat.ALL; keep.save(reel)
        val k = keep.read()!!
        assertEquals(listOf(2, 0, 4, 1, 3), k.order); assertEquals(Repeat.ALL, k.repeat)
        reel.order(null); keep.save(reel); assertNull(keep.read()!!.order)
        queue.m["order"] = "0,1,1,2,3"; assertNull("an order that doesn't fit is none", keep.read()!!.order)
    }

    @Test fun `the queue is written only when it changed`() {
        keep.save(reel); assertEquals(1, queue.writes)
        reel.ms = 5000; keep.save(reel); reel.at = 1; keep.save(reel)
        assertEquals(1, queue.writes); assertEquals(3, place.writes)
        reel.move(1, 2); keep.save(reel); assertEquals(2, queue.writes)
        reel.repeat = Repeat.ONE; keep.save(reel); assertEquals(3, queue.writes)
    }

    @Test fun `stations and an empty queue leave what was kept alone`() {
        keep.save(reel); reel.items.clear(); keep.save(reel)
        reel.items += "~Nada"; reel.ms = 9; keep.save(reel)
        assertEquals(5, keep.read()!!.ids.size); assertEquals(0L, keep.read()!!.ms)
    }

    @Test fun `a queue from before this version is still read`() {
        queue.m["queue"] = "7,8,9"; queue.m["index"] = 1; queue.m["pos"] = 42_000L
        val k = keep.read()!!
        assertEquals(listOf(7L, 8L, 9L), k.ids); assertEquals(1, k.at); assertEquals(42_000L, k.ms)
        queue.m["index"] = 9; assertEquals(2, keep.read()!!.at)
    }

    @Test fun `it remembers how far you got in an album`() {
        reel.at = 1; reel.ms = 100_000; keep.save(reel)
        val a = keep.albums().single()
        assertEquals(AlbumPlace("Odalys", "Rust", reel.id(1), 100_000, .375, 1000), a)
        clock = 2000; reel.at = 4; keep.save(reel); assertEquals("a single song isn't an album", listOf(a), keep.albums())
        reel.at = 3; reel.ms = 200_000; reel.ended = true; keep.save(reel); assertEquals("it has been heard to its end", emptyList<AlbumPlace>(), keep.albums())
        reel.ended = false; reel.at = 0; reel.length = 0; reel.ms = 5000; keep.save(reel); assertEquals("a song that hasn't said how long it is", 0.0, keep.albums().single().part, 0.0)
    }

    @Test fun `songs that were put in between are still that tomorrow`() {
        reel.at = 0; reel.ms = 100_000; reel.add(1, listOf("Ash/1", "Fog/1")); keep.save(reel)
        assertEquals(listOf(1, 2), keep.read()!!.added); assertEquals(.125, keep.albums().single().part, 1e-9)
        assertEquals("one has gone", listOf(1), keep.read()!!.among { it != reel.id(1) }!!.added)
        reel.put(reel.items.toList(), 0, 0); keep.save(reel); assertEquals("they were chosen this time", emptyList<Int>(), keep.read()!!.added)
        queue.m["added"] = "x,9"; assertEquals(emptyList<Int>(), keep.read()!!.added)
        reel.add(1, listOf("Elm/1")); keep.save(reel); keep.forget(); assertNull(queue.m["added"])
    }

    @Test fun `forgetting leaves nothing but the albums`() {
        reel.at = 1; keep.save(reel); keep.forget()
        assertNull(keep.read()); assertEquals(1, keep.albums().size); assertEquals(null, place.m["index"])
        keep.save(reel); assertEquals("the same queue is kept again", 5, keep.read()!!.ids.size)
    }

    @Test fun `songs that have gone leave the queue, and the order closes up`() {
        val k = Kept(listOf(10, 11, 12, 13), 2, 5000, listOf(2, 0, 3, 1), Repeat.ALL, emptyList())
        fun Kept?.words() = this?.let { "$ids at $at, $ms ms, $order, $repeat" }
        assertEquals("[10, 11, 12, 13] at 2, 5000 ms, [2, 0, 3, 1], ALL", k.among { true }.words())
        assertEquals("[11, 12, 13] at 1, 5000 ms, [1, 2, 0], ALL", k.among { it != 10L }.words())
        assertEquals("its place is taken by the next one, from the start", "[10, 11, 13] at 2, 0 ms, [0, 2, 1], ALL", k.among { it != 12L }.words())
        assertEquals("[10] at 0, 0 ms, [0], ALL", k.among { it == 10L }.words()); assertNull(k.among { false })
        assertEquals("[11] at 0, 0 ms, null, OFF", Kept(listOf(10, 11), 0, 9, null, Repeat.OFF, emptyList()).among { it == 11L }.words())
    }
}
