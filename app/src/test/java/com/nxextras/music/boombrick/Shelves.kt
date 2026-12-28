package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.music.Shelf
import com.nxextras.music.Station
import com.nxextras.music.Track

/** Invented music for the tests, and somebody who writes down what the pages ask for. */
object Shelves {
    private fun song(artist: String, album: String, no: Int, title: String, year: Int, ms: Long, genre: String = "", added: Long = 0): Track {
        val path = "/storage/ABCD/Music/$artist/$album/$no.flac"
        return Track(path.hashCode().toLong(), path, title, artist, album, 1, "", no, 1, year, ms, 1, "", 0, genre, added)
    }
    val copper = listOf("Rust", "Ember", "Tin Roof", "Low Tide").mapIndexed { i, t -> song("Odalys", "Copper Season", i + 1, t, 2019, 200_000, if (t == "Ember") "Rock;Folk" else "", 3) }
    val north = song("Odalys", "Northbound", 1, "Halfway", 2016, 260_000, "Rock", 1)
    val after = song("Kenji Arata", "Afterhours", 1, "Blue Kiosk", 0, 200_000, "Jazz;Rock", 2)
    val aa = song("Aaron", "Aardvark", 1, "Aa", 2001, 100_000, "Ambient", 9)
    val all = copper + north + after
    val shelf = Shelf(all)
    val untagged = Shelf(all.map { it.copy(genre = "") })
    val empty = Shelf(emptyList())
}

class Asked : Host {
    val done = ArrayList<String>()
    val pages = ArrayList<Page>()
    override var playing = 0L
    override var tuned = ""
    private fun List<Track>.names() = joinToString(",") { it.title }
    override fun play(songs: List<Track>, at: Int, ms: Long) { done += "play ${songs.names()} from $at" + if (ms > 0) " at $ms" else "" }
    override fun shuffle(songs: List<Track>) { done += "shuffle ${songs.names()}" }
    override fun enqueue(songs: List<Track>) { done += "queue ${songs.names()}" }
    override fun listen(stations: List<Station>, at: Int) { done += "listen ${stations[at].name} of ${stations.size}" }
    override fun rescan() { done += "rescan" }
    override fun push(p: Page) { pages += p }
    val last get() = done.last()
}

fun Page.press(vararg p: Pad, now: Long = 0): Boolean = p.map { onPad(PadEvent(it, true, false, 0), now) }.last()
fun Page.hold(p: Pad, now: Long = 0): Boolean = onPad(PadEvent(p, true, true, 500), now)
fun Page.release(p: Pad, now: Long = 0): Boolean = onPad(PadEvent(p, false, false, 0), now)
