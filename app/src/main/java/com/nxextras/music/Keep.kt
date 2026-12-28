package com.nxextras.music

import android.content.Context
import android.content.SharedPreferences

/* What's kept for the next time, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/resume/resume.go. */

/** The queue as it was left. [order] is null when it plays as it stands, and [added] are the places of the songs that were put in between. */
class Kept(val ids: List<Long>, val at: Int, val ms: Long, val order: List<Int>?, val repeat: Repeat, val added: List<Int>) {
    /** The same without the songs that have gone since. When the one that was on is gone, the next one starts. */
    fun among(there: (Long) -> Boolean): Kept? {
        val stay = ids.indices.filter { there(ids[it]) }.ifEmpty { return null }
        val new = stay.withIndex().associate { (n, old) -> old to n }
        return Kept(stay.map { ids[it] }, stay.count { it < at }.coerceAtMost(stay.lastIndex), if (at in new) ms else 0, order?.mapNotNull { new[it] }, repeat, added.mapNotNull { new[it] })
    }
}

/**
 * Remembers the queue and the place in it, and how far you got in each album. The [queue] is only written when it has
 * changed; the [place] changes all the time and has a small file of its own.
 */
class Keep(private val queue: SharedPreferences, private val place: SharedPreferences, private val clock: () -> Long) {
    constructor(ctx: Context) : this(ctx.getSharedPreferences("music", Context.MODE_PRIVATE), ctx.getSharedPreferences("place", Context.MODE_PRIVATE), System::currentTimeMillis)

    fun save(r: Reel<*>) {
        if (r.count == 0 || r.id(r.at) == 0L) return
        val ids = List(r.count) { r.id(it) }.joinToString(",")
        val order = if (r.shuffled) r.order.joinToString(",") else ""
        val added = (0 until r.count).filter(r::added).joinToString(",")
        if (ids != queue.getString("queue", null) || order != queue.getString("order", "") || added != queue.getString("added", "") || r.repeat.name != queue.getString("repeat", Repeat.OFF.name))
            queue.edit().putString("queue", ids).putString("order", order).putString("added", added).putString("repeat", r.repeat.name).apply()
        val e = place.edit().putInt("index", r.at).putLong("pos", r.ms)
        part(r)?.let { e.putString("albums", AlbumPlace.write(AlbumPlace.put(all(), it))) }
        e.apply()
    }

    /** How far you are in the album that plays, or null when the queue doesn't hold it in one piece. */
    private fun part(r: Reel<*>): AlbumPlace? {
        val key = r.album(r.at)
        val song = if (r.length > 0) r.ms.toDouble() / r.length else 0.0
        val part = AlbumPlace.of(List(r.count) { r.album(it) }, r.order.toList(), r.order.indexOf(r.at), song, r::added) ?: return null
        return AlbumPlace(key.artist, key.album, r.id(r.at), r.ms, part, clock())
    }

    fun read(): Kept? {
        fun numbers(k: String) = queue.getString(k, null).orEmpty().split(',').mapNotNull { it.toLongOrNull() }
        val ids = numbers("queue").ifEmpty { return null }
        val from = if (place.contains("index")) place else queue       // up to 1.0.1 both were in one file
        val order = numbers("order").map { it.toInt() }
        return Kept(ids, from.getInt("index", 0).coerceIn(ids.indices), from.getLong("pos", 0), order.takeIf { it.sorted() == ids.indices.toList() },
            Repeat.entries.firstOrNull { it.name == queue.getString("repeat", null) } ?: Repeat.OFF, numbers("added").map { it.toInt() }.filter { it in ids.indices })
    }

    private fun all() = AlbumPlace.read(place.getString("albums", "").orEmpty())

    /** Tells [f] on the screen's thread when there's another place in an album. Hold on to what comes back, Android doesn't. */
    fun watch(f: () -> Unit): SharedPreferences.OnSharedPreferenceChangeListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k == "albums") f() }.also(place::registerOnSharedPreferenceChangeListener)
    fun unwatch(l: SharedPreferences.OnSharedPreferenceChangeListener) = place.unregisterOnSharedPreferenceChangeListener(l)

    /** The albums you're part-way through, the latest first. */
    fun albums(): List<AlbumPlace> = AlbumPlace.unfinished(all())

    fun forget() {
        queue.edit().remove("queue").remove("order").remove("added").remove("repeat").remove("index").remove("pos").remove("source").apply()
        place.edit().remove("index").remove("pos").apply()
    }
}
