package com.nxextras.music

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.nxextras.core.Net
import com.nxextras.core.Storage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * NX Redux's podcasts (podcast.c, podcast_rss.c, podcast_search.c): subscriptions from iTunes search or Apple's top
 * charts, RSS feeds with New flags after a refresh, downloads to the card's Podcasts folder (one at a time, three
 * retries), listening progress per episode (-1 = played), and Continue Listening (the last 10, two shown).
 * State is changed on the main thread only; network and disk work runs on IO.
 */
object Podcasts {
    const val MAX_SUBS = 50
    const val MAX_CL = 10
    const val CL_SHOWN = 2
    private const val MAX_CHART = 25
    private const val MAX_QUEUE = 50
    private const val MAX_EPISODES = 2000
    private const val MAX_DESC = 1024
    private const val UA = "NXExtras/1.0"

    const val PENDING = 0; const val DOWNLOADING = 1; const val COMPLETE = 2; const val FAILED = 3

    class Feed(val id: String, val url: String, val title: String, val author: String, val description: String,
               val artworkUrl: String, val itunesId: String, val episodeCount: Int, val newCount: Int) {
        fun copy(episodeCount: Int = this.episodeCount, newCount: Int = this.newCount, title: String = this.title,
                 author: String = this.author, description: String = this.description, artworkUrl: String = this.artworkUrl) =
            Feed(id, url, title, author, description, artworkUrl, itunesId, episodeCount, newCount)
    }
    class Episode(val guid: String, val title: String, val url: String, val description: String,
                  val durationSec: Int, val pubDate: Long, val isNew: Boolean)
    class Show(val itunesId: String, val title: String, val author: String, val artworkUrl: String, val feedUrl: String)
    class Cl(val feedId: String, val guid: String, val episodeTitle: String, val feedTitle: String)
    class Dl(val feedId: String, val feedTitle: String, val guid: String, val title: String, val url: String, val path: String) {
        var status by mutableIntStateOf(PENDING)
        var pct by mutableIntStateOf(0)
        var bps by mutableIntStateOf(0)
        var eta by mutableIntStateOf(0)
        var retries = 0
        @Volatile var cancelled = false
    }

    /** Bumped on every change the pages show, so they recompose. */
    var version by mutableIntStateOf(0); private set
    val subs = mutableStateListOf<Feed>()
    val queue = mutableStateListOf<Dl>()
    /** The finished downloads on the card, the newest first, as [findSaved] last saw them. */
    val saved = mutableStateListOf<SavedEpisode>()
    val cl = mutableStateListOf<Cl>()
    var refreshing by mutableStateOf(false); private set

    private val progress = HashMap<String, Int>()
    private val episodes = HashMap<String, List<Episode>>()
    private val thumbs = HashMap<String, ImageBitmap?>()
    private val fetching = HashSet<String>()
    private lateinit var app: Context
    lateinit var dir: File; private set
    lateinit var downloadDir: File; private set
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    private var pump: Job? = null
    private var finding: Job? = null
    private var autoRefreshed = false

