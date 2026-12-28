package com.nxextras.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Albums, artists and genres out of the files on the card (internal/library/library.go, index.go). */
class ShelfTest {
    private var ids = 0L
    /** A file as Android's index hands it over: what isn't tagged comes from the file and folder name. */
    private fun file(rel: String, title: String? = null, artist: String? = null, album: String? = null, albumArtist: String = "",
        no: Int = 0, disc: Int = 0, year: Int = 0, genre: String = "", added: Long = 0, changed: Long = 0, ms: Long = 60_000): Track {
        val path = "/storage/ABCD-1234/Music/$rel"; val dir = path.substringBeforeLast('/')
        return Track(id = ++ids, path = path, title = title ?: path.substringAfterLast('/').substringBeforeLast('.'), artist = artist ?: Library.UNKNOWN_ARTIST,
            album = album ?: dir.substringAfterLast('/'), albumId = 0, albumArtist = albumArtist, trackNo = no, discNo = disc, year = year,
            durationMs = ms, sizeBytes = 1, mime = "", bitrate = 0, genre = genre, added = added, changed = changed)
    }
    private fun shelf(vararg t: Track) = Shelf(t.toList())
    private fun list(a: Shelf.Album) = a.songs.joinToString(",") { "${it.discNo}-${it.trackNo} ${it.title}" }
    private fun one(vararg t: Track) = shelf(*t).albums.also { assertEquals(it.joinToString { a -> "${a.artist}/${a.title}" }, 1, it.size) }.first()

    @Test fun `untagged files get their names from the folders`() {
        for ((rel, want) in listOf(
            "Odalys/Copper Season/03 Rust.flac" to "Odalys|Copper Season|Rust|0|3",
            "Odalys/Copper Season/07 - Rust.mp3" to "Odalys|Copper Season|Rust|0|7",
            "Odalys/Copper Season/1-12. Rust.mp3" to "Odalys|Copper Season|Rust|1|12",
            "Odalys/Copper Season/CD2/03 Rust.flac" to "Odalys|Copper Season|Rust|2|3",
            "Odalys/Copper Season/Disc 1 - Embers/01 Ember.mp3" to "Odalys|Copper Season|Ember|1|1",
            "Odalys/Copper Season/CD2 (Bonus)/03 Rust.flac" to "Odalys|Copper Season|Rust|2|3",
            "Odalys/Copper Season/Disc 2 of 2/03 Rust.flac" to "Odalys|Copper Season|Rust|2|3",
            "Odalys/Copper Season/[Disc 2]/03 Rust.flac" to "Odalys|Copper Season|Rust|2|3",
            "Odalys/Copper Season/Disc.2/03 Rust.flac" to "Odalys|Copper Season|Rust|2|3",
            "Odalys/Copper Season/CD_2/03 Rust.flac" to "Odalys|Copper Season|Rust|2|3",
            "Odalys/Copper Season (Disc 2)/03 Rust.flac" to "Odalys|Copper Season|Rust|2|3",
            "Odalys/Copper Season [CD2]/03 Rust.flac" to "Odalys|Copper Season|Rust|2|3",
            "Odalys/Copper Season - Disc 2/03 Rust.flac" to "Odalys|Copper Season|Rust|2|3",
            "Odalys/Copper Season/Disc 1, Embers/01 Ember.mp3" to "Odalys|Copper Season|Ember|1|1",
            "Odalys/Copper Season\u3000(Disc\u00a02)/03 Rust.flac" to "Odalys|Copper Season|Rust|2|3",
            "Odalys/Copper Season CD2/1-03 Rust.flac" to "Odalys|Copper Season|Rust|2|3",
            "Odalys/Copper Season/CD2/1-03 Rust.flac" to "Odalys|Copper Season|Rust|2|3",
            "Odalys/CD 1 Classics/01 Ember.mp3" to "Odalys|CD 1 Classics|Ember|0|1",
            "Odalys/Disc 2.0 Remixes/01 Ember.mp3" to "Odalys|Disc 2.0 Remixes|Ember|0|1",
            "Odalys/CD1.5/01 Ember.mp3" to "Odalys|CD1.5|Ember|0|1",
            "Odalys/CD 01 - Abbey Road/01 Ember.mp3" to "Odalys|CD 01 - Abbey Road|Ember|0|1",
            "Odalys/Copper Season (Bonus Disc)/01 Ember.mp3" to "Odalys|Copper Season (Bonus Disc)|Ember|0|1",
            "Odalys/Discovery/01 Ember.mp3" to "Odalys|Discovery|Ember|0|1",
            "Odalys/Hits CD 2001/01 Ember.mp3" to "Odalys|Hits CD 2001|Ember|0|1",
            "Boombrick/Kenji Arata/Afterhours/02 Neon.flac" to "Kenji Arata|Afterhours|Neon|0|2",
            "Copper Season/Rust.mp3" to "Unknown Artist|Copper Season|Rust|0|0",
            "Rust.mp3" to "Unknown Artist|Unknown Album|Rust|0|0",
            "Odalys/Live/2001 A Space Odyssey.mp3" to "Odalys|Live|2001 A Space Odyssey|0|0",
            "Odalys/Live/01.mp3" to "Odalys|Live|01|0|0")) {
            val a = one(file(rel)); val s = a.songs[0]
            assertEquals(rel, want, "${a.artist}|${a.title}|${s.title}|${s.discNo}|${s.trackNo}")
        }
    }

    @Test fun `an album's name loses the disc it ends with`() {
        for ((name, want) in listOf("Copper Season (Disc 1)" to "Copper Season|1", "Copper Season [CD 2]" to "Copper Season|2", "Copper Season (Disc 1 of 2)" to "Copper Season|1",
            "Copper Season: Disc 3" to "Copper Season|3", "Copper Season, Disc 3" to "Copper Season|3", "Copper Season Disc.2" to "Copper Season|2",
            "アルバム（Disc 2）" to "アルバム|2", "アルバム【CD1】" to "アルバム|1", "Disc 2" to "Disc 2|0", "Hits CD 2001" to "Hits CD 2001|0",
            "Copper Season (Disc 2) [Remastered]" to "Copper Season (Disc 2) [Remastered]|0", "Copper Season (Disc 0)" to "Copper Season (Disc 0)|0")) {
            assertEquals(name, want, Shelf.splitDisc(name).let { (a, d) -> "$a|$d" })
        }
    }

    @Test fun `several discs are one album in disc order`() {
        assertEquals("1-1 Ash,1-2 Ember,2-1 Rust", list(one(file("Odalys/Copper Season/CD2/01 Rust.flac"), file("Odalys/Copper Season/CD1/02 Ember.flac"), file("Odalys/Copper Season/CD1/01 Ash.flac"))))
        assertEquals("the album's name says the disc", "1-1 Ash,1-2 Ember,2-1 Rust", list(one(
            file("Odalys/Copper Season/x.mp3", "Rust", album = "Copper Season [CD2]", albumArtist = "Odalys", no = 1),
            file("Odalys/Copper Season/y.mp3", "Ember", album = "Copper Season (Disc 1)", albumArtist = "Odalys", no = 2),
            file("Odalys/Copper Season/z.mp3", "Ash", album = "Copper Season (Disc 1)", albumArtist = "Odalys", no = 1))))
        assertEquals("and beats a tag that says disc 1 of 1 every time", "1-1 Ash,2-1 Rust", list(one(
            file("Odalys/Copper Season/CD2/y.mp3", "Rust", album = "Copper Season", albumArtist = "Odalys", no = 1, disc = 1),
            file("Odalys/Copper Season/CD1/x.mp3", "Ash", album = "Copper Season", albumArtist = "Odalys", no = 1, disc = 1))))
        assertEquals("folders side by side", "1-1 Ash,2-1 Rust", list(one(file("Odalys/Copper Season (Disc 1)/01 Ash.mp3"),
            file("Odalys/Copper Season (Disc 2)/01 Rust.mp3", "Rust", artist = "Odalys feat. Kenji Arata", no = 1))))
    }

    @Test fun `with an album artist that decides, without one the folder does`() {
        val s = shelf(file("a/Mix/01.mp3", "One", "Odalys", "Mix", no = 1), file("b/Mix/02.mp3", "Two", "Odalys", "Mix", no = 2),
            file("c/Mix/03.mp3", "Three", "Kenji Arata", "Mix", "Odalys", no = 3), file("d/Mix/04.mp3", "Four", "Kenji Arata", "Mix"))
        assertEquals(mapOf("Odalys" to "One,Two,Three", "Kenji Arata" to "Four"), s.albums.associate { it.artist to it.songs.joinToString(",") { t -> t.title } })
        val mix = shelf(file("Mix/Hits/01.mp3", "One", "Odalys", "Hits", no = 1), file("Mix/Hits/02.mp3", "Two", "Kenji Arata", "Hits", no = 2), file("Other/Hits/01.mp3", "Three", "Marisol Vega", "Hits", no = 1))
        assertEquals(setOf("Various Artists" to 2, "Marisol Vega" to 1), mix.albums.map { it.artist to it.songs.size }.toSet())
        assertEquals("every song knows its album", "Various Artists", mix.albums.first { it.songs.size == 2 }.songs[1].albumArtist)
    }

    @Test fun `the newest comes first, and of those added together the newest file`() {
        assertEquals(listOf("New", "Old"), shelf(file("A/Old/01 x.mp3", added = 10, changed = 99), file("B/New/01 y.mp3", added = 20, changed = 1)).recent.map { it.title })
        assertEquals(listOf("New", "Old"), shelf(file("A/Old/01 a.mp3", added = 10, changed = 5), file("B/New/01 b.mp3", added = 10, changed = 5), file("B/New/02 c.mp3", added = 10, changed = 9)).recent.map { it.title })
    }

