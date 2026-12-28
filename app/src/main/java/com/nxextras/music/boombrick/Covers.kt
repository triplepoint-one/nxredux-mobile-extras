package com.nxextras.music.boombrick

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.os.SystemClock
import com.nxextras.music.Library
import com.nxextras.music.Shelf
import com.nxextras.music.Track
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/* Covers, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/art. */

/** Whose picture: an album's, or the one at an address, as a station has it. */
data class CoverOf(val artist: String, val album: String, val url: String = "") {
    /** One of the album's songs, to look into. */
    var path = ""; private set

    companion object {
        fun album(a: Shelf.Album) = CoverOf(a.artist, a.title).also { it.path = a.songs[0].path }
        fun of(t: Track) = CoverOf(t.albumArtist.ifBlank { t.artist }, t.album).also { it.path = t.path }
        fun at(url: String) = if (url.isEmpty()) null else CoverOf("", "", url)
    }
}

/**
 * The covers, from the song itself, a picture in its folder, or the internet. Each is made small once and kept in Android's cache
 * folder together with its colour. Everything here is for the screen's thread; the work happens elsewhere, and [changed] says when there's something new.
 */
class Covers(private val ctx: Context, private val online: () -> Boolean, private val changed: () -> Unit) {
    /** Whether albums without a cover are looked up on the internet. */
    var search = true
    private class Kept(val there: Boolean, val accent: Accent)

    private val dir = File(ctx.cacheDir, "covers")
    private val main = ctx.mainExecutor
    private val local = newestFirst(2)
    private val beside = Known<CoverOf, Kept>(local, main, 5000, changed, { ALWAYS }) { look(it) }
    private val far = Known<CoverOf, Kept>(newestFirst(1), main, 1000, changed, { if (it == null) 120_000 else ALWAYS }) { lookUp(it) }
    private val linked = Known<CoverOf, Kept>(newestFirst(3), main, 1000, changed, { if (it != null) ALWAYS else if (online()) 30_000 else 3_000 }) { c ->
        val f = file(c)
        note(f)?.takeIf { f.exists() }?.kept() ?: keep(f, fetch(c.url, 2 shl 20) ?: throw IOException("no picture"), "", "")
    }
    private val pictures = Known<Pair<CoverOf, Int>, Picture>(local, main, 80, changed, { if (it == null) 60_000 else ALWAYS }) { (c, px) -> draw(c, px) }

    private fun kept(c: CoverOf): Kept? {
        if (c.url.isNotEmpty()) return linked.get(c)
        val k = beside.get(c) ?: return null
        return if (k.there || !search || !online() || c.artist.isEmpty() || c.artist == Library.UNKNOWN_ARTIST || c.album == Shelf.UNKNOWN_ALBUM) k else far.get(c) ?: k
    }

    /** The cover [px] dots wide, or as large as it is. Null while it's looked for, and when there is none. */
    fun get(c: CoverOf, px: Int): Picture? = if (kept(c)?.there == true) pictures.get(c to px) else null
    /** The same, small and blurred, to lie behind the lyrics. */
    fun blurred(c: CoverOf): Picture? = get(c, 0)
    /** The colour it gives the screen. Null while that isn't known. */
    fun accent(c: CoverOf): Accent? = kept(c)?.accent

