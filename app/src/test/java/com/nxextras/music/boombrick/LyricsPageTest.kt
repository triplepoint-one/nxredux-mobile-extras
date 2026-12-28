package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.music.Deck
import com.nxextras.music.DeckTest
import com.nxextras.music.Lrc
import com.nxextras.music.Station
import com.nxextras.music.Track
import com.nxextras.music.boombrick.LyricsFinder.Answer
import com.nxextras.music.boombrick.LyricsFinder.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lyrics page (internal/screens/lyrics/lyrics_test.go). */
class LyricsPageTest {
    private val reel = DeckTest.Fake()
    private val deck = Deck(reel, { 0L }, { true }, {})
    private var answer = Answer(State.FOUND, Lrc.parse("[00:10.00]Hold on\n[00:12.00]to me\n[01:00.00]now"))
    private var now: () -> Now = { Now(song(reel.items[reel.at]), playing = reel.on, ms = reel.ms, length = 200_000) }
    private val asked = ArrayList<Song>(); private var left = 0
    private val page = LyricsPage({ deck }, { now() }, { asked += it; answer }, { left++ }, { true })
    private fun song(title: String, ms: Long = 200_000) = Track(1, "/m/$title.flac", title, "Odalys", "Rust", 1, "Odalys", 1, 1, 2020, ms, 1, "", 0)
    private fun press(vararg p: Pad) = p.map { page.onPad(PadEvent(it, true, false, 0), 0) }.last()
    init { deck.play(listOf("One", "Two"), 0) }

    /** Every character is 10 wide. */
    private fun rows(line: String, vararg r: String) = sungRows(line, r.toList()) { it.length * 10f }

    @Test fun `the light goes along the words as they are sung`() {
        val r = rows("Hold on", "Hold on")[0]
        assertEquals(0f, r.reach(0.0), 0f); assertEquals(35f, r.reach(.5), .01f); assertEquals(70f, r.reach(1.0), 0f)
    }
    @Test fun `it goes on in the next row, and the space between them counts`() {
        val (a, b) = rows("Hold on to me", "Hold on", "to me")
        assertEquals(65f, a.reach(.5), .01f); assertEquals(0f, b.reach(.5), 0f)
        assertEquals("on the space", 70f, a.reach(7.5 / 13), 0f); assertEquals(0f, b.reach(7.5 / 13), 0f)
        assertEquals(20f, b.reach(10.0 / 13), .01f); assertEquals(50f, b.reach(1.0), 0f)
    }
    @Test fun `a word that comes twice is looked for behind the first`() = assertEquals(listOf(0, 3, 6), rows("la la la", "la", "la", "la").map { it.start })
    @Test fun `a break has an empty row`() { val r = rows(""); assertEquals(1, r.size); assertEquals(0f, r[0].reach(1.0), 0f) }

    @Test fun `while the internet may not be asked, X allows it`() {
        var may = false; var n = 0
        val p = LyricsPage({ deck }, { now() }, { LyricsFinder.Answer(n1) }, {}, { false }, { may }) { may = true; n++ }
        fun x(repeat: Boolean = false) = p.onPad(PadEvent(Pad.X, true, repeat, 0), 0)
        assertEquals("No lyrics in this file. X looks them up on LRCLIB", p.message); assertFalse(x(true)); assertTrue(x()); assertEquals(1, n)
        assertEquals("No lyrics for this song", p.message); assertFalse("it's allowed already", x()); assertEquals(1, n)
        may = false; n1 = LyricsFinder.State.FOUND; assertEquals("", p.message); assertFalse("there are some", x())
    }
    private var n1 = LyricsFinder.State.NONE

