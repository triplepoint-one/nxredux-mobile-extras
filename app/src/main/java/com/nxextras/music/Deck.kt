package com.nxextras.music

import kotlin.math.min

/* The queue, radio stations and the sleep timer working together, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/player/player.go and station.go. */

/** The player underneath, as far as [Deck] needs it. A place is a place in the queue the way it was put together. */
interface Reel<T> {
    val count: Int
    val version: Int                // another one whenever the queue or its order has changed
    val at: Int                     // the place of the song that's on
    val ms: Long
    val length: Long                // 0 while it isn't known
    val on: Boolean                 // it plays, or does as soon as it can
    val ended: Boolean              // the whole queue has played
    val flows: Boolean              // sound is coming out
    val down: Boolean               // a stream has ended, or couldn't be opened
    val shuffled: Boolean
    val order: IntArray             // the places one after another, as they play
    var repeat: Repeat
    fun id(i: Int): Long            // a song's in Android's library, 0 for everything else
    fun album(i: Int): AlbumKey
    fun live(i: Int): Boolean       // a radio station
    fun added(i: Int): Boolean      // put in later, between the songs that were chosen
    fun name(i: Int): String

    fun put(items: List<T>, start: Int, ms: Long)
    /** Puts songs in at a place, as [added] ones. */
    fun add(place: Int, items: List<T>)
    fun remove(i: Int)
    fun move(from: Int, to: Int)
    /** Null: as the queue stands. */
    fun order(o: IntArray?)
    /** Moves to a song. Whether it plays stays as it is, and with [load] false nothing is opened yet. */
    fun go(i: Int, ms: Long, load: Boolean = true)
    fun play()
    fun pause()
    /** Pauses and lets go of the stream. */
    fun close()
    fun volume(v: Float)
    fun holdAtEnd(on: Boolean)
}

enum class Repeat { OFF, ALL, ONE }

/** What the buttons of the Boombrick style do to the queue. [say] gets what the listener should hear about. */
class Deck<T>(private val reel: Reel<T>, private val now: () -> Long, online: () -> Boolean, private val say: (String) -> Unit) : SleepDeck {
    val sleep = SleepTimer(this, now)
    private val redial = Redial(now, online)
    private var watching = false    // a station plays, and its stream is looked after
    private var connectAt = 0L      // when to connect to the station that was skipped to; 0 when there is none

    /** A station was asked to play and hasn't yet. */
    val opening: Boolean get() = connectAt > 0 || redial.opening
    val stalled: Boolean get() = redial.stalled
    /** The place in the play order of the song that's on, or -1. */
    val pos: Int get() = reel.order.indexOf(reel.at)
    val oneAlbum: Boolean get() = Levelling.wholeAlbum(List(reel.count) { reel.album(it) }, reel.shuffled)

    override val playing: Boolean get() = reel.count > 0 && (connectAt > 0 || reel.on && (live || !reel.ended))
    override val live: Boolean get() = reel.at < reel.count && reel.live(reel.at)
    override val leftMs: Long get() = if (reel.length > 0) reel.length - reel.ms else Long.MAX_VALUE
    /** Songs that were put in between don't end an album, and a single one of them belongs to the album around it. */
    override val lastOfAlbum: Boolean get() {
        val p = pos; val o = reel.order
        if (p < 0 || reel.repeat == Repeat.ONE) return true
        fun album(i: Int) = reel.album(o[i])
        val own = !reel.added(o[p]) || listOf(p - 1, p + 1).any { it in o.indices && album(it) == album(p) }
        val me = album(if (own) p else (p downTo 0).firstOrNull { !reel.added(o[it]) } ?: p)
        val next = (p + 1 until o.size).firstOrNull { !reel.added(o[it]) || album(it) == me } ?: return true
        return me.album.isEmpty() || album(next) != me
    }
    override fun volume(v: Float) = reel.volume(v)
    override fun pause() = reel.pause()
    override fun holdAtEnd(on: Boolean) = reel.holdAtEnd(on)
    override fun cueNext() { val p = following(); if (p >= 0) reel.go(reel.order[p], 0) }

    fun play(items: List<T>, start: Int, ms: Long = 0) {
        if (items.isEmpty()) return
        sleep.act()
        val first = start.coerceIn(items.indices)
        reel.put(items, first, if (ms > 0) ms else 0)
        if (reel.shuffled) reel.order(PlayOrder.shuffled(items.size, first))
        started()
    }

