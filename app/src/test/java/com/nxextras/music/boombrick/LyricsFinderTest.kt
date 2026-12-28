package com.nxextras.music.boombrick

import com.nxextras.music.boombrick.LyricsFinder.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.net.URLDecoder

/** Where lyrics come from (internal/lyrics: local_test.go, lrclib_test.go, service_test.go). */
class LyricsFinderTest {
    @get:Rule val tmp = TemporaryFolder()
    private val asked = ArrayList<String>()
    private var one: Lrclib.Record? = null; private var many = emptyList<Lrclib.Record>()
    private val rust get() = Song(File(tmp.root, "01 Rust.flac").path, "Rust", "Odalys", "Copper Season", 222_000)
    private fun r(title: String = "Rust", artist: String = "Odalys", s: Double = 222.0, plain: String = "", synced: String = "", quiet: Boolean = false) = Lrclib.Record(title, artist, s, quiet, plain, synced)
    private val lib = Lrclib({ asked += it; one }, { asked += it; many })
    private fun find(s: Song = rust) = lib.find(s)

    @Test fun `LRCLIB's own match comes first`() {
        one = r(plain = "Rust", synced = "[00:01.00]Rust"); assertEquals("[00:01.00]Rust", find())
        assertEquals("https://lrclib.net/api/get?track_name=Rust&artist_name=Odalys&album_name=Copper+Season&duration=222", asked.single())
        one = r(plain = "Rust"); assertEquals("Rust", find()); one = r(quiet = true); assertEquals(Lrclib.QUIET, find())
        asked.clear(); find(rust.copy(title = "Rock & Roll #1 + Café", ms = 221_500)); assertEquals("Rock & Roll #1 + Café", URLDecoder.decode(asked[0].substringAfter("track_name=").substringBefore('&'), "UTF-8")); assertTrue(asked[0].endsWith("=222"))
    }
    @Test fun `otherwise the best of a search`() {
        many = listOf(r(s = 180.0, synced = "[00:01.00]Wrong length"), r(s = 223.4, plain = "Plain only"), r("Rust (Remastered)", "odalys ", 221.0, "Rust", "[00:01.00]Rust"))
        assertEquals("[00:01.00]Rust", find()); assertEquals(2, asked.size); assertTrue(asked[1].startsWith("https://lrclib.net/api/search?track_name=Rust&artist_name=Odalys"))
        one = r(); many = listOf(r(plain = "Rust")); assertEquals("an empty match is none", "Rust", find())
    }
    @Test fun `a song that's as long needs the title or the artist too`() {
        many = listOf(r("Something Else", "Someone", 222.0, synced = "[00:01.00]Wrong song"), r(" RUST", "Odalys & Friends", 222.5, "Right song")); assertEquals("Right song", find())
        many = many.take(1); assertEquals("", find()); many = listOf(r(s = 100.0, plain = "x")); assertEquals("", find())
    }
    @Test fun `without a length it needs both`() {
        one = r(plain = "x"); many = listOf(r("Rust (Live)", synced = "[00:01.00]Live"), r(" rust ", "ODALYS", 0.0, "Any"))
        assertEquals("Any", find(rust.copy(ms = 0))); assertEquals(1, asked.size)
    }

