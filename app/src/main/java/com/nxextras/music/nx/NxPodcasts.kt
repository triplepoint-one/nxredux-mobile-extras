package com.nxextras.music.nx

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nxextras.core.LocalPad
import com.nxextras.core.Pad
import com.nxextras.core.PadHandler
import com.nxextras.music.PodcastFiles
import com.nxextras.music.Podcasts
import com.nxextras.music.SavedEpisode
import com.nxextras.music.Source
import com.nxextras.ui.LogicalCanvas
import com.nxextras.ui.NxColors
import com.nxextras.ui.NxFonts
import com.nxextras.ui.NxPage
import com.nxextras.ui.NxRow
import com.nxextras.ui.Text
import com.nxextras.ui.drawStr
import com.nxextras.ui.strW
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/*
 * NX Redux's Podcasts (module_podcast.c, ui_podcast.c): Continue Listening and Subscriptions, Manage Podcasts
 * (Search, Top Shows), the episode list with download / play / resume, the download queue and the podcast Now
 * Playing page (Left -10 s, Right +30 s, Up/Down speed).
 */

private fun stepSel(sel: Int, n: Int, d: Int) = if (n == 0) 0 else ((sel + d) % n + n) % n

/** Where B leads from an episode: back to Downloads if that's where it was started, otherwise to its podcast, as in NX Redux. */
internal fun afterEpisode(stack: List<Scr>, feedId: String?): Scr? = when {
    Scr.PodDownloads in stack -> Scr.PodDownloads
    feedId == null -> null
    PodcastFiles.orphan(feedId) -> Scr.PodDownloads
    else -> Scr.PodEpisodes(feedId)
}

/** Starts a downloaded episode where it was left ("Resuming at m:ss..."). */
private fun playEpisode(nav: Nav, feed: Podcasts.Feed, ep: Podcasts.Episode, file: File = Podcasts.localPath(feed, ep)) {
    if (!file.exists()) { nav.ov.toast("Episode not available"); return }
    Podcasts.clearNew(feed, ep.guid)
    Podcasts.touchCl(feed, ep)
    val p = Podcasts.progressSec(feed.id, ep.guid)
    if (p > 0) nav.ov.toast("Resuming at %d:%02d...".format(p / 60, p % 60))
    nav.music.playPodcast(feed, ep, file, if (p > 0) p * 1000L else 0L, nav.prefs.str("podcast.speed", "1.0").toFloatOrNull() ?: 1f)
    nav.push(Scr.PodPlaying)
}

/** Asks first, then takes the download off the card. If it's the one playing, it stops. */
private fun deleteDownload(nav: Nav, s: SavedEpisode) = nav.ov.confirm("Delete Download?", s.ep.title) {
    val m = nav.music
    if (m.source == Source.PODCAST && m.podcastFeedId == s.feed.id && m.podcastGuid == s.ep.guid) m.stop()
    Podcasts.delete(s) { gone -> nav.ov.toast(if (gone) "Download deleted" else "Couldn't delete the file") }
}

/* ---------------------------------------------------------------- main page */