    /** Lets go of the pictures while nobody looks. */
    fun rest() = pictures.clear()
    fun size(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0
    /** Deletes them. Not on the screen's thread, and [forget] comes after it. */
    fun empty() { dir.listFiles()?.forEach { it.delete() } }
    fun forget() { beside.clear(); far.clear(); linked.clear(); pictures.clear(); count() }

    private var album: String? = null; private var full = false; private var counted: Pair<Int, Int>? = null; private var round = 0
    /** What the search is up to. Null until the covers on the card are counted. */
    val hunt: Hunt? get() { if (round == 0) count(); return counted?.let { Hunt(album, full, it.first, it.second) } }
    private fun count() { val n = ++round; local.execute { val t = tally(); main.execute { if (n == round) { counted = t; changed() } } } }

    /* ----------------------------------------------------------------------------------- away from the screen's thread */

    /** What is written down next to a cover: what it was made from, how old that was, and its colour. */
    private class Note(val stamp: String, val source: String, val accent: Accent?) { fun kept() = Kept(source.isNotEmpty() || stamp.isEmpty(), accent ?: Accent.GOLD) }

    private fun file(c: CoverOf) = File(dir, hash(c.url.ifEmpty { c.artist + "\n" + c.album }))
    private fun note(f: File): Note? = try {
        val l = File(f.path + ".txt").readLines()
        Note(l[0], l[1], l[2].split(' ').takeIf { it.size == 2 }?.let { (h, c) -> Accent.of(h.toDouble(), c.toDouble()) })
    } catch (e: Exception) { null }

    private fun look(c: CoverOf): Kept {
        val f = file(c); val was = note(f)
        val dirs = listOf(File(c.path).parent.orEmpty(), Shelf.albumDir(c.path)).distinct()
        fun stamp(source: String) = (dirs + c.path + source).joinToString(" ") { if (it.isEmpty() || it == WEB) "0" else File(it).lastModified().toString() }
        if (was != null && was.stamp == stamp(was.source) && (was.source.isEmpty() || f.exists())) return was.kept()
        inside(c.path)?.let { b -> runCatching { keep(f, b, stamp(c.path), c.path) }.onSuccess { return it } }
        for (d in dirs) CoverSearch.beside(File(d).list()?.toList().orEmpty())?.let { File(d, it) }?.takeIf { it.length() < 32 shl 20 }?.let { p ->
            runCatching { keep(f, p.readBytes(), stamp(p.path), p.path) }.onSuccess { return it }
        }
        // One from the internet stays until there's a picture with the music.
        val web = was?.source == WEB && f.exists()
        if (!web) f.delete()
        write(f, stamp(if (web) WEB else ""), if (web) WEB else "", File(f.path + ".txt").takeIf { web }?.readLines()?.get(2).orEmpty())
        return note(f)?.kept() ?: Kept(false, Accent.GOLD)
    }

    private fun inside(path: String): ByteArray? = MediaMetadataRetriever().run {
        try { setDataSource(path); embeddedPicture } catch (e: Exception) { null } finally { release() }
    }

    private val finder = CoverSearch({ q -> CoverSearch.read(String(fetch("https://musicbrainz.org/ws/2/release-group/?query=" + URLEncoder.encode(q, "UTF-8") + "&fmt=json&limit=5")!!)) },
        { id -> fetch("https://coverartarchive.org/release-group/$id/front-500", 8 shl 20) }, SystemClock::elapsedRealtime, Thread::sleep) { b -> main.execute { full = b; changed() } }

    private fun lookUp(c: CoverOf): Kept {
        val f = file(c); val none = File(f.path + NONE)
        if (fresh(none)) return Kept(false, Accent.GOLD)
        main.execute { album = c.album; changed() }
        try {
            val b = finder.find(c.artist, c.album) ?: run { dir.mkdirs(); none.writeText(""); return Kept(false, Accent.GOLD) }
            return keep(f, b, note(f)?.stamp ?: "?", WEB)
        } finally { main.execute { album = null; count() } }
    }
    private fun fresh(none: File) = System.currentTimeMillis() - none.lastModified() < 30 * 86_400_000L
    /** For how many albums the internet had a cover, and for how many it had none. */
    private fun tally(): Pair<Int, Int> {
        val all = dir.listFiles().orEmpty().associateBy { it.name }
        return all.count { (n, _) -> "$n.txt" in all && note(all.getValue(n))?.source == WEB } to all.count { (n, f) -> n.endsWith(NONE) && n.removeSuffix(NONE) !in all && fresh(f) }
    }

    /** Makes a picture small, writes it down and says which colour it has. Throws when it isn't one. */
    private fun keep(f: File, b: ByteArray, stamp: String, source: String): Kept {
        val pic = square(ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(b))) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.setTargetSampleSize(max(1, min(info.size.width, info.size.height) / MOST))
        }, MOST)
        dir.mkdirs()
        val tmp = File.createTempFile("new", null, dir)
        tmp.outputStream().use { pic.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        tmp.renameTo(f)
        val s = square(pic, 48); val px = IntArray(s.width * s.height); s.getPixels(px, 0, s.width, 0, 0, s.width, s.height)
        write(f, stamp, source, Accent.main(px)?.let { (h, c) -> "$h $c" }.orEmpty())
        return Kept(true, note(f)?.accent ?: Accent.GOLD)
    }

    private fun write(f: File, stamp: String, source: String, colour: String) { dir.mkdirs(); File(f.path + ".txt").writeText("$stamp\n$source\n$colour\n") }

    private fun draw(c: CoverOf, px: Int): Picture {
        val b = BitmapFactory.decodeFile(file(c).path)
        // Android empties the cache folder when space gets tight. Then all is looked for again.
        if (b == null) { main.execute { beside.clear(); far.clear(); linked.clear() }; throw IOException("the cover is gone") }
        if (px > 0) return Picture(square(b, px), SystemClock.uptimeMillis())
        val s = square(b, 64); val n = s.width; val dots = IntArray(n * n); s.getPixels(dots, 0, n, 0, 0, n, n)
        return Picture(Bitmap.createBitmap(soften(dots, n), n, n, Bitmap.Config.ARGB_8888), SystemClock.uptimeMillis())
    }

    /** The middle of a picture, at most [px] wide. It gets smaller by halves, because Android would skip dots otherwise. */
    private fun square(b: Bitmap, px: Int): Bitmap {
        val s = min(b.width, b.height)
        var out = if (b.width == b.height) b else Bitmap.createBitmap(b, (b.width - s) / 2, (b.height - s) / 2, s, s)
        while (out.width > px) max(px, (out.width + 1) / 2).let { out = Bitmap.createScaledBitmap(out, it, it, true) }
        return out
    }

    private companion object { const val MOST = 512; const val WEB = "web"; const val NONE = ".none" }
}

