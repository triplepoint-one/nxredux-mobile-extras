package com.nxextras.feeds

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import com.nxextras.core.LocalPad
import com.nxextras.core.Net
import com.nxextras.core.Pad
import com.nxextras.core.PadHandler
import com.nxextras.core.ToolActivity
import com.nxextras.ui.Pk
import com.nxextras.ui.PkAction
import com.nxextras.ui.PkAlign
import com.nxextras.ui.PkConfirm
import com.nxextras.ui.PkDetail
import com.nxextras.ui.PkHost
import com.nxextras.ui.PkVMetrics
import com.nxextras.ui.PkItem
import com.nxextras.ui.PkKeyboard
import com.nxextras.ui.PkList
import com.nxextras.ui.PkLoading
import com.nxextras.ui.PkMenu
import com.nxextras.ui.PkMessage
import com.nxextras.ui.PkProgress
import com.nxextras.ui.PkScreen
import com.nxextras.ui.PkScroll
import com.nxextras.ui.PkTheme
import com.nxextras.ui.SdlScreen
import java.io.File
import kotlin.concurrent.thread

/**
 * NextFeed (MIT, Eric Reinsmidt): RSS and Atom feeds with an offline cache refreshed after an hour, hero images,
 * L1/R1 between articles, and feeds added, edited, reordered and deleted on the device with the PakKit keyboard.
 * Same screens, keys, wording and default feeds as the pak.
 */
class FeedsActivity : ToolActivity() {
    private val theme = PkTheme(
        background = PkTheme.rgb(30, 30, 35), text = PkTheme.rgb(220, 220, 220), hint = PkTheme.rgb(140, 140, 150))
    private val pk by lazy { Pk(theme, "RoundedMplus1cNerdFont-Bold.ttf", PkVMetrics.NEXTUI_FONT1) }
    private val host by lazy { PkHost(pk) }
    private val main = Handler(Looper.getMainLooper())

    private class Feed(var label: String, var url: String, var cachedCount: Int = -1)