@Composable
internal fun PodMain(nav: Nav, top: Entry) {
    @Suppress("UNUSED_VARIABLE") val v = Podcasts.version
    val cl = Podcasts.cl.take(Podcasts.CL_SHOWN)
    val subs = Podcasts.subs
    val done = Podcasts.saved.size; val busy = Podcasts.activeCount
    val hasDl = done > 0 || Podcasts.queue.isNotEmpty()
    val total = cl.size + subs.size + (if (hasDl) 1 else 0)
    val sel = top.sel.coerceIn(0, maxOf(0, total - 1))
    val rows = buildList {
        cl.forEachIndexed { i, c ->
            val f = Podcasts.feed(c.feedId)
            add(RichRow(c.episodeTitle, c.feedTitle, art = f?.let { Podcasts.thumb(it.id, it.artworkUrl) },
                header = if (i == 0) "Continue Listening" else null))
        }
        subs.forEachIndexed { i, f ->
            add(RichRow(f.title, "${f.episodeCount} Episodes", art = Podcasts.thumb(f.id, f.artworkUrl),
                badge = if (f.newCount > 0) "${f.newCount} New" else null, badgeAfter = true,
                header = if (i == 0) "Subscriptions" else null))
        }
        if (hasDl) add(RichRow("Downloads", listOfNotNull(if (done > 0 || busy == 0) "$done Episode${if (done != 1) "s" else ""}" else null,
            if (busy > 0) "$busy downloading" else null).joinToString(" | "), gap = true))
    }
    fun open(i: Int) {
        when {
            i < cl.size -> {
                val c = cl[i]
                val f = Podcasts.feed(c.feedId) ?: run { nav.ov.toast("Podcast not found"); return }
                nav.scope.launch {
                    val eps = Podcasts.episodes(f)
                    val k = eps.indexOfFirst { it.guid == c.guid }
                    if (k < 0 || !Podcasts.downloaded(f, eps[k])) nav.ov.toast("Episode not available") else playEpisode(nav, f, eps[k])
                }
            }
            i < cl.size + subs.size -> nav.push(Scr.PodEpisodes(subs[i - cl.size].id))
            else -> nav.push(Scr.PodDownloads)
        }
    }
    PadHandler(LocalPad.current) { e ->
        if (e.pad == Pad.MENU) {
            if (e.down && !e.repeat) nav.ov.menu(buildList {
                val si = sel - cl.size
                if (si in subs.indices) add(NxOverlay.Item("Unsubscribe") {
                    val f = subs[si]
                    nav.ov.confirm("Unsubscribe?", f.title) { Podcasts.unsubscribe(subs.indexOf(f)); nav.ov.toast("Unsubscribed") }
                })
                add(NxOverlay.Item("Manage Podcasts") { nav.push(Scr.PodManage) })
                add(nav.quitItem)
            })
            return@PadHandler true
        }
        if (!e.down) return@PadHandler false
        when (e.pad) {
            Pad.UP -> top.sel = stepSel(sel, total, -1)
            Pad.DOWN -> top.sel = stepSel(sel, total, 1)
            Pad.A -> if (!e.repeat) { if (total == 0) nav.push(Scr.PodManage) else open(sel) }
            Pad.B -> if (!e.repeat) nav.pop()
            Pad.START -> if (!e.repeat && nav.music.hasResume) nav.openNowPlaying()
            Pad.SELECT -> if (!e.repeat && nav.music.playing) nav.dark.start()
            else -> return@PadHandler false
        }
        true
    }
    val hints = when {
        total == 0 -> emptyList()
        hasDl && sel == total - 1 -> listOf("B" to "Back", "A" to "Open")
        sel < cl.size -> listOf("B" to "Back", "A" to "Play")
        else -> listOf("B" to "Back", "A" to "Select")
    }
    NxPage("Music Player | Podcasts", hints) {
        if (total == 0) EmptyState("No podcasts subscribed", "Press A to manage podcasts", listOf("B" to "Back", "A" to "Manage"))
        else RichList(rows, sel)
    }
}

internal fun podManageSpec(nav: Nav) = ListSpec("Music Player | Manage Podcasts", listOf(NxRow("Search"), NxRow("Top Shows")),
    open = { i ->
        if (i == 0) nav.ov.keyboard("Search podcasts") { q -> if (!q.isNullOrBlank()) nav.push(Scr.PodSearch(q.trim())) }
        else nav.push(Scr.PodTop)
    })

/* ---------------------------------------------------------------- Top Shows / Search Results */