    /**
     * Songs to play next, behind those that were added before and are still waiting. Boombrick puts them at the end of the
     * queue. Nothing starts to play; after a queue that has played, the first new one waits for the button.
     */
    fun enqueue(items: List<T>) {
        if (items.isEmpty()) return
        val before = reel.order; val done = reel.ended && !live
        var at = pos + 1
        while (at < before.size && reel.added(before[at])) at++
        val place = if (at == 0) 0 else before[at - 1] + 1
        reel.add(place, items)
        if (reel.shuffled) reel.order(PlayOrder.insert(before, at, place, items.size))
        if (done) { reel.pause(); reel.go(place, 0) }
    }

    fun toggle() {
        if (sleep.act()) { reel.play(); return }
        if (reel.count == 0) return
        when {
            live -> if (playing) hush() else go(reel.at)
            reel.ended -> go(reel.at)
            reel.on -> reel.pause()
            else -> reel.play()
        }
    }

    fun next() {
        sleep.act()
        val p = pos
        when {
            reel.count == 0 -> {}
            p + 1 < reel.count -> skip(p + 1)
            reel.repeat == Repeat.ALL -> skip(0)
        }
    }

    /** Starts the song again, or goes back in its first three seconds. A station has no start to go back to. */
    fun prev() {
        sleep.act()
        if (reel.count == 0) return
        val p = pos
        skip(if (p > 0 && (live || reel.ended || reel.ms <= AGAIN)) p - 1 else p)
    }

    fun playIndex(i: Int) { if (i in 0 until reel.count) { sleep.act(); skip(i) } }

    fun seek(ms: Long) {
        if (live) return
        sleep.act()
        if (reel.count == 0 || reel.ended) return
        reel.go(reel.at, ms.coerceIn(0, if (reel.length > 0) reel.length else Long.MAX_VALUE))
    }

    fun shuffle(on: Boolean) {
        if (on == reel.shuffled) return
        reel.order(if (!on) null else if (reel.count == 0) IntArray(0) else PlayOrder.shuffled(reel.count, reel.at))
    }

    fun cycleRepeat() { reel.repeat = Repeat.entries[(reel.repeat.ordinal + 1) % 3] }

    /** Takes a song out, by its place in the play order. The one that's on stays. */
    fun remove(i: Int) { if (i in 0 until reel.count && i != pos) reel.remove(reel.order[i]) }

    /** Moves a song that's still to come, by its place in the play order. */
    fun move(from: Int, to: Int) {
        val to0 = PlayOrder.move(reel.order, pos, from, to)
        if (from == to || to0.contentEquals(reel.order)) return
        if (reel.shuffled) reel.order(to0) else reel.move(from, to)
    }

    /** The place of the song that follows, or -1. */
    fun upcoming(): Int = following().let { if (it < 0) -1 else reel.order[it] }

    /** To be asked again after as many milliseconds as it says. */
    fun tick(): Long {
        val wait = sleep.tick()
        if (connectAt > 0) {
            val left = connectAt - now()
            if (left > 0) return min(wait, left)
            go(reel.at)
        } else if (watching) {
            if (!live) { watching = false; redial.stopped(); return wait }
            if (!reel.on) hush()        // paused by somebody else, a headphone's button for one
            else when (redial.tick(reel.flows, reel.down)) {
                Redial.Do.CONNECT -> reel.go(reel.at, 0)
                Redial.Do.FAILED -> { hush(); say("Couldn’t play ${reel.name(reel.at)}") }
                Redial.Do.LOST -> { hush(); say("Lost ${reel.name(reel.at)}") }
                Redial.Do.NOTHING -> {}
            }
        } else return wait
        return min(wait, 500)
    }

    /** Looks after a station that somebody else started: a headphone's button, or a queue that ran on into it. */
    fun adopt() { if (live && reel.on && !watching && connectAt == 0L) started() }

    /** The place in the play order that follows, or -1. */
    private fun following(): Int {
        val p = pos
        return when {
            p < 0 -> -1
            reel.repeat == Repeat.ONE -> p
            p + 1 < reel.count -> p + 1
            reel.repeat == Repeat.ALL -> 0
            else -> -1
        }
    }

    /** To another place in the play order. Whoever skips through stations is connected to the one they stop on. */
    private fun skip(p: Int) {
        val i = reel.order[p]
        if (!reel.live(i)) { go(i); return }
        reel.go(i, 0, load = false)
        started()
        connectAt = now() + SETTLE
    }

    private fun go(i: Int) { reel.go(i, 0); started() }

    private fun started() {
        connectAt = 0
        reel.play()
        watching = live
        if (live) { redial.started(); if (sleep.stationStarted()) say("Sleep timer off") } else redial.stopped()
        // A station's stream that ends mustn't run on into the next one.
        if (!sleep.mode.atEnd) reel.holdAtEnd(live)
    }

    private fun hush() { connectAt = 0; watching = false; redial.stopped(); reel.close() }

    private companion object { const val AGAIN = 3000L; const val SETTLE = 500L }
}
