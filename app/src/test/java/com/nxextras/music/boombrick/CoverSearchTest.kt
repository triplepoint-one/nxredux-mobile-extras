package com.nxextras.music.boombrick

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Covers from the internet (internal/art/lookup_test.go) and from the song's folder (find_test.go). */
class CoverSearchTest {
    private val asked = ArrayList<String>(); private val fetched = ArrayList<String>(); private val waits = ArrayList<Long>()
    private var there = emptyList<CoverSearch.Group>(); private var without = emptySet<String>(); private var now = 1000L
    /** So many questions the server turns away because it has too much to do, and what was said about that. */
    private var full = 0; private val said = ArrayList<Boolean>()
    private fun turnAway() { if (full > 0) { full--; throw Busy() } }
    private val s = CoverSearch({ asked += it; turnAway(); there }, { fetched += it; turnAway(); if (it in without) null else it.toByteArray() }, { now }, { waits += it; now += it }) { said += it }
    private fun g(id: String, kind: String = "", score: Int = 100, title: String = "Thriller", artist: String = "Michael Jackson", also: Boolean = false) =
        CoverSearch.Group(id, score, title, artist, kind, also)
    private fun find(vararg l: CoverSearch.Group, artist: String = "Michael Jackson", album: String = "Thriller"): String? { there = l.toList(); return s.find(artist, album)?.decodeToString() }