@Composable
internal fun PodShows(nav: Nav, top: Entry, query: String?) {
    @Suppress("UNUSED_VARIABLE") val v = Podcasts.version
    var shows by remember(query) { mutableStateOf<List<Podcasts.Show>?>(null) }
    var failed by remember(query) { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(query, reload) {
        shows = null; failed = false
        val r = if (query == null) Podcasts.charts(force = reload > 0) else Podcasts.search(query)
        if (r == null) failed = true else shows = r
    }
    val list = shows.orEmpty()
    val sel = top.sel.coerceIn(0, maxOf(0, list.size - 1))
    fun subscribedIndex(s: Podcasts.Show): Int {
        val k = Podcasts.subIndexByItunes(s.itunesId)
        return if (k >= 0) k else Podcasts.subs.indexOfFirst { it.url == s.feedUrl }
    }
    PadHandler(LocalPad.current) { e ->
        if (e.pad == Pad.MENU) {
            if (e.down && !e.repeat) nav.ov.menu(buildList {
                if (query == null) add(NxOverlay.Item("Refresh List") { reload++ })
                add(nav.quitItem)
            })
            return@PadHandler true
        }
        if (!e.down) return@PadHandler false
        when (e.pad) {
            Pad.UP -> top.sel = stepSel(sel, list.size, -1)
            Pad.DOWN -> top.sel = stepSel(sel, list.size, 1)
            Pad.LEFT, Pad.L1 -> top.sel = (sel - 5).coerceAtLeast(0)
            Pad.RIGHT, Pad.R1 -> top.sel = (sel + 5).coerceAtMost(maxOf(0, list.size - 1))
            Pad.A -> if (!e.repeat && list.isNotEmpty()) {
                val s = list[sel]
                val k = subscribedIndex(s)
                if (k >= 0) nav.ov.confirm("Unsubscribe?", s.title) { Podcasts.unsubscribe(k); nav.ov.toast("Unsubscribed") }
                else {
                    nav.ov.loading = "Podcasts" to "Subscribing..."
                    nav.scope.launch {
                        val err = if (s.itunesId.isNotEmpty() && s.itunesId != "0") Podcasts.subscribeItunes(s.itunesId) else Podcasts.subscribe(s.feedUrl, "", s.artworkUrl)
                        nav.ov.loading = null
                        nav.ov.toast(err ?: "Subscribed!")
                    }
                }
            }
            Pad.B -> if (!e.repeat) nav.pop()
            else -> return@PadHandler false
        }
        true
    }
    val title = if (query == null) "Music Player | Top Shows" else "Music Player | Search Results"
    val subscribed = list.getOrNull(sel)?.let { subscribedIndex(it) >= 0 } == true
    NxPage(title, if (list.isEmpty()) listOf("B" to "Back") else listOf("B" to "Back", "A" to if (subscribed) "Unsubscribe" else "Subscribe")) {
        when {
            shows == null && !failed -> CenterMessage(if (query == null) "Loading..." else "Searching...")
            failed -> CenterMessage(if (query == null) "Couldn't load - check Wi-Fi" else "Search failed - check Wi-Fi")
            list.isEmpty() -> CenterMessage(if (query == null) "No shows available" else "No results found")
            else -> RichList(list.map { s ->
                RichRow(s.title, s.author, art = Podcasts.thumb(s.itunesId.ifEmpty { Podcasts.idOf(s.feedUrl) }, s.artworkUrl.replace("400x400bb", "200x200bb")))
            }, sel)
        }
    }
}

/* ---------------------------------------------------------------- Episodes */

@Composable
internal fun PodEpisodes(nav: Nav, top: Entry, feedId: String) {
    @Suppress("UNUSED_VARIABLE") val v = Podcasts.version
    val feed = Podcasts.feed(feedId)
    var eps by remember(feedId) { mutableStateOf(feed?.let { Podcasts.cachedEpisodes(it) }) }
    LaunchedEffect(feedId, feed?.episodeCount, feed?.newCount) { if (feed != null) eps = Podcasts.episodes(feed) }
    if (feed == null) { LaunchedEffect(Unit) { nav.pop() }; return }
    val list = eps.orEmpty()
    val sel = top.sel.coerceIn(0, maxOf(0, list.size - 1))
    val art = Podcasts.thumb(feed.id, feed.artworkUrl)
    val have = remember(feed.id, v, list.size) { Podcasts.downloadedNames(feed) }
    fun isDown(ep: Podcasts.Episode) = Podcasts.fileName(ep) in have

    fun refresh() {
        when {
            Podcasts.refreshing -> nav.ov.toast("Already refreshing...")
            !nav.online() -> nav.ov.toast("No network connection")
            else -> {
                nav.ov.toast("Checking for new episodes...")
                nav.scope.launch {
                    val n = Podcasts.refresh(feed)
                    eps = Podcasts.cachedEpisodes(Podcasts.feed(feedId) ?: feed)
                    nav.ov.toast(when { n < 0 -> "Refresh failed"; n > 0 -> "$n new episode${if (n > 1) "s" else ""} found!"; else -> "Already up to date" })
                }
            }
        }
    }
    PadHandler(LocalPad.current) { e ->
        if (e.pad == Pad.MENU) {
            if (e.down && !e.repeat) nav.ov.menu(buildList {
                add(NxOverlay.Item("Refresh Episodes") { refresh() })
                list.getOrNull(sel)?.let { ep ->
                    add(NxOverlay.Item("Mark Played/Unplayed") {
                        val played = Podcasts.progressSec(feed.id, ep.guid) != -1
                        Podcasts.setPlayed(feed.id, ep.guid, played)
                        nav.ov.toast(if (played) "Marked as played" else "Marked as unplayed")
                    })
                    Podcasts.saved.firstOrNull { it.feed.id == feed.id && it.ep.guid == ep.guid }?.let { s -> add(NxOverlay.Item("Delete Download") { deleteDownload(nav, s) }) }
                }
                add(nav.quitItem)
            })
            return@PadHandler true
        }
        if (!e.down) return@PadHandler false
        when (e.pad) {
            Pad.UP -> top.sel = stepSel(sel, list.size, -1)
            Pad.DOWN -> top.sel = stepSel(sel, list.size, 1)
            Pad.LEFT, Pad.L1 -> top.sel = (sel - 5).coerceAtLeast(0)
            Pad.RIGHT, Pad.R1 -> top.sel = (sel + 5).coerceAtMost(maxOf(0, list.size - 1))
            Pad.A -> if (!e.repeat && list.isNotEmpty()) {
                val ep = list[sel]
                val d = Podcasts.download(feed.id, ep.guid)
                when {
                    d != null && (d.status == Podcasts.PENDING || d.status == Podcasts.DOWNLOADING) -> { Podcasts.cancel(d); nav.ov.toast("Download cancelled") }
                    isDown(ep) -> playEpisode(nav, feed, ep)
                    !nav.online() -> nav.ov.toast("No network connection")
                    Podcasts.queueDownload(feed, ep) -> nav.ov.toast("Downloading...")
                    else -> nav.ov.toast("Download failed")
                }
            }
            Pad.B -> if (!e.repeat) nav.pop()
            Pad.START -> if (!e.repeat && nav.music.hasResume) nav.openNowPlaying()
            Pad.SELECT -> if (!e.repeat && nav.music.playing) nav.dark.start()
            else -> return@PadHandler false
        }
        true
    }
    val selEp = list.getOrNull(sel)
    val action = selEp?.let { ep ->
        val d = Podcasts.download(feed.id, ep.guid)
        when {
            d != null && (d.status == Podcasts.PENDING || d.status == Podcasts.DOWNLOADING) -> "Cancel"
            isDown(ep) -> if (Podcasts.progressSec(feed.id, ep.guid) > 0) "Resume" else "Play"
            else -> "Download"
        }
    }
    // ui_podcast.c's info area: 4.5 pill heights less the title band, about a third of the screen. There, the first episode
    // lies at the bottom of the screen. This screen has room for more of them, so they start right below it.
    val h = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.30f).dp
    val header: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().height(h).padding(horizontal = 14.dp, vertical = 4.dp)) {
            if (art != null) {
                Image(art, null, Modifier.fillMaxHeight().aspectRatio(1f), contentScale = ContentScale.Crop)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(feed.title, color = Color.White, fontSize = 17.sp)
                if (feed.author.isNotEmpty()) Text(feed.author, color = NxColors.hint, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                if (feed.description.isNotEmpty()) Text(feed.description, color = NxColors.hint, fontSize = 12.sp, maxLines = 3)
            }
        }
    }
    NxPage("Music Player | Episodes", if (action == null) listOf("B" to "Back") else listOf("B" to "Back", "A" to action)) {
        if (list.isEmpty()) Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(150.dp)) { header() }
            CenterMessage(if (eps == null) "Loading..." else "No episodes available")
        } else RichList(list.map { ep ->
            val d = Podcasts.download(feed.id, ep.guid)
            val prog = Podcasts.progressSec(feed.id, ep.guid)
            val date = Podcasts.fmtDate(ep.pubDate)
            val downloaded = isDown(ep)
            val sub = when {
                d?.status == Podcasts.DOWNLOADING -> null
                d?.status == Podcasts.PENDING -> "Queued"
                prog > 0 && ep.durationSec > 0 -> Podcasts.fmtPair(prog, ep.durationSec) + if (date.isNotEmpty()) " | $date" else ""
                else -> listOf(Podcasts.fmtDuration(ep.durationSec), date).filter { it.isNotEmpty() }.joinToString(" | ")
            }
            RichRow(ep.title, sub, badge = if (ep.isNew) "New" else null,
                progress = if (d?.status == Podcasts.DOWNLOADING) d.pct else -1,
                icons = listOfNotNull(if (prog == -1) "✓" else null, if (!downloaded) "↓" else null))
        }, sel, topH = h + 8.dp, top = header)
    }
}