/** Blurs a square picture of [n] by [n] dots by about a twentieth of 64 and makes it a fifth more colourful. */
internal fun soften(px: IntArray, n: Int): IntArray {
    val k = FloatArray(19) { exp(-(it - 9) * (it - 9) / 18f) }; val sum = k.sum()
    var from = FloatArray(n * n * 3) { (px[it / 3] shr (16 - 8 * (it % 3)) and 255).toFloat() }
    for (across in listOf(true, false)) from = FloatArray(from.size) { i ->
        val x = i / 3 % n; val y = i / 3 / n; val ch = i % 3; var v = 0f
        for (j in k.indices) v += k[j] * from[3 * (if (across) y * n + (x + j - 9).coerceIn(0, n - 1) else (y + j - 9).coerceIn(0, n - 1) * n + x) + ch]
        v / sum
    }
    return IntArray(n * n) { i ->
        val r = from[3 * i]; val g = from[3 * i + 1]; val b = from[3 * i + 2]; val grey = .213f * r + .715f * g + .072f * b
        fun more(v: Float) = (grey + 1.2f * (v - grey) + .5f).toInt().coerceIn(0, 255)
        255 shl 24 or (more(r) shl 16) or (more(g) shl 8) or more(b)
    }
}

/** What the search for missing covers is up to: the album it looks for, whether the server is busy, and for how many albums it found one or none. */
class Hunt(val album: String?, val busy: Boolean, val found: Int, val without: Int)
/** The same in one line. Null while nobody has counted yet. */
fun huntWords(h: Hunt?, online: Boolean): String {
    val found = if (h == null || h.found == 0) "" else "Found " + many(h.found, "cover")
    return when {
        !online -> "Waits for a connection"
        h == null -> IDLE
        h.album != null -> if (h.busy) "MusicBrainz is busy. It keeps trying" else "Looking for " + h.album
        h.busy -> if (found.isEmpty()) "MusicBrainz was busy. It tries again" else "$found. MusicBrainz was busy"
        found.isNotEmpty() -> if (h.without == 0) found else found + ", and none for " + many(h.without, "album")
        h.without > 0 -> "No cover for " + many(h.without, "album") + " so far"
        else -> IDLE
    }
}
private const val IDLE = "Looks for the albums on your screen"