    private fun bump() { version++ }
    private fun onMain(f: () -> Unit) { if (Looper.myLooper() == Looper.getMainLooper()) f() else main.post(f) }

    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        dir = File(app.getExternalFilesDir(null) ?: app.filesDir, "music-player/podcast").apply { mkdirs() }
        downloadDir = File(Storage.sdRoot(app), "Podcasts").apply { mkdirs() }
        // Keep downloaded episodes out of the music library (NX lists them under Podcasts only).
        File(downloadDir, ".nomedia").let { if (!it.exists()) try { it.createNewFile() } catch (e: IOException) {} }
        readJsonArray("subscriptions.json")?.let { a -> for (i in 0 until a.length()) feedFrom(a.getJSONObject(i))?.let { subs += it } }
        readJsonObject("progress.json")?.let { o -> o.keys().forEach { k -> progress[k] = o.optInt(k) } }
        readJsonArray("continue_listening.json")?.let { a ->
            for (i in 0 until a.length()) a.getJSONObject(i).let { cl += Cl(it.optString("feed_id"), it.optString("guid"), it.optString("episode_title"), it.optString("feed_title")) }
        }
        readJsonArray("downloads.json")?.let { a ->
            for (i in 0 until a.length()) a.getJSONObject(i).let {
                queue += Dl(it.optString("feed_id"), it.optString("feed_title"), it.optString("guid"), it.optString("episode_title"), it.optString("url"), it.optString("local_path"))
            }
        }
        if (queue.isNotEmpty()) startPump()
        findSaved()
    }

    /* ------------------------------------------------------------------ files */

    private fun readJsonArray(name: String): JSONArray? = try { File(dir, name).takeIf { it.exists() }?.readText()?.let { JSONArray(it) } } catch (e: Exception) { null }
    private fun readJsonObject(name: String): JSONObject? = try { File(dir, name).takeIf { it.exists() }?.readText()?.let { JSONObject(it) } } catch (e: Exception) { null }
    private fun writeAtomic(f: File, s: String) { f.parentFile?.mkdirs(); val t = File(f.path + ".tmp"); t.writeText(s); t.renameTo(f) }

    private fun feedFrom(o: JSONObject): Feed? {
        val url = o.optString("feed_url"); if (url.isEmpty()) return null
        return Feed(o.optString("feed_id").ifEmpty { idOf(url) }, url, o.optString("title"), o.optString("author"), o.optString("description"),
            o.optString("artwork_url"), o.optString("itunes_id"), o.optInt("episode_count"), o.optInt("new_episode_count"))
    }

    private fun saveSubs() {
        val a = JSONArray()
        subs.forEach { f ->
            a.put(JSONObject().put("feed_id", f.id).put("feed_url", f.url).put("title", f.title).put("author", f.author)
                .put("description", f.description).put("artwork_url", f.artworkUrl).put("itunes_id", f.itunesId)
                .put("episode_count", f.episodeCount).put("new_episode_count", f.newCount))
        }
        val s = a.toString()
        io.launch { writeAtomic(File(dir, "subscriptions.json"), s) }
    }

    private fun saveProgress() {
        val s = JSONObject(progress as Map<*, *>).toString()
        io.launch { writeAtomic(File(dir, "progress.json"), s) }
    }

    private fun saveCl() {
        val a = JSONArray()
        cl.forEach { a.put(JSONObject().put("feed_id", it.feedId).put("guid", it.guid).put("episode_title", it.episodeTitle).put("feed_title", it.feedTitle)) }
        val s = a.toString()
        io.launch { writeAtomic(File(dir, "continue_listening.json"), s) }
    }

    /** Podcast_saveDownloadQueue: only what is still to download survives a restart. */
    private fun saveQueue() {
        val a = JSONArray()
        queue.filter { it.status == PENDING || it.status == DOWNLOADING }.forEach {
            a.put(JSONObject().put("feed_id", it.feedId).put("feed_title", it.feedTitle).put("guid", it.guid)
                .put("episode_title", it.title).put("url", it.url).put("local_path", it.path))
        }
        val s = a.toString()
        io.launch { writeAtomic(File(dir, "downloads.json"), s) }
    }

    private fun episodesFile(feedId: String) = File(dir, "$feedId/episodes.json")

    private fun writeEpisodes(feedId: String, eps: List<Episode>) {
        val a = JSONArray()
        eps.forEach { a.put(JSONObject().put("guid", it.guid).put("title", it.title).put("url", it.url).put("description", it.description)
            .put("duration", it.durationSec).put("pub_date", it.pubDate).put("is_new", it.isNew)) }
        writeAtomic(episodesFile(feedId), a.toString())
    }

    private fun readEpisodes(feedId: String): List<Episode> = try {
        val a = JSONArray(episodesFile(feedId).readText())
        (0 until a.length()).map { a.getJSONObject(it).let { o ->
            Episode(o.optString("guid"), o.optString("title"), o.optString("url"), o.optString("description"),
                o.optInt("duration"), o.optLong("pub_date"), o.optBoolean("is_new"))
        } }
    } catch (e: Exception) { emptyList() }

    fun idOf(url: String): String = MessageDigest.getInstance("MD5").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    /* ------------------------------------------------------------------ episodes */

    fun cachedEpisodes(feed: Feed): List<Episode>? = episodes[feed.id]

    suspend fun episodes(feed: Feed): List<Episode> {
        episodes[feed.id]?.let { return it }
        val e = withContext(Dispatchers.IO) { readEpisodes(feed.id) }
        episodes[feed.id] = e
        return e
    }

    fun feed(id: String): Feed? = subs.firstOrNull { it.id == id } ?: saved.firstOrNull { it.feed.id == id }?.feed

    fun localPath(feed: Feed, ep: Episode): File = File(downloadDir, "${PodcastFiles.folderOf(feed)}/${fileName(ep)}")
    fun fileName(ep: Episode) = PodcastFiles.nameOf(ep)
    /** The finished downloads of a feed, by file name: one folder listing instead of a check per episode. */
    fun downloadedNames(feed: Feed): Set<String> =
        File(downloadDir, PodcastFiles.folderOf(feed)).listFiles()?.filter { it.isFile && it.length() > 0 && !it.name.endsWith(".part") }?.map { it.name }?.toSet() ?: emptySet()
    fun downloaded(feed: Feed, ep: Episode): Boolean = localPath(feed, ep).let { it.exists() && it.length() > 0 }

    private fun key(feedId: String, guid: String) = "$feedId\n$guid"
    fun progressSec(feedId: String, guid: String): Int = progress[key(feedId, guid)] ?: 0

    /** Saved by the player every few seconds and on pause; [played] marks it finished. */
    fun setProgress(feedId: String, guid: String, sec: Int) {
        val k = key(feedId, guid)
        if (progress[k] == -1 && sec >= 0 && sec < 5) return
        progress[k] = sec
        saveProgress(); bump()
    }

    fun setPlayed(feedId: String, guid: String, played: Boolean) {
        progress[key(feedId, guid)] = if (played) -1 else 0
        if (played) removeCl(feedId, guid)
        saveProgress(); bump()
    }

    fun touchCl(feed: Feed, ep: Episode) {
        cl.removeAll { it.feedId == feed.id && it.guid == ep.guid }
        cl.add(0, Cl(feed.id, ep.guid, ep.title, feed.title))
        while (cl.size > MAX_CL) cl.removeAt(cl.lastIndex)
        saveCl(); bump()
    }

    fun removeCl(feedId: String, guid: String) {
        if (cl.removeAll { it.feedId == feedId && it.guid == guid }) { saveCl(); bump() }
    }

    fun clearNew(feed: Feed, guid: String) {
        val eps = episodes[feed.id] ?: return
        val index = eps.indexOfFirst { it.guid == guid }
        val e = eps.getOrNull(index) ?: return
        if (!e.isNew) return
        val updated = eps.toMutableList().also { it[index] = Episode(e.guid, e.title, e.url, e.description, e.durationSec, e.pubDate, false) }
        episodes[feed.id] = updated
        replaceFeed(feed.id) { it.copy(newCount = updated.count { x -> x.isNew }) }
        io.launch { writeEpisodes(feed.id, updated) }
    }

    private fun replaceFeed(id: String, f: (Feed) -> Feed) {
        val i = subs.indexOfFirst { it.id == id }
        if (i >= 0) { subs[i] = f(subs[i]); saveSubs(); bump() }
    }

    /* ------------------------------------------------------------------ RSS */

    private class Parsed(val title: String, val author: String, val description: String, val image: String, val episodes: List<Episode>)

    private fun fetchFeed(url: String): Parsed {
        val r = Net.get(url, UA)
        if (r.code !in 200..299) throw IOException("HTTP ${r.code}")
        return parseRss(r.body)
    }

    private fun parseRss(body: ByteArray): Parsed {
        val p = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
        p.setInput(body.inputStream(), null)
        var title = ""; var author = ""; var desc = ""; var image = ""
        val eps = ArrayList<Episode>()
        val stack = ArrayList<String>()
        var inItem = false
        var iTitle = ""; var iGuid = ""; var iUrl = ""; var iDesc = ""; var iDur = 0; var iDate = 0L
        val text = StringBuilder()
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    val n = p.name; stack += n; text.setLength(0)
                    if (n == "item" || n == "entry") { inItem = true; iTitle = ""; iGuid = ""; iUrl = ""; iDesc = ""; iDur = 0; iDate = 0 }
                    else if (inItem && n == "enclosure") { p.getAttributeValue(null, "url")?.let { if (iUrl.isEmpty()) iUrl = it } }
                    else if (inItem && n == "link" && p.getAttributeValue(null, "rel") == "enclosure") { p.getAttributeValue(null, "href")?.let { if (iUrl.isEmpty()) iUrl = it } }
                    else if (!inItem && n.contains("image")) { p.getAttributeValue(null, "href")?.let { if (image.isEmpty()) image = it } }
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> text.append(p.text)
                XmlPullParser.END_TAG -> {
                    val n = p.name; val t = text.toString().trim()
                    if (inItem) when {
                        n == "item" || n == "entry" -> {
                            inItem = false
                            if (iUrl.isNotEmpty() && eps.size < MAX_EPISODES)
                                eps += Episode(iGuid.ifEmpty { iUrl }, iTitle.ifEmpty { "Untitled" }, iUrl, iDesc.take(MAX_DESC), iDur, iDate, false)
                        }
                        n == "title" -> if (iTitle.isEmpty()) iTitle = t
                        n == "description" || n == "summary" || n == "itunes:summary" || n == "content:encoded" -> if (iDesc.isEmpty() && t.isNotEmpty()) iDesc = t
                        n == "guid" || n == "id" -> if (iGuid.isEmpty()) iGuid = t
                        n == "pubDate" || n == "published" -> iDate = parseDate(t)
                        n.contains("duration") -> iDur = parseDuration(t)
                    } else when {
                        n == "title" && !stack.dropLast(1).contains("image") -> if (title.isEmpty()) title = t
                        n == "description" || n == "itunes:summary" -> if (desc.isEmpty() && t.isNotEmpty()) desc = t
                        n == "itunes:author" || n == "author" -> if (author.isEmpty()) author = t
                        n == "url" && stack.contains("image") -> if (image.isEmpty()) image = t
                    }
                    if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                    text.setLength(0)
                }
            }
            ev = p.next()
        }
        return Parsed(title, author, stripHtml(desc).take(MAX_DESC), image, eps)
    }

    private val DATE_FORMATS = listOf("EEE, dd MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz",
        "dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm Z", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "EEE, dd MMM yyyy")

    private fun parseDate(s: String): Long {
        for (f in DATE_FORMATS) try { return SimpleDateFormat(f, Locale.US).parse(s)!!.time / 1000 } catch (e: Exception) {}
        return 0
    }

    private fun parseDuration(s: String): Int {
        val parts = s.trim().split(':').map { it.trim().toDoubleOrNull() ?: return 0 }
        return parts.fold(0.0) { acc, v -> acc * 60 + v }.toInt()
    }

    /** What ui_podcast.c does to a description before showing it: tags dropped, entities decoded, one line. */
    fun stripHtml(s: String): String {
        val noTags = s.replace(Regex("<[^>]*>"), " ")
        return noTags.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
            .replace("&#39;", "'").replace("&apos;", "'").replace("&nbsp;", " ")
            .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: "" }
            .replace(Regex("\\s+"), " ").trim()
    }

    /* ------------------------------------------------------------------ subscribe / refresh */

    fun isSubscribed(feedUrl: String) = subs.any { it.url == feedUrl }
    fun subIndexByItunes(id: String) = if (id.isEmpty()) -1 else subs.indexOfFirst { it.itunesId == id }

    /** Podcast_subscribe: returns an error message, or null when subscribed (or already subscribed). */
    suspend fun subscribe(feedUrl: String, itunesId: String = "", artworkUrl: String = ""): String? {
        if (isSubscribed(feedUrl)) return null
        if (subs.size >= MAX_SUBS) return "Maximum $MAX_SUBS subscriptions"
        val parsed = try { withContext(Dispatchers.IO) { fetchFeed(feedUrl) } } catch (e: Exception) { return "Failed to fetch feed" }
        if (parsed.title.isEmpty() && parsed.episodes.isEmpty()) return "Invalid podcast feed"
        val id = idOf(feedUrl)
        val feed = Feed(id, feedUrl, parsed.title.ifEmpty { "Podcast" }, parsed.author, parsed.description,
            artworkUrl.ifEmpty { parsed.image }, itunesId, parsed.episodes.size, 0)
        withContext(Dispatchers.IO) { writeEpisodes(id, parsed.episodes) }
        episodes[id] = parsed.episodes
        subs += feed; saveSubs(); bump()
        return null
    }

    /** Podcast_subscribeFromItunes: looks the show up for its feed URL first. */
    suspend fun subscribeItunes(itunesId: String): String? {
        val show = try { withContext(Dispatchers.IO) { lookup(listOf(itunesId)).firstOrNull() } } catch (e: Exception) { return "Lookup failed" }
            ?: return "Podcast not found"
        if (show.feedUrl.isEmpty()) return "No feed available"
        return subscribe(show.feedUrl, itunesId, show.artworkUrl)
    }

    fun unsubscribe(index: Int) {
        val f = subs.getOrNull(index) ?: return
        subs.removeAt(index)
        episodes.remove(f.id)
        queue.filter { it.feedId == f.id }.forEach { it.cancelled = true }
        queue.removeAll { it.feedId == f.id }
        cl.removeAll { it.feedId == f.id }
        progress.keys.removeAll { it.startsWith("${f.id}\n") }
        saveSubs(); saveCl(); saveProgress(); saveQueue(); bump()
        io.launch { File(dir, f.id).deleteRecursively(); File(downloadDir, PodcastFiles.folderOf(f)).deleteRecursively(); onMain { findSaved() } }
    }

    /** Refreshes one feed; returns how many episodes are flagged New afterwards, or -1 on a network error. */
    suspend fun refresh(feed: Feed): Int {
        val parsed = try { withContext(Dispatchers.IO) { fetchFeed(feed.url) } } catch (e: Exception) { return -1 }
        val old = episodes(feed).associateBy { it.guid }
        val merged = parsed.episodes.map { e -> val o = old[e.guid]; Episode(e.guid, e.title, e.url, e.description, e.durationSec, e.pubDate, o?.isNew ?: true) }
        withContext(Dispatchers.IO) { writeEpisodes(feed.id, merged) }
        episodes[feed.id] = merged
        val nc = merged.count { it.isNew }
        replaceFeed(feed.id) { it.copy(episodeCount = merged.size, newCount = nc, title = parsed.title.ifEmpty { it.title },
            author = parsed.author.ifEmpty { it.author }, description = parsed.description.ifEmpty { it.description }) }
        if (saved.any { it.feed.id == feed.id }) findSaved()
        return nc
    }

    /** Entering Podcasts refreshes every feed once per launch, in the background. */
    fun autoRefresh(online: Boolean) {
        if (autoRefreshed || !online || subs.isEmpty() || refreshing) return
        autoRefreshed = true
        refreshing = true
        CoroutineScope(Dispatchers.Main).launch {
            subs.toList().forEach { refresh(it) }
            refreshing = false; bump()
        }
    }

    /* ------------------------------------------------------------------ iTunes search and charts */

    private fun showsFrom(a: JSONArray): List<Show> = (0 until a.length()).map { a.getJSONObject(it) }
        .filter { it.optDouble("trackPrice", 0.0) <= 0.0 && it.optString("feedUrl").isNotEmpty() }
        .map { Show(it.optLong("collectionId").toString(), it.optString("collectionName"), it.optString("artistName"),
            it.optString("artworkUrl100").replace("100x100bb", "400x400bb"), it.optString("feedUrl")) }

    private fun lookup(ids: List<String>): List<Show> {
        val r = Net.get("https://itunes.apple.com/lookup?id=${ids.joinToString(",")}", UA)
        if (r.code !in 200..299) throw IOException("HTTP ${r.code}")
        return showsFrom(JSONObject(r.text).optJSONArray("results") ?: JSONArray())
    }

    /** Podcast_startSearch: up to 50 free shows that have a feed. Null on a network error. */
    suspend fun search(q: String): List<Show>? = withContext(Dispatchers.IO) {
        try {
            val r = Net.get("https://itunes.apple.com/search?term=${URLEncoder.encode(q, "UTF-8")}&media=podcast&limit=50", UA)
            if (r.code !in 200..299) null else showsFrom(JSONObject(r.text).optJSONArray("results") ?: JSONArray())
        } catch (e: Exception) { null }
    }

    /** Apple's top 50 for the device's country, premium and feedless shows dropped, 25 kept; cached until Refresh List. */
    suspend fun charts(force: Boolean): List<Show>? = withContext(Dispatchers.IO) {
        val cache = File(dir, "charts.json")
        if (!force && cache.exists()) try { return@withContext showsFrom(JSONArray(cache.readText())).take(MAX_CHART) } catch (e: Exception) {}
        try {
            val cc = (try { android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().id) } catch (e: Exception) { "US" })
                .lowercase().takeIf { it.length == 2 && it != "00" } ?: "us"
            val r = Net.get("https://rss.marketingtools.apple.com/api/v2/$cc/podcasts/top/50/podcasts.json", UA)
            if (r.code !in 200..299) return@withContext null
            val res = JSONObject(r.text).getJSONObject("feed").getJSONArray("results")
            val ids = (0 until res.length()).map { res.getJSONObject(it).optString("id") }.filter { it.isNotEmpty() }
            val r2 = Net.get("https://itunes.apple.com/lookup?id=${ids.joinToString(",")}", UA)
            val arr = JSONObject(r2.text).optJSONArray("results") ?: JSONArray()
            // keep the chart's order
            val byId = (0 until arr.length()).map { arr.getJSONObject(it) }.associateBy { it.optLong("collectionId").toString() }
            val ordered = JSONArray(); ids.mapNotNull { byId[it] }.forEach { ordered.put(it) }
            writeAtomic(cache, ordered.toString())
            showsFrom(ordered).take(MAX_CHART)
        } catch (e: Exception) { null }
    }

    /* ------------------------------------------------------------------ artwork thumbnails */

    /** The cover for a feed or a search/chart row; null until it has been fetched (the page recomposes when it lands). */
    fun thumb(key: String, url: String): ImageBitmap? {
        if (key.isEmpty()) return null
        if (thumbs.containsKey(key)) return thumbs[key]
        if (url.isEmpty() || !fetching.add(key)) return null
        io.launch {
            val f = File(dir, "art/$key.jpg")
            val img = try {
                if (!f.exists()) { val r = Net.get(url, UA); if (r.code in 200..299 && r.body.isNotEmpty()) { f.parentFile?.mkdirs(); f.writeBytes(r.body) } }
                val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.path, b)
                var smp = 1
                while (b.outWidth / (smp * 2) >= 200) smp *= 2
                BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = smp })?.asImageBitmap()
            } catch (e: Exception) { null }
            onMain { thumbs[key] = img; fetching.remove(key); bump() }
        }
        return null
    }

    /** The cached cover file for a feed (fetched by [thumb]); null until it exists. */
    fun artFile(key: String): File? = File(dir, "art/$key.jpg").takeIf { it.exists() && it.length() > 0 }

    fun clearArtCache() { thumbs.clear(); io.launch { File(dir, "art").deleteRecursively() }; bump() }

    /* ------------------------------------------------------------------ downloads */

    fun download(feedId: String, guid: String): Dl? = queue.lastOrNull { it.feedId == feedId && it.guid == guid && it.status != COMPLETE }

    /** Podcast_queueDownload. */
    fun queueDownload(feed: Feed, ep: Episode): Boolean {
        if (queue.count { it.status == PENDING || it.status == DOWNLOADING } >= MAX_QUEUE) return false
        if (download(feed.id, ep.guid)?.let { it.status == PENDING || it.status == DOWNLOADING } == true) return true
        queue.removeAll { it.feedId == feed.id && it.guid == ep.guid }
        queue += Dl(feed.id, feed.title, ep.guid, ep.title, ep.url, localPath(feed, ep).path)
        saveQueue(); bump(); startPump()
        return true
    }

    fun cancel(d: Dl) {
        d.cancelled = true
        queue.remove(d)
        saveQueue(); bump()
    }

    /** A failed download gets another chance, at the end of the queue. */
    fun retry(d: Dl) {
        if (d.status != FAILED) return
        queue.remove(d)
        queue += Dl(d.feedId, d.feedTitle, d.guid, d.title, d.url, d.path)
        saveQueue(); bump(); startPump()
    }

    fun fileOf(s: SavedEpisode) = File(downloadDir, "${s.file.folder}/${s.file.name}")

    /** Looks through the card's Podcasts folder. A download that has just finished moves from [queue] to [saved] here. */
    private fun findSaved() {
        finding?.cancel()
        val feeds = subs.toList(); val known = HashMap(episodes)
        finding = io.launch {
            val files = downloadDir.listFiles().orEmpty().filter { it.isDirectory }.flatMap { d ->
                d.listFiles().orEmpty().filter { it.isFile }.map { PodFile(d.name, it.name, it.length(), it.lastModified()) }
            }
            val l = PodcastFiles.list(files, feeds) { known[it.id] ?: readEpisodes(it.id) }
            withContext(Dispatchers.Main) {
                saved.clear(); saved.addAll(l)
                queue.removeAll { it.status == COMPLETE }
                bump()
            }
        }
    }

    /** Takes a finished download off the card and says whether that worked. How far you got is kept, in case you fetch it again. */
    fun delete(s: SavedEpisode, done: (Boolean) -> Unit) {
        saved.remove(s)
        removeCl(s.feed.id, s.ep.guid)
        bump()
        val f = fileOf(s)
        io.launch {
            f.delete()
            f.parentFile?.let { d -> if (d.list()?.isEmpty() == true) d.delete() }
            val gone = !f.exists()
            onMain { findSaved(); done(gone) }
        }
    }

    private fun startPump() {
        if (pump?.isActive == true) return
        pump = io.launch {
            while (true) {
                val d = withContext(Dispatchers.Main) { queue.firstOrNull { it.status == PENDING } } ?: break
                onMain { d.status = DOWNLOADING; d.pct = 0; d.bps = 0; d.eta = 0 }
                var ok = false
                while (!ok && !d.cancelled && d.retries <= 3) {
                    ok = try { fetchTo(d) } catch (e: Exception) { false }
                    if (!ok && !d.cancelled) { d.retries++; Thread.sleep(1500) }
                }
                withContext(Dispatchers.Main) {
                    d.status = if (ok) COMPLETE else FAILED
                    if (ok) d.pct = 100
                    if (d.retries > 3) d.retries = 3
                    saveQueue(); bump()
                    if (ok) findSaved()
                }
            }
        }
    }

    private fun fetchTo(d: Dl): Boolean {
        val out = File(d.path); out.parentFile?.mkdirs()
        val part = File(d.path + ".part")
        var u = URL(d.url)
        repeat(10) {
            val c = u.openConnection() as HttpURLConnection
            c.connectTimeout = 15000; c.readTimeout = 30000; c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", UA)
            try {
                val code = c.responseCode
                if (code in 300..399) { u = URL(u, c.getHeaderField("Location") ?: return false); return@repeat }
                if (code !in 200..299) return false
                val total = c.contentLengthLong
                var got = 0L
                var winBytes = 0L; var winStart = System.nanoTime()
                c.inputStream.use { input -> part.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (d.cancelled) return false
                        val n = input.read(buf); if (n < 0) break
                        o.write(buf, 0, n); got += n; winBytes += n
                        val now = System.nanoTime()
                        if (now - winStart >= 500_000_000L) {
                            val bps = (winBytes * 1e9 / (now - winStart)).toInt()
                            val pct = if (total > 0) (got * 100 / total).toInt() else 0
                            val eta = if (total > 0 && bps > 0) ((total - got) / bps).toInt() else 0
                            onMain { d.pct = pct; d.bps = bps; d.eta = eta }
                            winBytes = 0; winStart = now
                        }
                    }
                } }
                if (got == 0L || total > 0 && got < total) return false
                if (out.exists()) out.delete()
                return part.renameTo(out)
            } finally { c.disconnect() }
        }
        return false
    }

    val activeCount: Int get() = queue.count { it.status == PENDING || it.status == DOWNLOADING }

    /* ------------------------------------------------------------------ formatting (ui_podcast.c) */

    fun fmtDuration(sec: Int): String = if (sec <= 0) "--:--" else PodcastFiles.hms(sec)
    /** format_duration_pair: "12:05/58:40". */
    fun fmtPair(progress: Int, duration: Int): String = "${PodcastFiles.hms(progress)}/${PodcastFiles.hms(duration)}"

    fun fmtDate(ts: Long): String {
        if (ts <= 0) return ""
        val days = ((System.currentTimeMillis() / 1000 - ts) / 86400).coerceAtLeast(0)
        return when {
            days == 0L -> "Today"
            days == 1L -> "Yesterday"
            days < 7 -> "$days days ago"
            days < 14 -> "1 week ago"
            days < 30 -> "${days / 7} weeks ago"
            else -> SimpleDateFormat("MMM dd", Locale.US).format(java.util.Date(ts * 1000))
        }
    }

    fun fmtSpeed(bps: Int): String = when {
        bps <= 0 -> "0 B/s"
        bps < 1024 -> "$bps B/s"
        bps < 1024 * 1024 -> "%.1f KB/s".format(bps / 1024.0)
        else -> "%.1f MB/s".format(bps / (1024.0 * 1024.0))
    }

    fun fmtEta(s: Int): String = when {
        s <= 0 -> ""
        s < 60 -> "${s}s"
        s < 3600 -> "${s / 60}m${s % 60}s"
        else -> "${s / 3600}h${s % 3600 / 60}m"
    }

    /** C's "%.2g", which NX uses for the speed badge and toast (1.25 -> "1.2", 2.0 -> "2"). */
    fun fmtSpeedFactor(f: Float): String =
        java.math.BigDecimal(f.toDouble()).round(java.math.MathContext(2, java.math.RoundingMode.HALF_EVEN)).stripTrailingZeros().toPlainString()
}
