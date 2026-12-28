package com.nxextras.music.boombrick

import com.nxextras.music.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Radio Browser's lists (internal/radio/client_test.go) and the file with your stations. */
class StationsTest {
    private val asked = ArrayList<String>()
    private val s = Stations({ it.run() }, { it.run() }, {}, { 0L }, { asked += it; emptyList() }, { asked += it; emptyList() })
    @Test fun `a list lasts ten minutes, a failure 30 seconds`() {
        var t = 0L; var n = 0; var ok = false
        val s = Stations({ it.run() }, { it.run() }, {}, { t }, { n++; if (ok) emptyList() else error("no") }, { emptyList() })
        s.list("a"); assertTrue(s.failed("a")); t = 29_999; s.list("a"); assertEquals(1, n); s.retry(); ok = true; assertEquals(emptyList<Station>(), s.list("a")); assertEquals(2, n)
        t += 599_999; s.list("a"); assertEquals(2, n); t++; s.list("a"); assertEquals(3, n); ok = false; t += 600_000; s.list("a"); t += 30_000; s.list("a"); assertEquals(5, n)
    }
    private fun station(vararg f: Pair<String, String>) = Stations.read(mapOf(*f).let { m -> { k: String -> m[k].orEmpty() } })

    @Test fun `what is asked`() {
        for (q in listOf(Stations.TOP, Stations.country("IN"), Stations.genre("drum and bass"), Stations.search(" Radio 1 & 2 "))) s.list(q); s.counts(Stations.COUNTRIES); s.counts(Stations.GENRES)
        assertEquals(listOf("stations/search?limit=100", "stations/search?countrycode=IN&limit=300", "stations/search?tag=drum+and+bass&tagExact=true&limit=300", "stations/search?name=Radio+1+%26+2&limit=100",
            "countries?order=stationcount", "tags?order=stationcount&limit=200").map { "https://all.api.radio-browser.info/json/" + it + (if ("order" in it) "" else "&order=clickcount") + "&reverse=true&hidebroken=true" }, asked)
    }
    @Test fun `a station as Radio Browser tells it`() {
        val st = station("stationuuid" to "u1", "name" to " Radio | One ", "url" to "http://a/listen.m3u", "url_resolved" to "http://a/live ", "favicon" to "http://a/logo.png", "country" to "India", "codec" to "mp3", "bitrate" to "128", "tags" to "news, hindi,talk,")!!
        assertEquals(Station("Radio / One", "http://a/live", "news, hindi, talk", "MP3 · 128kbps", "India", "http://a/logo.png", "u1"), st)
        assertEquals("India · MP3 128 kbps · news, hindi", st.about())
        assertEquals("http://a/x", station("name" to "x", "url" to "http://a/x")!!.url); assertNull(station("name" to "x")); assertNull(station("url_resolved" to "http://a"))
    }
    @Test fun `only what's known is told about it`() {
        assertEquals("", Station("x", "u").about()); assertEquals("AAC+", station("name" to "x", "url" to "u", "codec" to "AAC+", "bitrate" to "0")!!.about())
        assertEquals("64 kbps", station("name" to "x", "url" to "u", "codec" to "UNKNOWN", "bitrate" to "64")!!.about())
        assertEquals("a slogan from NX Redux's file isn't a format", "News", Station("x", "u", "News", "Around the clock").about())
    }
    @Test fun `the file with your stations keeps its old shape`() {
        assertEquals(Station("BBC", "http://b", "News", "World"), Station.read("BBC|http://b|News|World\r")); assertEquals(Station("BBC", "http://b"), Station.read("BBC|http://b")); assertNull(Station.read("BBC")); assertNull(Station.read("|http://b"))
        assertEquals("BBC|http://b|News|World", Station("BBC", "http://b", "News", "World").line())
        val st = Station("BBC", "http://b", "News", "MP3 · 128kbps", "India", "http://l?a=1|2", "u1"); assertEquals("a line can't hold every address", st.copy(logo = ""), Station.read(st.line()))
        val ok = st.copy(logo = "http://l"); assertEquals("BBC|http://b|News|MP3 · 128kbps|India|http://l|u1", ok.line()); assertEquals(ok, Station.read(ok.line()))
        assertEquals("", Station.read("x|u|unknown|")!!.genre); assertTrue(Station.read("x| u ")!!.url == "u")
    }
}
