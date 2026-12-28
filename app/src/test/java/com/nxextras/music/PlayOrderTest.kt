package com.nxextras.music

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

/** The order songs play in, and the album you're part-way through (internal/player/player.go). */
class PlayOrderTest {
    private fun of(vararg i: Int) = intArrayOf(*i)

    @Test fun `shuffled, the chosen song comes first and every song once`() {
        for (first in 0..6) {
            val o = PlayOrder.shuffled(7, first, Random(first))
            assertEquals(first, o[0])
            assertEquals((0..6).toList(), o.sorted())
        }
        assertEquals("it is a shuffle", true, (0..9).any { PlayOrder.shuffled(7, 0, Random(it)).toList() != (0..6).toList() })
        assertArrayEquals(of(0), PlayOrder.shuffled(1, 0, Random(1)))
    }

    @Test fun `new songs go in where they're wanted, and the places behind them move up`() {
        assertArrayEquals(of(2, 3, 4, 0, 1), PlayOrder.insert(of(2, 0, 1), 1, 3, 2))
        assertArrayEquals(of(0, 1, 3, 2), PlayOrder.insert(of(0, 2, 1), 1, 1, 1))
        assertArrayEquals(of(2, 0, 1, 3, 4), PlayOrder.insert(of(2, 0, 1), 3, 3, 2))
        assertArrayEquals(of(0, 1), PlayOrder.insert(of(), 0, 0, 2))
    }

    @Test fun `only what is still to come can be moved`() {
        val o = of(3, 1, 0, 2, 4)
        assertArrayEquals(of(3, 1, 2, 4, 0), PlayOrder.move(o, 1, 2, 4))
        assertArrayEquals(of(3, 1, 4, 0, 2), PlayOrder.move(o, 1, 4, 2))
        for ((from, to) in listOf(1 to 3, 3 to 1, 0 to 2, 2 to 5, 5 to 2, 3 to 3)) assertArrayEquals("$from to $to", o, PlayOrder.move(o, 1, from, to))
    }
}

class AlbumPlaceTest {
    private val rust = AlbumKey("Odalys", "Rust"); private val ember = AlbumKey("Odalys", "Ember"); private val none = AlbumKey("", "")
    private fun place(q: List<AlbumKey>, order: List<Int>, pos: Int, part: Double = 0.0, vararg added: Int) = AlbumPlace.of(q, order, pos, part) { it in added }

    @Test fun `how far through the album counts the songs before this one`() {
        assertEquals(.625, place(listOf(rust, rust, rust, rust), listOf(0, 1, 2, 3), 2, .5)!!, 1e-9)
        assertEquals("shuffled it goes by what has played", .5, place(listOf(rust, rust, rust, rust), listOf(3, 0, 2, 1), 2)!!, 1e-9)
        assertEquals("other albums don't count", .5, place(listOf(ember, ember, rust, rust), listOf(0, 1, 2, 3), 3)!!, 1e-9)
    }

    @Test fun `a song from a list of songs says nothing about its album`() {
        assertEquals(null, place(listOf(rust, ember), listOf(0, 1), 0))
        assertEquals("the album is split up", null, place(listOf(rust, ember, rust), listOf(0, 1, 2), 0))
        assertEquals(null, place(listOf(none, none), listOf(0, 1), 1))
    }

    @Test fun `songs put in between don't split an album up`() {
        val q = listOf(rust, ember, ember, rust)
        assertEquals(.75, place(q, listOf(0, 1, 2, 3), 3, .5, 1, 2)!!, 1e-9)
        assertEquals("the album that was put in has a place too", .5, place(q, listOf(0, 1, 2, 3), 2, 0.0, 1, 2)!!, 1e-9)
        assertEquals("one of them was there before", null, place(q, listOf(0, 1, 2, 3), 3, .5, 1))
    }

    @Test fun `the list is written down, latest first, and finished albums drop out`() {
        val a = AlbumPlace("Odalys", "Rust\tand more", 12, 65000, .25, 10)
        val b = AlbumPlace("Odalys", "Ember", 7, 1000, .5, 20)
        val c = AlbumPlace("Odalys", "Ash", 3, 1000, .981, 30)
        val text = AlbumPlace.write(listOf(a, b, c))
        assertEquals(listOf(b, a.copy(album = "Rust and more")), AlbumPlace.unfinished(AlbumPlace.read(text)))
        assertEquals(emptyList<AlbumPlace>(), AlbumPlace.read("nonsense\n\t\t\n"))
    }

    @Test fun `an album has one place, the last one`() {
        val old = AlbumPlace("Odalys", "Rust", 1, 100, .1, 10)
        val now = AlbumPlace("Odalys", "Rust", 2, 200, .4, 20)
        val other = AlbumPlace("Odalys", "Ember", 7, 1000, .5, 5)
        assertEquals(listOf(now, other), AlbumPlace.put(listOf(old, other), now))
        val many = (1..80).fold(emptyList<AlbumPlace>()) { l, i -> AlbumPlace.put(l, AlbumPlace("a", "$i", 1, 1, .1, i.toLong())) }
        assertEquals("the oldest are forgotten", 60, many.size)
        assertEquals("80", many.first().album)
    }
}
