package com.nxextras.music.boombrick

import com.nxextras.music.Library
import com.nxextras.music.Lrc
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.concurrent.Executor
import kotlin.math.abs

/* Finding lyrics, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/lyrics/service.go, local.go and lrclib.go. */

/** What finding a song's lyrics needs. [ms] is 0 when nobody knows how long it is. */
data class Song(val path: String, val title: String, val artist: String, val album: String, val ms: Long)
/** What a song's lyrics are looked for with. [length] is what the player says, for a song that doesn't say it itself. */
fun com.nxextras.music.Track.toFind(length: Long) = Song(path, title, artist, album, if (durationMs > 0) durationMs else length)

/** LRCLIB: its own match for a song, or else the best of a search. */
class Lrclib(private val one: (String) -> Record? = ::loadOne, private val many: (String) -> List<Record> = ::loadMany) {
    class Record(val title: String, val artist: String, val seconds: Double, quiet: Boolean, plain: String, val synced: String) {
        val text = synced.ifEmpty { plain.ifEmpty { if (quiet) QUIET else "" } }
    }

    /** The lyrics, with times if there are any, [QUIET] for a song without words, or "" when it isn't known. */
    fun find(s: Song): String {
        val who = "track_name=" + enc(s.title) + "&artist_name=" + enc(s.artist)
        if (s.ms > 0) one(BASE + "get?" + who + "&album_name=" + enc(s.album) + "&duration=" + (s.ms + 500) / 1000)?.let { if (it.text.isNotEmpty()) return it.text }
        val fits = many(BASE + "search?" + who).filter { r ->
            val title = same(r.title, s.title); val artist = same(r.artist, s.artist)
            // The search is generous: the length tells a song from a remix, and one of the names from any other song that's as long.
            r.text.isNotEmpty() && if (s.ms > 0) abs(r.seconds - s.ms / 1000.0) <= 2 && (title || artist) else title && artist
        }
        return (fits.firstOrNull { it.synced.isNotEmpty() } ?: fits.firstOrNull())?.text.orEmpty()
    }

    companion object {
        const val QUIET = "instrumental"
        private const val BASE = "https://lrclib.net/api/"
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        private fun same(a: String, b: String) = a.trim().equals(b.trim(), true)
        private fun read(o: JSONObject) = Record(o.text("trackName"), o.text("artistName"), o.optDouble("duration", 0.0), o.optBoolean("instrumental"), o.text("plainLyrics"), o.text("syncedLyrics"))
        private fun loadOne(url: String) = fetch(url)?.let { read(JSONObject(String(it))) }
        private fun loadMany(url: String) = fetch(url)?.let { JSONArray(String(it)).all().map(::read) }.orEmpty()
    }
}

/**
 * Finds a song's lyrics: in its tags, in an .lrc file next to it, among those that came from the internet before, and then on
 * the internet, as long as [may] allows that. The first with times wins, otherwise the first there are.
 */
class LyricsFinder(private val dir: File, private val tags: (String) -> String?, private val online: () -> Boolean, private val may: () -> Boolean,
                   private val ask: (Song) -> String, work: Executor, back: Executor, changed: () -> Unit, private val clock: () -> Long = System::currentTimeMillis) {
    enum class State { LOOKING, FOUND, NONE, INSTRUMENTAL, OFFLINE, FAILED }
    /** [again]: there may be a better answer once the internet is back. */
    class Answer(val state: State, val lrc: Lrc? = null, val again: Boolean = false)

    private val known = Known<Song, Answer>(work, back, 256, changed, { if (it == null || it.again) 30_000 else ALWAYS }, clock, ::look)
    fun get(s: Song): Answer = known.get(s) ?: LOOKING
    fun clear() = known.clear()
    /** Throws away what came from the internet. */
    fun empty() { dir.listFiles()?.forEach { it.delete() } }
    fun size(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0

    private fun look(s: Song): Answer {
        var best: Lrc? = null
        fun take(text: String?): Boolean {
            val l = Lrc.parse(text ?: return false)
            if (l.synced || best == null && l.lines.isNotEmpty()) best = l
            return l.synced
        }
        fun end(st: State): Answer { val again = st == State.OFFLINE || st == State.FAILED; return best?.let { Answer(State.FOUND, it, again) } ?: Answer(st, null, again) }
        fun end(text: String): Answer = if (text == Lrclib.QUIET) end(State.INSTRUMENTAL) else { take(text); end(State.NONE) }

        if (take(tags(s.path)) || take(beside(s.path))) return end(State.NONE)
        val kept = File(dir, hash(s.path + "\n" + s.title + "\n" + s.artist))
        if (kept.exists() && (kept.length() > 0 || clock() - kept.lastModified() < WEEK)) return end(kept.readText())
        if (!may() || s.title.isBlank() || s.artist.isBlank() || s.artist == Library.UNKNOWN_ARTIST) return end(State.NONE)
        if (!online()) return end(State.OFFLINE)
        val text = try { ask(s) } catch (e: IOException) { return end(State.FAILED) }
        dir.mkdirs(); kept.writeText(text); kept.setLastModified(clock())
        return end(text)
    }

    companion object {
        private val LOOKING = Answer(State.LOOKING)
        private const val WEEK = 7 * 86_400_000L

        /** What the .lrc file next to a song says. */
        fun beside(path: String): String? {
            val dir = File(path).parentFile ?: return null
            val f = File(dir, named(path, dir.list()?.toList().orEmpty()) ?: return null)
            return if (f.length() > 512 shl 10) null else text(f.readBytes())
        }

        /** The .lrc file for a song among [names]. Memory cards don't care about big and small letters, so neither does this, but the same ones win. */
        fun named(path: String, names: List<String>): String? {
            val stem = path.substringAfterLast('/').substringBeforeLast('.')
            val fits = names.filter { it.substringAfterLast('.', "").equals("lrc", true) && it.substringBeforeLast('.').equals(stem, true) }
            return fits.firstOrNull { it.substringBeforeLast('.') == stem } ?: fits.firstOrNull()
        }

        /** Reads UTF-16 with its mark, UTF-8, or what Windows wrote before that. */
        fun text(b: ByteArray): String {
            if (b.size >= 2 && (b[0].toInt() == -1 && b[1].toInt() == -2 || b[0].toInt() == -2 && b[1].toInt() == -1)) return String(b, Charsets.UTF_16)
            return try { Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString() } catch (e: CharacterCodingException) { String(b, Charset.forName("windows-1252")) }
        }
    }
}

/** A name for a file that stands for [s]. */
internal fun hash(s: String): String = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
