package com.nxextras.music

import com.nxextras.music.nx.Scr
import com.nxextras.music.nx.afterEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Downloads page: what lies in the card's Podcasts folder, and where B leads from an episode. */
class PodcastFilesTest {
    private fun feed(id: String, title: String) = Podcasts.Feed(id, "https://example.com/$id", title, "", "", "", "", 0, 0)
    private fun ep(guid: String, title: String) = Podcasts.Episode(guid, title, "https://example.com/$guid.mp3", "", 1800, 0, false)
    private val screw = feed("1", "The Spare Screw"); private val warranty = feed("2", "Warranty: Void?")
    private val eps = mapOf("1" to listOf(ep("a", "What's next? Part 1/2"), ep("b", "Left over")), "2" to listOf(ep("c", "Left over")))
    private fun file(folder: String, name: String, at: Long = 0, bytes: Long = 1000) = PodFile(folder, name, bytes, at)
    private fun list(vararg f: PodFile) = PodcastFiles.list(f.toList(), listOf(screw, warranty)) { eps[it.id].orEmpty() }

    @Test fun `a file finds its episode and its podcast again`() {
        val l = list(file("The Spare Screw", "What_s next_ Part 1_2.mp3"))
        assertEquals(1, l.size); assertEquals("a", l[0].ep.guid); assertEquals("What's next? Part 1/2", l[0].ep.title); assertEquals("1", l[0].feed.id)
        assertEquals("the same title in another podcast is another episode", "c", list(file("Warranty_ Void_", "Left over.mp3"))[0].ep.guid)
    }

    @Test fun `the newest download comes first`() {
        assertEquals(listOf("c", "a", "b"), list(file("The Spare Screw", "Left over.mp3", 10), file("Warranty_ Void_", "Left over.mp3", 30), file("The Spare Screw", "What_s next_ Part 1_2.mp3", 20)).map { it.ep.guid })
    }

    @Test fun `half a download isn't one`() {
        assertTrue(list(file("The Spare Screw", "Left over.mp3.part"), file("The Spare Screw", "Left over.mp3", bytes = 0), file("", ".nomedia"), file("The Spare Screw", "notes.txt")).isEmpty())
    }

    @Test fun `neither is the shadow a Mac leaves next to every file on a card`() {
        assertEquals(listOf("b"), list(file("The Spare Screw", "Left over.mp3"), file("The Spare Screw", "._Left over.mp3")).map { it.ep.guid })
    }

    @Test fun `a card drops the dots at the end of a folder's name`() {
        val wait = feed("3", "Wait for It...")
        val l = PodcastFiles.list(listOf(file("Wait for It", "Pilot.mp3")), listOf(screw, wait)) { listOf(ep("d", "Pilot")) }
        assertEquals("3", l.single().feed.id); assertEquals("d", l.single().ep.guid)
    }

    @Test fun `an episode the podcast no longer lists can still be played and deleted`() {
        val s = list(file("The Spare Screw", "Pilot.mp3")).single()
        assertEquals("Pilot", s.ep.title); assertEquals("1", s.feed.id); assertTrue(s.ep.guid.isNotEmpty()); assertEquals("", s.ep.url)
    }

    @Test fun `so can one whose podcast is gone or has a new name`() {
        val l = list(file("Old Name", "Pilot.mp3", 1), file("Old Name", "Left over.mp3", 2))
        assertEquals(listOf("Old Name", "Old Name"), l.map { it.feed.title }); assertEquals(1, l.map { it.feed.id }.toSet().size); assertTrue(l[0].feed.id !in listOf("", "1", "2"))
        assertEquals(2, l.map { it.ep.guid }.toSet().size); assertTrue(PodcastFiles.orphan(l[0].feed.id)); assertTrue(!PodcastFiles.orphan("1"))
    }

    @Test fun `what a row says`() {
        assertEquals("The Spare Screw | 30:00 | 56 MB", PodcastFiles.line("The Spare Screw", 0, 1800, 58_700_000))
        assertEquals("with the place you stopped at", "The Spare Screw | 12:05/30:00 | 56 MB", PodcastFiles.line("The Spare Screw", 725, 1800, 58_700_000))
        assertEquals("played: just the length", "The Spare Screw | 1:00:00 | 1.2 GB", PodcastFiles.line("The Spare Screw", -1, 3600, 1_288_490_189))
        assertEquals("length unknown", "The Spare Screw | 820 KB", PodcastFiles.line("The Spare Screw", 0, 0, 839_680))
        assertEquals("Pilot | from 12:05 | 9.4 MB", PodcastFiles.line("Pilot", 725, 0, 9_856_000))
    }

    @Test fun `the row you were on stays the row you're on`() {
        assertEquals("a finished download moves down a row, and you with it", 1, PodcastFiles.row(listOf("b", "a", "c"), "a", 0))
        assertEquals("deleted: the next one takes its place", 1, PodcastFiles.row(listOf("a", "c"), "b", 1))
        assertEquals("the last one deleted: up to the one before", 1, PodcastFiles.row(listOf("a", "b"), "c", 2))
        assertEquals("just opened", 2, PodcastFiles.row(listOf("a", "b", "c"), null, 2)); assertEquals(0, PodcastFiles.row(emptyList(), "a", 3))
    }

    @Test fun `B leads back to where the episode was started`() {
        val main = listOf(Scr.Menu, Scr.PodMain)
        assertEquals(Scr.PodDownloads, afterEpisode(main + Scr.PodDownloads + Scr.PodPlaying, "1"))
        assertEquals(Scr.PodEpisodes("1"), afterEpisode(main + Scr.PodEpisodes("1") + Scr.PodPlaying, "1"))
        assertEquals("from Continue Listening, as in NX Redux", Scr.PodEpisodes("1"), afterEpisode(main + Scr.PodPlaying, "1"))
        assertEquals("no podcast page to go to", Scr.PodDownloads, afterEpisode(listOf(Scr.Menu, Scr.PodPlaying), PodcastFiles.list(listOf(file("Old Name", "Pilot.mp3")), emptyList()) { emptyList() }[0].feed.id))
    }
}
