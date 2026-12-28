package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.music.Deck
import com.nxextras.music.DeckTest
import com.nxextras.music.Repeat
import com.nxextras.music.Station
import com.nxextras.music.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun song(path: String = "/m/Rust/01.flac", bitrate: Int = 900_000, title: String = "Slack Tide") =
    Track(1, path, title, "Odalys feat. Mo", "Rust", 1, "Odalys", 1, 1, 2020, 200_000, 9_000_000, "audio/flac", bitrate)
private val nada = Station("Nada", "http://nada/live", "jazz", "MP3 · 128kbps", "India", "http://nada/logo.png")

/** What the pages show about what plays (internal/screens/nowplaying/nowplaying_test.go, internal/radio/icy_test.go). */
class NowTest {
    @Test fun `a song has its title, artist and album`() {
        val n = Now(song())
        assertEquals("Slack Tide", n.title); assertEquals("Odalys feat. Mo", n.artist); assertEquals("Rust", n.album)
        assertTrue(n.any); assertFalse(n.live); assertFalse(Now().any)
        assertEquals("the cover is the album's", "Rust", n.art.name); assertEquals("Odalys", n.art.cover!!.artist); assertFalse(n.art.letter)
    }

    @Test fun `a station's song goes over its name and country`() {
        assertEquals("Nada", Now(station = nada).title); assertEquals("India", Now(station = nada).artist)
        val n = Now(station = nada, says = "Odalys - Slack Tide")
        assertEquals("Odalys - Slack Tide", n.title); assertEquals("Nada · India", n.artist); assertEquals("", n.album)
        assertEquals("Nada", Now(station = nada.copy(country = ""), says = "x").artist)
        assertEquals("http://nada/logo.png", n.art.cover!!.url); assertTrue("without a logo it's a letter", n.art.letter)
        assertNull(Now(station = nada.copy(logo = "")).art.cover)
    }

    @Test fun `the format says what matters`() {
        assertEquals("FLAC · 44.1 kHz", Now(song(), rate = 44100).format); assertEquals("FLAC · 192 kHz", Now(song(), rate = 192000).format)
        assertEquals("FLAC", Now(song()).format)
        assertEquals("320 kbps", Now(song("/m/a.mp3", 320_000), rate = 44100).format)
        assertEquals("MP3 · 128 kbps", Now(station = nada, kbps = 0).format)
        assertEquals("what the stream says counts more", "MP3 · 96 kbps", Now(station = nada, kbps = 96).format)
        assertEquals("AAC", Now(station = nada.copy(slogan = "AAC")).format); assertEquals("", Now(station = nada.copy(slogan = "")).format)
        assertEquals("a slogan isn't a format", "", Now(station = nada.copy(slogan = "The Sound of Goa")).format)
    }

    @Test fun `what a station sends isn't always a song`() {
        assertEquals("Odalys - Slack Tide", songOf(" Odalys - Slack Tide ", "Nada"))
        for (s in listOf(null, "", " - ", "...", " nada ")) assertEquals("$s", "", songOf(s, "Nada "))
    }

    @Test fun `another place in the song changes nothing else`() {
        val n = Now(song(), ms = 5, length = 10, repeat = Repeat.ALL, rate = 48000).at(7)
        assertEquals(7L, n.ms); assertEquals(10L, n.length); assertEquals(Repeat.ALL, n.repeat); assertEquals("FLAC · 48 kHz", n.format)
    }
}

/** The buttons of Now Playing (internal/screens/nowplaying/nowplaying_test.go). */
class NowPlayingTest {
    private val reel = DeckTest.Fake()
    private val deck = Deck(reel, { 0L }, { true }, {})
    private var live = false
    private var lyrics = 0
    private val page = NowPlaying({ deck }, { Now(if (live) null else song(), if (live) nada else null, playing = reel.on, ms = reel.ms, length = reel.length, shuffled = reel.shuffled, repeat = reel.repeat) }, { lyrics++ }, { true })
    private fun press(vararg p: Pad) = p.map { page.onPad(PadEvent(it, true, false, 0), 0) }.last()
    init { deck.play(listOf("Rust/1", "Rust/2", "Rust/3"), 1) }

