package com.nxextras.music.boombrick

import android.os.SystemClock
import com.nxextras.core.Net
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Answers that take a while: covers, lyrics, lists of stations. [get] gives what's known, so a page can ask every time it
 * draws. Where there's no answer yet, or the last one is too old, [work] looks for it with [find] and [changed] is called when
 * that's over. [lasts] says how many milliseconds an answer is good for; it gets null when [find] failed. The [keep] things
 * asked for last are remembered. All of it belongs to the thread that [back] leads to, apart from [find].
 */
class Known<K : Any, V : Any>(
    private val work: Executor, private val back: Executor, private val keep: Int, private val changed: () -> Unit,
    private val lasts: (V?) -> Long, private val now: () -> Long = SystemClock::elapsedRealtime, private val find: (K) -> V
) {
    private class Entry<V> { var value: V? = null; var failed = false; var busy = false; var until = Long.MIN_VALUE }
    private val all = object : LinkedHashMap<K, Entry<V>>(16, .75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<K, Entry<V>>) = size > keep
    }

    fun get(k: K): V? {
        val e = all.getOrPut(k) { Entry() }
        if (!e.busy && now() >= e.until) {
            e.busy = true
            work.execute {
                val r = runCatching { find(k) }         // a damaged picture can even run out of memory
                back.execute {
                    e.busy = false; e.failed = r.isFailure; r.onSuccess { e.value = it }
                    e.until = now() + lasts(r.getOrNull())
                    changed()
                }
            }
        }
        return e.value
    }

    /** The last search ended without an answer, and there's no new one yet. */
    fun failed(k: K): Boolean = all[k]?.failed == true
    /** Everything that failed is looked for again as soon as somebody asks. */
    fun retry() = all.values.forEach { if (it.failed) { it.failed = false; it.until = Long.MIN_VALUE } }
    fun clear() = all.clear()
}

/** For an answer that never gets old. */
const val ALWAYS = Long.MAX_VALUE / 4

/** Does the newest job first, because what was asked for last is what's on the screen. */
fun newestFirst(threads: Int): Executor = ThreadPoolExecutor(threads, threads, 10, TimeUnit.SECONDS,
    object : LinkedBlockingDeque<Runnable>() { override fun offer(e: Runnable) = offerFirst(e) },
    { r -> Thread(r, "boombrick").apply { priority = 3 } }).apply { allowCoreThreadTimeOut(true) }

/** Does one job after another, in the order they came. */
fun inOrder(): Executor = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, LinkedBlockingDeque(), { r -> Thread(r, "boombrick files").apply { priority = 3 } }).apply { allowCoreThreadTimeOut(true) }

/** Who's asking. MusicBrainz and LRCLIB want a place to write to if an app misbehaves. */
private const val HELLO = "NXExtras/1.1 (https://github.com/triplepoint-one/nxredux-mobile-extras)"

/** What's at [url], or null when there's nothing. Throws when it can't be had right now. */
internal fun fetch(url: String, most: Int = 4 shl 20): ByteArray? {
    val r = Net.get(url, HELLO, most)
    if (r.code == 429 || r.code == 503) throw Busy()
    return if (r.code == 404) null else if (r.code in 200..299) r.body else throw IOException("HTTP ${r.code}")
}
/** The server has too much to do right now. */
class Busy : IOException("busy")
internal fun JSONObject.text(k: String): String = if (isNull(k)) "" else optString(k)
internal fun JSONArray?.all(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }
