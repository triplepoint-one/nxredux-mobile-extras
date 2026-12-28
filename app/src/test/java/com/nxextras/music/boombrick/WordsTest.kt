package com.nxextras.music.boombrick

import org.junit.Assert.assertEquals
import org.junit.Test

/** Times, counts and sizes as the pages write them (internal/screens/tracks_test.go, storage_test.go). */
class WordsTest {
    @Test fun `times and counts`() {
        for ((ms, want) in listOf(0L to "0:00", 222_900L to "3:42", 59_999L to "0:59", 4_325_000L to "72:05", -5L to "0:00")) assertEquals(want, clock(ms))
        assertEquals("1 song", songsAndTime(1, 0)); assertEquals("12 songs · 46 min", songsAndTime(12, 46 * 60_000L + 20_000)); assertEquals("40 songs · 2 h 5 min", songsAndTime(40, 125 * 60_000L))
        assertEquals("a few seconds are a minute", "2 songs · 1 min", songsAndTime(2, 20_000L))
        for ((n, want) in listOf(7 to "7", 2431 to "2,431", 1_234_567 to "1,234,567")) assertEquals(want, count(n))
        assertEquals("1 album", many(1, "album")); assertEquals("2,431 albums", many(2431, "album"))
    }
    @Test fun `sizes`() {
        for ((b, want) in listOf(0L to "0 KB", 512L to "1 KB", 9_856_000L to "9.4 MB", 59_500L * 1024 * 1024 * 1024 / 1000 to "59.5 GB")) assertEquals(want, size(b))
    }
}