    @Test fun `the album comes before a single, a live album and an EP`() {
        assertEquals("album", find(g("single", "Single"), g("album", "Album")))
        assertEquals("album", find(g("ep", "EP"), g("live", "Album", also = true), g("album", "Album", 95)))
        assertEquals("live", find(g("ep", "EP"), g("live", "Album", 95, also = true)))
        assertEquals("single", find(g("other", "Album", title = "Thriller Remixes"), g("single", "Single")))
        assertEquals("other", find(g("single", "Single"), g("other", "Broadcast")))
    }
    @Test fun `two that fit equally well are none`() {
        assertNull(find(g("red", "Album"), g("green", "Album"), g("single", "Single"))); assertTrue(fetched.isEmpty())
    }
    @Test fun `without a cover the next of the same kind is tried, never a lesser one`() {
        without = setOf("one"); assertEquals("two", find(g("one"), g("two", score = 95)))
        assertNull(find(g("one", "Album"), g("single", "Single")))
        without = setOf("a", "b", "c"); fetched.clear(); assertNull(find(g("a"), g("b", score = 99), g("c", score = 98), g("d", score = 97))); assertEquals(listOf("a", "b", "c"), fetched)
    }
    @Test fun `what doesn't fit isn't taken`() {
        assertNull(find(g("x", artist = "The Hollow Pines"))); assertNull(find(g("x", title = "Thriller II"))); assertNull(find(g("x", score = 89))); assertNull(find()); assertTrue(fetched.isEmpty())
    }
    @Test fun `the question`() {
        find(artist = "AC\\DC", album = "Say \"Hi\""); assertEquals("releasegroup:\"Say \\\"Hi\\\"\" AND artist:\"AC\\\\DC\"", asked.single())
        asked.clear(); find(artist = " "); find(album = ""); assertTrue("nothing to ask for", asked.isEmpty())
    }
    @Test fun `one question a second`() {
        find(); find(); now += 5000; find(); assertEquals(listOf(1100L), waits)
    }
    @Test fun `a busy server is asked again, each time after a longer wait`() {
        full = 3; assertEquals("a", find(g("a"))); assertEquals(4, asked.size); assertEquals(listOf(2000L, 4000L, 8000L), waits); assertEquals(listOf(true, false), said)
    }
    @Test fun `after five times it's left in peace, and that isn't the same as no cover`() {
        full = 99; assertTrue(runCatching { find(g("a")) }.exceptionOrNull() is Busy); assertEquals(5, asked.size); assertEquals(listOf(2000L, 4000L, 8000L, 16000L), waits); assertEquals("it stays busy until it answers", listOf(true), said)
        full = 0; assertEquals("a", find(g("a"))); assertEquals(listOf(true, false), said)
    }
    @Test fun `a busy picture server is asked again too`() {
        there = listOf(g("a")); val s2 = CoverSearch({ there }, { fetched += it; turnAway(); it.toByteArray() }, { now }, { waits += it; now += it }) { said += it }
        full = 1; assertEquals("a", s2.find("Michael Jackson", "Thriller")?.decodeToString()); assertEquals(listOf("a", "a"), fetched); assertEquals(listOf(2000L), waits); assertEquals(listOf(true, false), said)
    }
    @Test fun `what the search says about itself`() {
        fun says(h: Hunt?, online: Boolean = true) = huntWords(h, online)
        assertEquals("Looking for Kind of Blue", says(Hunt("Kind of Blue", false, 3, 1))); assertEquals("MusicBrainz is busy. It keeps trying", says(Hunt("Kind of Blue", true, 3, 1)))
        assertEquals("Found 12 covers, and none for 3 albums", says(Hunt(null, false, 12, 3))); assertEquals("Found 1 cover, and none for 1 album", says(Hunt(null, false, 1, 1)))
        assertEquals("Found 1,204 covers", says(Hunt(null, false, 1204, 0))); assertEquals("No cover for 2 albums so far", says(Hunt(null, false, 0, 2)))
        assertEquals("Looks for the albums on your screen", says(Hunt(null, false, 0, 0))); assertEquals("not counted yet", "Looks for the albums on your screen", says(null))
        assertEquals("busy a while ago, nothing to look for now", "Found 12 covers. MusicBrainz was busy", says(Hunt(null, true, 12, 0))); assertEquals("MusicBrainz was busy. It tries again", says(Hunt(null, true, 0, 0)))
        assertEquals("Waits for a connection", says(Hunt("Kind of Blue", true, 3, 1), false))
    }
    @Test fun `names as people compare them`() {
        for ((a, b) in listOf("Copper Season" to "copper season", "The Hollow Pines" to "Hollow Pines", "Beyoncé" to "Beyonce", "Simon & Garfunkel" to "Simon and Garfunkel",
            "AC/DC" to "ACDC", "The" to "the", "÷" to "÷")) assertTrue("$a, $b", CoverSearch.same(a, b, false))
        for ((a, b) in listOf("Abbey Road (Remastered 2009)" to "Abbey Road", "÷" to "+", "!!!" to "???", "" to "")) assertTrue("$a, $b", !CoverSearch.same(a, b, false))
        for ((a, b) in listOf("Abbey Road (Remastered 2009)" to "Abbey Road", "Abbey Road [Deluxe]" to "Abbey Road", "Abbey Road" to "Abbey Road (Remastered)")) assertTrue("$a, $b", CoverSearch.same(a, b, true))
        for ((a, b) in listOf("Abbey Road" to "Let It Be", "Greatest Hits (Vol. 2)" to "Greatest Hits (Vol. 1)", "(Live)" to "(Demo)")) assertTrue("$a, $b", !CoverSearch.same(a, b, true))
    }
    @Test fun `the picture next to the songs`() {
        assertEquals("Cover.JPG", CoverSearch.beside(listOf("01 Rust.flac", "front.png", "folder.jpg", "Cover.JPG")))
        assertEquals("folder.webp", CoverSearch.beside(listOf("front.png", "folder.webp", "cover.txt", "back.jpg")))
        assertEquals("FRONT.jpeg", CoverSearch.beside(listOf("FRONT.jpeg"))); assertNull(CoverSearch.beside(listOf("back.jpg", "cover", "my cover.jpg")))
    }
    @Test fun `blurring keeps a plain picture plain and spreads a dot`() {
        val plain = IntArray(16 * 16) { 0xff808080.toInt() }; assertArrayEquals(plain, soften(plain, 16))
        val dot = IntArray(16 * 16) { 0xff000000.toInt() }.also { it[8 * 16 + 8] = -1 }
        val out = soften(dot, 16); fun v(x: Int, y: Int) = out[y * 16 + x] and 255
        assertTrue(v(8, 8) in 1..20); assertTrue(v(8, 8) >= v(10, 8)); assertTrue(v(10, 8) >= v(13, 8)); assertEquals(v(6, 8), v(10, 8)); assertEquals(v(8, 6), v(8, 10)); assertEquals(0, v(0, 0))
        val red = soften(IntArray(16) { 0xffb06060.toInt() }, 4)[0]; assertTrue("a fifth more colour", (red shr 16 and 255) > 0xb0 && (red and 255) < 0x60)
    }
}