/* ---------------------------------------------------------------- Downloads */

/**
 * NX Redux shows only what is being fetched here. This one also has what's on the card, ready to play or to delete, so
 * nobody has to look for an episode in a podcast that has hundreds of them.
 */
@Composable
internal fun PodDownloads(nav: Nav, top: Entry) {
    @Suppress("UNUSED_VARIABLE") val v = Podcasts.version
    val busy = Podcasts.queue
    val saved = Podcasts.saved
    val keys = busy.map { it.path } + saved.map { Podcasts.fileOf(it).path }
    val on = remember { arrayOfNulls<String>(1) }
    val sel = PodcastFiles.row(keys, on[0], top.sel)
    SideEffect { on[0] = keys.getOrNull(sel); top.sel = sel }
    fun go(i: Int) { on[0] = keys.getOrNull(i); top.sel = i }
    val dl = busy.getOrNull(sel); val ep = saved.getOrNull(sel - busy.size)
    fun played(s: SavedEpisode) = Podcasts.progressSec(s.feed.id, s.ep.guid) == -1

    PadHandler(LocalPad.current) { e ->
        if (e.pad == Pad.MENU) {
            if (e.down && !e.repeat) nav.ov.menu(buildList {
                if (dl != null) add(NxOverlay.Item("Remove Download") { Podcasts.cancel(dl); nav.ov.toast("Download removed") })
                if (ep != null) {
                    add(NxOverlay.Item("Mark Played/Unplayed") {
                        val now = !played(ep)
                        Podcasts.setPlayed(ep.feed.id, ep.ep.guid, now)
                        nav.ov.toast(if (now) "Marked as played" else "Marked as unplayed")
                    })
                    add(NxOverlay.Item("Delete Download") { deleteDownload(nav, ep) })
                }
                add(nav.quitItem)
            })
            return@PadHandler true
        }
        if (!e.down) return@PadHandler false
        when (e.pad) {
            Pad.UP -> go(stepSel(sel, keys.size, -1))
            Pad.DOWN -> go(stepSel(sel, keys.size, 1))
            Pad.LEFT, Pad.L1 -> go((sel - 5).coerceAtLeast(0))
            Pad.RIGHT, Pad.R1 -> go((sel + 5).coerceAtMost(maxOf(0, keys.size - 1)))
            Pad.A -> if (!e.repeat) {
                if (ep != null) playEpisode(nav, ep.feed, ep.ep, Podcasts.fileOf(ep))
                else if (dl?.status == Podcasts.FAILED) { if (nav.online()) Podcasts.retry(dl) else nav.ov.toast("No network connection") }
            }
            Pad.X -> if (!e.repeat) {
                if (ep != null) deleteDownload(nav, ep)
                else if (dl != null) { Podcasts.cancel(dl); nav.ov.toast("Download removed") }
            }
            Pad.B -> if (!e.repeat) nav.pop()
            Pad.START -> if (!e.repeat && nav.music.hasResume) nav.openNowPlaying()
            Pad.SELECT -> if (!e.repeat && nav.music.playing) nav.dark.start()
            else -> return@PadHandler false
        }
        true
    }
    val hints = when {
        keys.isEmpty() -> emptyList()
        ep != null -> listOf("B" to "Back", "X" to "Delete", "A" to if (Podcasts.progressSec(ep.feed.id, ep.ep.guid) > 0) "Resume" else "Play")
        dl?.status == Podcasts.FAILED -> listOf("B" to "Back", "X" to "Remove", "A" to "Retry")
        else -> listOf("B" to "Back", "X" to "Cancel")
    }
    NxPage("Music Player | Downloads", hints, right = if (saved.isEmpty()) null else PodcastFiles.size(saved.sumOf { it.file.bytes })) {
        if (keys.isEmpty()) EmptyState("No downloads", "Press A on an episode to download it", listOf("B" to "Back"))
        else RichList(busy.mapIndexed { i, d ->
            val header = if (i > 0) null else if (Podcasts.activeCount > 0) "Downloading" else "Failed"
            when (d.status) {
                Podcasts.DOWNLOADING -> RichRow(d.title, listOf("${d.pct}%", Podcasts.fmtSpeed(d.bps), Podcasts.fmtEta(d.eta).let { if (it.isEmpty()) "" else "ETA $it" })
                    .filter { it.isNotEmpty() }.joinToString("  "), progress = d.pct, header = header)
                Podcasts.PENDING -> RichRow(d.title, "Queued", header = header)
                Podcasts.COMPLETE -> RichRow(d.title, "Complete", subtitleColor = Color(80, 200, 80), header = header)
                else -> RichRow(d.title, if (d.retries > 0) "[Failed after ${d.retries} retries]" else "[Failed]", subtitleColor = Color(200, 80, 80), header = header)
            }
        } + saved.mapIndexed { i, s ->
            RichRow(s.ep.title, PodcastFiles.line(s.feed.title, Podcasts.progressSec(s.feed.id, s.ep.guid), s.ep.durationSec, s.file.bytes),
                art = Podcasts.thumb(s.feed.id, s.feed.artworkUrl), icons = if (played(s)) listOf("✓") else emptyList(),
                header = if (i == 0 && busy.isNotEmpty()) "On the card" else null)
        }, sel)
    }
}