    @Test fun `left and right go over the buttons and stop at the ends`() {
        assertEquals(NowPlaying.Spot.PLAY, page.focus)
        press(Pad.RIGHT, Pad.RIGHT); assertEquals(NowPlaying.Spot.REPEAT, page.focus); assertFalse(press(Pad.RIGHT)); assertEquals(NowPlaying.Spot.REPEAT, page.focus)
        press(Pad.LEFT, Pad.LEFT, Pad.LEFT, Pad.LEFT); assertEquals(NowPlaying.Spot.SHUFFLE, page.focus); assertFalse(press(Pad.LEFT))
    }

    @Test fun `down goes to the lyrics and up to play`() {
        press(Pad.RIGHT); assertTrue(press(Pad.DOWN)); assertEquals(NowPlaying.Spot.LYRICS, page.focus)
        assertFalse(press(Pad.LEFT)); assertFalse(press(Pad.DOWN)); assertEquals(NowPlaying.Spot.LYRICS, page.focus)
        press(Pad.A); assertEquals(1, lyrics)
        assertTrue(press(Pad.UP)); assertEquals(NowPlaying.Spot.PLAY, page.focus); assertFalse(press(Pad.UP))
        press(Pad.Y); assertEquals(2, lyrics)
    }

    @Test fun `A does what's chosen, once per press`() {
        press(Pad.A); assertFalse(reel.on)
        assertFalse(page.onPad(PadEvent(Pad.A, true, true, 600), 0)); assertFalse(reel.on)
        press(Pad.A); assertTrue(reel.on)
        press(Pad.RIGHT, Pad.A); assertEquals(2, reel.at)
        press(Pad.LEFT, Pad.LEFT, Pad.A); assertEquals(1, reel.at)
        press(Pad.LEFT, Pad.A); assertTrue(reel.shuffled); press(Pad.A); assertFalse(reel.shuffled)
        press(Pad.RIGHT, Pad.RIGHT, Pad.RIGHT, Pad.RIGHT, Pad.A); assertEquals(Repeat.ALL, reel.repeat)
    }

    @Test fun `L1 and R1 change the song, L2 and R2 move in it`() {
        press(Pad.R1); assertEquals(2, reel.at); press(Pad.L1); assertEquals(1, reel.at)
        reel.ms = 50_000; press(Pad.R2); assertEquals(60_000L, reel.ms)
        page.onPad(PadEvent(Pad.R2, false, false, 100), 100); press(Pad.L2); assertEquals(50_000L, reel.ms)
    }

    @Test fun `a station has no lyrics and can't be wound`() {
        press(Pad.DOWN); live = true
        assertFalse(press(Pad.Y)); assertEquals("the choice went back to play", NowPlaying.Spot.PLAY, page.focus)
        assertFalse(press(Pad.DOWN)); assertEquals(0, lyrics)
        reel.ms = 50_000; assertFalse(press(Pad.R2)); assertEquals(50_000L, reel.ms)
    }

    @Test fun `the hints follow what's chosen`() {
        assertEquals(listOf("A" to "Pause", "B" to "Back", "Y" to "Lyrics", "L1/R1" to "Track", "L2/R2" to "Seek"), page.hints)
        press(Pad.A); assertEquals("A" to "Play", page.hints[0])
        press(Pad.LEFT); assertEquals("A" to "Previous", page.hints[0]); press(Pad.LEFT); assertEquals("A" to "Shuffle", page.hints[0])
        press(Pad.DOWN); assertEquals("A" to "Lyrics", page.hints[0])
        live = true; assertEquals(listOf("A" to "Play", "B" to "Back", "L1/R1" to "Station"), page.hints)
    }
}