    @Test fun `the file next to the song`() {
        val song = rust.path; fun put(name: String, b: ByteArray) = File(tmp.root, name).writeBytes(b)
        assertNull(LyricsFinder.beside(song)); put("02 Ember.lrc", "[00:01.00]Ember".toByteArray()); assertNull(LyricsFinder.beside(song))
        put("01 rust.LRC", "[00:01.00]lower".toByteArray()); assertEquals("[00:01.00]lower", LyricsFinder.beside(song))
        put("01 rust.LRC", ByteArray(513 shl 10)); assertNull("nobody sings that much", LyricsFinder.beside(song))
        assertNull(LyricsFinder.beside(tmp.root.path + "/gone/1.mp3"))
    }
    @Test fun `the name written the same way wins`() {
        val names = listOf("01 rust.lrc", "01 Rust.lrc", "01 RUST.LRC"); assertEquals("01 Rust.lrc", LyricsFinder.named("/m/01 Rust.flac", names)); assertEquals("01 rust.lrc", LyricsFinder.named("/m/01 ruSt.flac", names))
    }
    @Test fun `old and foreign ways of writing`() {
        assertEquals("Café", LyricsFinder.text("Café".toByteArray())); assertEquals("Café au lait", LyricsFinder.text("Caf\u00e9 au lait".toByteArray(Charsets.ISO_8859_1)))
        assertEquals("Café", LyricsFinder.text(byteArrayOf(-1, -2) + "Café".toByteArray(Charsets.UTF_16LE))); assertEquals("Café", LyricsFinder.text(byteArrayOf(-2, -1) + "Café".toByteArray(Charsets.UTF_16BE)))
    }

    private var tags: String? = null; private var online = true; private var may = true; private var net: () -> String = { "" }; private var calls = 0; private var now = 1_000_000_000_000L
    private val finder by lazy { LyricsFinder(File(tmp.root, "kept"), { tags }, { online }, { may }, { calls++; net() }, { it.run() }, { it.run() }, {}, { now }) }
    private fun look(s: Song = rust): LyricsFinder.Answer { finder.get(s); return finder.get(s) }

    @Test fun `what's in the file or next to it comes first`() {
        tags = "[00:01.00]Tags"; File(tmp.root, "01 Rust.lrc").writeText("[00:01.00]Beside"); assertEquals("Tags", look().lrc!!.lines[0].text)
        tags = "Plain"; finder.clear(); assertEquals("with times is better", "Beside", look().lrc!!.lines[0].text); assertEquals(0, calls)
    }
    @Test fun `lyrics with times from the internet beat plain ones, and are kept`() {
        tags = "Plain"; net = { "[00:01.00]Synced" }; assertTrue(look().lrc!!.synced); finder.clear(); assertTrue(look().lrc!!.synced); assertEquals(1, calls)
    }
    @Test fun `plain ones do when there's nothing better`() {
        tags = "Plain"; assertEquals("Plain", look().lrc!!.lines[0].text); net = { throw IOException() }; finder.empty(); finder.clear(); now += 8 * 86_400_000L
        val a = look(); assertEquals(State.FOUND, a.state); assertTrue("something better may come", a.again)
    }
    @Test fun `nothing found is asked again after a week`() {
        assertEquals(State.NONE, look().state); finder.clear(); look(); assertEquals(1, calls); finder.clear(); now += 7 * 86_400_000L; look(); assertEquals(2, calls)
    }
    @Test fun `no words, no connection, no answer`() {
        net = { Lrclib.QUIET }; assertEquals(State.INSTRUMENTAL, look().state); finder.clear(); assertEquals(State.INSTRUMENTAL, look().state); assertEquals(1, calls)
        finder.empty(); finder.clear(); online = false; assertEquals(State.OFFLINE, look().state); assertTrue(finder.get(rust).again); assertEquals(1, calls)
        online = true; net = { throw IOException() }; finder.clear(); assertEquals(State.FAILED, look().state)
        calls = 0; now += 29_999; look(); assertEquals(0, calls); now += 1; look(); assertEquals("half a minute later it's worth another try", 1, calls)
    }
    @Test fun `nobody is asked without a name, or when it's switched off`() {
        assertEquals(State.NONE, look(rust.copy(artist = "Unknown Artist")).state); assertEquals(State.NONE, look(rust.copy(title = " ")).state); may = false; assertEquals(State.NONE, look().state); assertEquals(0, calls)
        assertFalse(look().again)
    }
    @Test fun `how much is kept`() { net = { "12345" }; look(); assertEquals(5L, finder.size()); finder.empty(); finder.clear(); assertEquals(0L, finder.size()) }
}