    private val feeds = ArrayList<Feed>()
    private var articles: List<Article> = emptyList()
    private lateinit var configDir: File
    private lateinit var cacheDir: File
    private val feedsFile get() = File(configDir, "feeds.txt")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = File(filesDir, "nextfeed")
        configDir = File(root, "config").apply { mkdirs() }
        cacheDir = File(root, "cache").apply { mkdirs() }
        if (!feedsFile.exists()) try { assets.open("feeds/default_feeds.txt").use { i -> feedsFile.outputStream().use { i.copyTo(it) } } } catch (e: Exception) {}
        startUp()
    }

    @Composable
    override fun Content() {
        PadHandler(LocalPad.current) { e -> host.onPad(e) }
        SdlScreen(bg = theme.background, animate = true) { host.frame(c) }
    }

    override fun onPause() { super.onPause(); host.releaseAll() }

    private fun quit() = finish()

    private fun online(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** require_wifi */
    private fun requireWifi(): Boolean {
        if (online()) return true
        host.push(PkMessage("No WiFi connection.\nConnect to WiFi and try again.", "OK"))
        return false
    }

    // ---------------------------------------------------------------- cache (the pak's file names)

    private fun djb2(s: String): String {
        var h = 5381L   // unsigned long on the Brick's aarch64, printed %08lx
        for (b in s.toByteArray(Charsets.UTF_8)) h = (h shl 5) + h + (b.toInt() and 0xFF)
        return java.lang.Long.toHexString(h).padStart(8, '0')
    }
    private fun cacheFile(url: String) = File(cacheDir, "${djb2(url)}.xml")
    private fun cacheAgeSecs(url: String): Long {
        val f = cacheFile(url)
        return if (url.isEmpty() || !f.exists()) -1 else (System.currentTimeMillis() - f.lastModified()) / 1000
    }
    private fun loadCache(url: String): String? = cacheFile(url).takeIf { url.isNotEmpty() && it.exists() && it.length() > 0 }?.readText()
    private fun clearCache(url: String) { if (url.isNotEmpty()) cacheFile(url).delete() }
    private fun imageFile(url: String): File {
        val ext = when { url.contains(".png") -> ".png"; url.contains(".jpg") || url.contains(".jpeg") -> ".jpg"
            url.contains(".webp") -> ".webp"; url.contains(".gif") -> ".gif"; else -> ".img" }
        return File(cacheDir, "img_${djb2(url)}$ext")
    }

    private fun fetch(url: String): ByteArray {
        // Reddit answers www.reddit.com feeds with 404 or 429 to a generic client (the pak's "NextFeed/0.4" too), but
        // old.reddit.com served the same feed to a client that names itself the way Reddit's rules ask. Since December 2026
        // that one wants a login too, so a Reddit feed stays empty.
        if (REDDIT.containsMatchIn(url)) return Net.get(REDDIT.replace(url, "https://old.reddit.com/"), REDDIT_UA).body
        return Net.get(url, "NextFeed/0.4").body
    }

    private fun countCached(url: String): Int = loadCache(url)?.let { FeedParser.countItems(it) } ?: -1

    private fun updateCounts() { for (f in feeds) f.cachedCount = if (f.url.isNotEmpty()) countCached(f.url) else -1 }

    // ---------------------------------------------------------------- feeds.txt

    private fun loadFeeds() {
        feeds.clear()
        if (!feedsFile.exists()) return
        for (raw in feedsFile.readLines()) {
            if (feeds.size >= MAX_FEEDS) break
            val line = FeedParser.trim(raw)
            if (line.isEmpty() || line.startsWith("#")) continue
            val sep = line.indexOf('|')
            val f = if (sep >= 0) Feed(FeedParser.trim(line.substring(0, sep)), FeedParser.trim(line.substring(sep + 1))) else Feed(line, "")
            if (f.label.isNotEmpty()) feeds.add(f)
        }
    }

    private fun saveFeeds() {
        val sb = StringBuilder("# NextFeed feeds\n# Format: Label|URL (one per line)\n\n")
        for (f in feeds) sb.append(if (f.url.isNotEmpty()) "${f.label}|${f.url}\n" else "${f.label}\n")
        feedsFile.writeText(sb.toString())
    }

    // ---------------------------------------------------------------- startup

    private fun startUp() {
        loadFeeds()
        val list = FeedList()
        host.push(list)
        if (feeds.isEmpty()) {
            host.push(PkMessage("No feeds configured.\nPress A to add a feed.", "Add Feed") { addFeed { updateCounts() } })
            return
        }
        val stale = feeds.any { it.url.isNotEmpty() && cacheAgeSecs(it.url).let { a -> a < 0 || a >= CACHE_MAX_AGE_SECS } }
        if (!stale) { updateCounts(); return }
        fun waitWifi() {
            if (online()) { autoRefresh(); return }
            host.push(PkConfirm("No WiFi connection.\nCached feeds may be outdated.", "Retry", "Continue") { retry ->
                if (retry) waitWifi() else updateCounts()
            })
        }
        waitWifi()
    }

    /** auto_refresh_feeds / refresh_all_feeds: one progress screen while each feed downloads. */
    private fun refresh(onlyStale: Boolean, done: (refreshed: Int, failed: Int) -> Unit) {
        val todo = feeds.filter { it.url.isNotEmpty() && (!onlyStale || cacheAgeSecs(it.url).let { a -> a < 0 || a >= CACHE_MAX_AGE_SECS }) }
        if (todo.isEmpty()) { done(0, 0); return }
        val progress = PkProgress("Refreshing ${todo[0].label}...", 1, todo.size)
        host.push(progress)
        thread {
            var ok = 0; var failed = 0
            todo.forEachIndexed { i, f ->
                main.post { progress.message = "Refreshing ${f.label}..."; progress.current = i + 1 }
                try { cacheFile(f.url).writeBytes(fetch(f.url)); ok++ } catch (e: Exception) { failed++ }
            }
            main.post { host.pop(progress); updateCounts(); done(ok, failed) }
        }
    }

    private fun autoRefresh() = refresh(true) { _, _ -> }

    private fun refreshAll() {
        if (feeds.isEmpty()) { host.push(PkMessage("No feeds to refresh.", "OK")); return }
        if (feeds.none { it.url.isNotEmpty() }) { host.push(PkMessage("No feeds with URLs to refresh.", "OK")); return }
        refresh(false) { ok, failed ->
            host.push(PkMessage(if (failed == 0) "All $ok feeds refreshed." else "$ok refreshed, $failed failed.", "OK"))
        }
    }

    // ---------------------------------------------------------------- feed list

    private inner class FeedList : PkList("NextFeed",
        { feeds.map { PkItem(if (it.cachedCount > 0) "${it.label} (${it.cachedCount})" else it.label) } },
        listOf("B" to "Quit", "X" to "Add", "Y" to "Menu", "A" to "Open"),
        secondary = Pad.X, tertiary = Pad.Y, stay = true,
        onAction = { action, i -> feedListAction(action, i) })

    private fun feedListAction(action: PkAction, i: Int) {
        val list = host.stack.firstOrNull { it is FeedList } as? FeedList
        when (action) {
            PkAction.BACK -> quit()
            PkAction.SECONDARY -> addFeed { updateCounts() }
            PkAction.TERTIARY -> showMenu(i) { ni -> list?.cursor = ni }
            PkAction.SELECTED -> if (i >= 0) showArticleList(i)
            else -> {}
        }
    }

    private val shortcuts = listOf(".com", ".org", ".io", "/rss", "/feed", "/atom", ".xml", ".rss")

    private fun addFeed(after: () -> Unit) {
        host.push(PkKeyboard("", "Step 1/2: Feed name") { name ->
            if (name.isNullOrEmpty()) return@PkKeyboard
            host.push(PkKeyboard("https://", "Step 2/2: Feed URL", shortcuts) { url ->
                if (url.isNullOrEmpty()) return@PkKeyboard
                if (feeds.size >= MAX_FEEDS) { host.push(PkMessage("Maximum number of feeds reached.", "OK")); return@PkKeyboard }
                feeds.add(Feed(FeedParser.trim(FeedParser.cap(name, 256)), FeedParser.trim(FeedParser.cap(url, 512))))
                saveFeeds()
                after()
            })
        })
    }

    private fun editFeed(i: Int) {
        val f = feeds.getOrNull(i) ?: return
        host.push(PkKeyboard(f.label, "Edit feed name") { name ->
            if (name == null) return@PkKeyboard
            host.push(PkKeyboard(f.url, "Step 2/2: Feed URL", shortcuts) { url ->
                if (url == null) return@PkKeyboard
                if (name.isNotEmpty()) f.label = FeedParser.trim(FeedParser.cap(name, 256))
                f.url = FeedParser.trim(FeedParser.cap(url, 512))
                saveFeeds()
            })
        })
    }

    private fun showMenu(index: Int, setIndex: (Int) -> Unit) {
        host.push(PkMenu("Menu", { listOf("Manage Feed", "Refresh All Feeds", "About") }) { sel ->
            when (sel) {
                0 -> if (index in feeds.indices) manageFeed(index, setIndex)
                1 -> if (requireWifi()) refreshAll()
                2 -> showAbout()
            }
        })
    }

    private fun manageFeed(index: Int, setIndex: (Int) -> Unit) {
        val f = feeds[index]
        val items = mutableListOf("Edit", "Delete", "Move Up", "Move Down")
        if (f.url.isNotEmpty() && cacheFile(f.url).exists()) items.add("Clear Cache")
        host.push(PkMenu("Manage: ${f.label}", { items }) { sel ->
            when (sel) {
                0 -> editFeed(index)
                1 -> host.push(PkConfirm("Delete \"${f.label}\"?", "Delete", "Cancel") { yes ->
                    if (!yes) return@PkConfirm
                    clearCache(f.url)
                    feeds.removeAt(index)
                    saveFeeds()
                    if (index >= feeds.size && feeds.isNotEmpty()) setIndex(feeds.size - 1)
                })
                2 -> if (index > 0) { feeds.add(index - 1, feeds.removeAt(index)); saveFeeds(); setIndex(index - 1) }
                3 -> if (index < feeds.size - 1) { feeds.add(index + 1, feeds.removeAt(index)); saveFeeds(); setIndex(index + 1) }
                4 -> { clearCache(f.url); f.cachedCount = -1; host.push(PkMessage("Cache cleared.", "OK")) }
            }
        })
    }

    private fun showAbout() {
        host.push(PkDetail("NextFeed", "RSS and Atom reader",
            listOf("Version" to packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(), "Platform" to "Android (NX Extras)", "UI" to "PakKit + Apostrophe", "License" to "MIT"),
            listOf("NextFeed by Eric Reinsmidt", "Built with PakKit + Apostrophe by Helaas", "The original is a pak for NextUI",
                "Android port in NX Extras for NX Redux Mobile")))
    }

    // ---------------------------------------------------------------- articles

    /** fetch_cache_and_parse behind its "Fetching" screen. */
    private fun fetchAndParse(f: Feed, then: (List<Article>?) -> Unit) {
        if (f.url.isEmpty()) { then(null); return }
        val loading = PkLoading("Fetching ${f.label}...")
        host.push(loading)
        thread {
            val res = try { val b = fetch(f.url); cacheFile(f.url).writeBytes(b); FeedParser.parse(b.toString(Charsets.UTF_8)) } catch (e: Exception) { null }
            main.post { host.pop(loading); then(res) }
        }
    }

    private fun showArticleList(fi: Int) {
        val f = feeds[fi]
        fun fail() = host.push(PkMessage("Could not load articles from:\n${f.url.ifEmpty { "(no URL)" }}\n\nCheck WiFi and try again.", "OK"))
        fun open(list: List<Article>) {
            articles = list
            f.cachedCount = list.size
            lateinit var screen: PkList
            screen = PkList(f.label, { articles.map { PkItem(it.title) } },
                listOf("B" to "Back", "X" to "Refresh", "A" to "Read"), secondary = Pad.X, stay = true) { action, i ->
                when (action) {
                    PkAction.SECONDARY -> if (requireWifi()) fetchAndParse(f) { res ->
                        if (res == null || res.isEmpty()) {
                            screen.close()
                            host.push(PkMessage("Refresh failed.\nCheck WiFi and try again.", "OK"))
                        } else { articles = res; f.cachedCount = res.size }
                    }
                    PkAction.SELECTED -> if (i in articles.indices) openArticle(i, screen)
                    else -> {}
                }
            }
            host.push(screen)
        }
        val cached = FeedParser.parse(loadCache(f.url))
        if (cached.isNotEmpty()) { open(cached); return }
        if (!online()) { fail(); return }
        fetchAndParse(f) { res -> if (res == null || res.isEmpty()) fail() else open(res) }
    }

    private fun decodeImage(file: File): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        if (o.outWidth <= 0) return null
        var sample = 1
        while (o.outWidth / (sample * 2) >= 1024) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** show_article_detail, with its "Loading image..." step when the hero image isn't cached yet. */
    private fun openArticle(i: Int, list: PkList) {
        val art = articles[i]
        list.cursor = i
        val url = art.imageUrl
        if (url.isEmpty()) { host.push(ArticleDetail(i, null, list)); return }
        val file = imageFile(url)
        if (file.exists() || !online()) { host.push(ArticleDetail(i, if (file.exists()) decodeImage(file) else null, list)); return }
        val loading = PkLoading("Loading image...")
        host.push(loading)
        thread {
            try { file.writeBytes(fetch(url)) } catch (e: Exception) {}
            val bmp = if (file.exists()) decodeImage(file) else null
            main.post { host.pop(loading); host.push(ArticleDetail(i, bmp, list)) }
        }
    }

    private fun keyRepeat(delay: Long, rate: Long) { host.repeatDelay = delay; host.repeatRate = rate }

    private inner class ArticleDetail(private val idx: Int, private val hero: Bitmap?, private val list: PkList) : PkScreen() {
        private val scroll = PkScroll()
        private val art = articles[idx]
        private val subtitle = when {
            art.domain.isNotEmpty() && art.pubDate.isNotEmpty() -> "${art.domain}  |  ${art.pubDate}"
            art.domain.isNotEmpty() -> art.domain
            else -> art.pubDate
        }
        init { keyRepeat(150, 50) }   // an article scrolls faster than a list

        private fun leave() { keyRepeat(300, 100); close() }

        override fun onPress(b: Pad, repeated: Boolean) {
            when (b) {
                Pad.B -> if (!repeated) leave()
                Pad.UP -> scroll.input(-1)
                Pad.DOWN -> scroll.input(1)
                Pad.L1 -> if (!repeated && idx > 0) { leave(); openArticle(idx - 1, list) }
                Pad.R1 -> if (!repeated && idx < articles.size - 1) { leave(); openArticle(idx + 1, list) }
                else -> {}
            }
        }

        override fun onFrame() = scroll.animate()

        override fun draw(pk: Pk) {
            val pad = pk.pad; val sw = pk.sw; val t = pk.theme
            val footerH = pk.tiny.h + pad * 2
            val top = pad
            val ch = pk.sh - footerH - top
            var y = top - scroll.y
            val tw = sw - pad * 6
            pk.clip(0, top, sw, ch) {
                val th = pk.wrappedHeight(pk.large, art.title, tw)
                pk.textWrapped(pk.large, art.title, pad * 3, y, tw, t.text, PkAlign.LEFT)
                y += th + pad
                if (subtitle.isNotEmpty()) { pk.text(pk.small, subtitle, pad * 3, y, t.hint); y += pk.small.h + pad * 3 } else y += pad * 2
                pk.rect(pad * 3, y, sw - pad * 6, 1, t.hint)
                y += pad * 3
                if (hero != null && hero.width > 0 && hero.height > 0) {
                    val scale = tw.toFloat() / hero.width
                    val dw = (hero.width * scale).toInt(); val dh = (hero.height * scale).toInt()
                    pk.image(hero, pad * 3 + (tw - dw) / 2, y, dw, dh)
                    y += dh + pad * 3
                }
                if (FeedParser.usefulDescription(art.description)) {
                    val dh = pk.wrappedHeight(pk.small, art.description, tw)
                    pk.textWrapped(pk.small, art.description, pad * 3, y, tw, t.text, PkAlign.LEFT)
                    y += dh + pad * 2
                } else {
                    pk.text(pk.small, "(No additional details available)", pad * 3, y, t.hint)
                    y += pk.small.h + pad * 2
                }
            }
            scroll.update(y + scroll.y - top, ch)
            val n = articles.size
            when {
                idx > 0 && idx < n - 1 -> pk.hints("B" to "Back", "L1/R1" to "Prev/Next")
                idx > 0 -> pk.hints("B" to "Back", "L1" to "Prev")
                idx < n - 1 -> pk.hints("B" to "Back", "R1" to "Next")
                else -> pk.hints("B" to "Back")
            }
        }
    }

    companion object {
        private val REDDIT = Regex("^https?://(www\\.)?reddit\\.com/", RegexOption.IGNORE_CASE)
        private const val REDDIT_UA = "android:com.nxextras:1.0.0 (NextFeed port in NX Extras)"
        private const val MAX_FEEDS = 64
        private const val CACHE_MAX_AGE_SECS = 60 * 60
    }
}