/** Finds an album's cover on the internet: MusicBrainz knows which album it is, the Cover Art Archive has the picture. */
class CoverSearch(private val ask: (String) -> List<Group>, private val front: (String) -> ByteArray?, private val now: () -> Long, private val sleep: (Long) -> Unit, private val busy: (Boolean) -> Unit = {}) {
    /** An album as MusicBrainz lists it. [also]: it's a live album or a compilation as well. */
    class Group(val id: String, val score: Int, val title: String, val artist: String, val kind: String, val also: Boolean) {
        /** A single named like the album comes last, because its cover is rarely the album's. */
        val rank get() = when (kind) { "Album" -> if (also) 1 else 0; "EP" -> 2; "Single" -> 4; else -> 3 }
    }
    private var next = 0L
    private var full = false
    private fun full(b: Boolean) { if (b != full) { full = b; busy(b) } }

    /** Asks up to five times while the server is [Busy], and waits longer each time. */
    private fun <T> patiently(ask: () -> T): T {
        var wait = 2000L
        while (true) try { return ask().also { full(false) } } catch (e: Busy) { full(true); if (wait > 16_000) throw e; sleep(wait); wait *= 2 }
    }

    fun find(artist: String, album: String): ByteArray? {
        if (artist.isBlank() || album.isBlank()) return null
        fun quoted(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        val fits = patiently {
            // MusicBrainz allows one question a second.
            if (now() < next) sleep(next - now())
            next = now() + 1100
            ask("releasegroup:" + quoted(album) + " AND artist:" + quoted(artist))
        }.filter { it.score >= 90 && same(it.title, album, true) && same(it.artist, artist, false) }
            .sortedWith(compareBy<Group> { it.rank }.thenByDescending { it.score })
        // Two albums with the same name can't be told apart. Then no cover is better than the wrong one.
        if (fits.size > 1 && fits[0].rank == fits[1].rank && fits[0].score == fits[1].score) return null
        return fits.filter { it.rank == fits[0].rank }.take(3).firstNotNullOfOrNull { patiently { front(it.id) } }
    }

    companion object {
        fun read(json: String): List<Group> = JSONObject(json).getJSONArray("release-groups").all().map { g ->
            Group(g.text("id"), g.optInt("score"), g.text("title"), g.optJSONArray("artist-credit").all().joinToString("") { it.text("name") + it.text("joinphrase") },
                g.text("primary-type"), (g.optJSONArray("secondary-types")?.length() ?: 0) > 0)
        }

        private val EDITION = Regex("""\s*[(\[][^)\]]*[)\]]\s*$""")

        /** Compares names the way people do. A [title] may say which edition it is on one of the two sides: "Abbey Road (Remastered 2009)". */
        fun same(a: String, b: String, title: Boolean): Boolean {
            val x = bare(a); val y = bare(b)
            if (x.isEmpty() || y.isEmpty()) return a.isNotBlank() && a.trim().equals(b.trim(), true)
            if (x == y) return true
            val p = a.replace(EDITION, ""); val q = b.replace(EDITION, "")
            return title && (p != a) != (q != b) && bare(p).isNotEmpty() && bare(p) == bare(q)
        }

        /** Without accents, signs, spaces and a "The" at the start. */
        private fun bare(s: String): String {
            val plain = Normalizer.normalize(s, Normalizer.Form.NFKD).replace(Regex("""\p{Mn}+"""), "").lowercase().replace("&", " and ")
            val w = plain.split(Regex("""[^\p{L}\p{Nd}/]+""")).filter { it.isNotEmpty() }
            return (if (w.size > 1 && w[0] == "the") w.drop(1) else w).joinToString("").replace("/", "")
        }

        private val NAMES = listOf("cover", "folder", "front")
        /** The picture among a folder's files that is the album's cover. */
        fun beside(names: List<String>): String? = names.filter { it.substringBeforeLast('.').lowercase() in NAMES && it.substringAfterLast('.', "").lowercase() in listOf("jpg", "jpeg", "png", "webp") }
            .minByOrNull { NAMES.indexOf(it.substringBeforeLast('.').lowercase()) }
    }
}