/* ---------------------------------------------------------------- Now Playing */

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

@Composable
internal fun PodPlaying(nav: Nav) {
    val music = nav.music
    val m = rememberTextMeasurer(64)
    var frame by remember { mutableIntStateOf(0) }
    var help by remember { mutableStateOf(false) }
    var bg by remember { mutableStateOf<ImageBitmap?>(null) }
    var titleStart by remember { mutableFloatStateOf(System.nanoTime() / 1e9f) }
    val feed = Podcasts.feed(music.podcastFeedId)
    var eps by remember(feed?.id) { mutableStateOf(feed?.let { Podcasts.cachedEpisodes(it) }.orEmpty()) }
    LaunchedEffect(feed?.id) { if (feed != null) eps = Podcasts.episodes(feed) }
    val idx = eps.indexOfFirst { it.guid == music.podcastGuid }
    val mine = Podcasts.saved.filter { it.feed.id == feed?.id }.map { it.ep }
    val ep = eps.getOrNull(idx) ?: mine.firstOrNull { it.guid == music.podcastGuid }
    // The podcast's order first, then what it no longer lists.
    val dl = remember(eps, mine.size) { eps.filter { e -> mine.any { it.guid == e.guid } } + mine.filter { m -> eps.none { it.guid == m.guid } } }
    LaunchedEffect(Unit) { while (true) withFrameNanos { music.tick(); frame++ } }
    LaunchedEffect(feed?.id, Podcasts.version) {
        if (bg == null && feed != null) {
            Podcasts.thumb(feed.id, feed.artworkUrl)
            bg = withContext(Dispatchers.IO) { Podcasts.artFile(feed.id)?.let { f -> BitmapFactory.decodeFile(f.path)?.let { albumBackground(it) } } }
        }
    }
    LaunchedEffect(ep?.guid) { titleStart = System.nanoTime() / 1e9f }
    fun leave() { afterEpisode(nav.stack.map { it.s }, feed?.id)?.let { nav.backTo(it) } ?: nav.pop() }
    // A finished episode, or playback moved elsewhere: back to where it came from.
    var was by remember { mutableStateOf(false) }
    LaunchedEffect(music.source, music.ended) {
        if (music.source == Source.PODCAST && !music.ended) was = true
        else if (was) leave()
    }
    fun back() {
        if (!music.playing) music.stop()
        leave()
    }
    PadHandler(LocalPad.current) { e ->
        if (e.pad == Pad.MENU) {
            if (e.down && !e.repeat) {
                if (help) help = false
                else nav.ov.menu(listOf(NxOverlay.Item("Playback Controls") { help = true }, nav.quitItem))
            }
            return@PadHandler true
        }
        if (!e.down) return@PadHandler false
        if (help) { if (!e.repeat && (e.pad == Pad.A || e.pad == Pad.B)) help = false; return@PadHandler true }
        when (e.pad) {
            Pad.LEFT -> music.seekBy(-10_000)
            Pad.RIGHT -> music.seekBy(30_000)
            Pad.UP, Pad.DOWN -> if (!e.repeat) {
                val k = SPEEDS.indexOfFirst { it >= music.speed - .01f }.coerceAtLeast(0)
                val f = SPEEDS[(k + if (e.pad == Pad.UP) 1 else -1).coerceIn(0, SPEEDS.size - 1)]
                music.changeSpeed(f); nav.prefs.setStr("podcast.speed", f.toString())
                nav.ov.toast("Speed: ${Podcasts.fmtSpeedFactor(f)}x")
            }
            Pad.A -> if (!e.repeat) music.toggle()
            Pad.B -> if (!e.repeat) back()
            Pad.START -> if (!e.repeat) nav.exit()
            Pad.SELECT -> if (!e.repeat) nav.dark.start()
            else -> return@PadHandler false
        }
        true
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        LogicalCanvas(1024f, 768f) {
            if (frame < 0) return@LogicalCanvas
            val hw = 1024f; val hh = 768f
            bg?.let { drawImage(it) }
            if (feed == null || ep == null) { drawStr(m, "Nothing playing", hw / 2, hh / 2 - 30, F_MEDIUM, GRAY, anchor = .5f); return@LogicalCanvas }
            var x = badge(m, "PODCAST", PAD, PAD)
            if (music.speed != 1f) x = badge(m, "${Podcasts.fmtSpeedFactor(music.speed)}x", x + sc(4f), PAD)
            val di = dl.indexOfFirst { it.guid == ep.guid }
            val counter = if (di >= 0) "%02d / %02d".format(di + 1, dl.size) else "%02d / %02d".format(idx + 1, eps.size)
            drawStr(m, counter, x + sc(8f), PAD, F_TINY, GRAY, boxH = BADGE_H)
            clock(m)

            var y = sc(50f)
            val full = hw - PAD * 2
            drawStr(m, feed.title, PAD, y, F_MEDIUM, GRAY, maxW = full)
            y += F_MEDIUM * 1.32f + sc(2f)
            val tw = strW(m, ep.title, F_TITLE)
            if (tw > full) {
                val t = System.nanoTime() / 1e9f - titleStart
                val gap = 80f
                val off = if (t < 1.5f || !music.playing) 0f else ((t - 1.5f) * 60f) % (tw + gap)
                clipRect(PAD, y - 4, PAD + full, y + F_TITLE * 1.4f) {
                    drawStr(m, ep.title, PAD - off, y, F_TITLE, WHITE)
                    drawStr(m, ep.title, PAD - off + tw + gap, y, F_TITLE, WHITE)
                }
            } else drawStr(m, ep.title, PAD, y, F_TITLE, WHITE)
            y += F_TITLE * 1.32f + sc(2f)
            if (ep.description.isNotEmpty()) for (l in wrap(m, Podcasts.stripHtml(ep.description), F_SMALL, full, 4)) {
                drawStr(m, l, PAD, y, F_SMALL, GRAY, maxW = full); y += F_SMALL * 1.32f
            }
            // progress bar + times
            val barY = hh - sc(35f); val barH = sc(4f); val barW = hw - PAD * 2
            drawRect(Color(60, 60, 60), Offset(PAD, barY), GSize(barW, barH))
            if (music.duration > 0) drawRect(Color.White, Offset(PAD, barY), GSize(barW * (music.position.toFloat() / music.duration).coerceIn(0f, 1f), barH))
            val ty = barY + barH + sc(8f)
            drawStr(m, com.nxextras.ui.fmtTime(music.position), PAD, ty, F_TINY, GRAY)
            drawStr(m, com.nxextras.ui.fmtTime(music.duration), hw - PAD, ty, F_TINY, GRAY, anchor = 1f)
            if (!music.playing) drawStr(m, "PAUSED", hw / 2, ty, F_TINY, GRAY, anchor = .5f)
        }
        if (help) ControlsHelp("Podcast Player", PODCAST_CONTROLS)
    }
}
