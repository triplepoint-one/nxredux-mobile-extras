package com.nxextras.music

import kotlin.random.Random

/* The queue's order and the albums you're part-way through, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/player/player.go, internal/resume. */

/** The order the queue plays in: places in the queue, one after another. */
object PlayOrder {
    /** Every song once, in a random order, with [first] at the front. */
    fun shuffled(n: Int, first: Int, random: Random = Random): IntArray =
        intArrayOf(first) + (0 until n).filter { it != first }.shuffled(random)

    /** The order after [n] songs were put into the queue at [place]. They play from [at] on. */
    fun insert(order: IntArray, at: Int, place: Int, n: Int): IntArray =
        order.map { if (it < place) it else it + n }.toMutableList().apply { addAll(at, (place until place + n).toList()) }.toIntArray()

    /** One song moved to another place. Only what comes after [pos], the song that plays, can move. */
    fun move(order: IntArray, pos: Int, from: Int, to: Int): IntArray {
        if (from <= pos || to <= pos || from >= order.size || to >= order.size) return order
        return order.toMutableList().apply { add(to, removeAt(from)) }.toIntArray()
    }
}

/** Where you left an album: the song and the place in it, how much of the album that is, and when. */
data class AlbumPlace(val artist: String, val album: String, val track: Long, val ms: Long, val part: Double, val at: Long) {
    companion object {
        private const val DONE = .98
        private const val KEEP = 60

        /**
         * How much of its album has played, from 0 to 1, going by the songs before this one in the order they play.
         * Null when the queue doesn't hold the album in one piece: a song out of a list says nothing about its album.
         * Songs that were [added] in between don't split it.
         */
        fun of(queue: List<AlbumKey>, order: List<Int>, pos: Int, part: Double, added: (Int) -> Boolean): Double? {
            val me = queue[order[pos]]
            if (me.album.isEmpty()) return null
            val rest = queue.filterIndexed { i, k -> k == me || !added(i) }
            val n = rest.count { it == me }
            if (n < 2 || rest.lastIndexOf(me) - rest.indexOf(me) + 1 != n) return null
            return (order.take(pos).count { queue[it] == me } + part.coerceIn(0.0, 1.0)) / n
        }

        /** Not finished yet, the latest first. */
        fun unfinished(l: List<AlbumPlace>): List<AlbumPlace> = l.filter { it.part < DONE }.sortedByDescending { it.at }

        fun put(l: List<AlbumPlace>, p: AlbumPlace): List<AlbumPlace> =
            (l.filterNot { it.artist == p.artist && it.album == p.album } + p).sortedByDescending { it.at }.take(KEEP)

        fun write(l: List<AlbumPlace>): String = l.joinToString("\n") { p ->
            listOf(p.artist.flat(), p.album.flat(), p.track, p.ms, p.part, p.at).joinToString("\t") }

        fun read(s: String): List<AlbumPlace> = s.lines().mapNotNull { line ->
            val f = line.split('\t')
            if (f.size != 6) null else AlbumPlace(f[0], f[1], f[2].toLongOrNull() ?: return@mapNotNull null, f[3].toLongOrNull() ?: return@mapNotNull null,
                f[4].toDoubleOrNull() ?: return@mapNotNull null, f[5].toLongOrNull() ?: return@mapNotNull null)
        }

        private fun String.flat() = replace('\t', ' ').replace('\n', ' ')
    }
}
