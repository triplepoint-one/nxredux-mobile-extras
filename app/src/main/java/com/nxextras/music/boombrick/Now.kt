package com.nxextras.music.boombrick

import com.nxextras.music.Repeat
import com.nxextras.music.Station
import com.nxextras.music.Track

/* What plays, the way the pages show it, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/player/player.go, State, and internal/radio/icy.go. */

/** A moment of the player. With neither [song] nor [station] nothing is queued. */
class Now(
    val song: Track? = null, val station: Station? = null,
    /** What the station says it plays. */
    val says: String = "",
    val playing: Boolean = false, val ms: Long = 0, val length: Long = 0,
    val shuffled: Boolean = false, val repeat: Repeat = Repeat.OFF,
    /** The sample rate of the file, and the bitrate of a stream, 0 while they aren't known. */
    val rate: Int = 0, val kbps: Int = 0,
    val opening: Boolean = false, val stalled: Boolean = false,
) {
    val live: Boolean get() = station != null
    val any: Boolean get() = song != null || station != null
    /** A station's song stands over its name and country. While there is none, its name stands over its country. */
    val title: String get() = if (station == null) song?.title.orEmpty() else says.ifEmpty { station.name }
    val artist: String get() = when {
        station == null -> song?.artist.orEmpty()
        says.isEmpty() -> station.country
        else -> listOf(station.name, station.country).filter { it.isNotEmpty() }.joinToString(" · ")
    }
    val album: String get() = song?.album.orEmpty()

    /** "FLAC · 44.1 kHz", "320 kbps" for a file that left something out, "MP3 · 128 kbps" for a station. */
    val format: String get() {
        if (station != null) {
            val (codec, usual) = station.codec(); val k = if (kbps > 0) kbps else usual
            return listOf(codec, if (k > 0) "$k kbps" else "").filter { it.isNotEmpty() }.joinToString(" · ")
        }
        val s = song ?: return ""
        return if (s.format in LOSSY && s.kbps > 0) "${s.kbps} kbps" else if (rate == 0) s.format else "${s.format} · ${(rate / 1000.0).toString().removeSuffix(".0")} kHz"
    }

    val art: Art get() = when {
        station != null -> artOf(station)
        song != null -> Art(song.album, CoverOf.of(song))
        else -> Art("")
    }

    /** The same moment with another place in the song: where a held button has got to. */
    fun at(ms: Long) = if (ms == this.ms) this else Now(song, station, says, playing, ms, length, shuffled, repeat, rate, kbps, opening, stalled)

    private companion object { val LOSSY = setOf("MP3", "OGG", "OPUS", "M4A", "AAC", "WMA") }
}

/** A station's song from what its stream sends. Nothing when there is no letter in it, or only the station's name. */
fun songOf(sent: String?, station: String): String {
    val s = sent.orEmpty().trim()
    return if (s.none { it.isLetterOrDigit() } || s.equals(station.trim(), true)) "" else s
}
