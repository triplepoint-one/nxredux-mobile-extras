package com.nxextras.music

import androidx.media3.common.Metadata
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TagsTest {
    private fun words(enc: Int, about: ByteArray, text: ByteArray) = BinaryFrame("USLT", byteArrayOf(enc.toByte()) + "eng".toByteArray() + about + text)

    @Test fun `flac and opus comments keep their names, whatever case they come in`() {
        val t = Tags.of(Metadata(VorbisComment("replaygain_track_gain", "-6.50 dB"), VorbisComment("Lyrics", "la la")))
        assertEquals("-6.50 dB", t["REPLAYGAIN_TRACK_GAIN"])
        assertEquals("la la", Tags.lyrics(t))
        assertEquals(-6.5, Levelling.read(t).song!!.db, 1e-9)
    }

    @Test fun `an mp3's own fields go by their description`() {
        val t = Tags.of(Metadata(TextInformationFrame("TXXX", "replaygain_album_gain", listOf("-3 dB")), TextInformationFrame("TIT2", null, listOf("A title"))))
        assertEquals("-3 dB", t["REPLAYGAIN_ALBUM_GAIN"])
        assertEquals("A title", t["TIT2"])
    }

    @Test fun `an m4a's fields and lyrics`() {
        val t = Tags.of(Metadata(InternalFrame("com.apple.iTunes", "replaygain_track_peak", "0.98"), TextInformationFrame("USLT", null, listOf("one\ntwo"))))
        assertEquals("0.98", t["REPLAYGAIN_TRACK_PEAK"])
        assertEquals("one\ntwo", Tags.lyrics(t))
    }

    @Test fun `an mp3's lyrics in each of its four alphabets`() {
        val s = "Größe\nzwei"
        assertEquals(s, Tags.lyrics(Tags.of(Metadata(words(0, "x".toByteArray() + 0, s.toByteArray(Charsets.ISO_8859_1))))))
        assertEquals(s, Tags.lyrics(Tags.of(Metadata(words(1, "Ā".toByteArray(Charsets.UTF_16) + byteArrayOf(0, 0), s.toByteArray(Charsets.UTF_16))))))
        assertEquals(s, Tags.lyrics(Tags.of(Metadata(words(2, "Ā".toByteArray(Charsets.UTF_16BE) + byteArrayOf(0, 0), s.toByteArray(Charsets.UTF_16BE))))))
        assertEquals(s, Tags.lyrics(Tags.of(Metadata(words(3, byteArrayOf(0), s.toByteArray())))))
    }

    @Test fun `a broken lyrics field counts as none`() {
        for (b in listOf(byteArrayOf(), byteArrayOf(3), byteArrayOf(3, 'e'.code.toByte(), 'n'.code.toByte(), 'g'.code.toByte()), byteArrayOf(9, 1, 2, 3, 0, 65),
            byteArrayOf(1, 'e'.code.toByte(), 'n'.code.toByte(), 'g'.code.toByte(), 65)))
            assertNull(Tags.lyrics(Tags.of(Metadata(BinaryFrame("USLT", b)))))
    }

    @Test fun `the first of two fields with one name counts, and an empty one doesn't`() {
        val t = Tags.of(Metadata(VorbisComment("LYRICS", "  "), VorbisComment("LYRICS", "first"), VorbisComment("LYRICS", "second")))
        assertEquals("first", t["LYRICS"])
    }

    @Test fun `other names lyrics go by`() {
        assertEquals("a", Tags.lyrics(mapOf("UNSYNCEDLYRICS" to "a")))
        assertEquals("b", Tags.lyrics(mapOf("UNSYNCED LYRICS" to "b")))
        assertNull(Tags.lyrics(mapOf("TITLE" to "c")))
    }

    @Test fun `no metadata, no tags`() = assertEquals(emptyMap<String, String>(), Tags.of(null))

    @Test fun `blanks around a name don't count, and a blank name is none`() {
        assertEquals("One Left Over", Library.said(" One Left Over\u00a0 ")); assertEquals("", Library.said("  ")); assertEquals("", Library.said(null))
        assertEquals("Android's word for nobody knows", "", Library.said("<unknown>"))
    }
}
