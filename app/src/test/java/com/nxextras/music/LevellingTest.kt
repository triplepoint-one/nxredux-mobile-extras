package com.nxextras.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Volume levelling from a file's ReplayGain tags (internal/audio/gain.go, internal/library/tags.go, player.go). */
class LevellingTest {
    private fun tags(vararg t: Pair<String, String>) = Levelling.read(mapOf(*t))
    private fun f(db: Double, peak: Double) = Levelling.factor(Levelling.Gain(db, peak))

    @Test fun `gain and peak are read from the tags`() {
        val g = tags("replaygain_track_gain" to "-6.50 dB", "replaygain_track_peak" to "0.98", "replaygain_album_gain" to "+2.1 DB", "replaygain_album_peak" to "0.5")
        assertEquals(Levelling.Gain(-6.5, .98), g.song)
        assertEquals(Levelling.Gain(2.1, .5), g.album)
    }

    @Test fun `opus counts from another level`() {
        assertEquals(Levelling.Gain(-1280 / 256.0 + 5, 0.0), tags("r128_track_gain" to "-1280").song)
        assertEquals("the ordinary tag wins", Levelling.Gain(-3.0, 0.0), tags("r128_track_gain" to "0", "replaygain_track_gain" to "-3").song)
    }

    @Test fun `nonsense is no tag at all`() {
        for (v in listOf("", "loud", "NaN", "Infinity", "99 dB")) assertNull(v, tags("replaygain_track_gain" to v).song)
        assertEquals("a bad peak is an unknown one", Levelling.Gain(1.0, 0.0), tags("replaygain_track_gain" to "1", "replaygain_track_peak" to "-3").song)
    }

    @Test fun `quiet songs come up and loud ones down, never past full scale`() {
        assertEquals("4 dB above the tag's own level", 1.0, f(-4.0, 1.0), 1e-9)
        assertEquals(.501, f(-10.0, 0.0), .001)
        assertEquals("held at full scale", 1 / .9, f(6.0, .9), 1e-9)
        assertEquals("with no known peak it's never raised", 1.0, f(6.0, 0.0), 1e-9)
    }

    @Test fun `a whole album keeps its own ups and downs`() {
        val both = Levelling.Gains(Levelling.Gain(-10.0, 1.0), Levelling.Gain(-6.0, 1.0))
        assertEquals(Levelling.factor(both.album), Levelling.factor(both, wholeAlbum = true), 0.0)
        assertEquals(Levelling.factor(both.song), Levelling.factor(both, wholeAlbum = false), 0.0)
        assertEquals("without an album value the song's counts", Levelling.factor(both.song), Levelling.factor(Levelling.Gains(both.song, null), true), 0.0)
        assertEquals("no tags, no change", 1.0, Levelling.factor(Levelling.Gains(null, null), true), 0.0)
    }

    @Test fun `an album is whole when it plays alone and in order`() {
        val a = AlbumKey("Odalys", "Rust"); val b = AlbumKey("Odalys", "Ember")
        assertEquals(true, Levelling.wholeAlbum(listOf(a, a), shuffled = false))
        assertEquals(false, Levelling.wholeAlbum(listOf(a, a), shuffled = true))
        assertEquals(false, Levelling.wholeAlbum(listOf(a, b), shuffled = false))
        assertEquals(false, Levelling.wholeAlbum(listOf(AlbumKey("", "")), shuffled = false))
        assertEquals(false, Levelling.wholeAlbum(emptyList(), shuffled = false))
    }
}
