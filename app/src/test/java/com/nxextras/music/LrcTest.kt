package com.nxextras.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lyrics files, with the cases of Boombrick's own tests (internal/lyrics/lrc_test.go). */
class LrcTest {
    private fun starts(l: Lrc) = l.lines.map { it.start }
    private fun texts(l: Lrc) = l.lines.map { it.text }
    private fun word(ms: Long, s: String) = Lrc.Word(ms, s)

    @Test fun `every way of writing a time`() {
        val l = Lrc.parse("[00:12.00]Line one\n[00:15.50]Line two\n[1:02.5]Tenths\n[01:02.123]Millis\n[01:03]Whole\n[01:04:25]Colon")
        assertTrue(l.synced)
        assertEquals(listOf(12000L, 15500, 62123, 62500, 63000, 64250), starts(l))
        assertEquals("Line one", l.lines[0].text)
    }

    @Test fun `several times repeat a line`() {
        val l = Lrc.parse("[00:10.00][00:30.00]Chorus\n[00:20.00]Verse")
        assertEquals(listOf("Chorus", "Verse", "Chorus"), texts(l))
        assertEquals(listOf(10000L, 20000, 30000), starts(l))
    }

    @Test fun `an offset moves every line and other tags are no lines`() {
        val l = Lrc.parse("[ar:Odalys]\n[ti:Rust]\n[offset:+500]\n[00:10.00]A\n[00:00.20]B")
        assertEquals(listOf(0L, 9500), starts(l)); assertEquals(listOf("B", "A"), texts(l))
        assertEquals(listOf(10500L), starts(Lrc.parse("[offset:-500]\n[00:10.00]A")))
    }

    @Test fun `words with times of their own`() {
        val l = Lrc.parse("[00:10.00]<00:10.00>Hello <00:10.50>world<00:11.00>").lines[0]
        assertEquals("Hello world", l.text)
        assertEquals(listOf(word(10000, "Hello "), word(10500, "world"), word(11000, "")), l.words)
        assertEquals("text before the first mark is a word too", listOf(word(10000, "Hello "), word(10500, "world"), word(11000, "")),
            Lrc.parse("[00:10.00]Hello <00:10.50>world<00:11.00>").lines[0].words)
        assertEquals("out of order", listOf(word(10000, "Hello"), word(10500, "world")),
            Lrc.parse("[00:10.00]<00:10.50>world<00:10.00>Hello ").lines[0].words)
        val t = Lrc.parse("[00:10.00]<00:10.00> Hello <00:10.50>world <00:11.00>").lines[0]
        assertEquals("Hello world", t.text); assertEquals(11, t.words!!.sumOf { it.text.length })
    }

    @Test fun `text without times is plain`() {
        val l = Lrc.parse("\uFEFF\r\n\r\nFirst\r\n\r\nSecond  \r\n\r\n")
        assertFalse(l.synced); assertEquals(listOf("First", "", "Second"), texts(l))
        assertEquals(listOf(""), texts(Lrc.parse("[00:40.00]")))
        assertEquals(0, Lrc.parse("").lines.size)
    }

    @Test fun `one time on every line is no time`() {
        val l = Lrc.parse("[ti:Rust]\n[00:00.00]First\n[00:00.00]Second\n[00:00.00]\n[00:00.00]Third\n[00:00.00]")
        assertFalse(l.synced); assertEquals(listOf("First", "Second", "", "Third"), texts(l)); assertNull(l.lines[0].words)
        assertTrue(Lrc.parse("[00:10.00]Only").synced)
    }

    @Test fun `the line being sung and how much of it`() {
        val l = Lrc.parse("[00:10.00]Ten\n[00:14.00]Fourteen\n[01:00.00]Sixty\n[01:05.00]<01:05.00>Hello <01:05.50>world<01:06.00>")
        for ((at, line, sung) in listOf(Triple(5000L, -1, 0.0), Triple(10000L, 0, 0.0), Triple(12000L, 0, .5), Triple(19000L, 1, .5),
            Triple(30000L, 1, 1.0), Triple(65250L, 3, 3.0 / 11), Triple(65750L, 3, 8.5 / 11), Triple(66500L, 3, 1.0))) {
            val (i, s) = l.at(at)
            assertEquals("line at $at", line, i); assertEquals("sung at $at", sung, s, 1e-9)
        }
        assertEquals("the last line takes 5 s", .5, Lrc.parse("[00:10.00]Only").at(12500).second, 1e-9)
        assertEquals(-1, Lrc.parse("Plain").at(1000).first)
    }
}