    @Test fun `the buttons`() {
        press(Pad.A); assertFalse(reel.on); assertFalse(page.onPad(PadEvent(Pad.A, true, true, 600), 0)); assertFalse(reel.on); press(Pad.A)
        reel.ms = 50_000; press(Pad.RIGHT); assertEquals(60_000L, reel.ms); press(Pad.LEFT); press(Pad.LEFT); assertEquals(40_000L, reel.ms)
        reel.ms = 3000; press(Pad.LEFT); assertEquals(0L, reel.ms)
        press(Pad.R2); assertEquals(10_000L, reel.ms)
        press(Pad.Y); assertEquals(1, left); assertFalse(page.onPad(PadEvent(Pad.Y, true, true, 500), 0)); assertEquals("once per press", 1, left); assertTrue("B goes back to the song too", page.back()); assertEquals(2, left)
        assertFalse("nothing to scroll", press(Pad.DOWN))
        press(Pad.R1); assertEquals("the next song", 1, reel.at); press(Pad.L1); assertEquals(0, reel.at)
        assertFalse("one song per press", page.onPad(PadEvent(Pad.R1, true, true, 500), 0)); assertEquals(0, reel.at)
    }

    @Test fun `words without times scroll by a row`() {
        answer = Answer(State.FOUND, Lrc.parse("one\ntwo\nthree")); page.message
        page.plain = listOf("one", "two", "three")
        assertFalse(press(Pad.UP)); press(Pad.DOWN); press(Pad.DOWN); assertEquals(2, page.row); assertFalse(press(Pad.DOWN))
        press(Pad.UP); assertEquals(1, page.row)
        page.fits = 2; assertFalse("the last row shows already", press(Pad.DOWN)); assertTrue(press(Pad.UP)); page.fits = 5; assertFalse("all of them do", press(Pad.DOWN)); page.fits = 1; press(Pad.DOWN)
        deck.next(); page.message; assertEquals("a new song starts from its top", 0, page.row); assertEquals(null, page.plain)
    }

    @Test fun `better lyrics replace the ones before`() {
        answer = Answer(State.FOUND, Lrc.parse("one\ntwo")); page.message; page.plain = listOf("one", "two"); press(Pad.DOWN)
        page.message; assertEquals("the same ones change nothing", 1, page.row)
        answer = Answer(State.FOUND, Lrc.parse("[00:01.00]one\n[00:02.00]two")); page.message; assertEquals(null, page.plain); assertEquals(0, page.row)
    }

    @Test fun `it says why there are none`() {
        fun says(s: State) = Answer(s).let { answer = it; page.message }
        assertEquals("", page.message)
        assertEquals("Looking for lyrics", says(State.LOOKING)); assertEquals("No lyrics for this song", says(State.NONE)); assertEquals("Instrumental", says(State.INSTRUMENTAL))
        assertEquals("Lyrics need a connection the first time", says(State.OFFLINE)); assertEquals("Couldn’t get the lyrics just now", says(State.FAILED))
        now = { Now() }; assertEquals("Nothing is playing", page.message)
        asked.clear(); now = { Now(station = Station("Nada", "http://nada")) }; assertEquals("No lyrics for this song", page.message)
        assertEquals("nobody is asked about a station", 0, asked.size)
    }

    @Test fun `it asks with the length the player knows when the file has none`() {
        now = { Now(song("One", 0), length = 180_000) }; page.message; assertEquals(180_000L, asked.last().ms)
        now = { Now(song("One", 170_000), length = 180_000) }; page.message; assertEquals(Song("/m/One.flac", "One", "Odalys", "Rust", 170_000), asked.last())
    }

    @Test fun `it draws often only while a line fills or the next is near`() {
        fun next(ms: Long): Long { reel.ms = ms; page.message; return page.wakeAt(1000) - 1000 }
        assertEquals("before the first line", 250L, next(5000)); assertEquals(33L, next(9800)); assertEquals(33L, next(11_000))
        assertEquals("a line lasts ten seconds at most", 33L, next(21_000)); assertEquals("then there's a break", 250L, next(23_000))
        assertEquals("after the end", 250L, next(66_000))
        answer = Answer(State.NONE); assertEquals(250L, next(11_000))
        reel.on = false; assertEquals("paused nothing moves", NEVER, run { page.message; page.wakeAt(1000) })
    }
}