    @Test fun `everything in its order`() {
        val s = shelf(file("o/1/a.mp3", "rust", "odalys", "Copper Season", "odalys", no = 1, year = 2019, added = 3), file("o/1/b.mp3", "Ember", "odalys", "Copper Season", "odalys", no = 2, year = 2019, added = 3),
            file("k/1/a.mp3", "Neon 10", "Kenji Arata", "Afterhours", "Kenji Arata", year = 2021, added = 2), file("o/2/a.mp3", "Neon 2", "odalys", "Album 2", "odalys", year = 2015, added = 1))
        assertEquals(listOf("Afterhours", "Album 2", "Copper Season"), s.albums.map { it.title })
        assertEquals(listOf("Copper Season", "Afterhours", "Album 2"), s.recent.map { it.title })
        assertEquals(listOf("Kenji Arata" to 1, "odalys" to 3), s.artists.map { it.name to it.count })
        assertEquals("oldest first on an artist's page", listOf("Album 2", "Copper Season"), s.artists[1].albums.map { it.title })
        assertEquals(listOf("Ember", "Neon 2", "Neon 10", "rust"), s.songs.map { it.title })
        assertSame(s.recent[1], s.album("Kenji Arata", "Afterhours")); assertNull(s.album("Nobody", "Nothing"))
        assertSame(s.recent[0], s.albumOf(s.songs[3].id)); assertNull(s.albumOf(99))
        assertEquals(120_000L, s.recent[0].ms); assertEquals(2019, s.recent[0].year)
    }

    @Test fun `a genre is one whatever its case`() {
        fun song(rel: String, artist: String, album: String, title: String, genre: String, no: Int, year: Int, added: Long, by: String = artist) =
            file(rel, title, by, album, artist, no = no, year = year, genre = genre, added = added)
        val s = shelf(song("a.mp3", "Odalys", "Copper Season", "Rust", "rock; Pop", 1, 2019, 3), song("b.mp3", "Odalys", "Copper Season", "Ember", "", 2, 2019, 3),
            song("c.mp3", "Odalys", "Copper Season", "Tin Roof", "Rock", 3, 2019, 3, by = "Odalys & Mira"),
            song("d.mp3", "Kenji Arata", "Afterhours", "Neon", "Jazz\u0000ROCK;jazz;", 1, 2021, 2), song("e.mp3", "Odalys", "Northbound", "Salt", "Rock", 1, 2016, 1))
        assertEquals(listOf("Jazz", "Pop", "ROCK"), s.genres.map { it.name })
        val rock = s.genres[2]
        assertEquals(listOf("Neon", "Salt", "Rust", "Tin Roof"), rock.songs.map { it.title })
        assertEquals(3, rock.artists); assertEquals(240_000L, rock.ms); assertEquals(1, s.genres[0].songs.size)
        assertTrue(shelf().genres.isEmpty())
    }

    @Test fun `names sort as people read them`() {
        for ((a, b, want) in listOf(Triple("Track 2", "Track 10", -1), Triple("Track 10", "Track 2", 1), Triple("abc", "ABD", -1), Triple("Abc", "abc", 0),
            Triple("a", "ab", -1), Triple("Side B", "side a", 1), Triple("", "a", -1))) assertEquals("$a / $b", want, Integer.signum(Shelf.NATURAL.compare(a, b)))
    }

    @Test fun `the folder of an album isn't the one of its disc`() {
        for ((path, want) in listOf("/m/A/B/01.mp3" to "/m/A/B", "/m/A/B/CD2/01.mp3" to "/m/A/B", "/m/A/B/Disc 1 - Embers/01.mp3" to "/m/A/B", "/m/A/B/[CD 2]/01.mp3" to "/m/A/B",
            "/m/A/CD 1 Classics/01.mp3" to "/m/A/CD 1 Classics", "/m/A/CD 01 - Abbey Road/01.mp3" to "/m/A/CD 01 - Abbey Road")) assertEquals(path, want, Shelf.albumDir(path))
    }

    @Test fun `music anywhere on the card is found its folders`() {
        assertEquals("Odalys/Rust/1.mp3", Shelf.inMusic("/storage/ABCD-1234/Music/Odalys/Rust/1.mp3"))
        assertEquals("Odalys/Rust/1.mp3", Shelf.inMusic("/storage/emulated/0/Music/Odalys/Rust/1.mp3"))
        assertEquals("Download/1.mp3", Shelf.inMusic("/storage/emulated/0/Download/1.mp3"))
        assertEquals("Rips/1.mp3", Shelf.inMusic("/storage/ABCD-1234/Rips/1.mp3"))
    }
}
