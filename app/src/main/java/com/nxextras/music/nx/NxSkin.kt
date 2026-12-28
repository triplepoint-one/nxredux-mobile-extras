package com.nxextras.music.nx

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Size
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.nxextras.core.LocalPad
import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.core.PadHandler
import com.nxextras.music.Album
import com.nxextras.music.Artist
import com.nxextras.music.Folder
import com.nxextras.music.Lyrics
import com.nxextras.music.Music
import com.nxextras.music.MusicPrefs
import com.nxextras.music.Playlists
import com.nxextras.music.Podcasts
import com.nxextras.music.Radio
import com.nxextras.music.Source
import com.nxextras.music.SpectrumAnalyzer
import com.nxextras.music.Track
import com.nxextras.ui.LogicalCanvas
import com.nxextras.ui.NxColors
import com.nxextras.ui.NxFonts
import com.nxextras.ui.NxGlyph
import com.nxextras.ui.NxHintBar
import com.nxextras.ui.NxList
import com.nxextras.ui.NxPage
import com.nxextras.ui.NxRow
import com.nxextras.ui.Text
import com.nxextras.ui.drawStr
import com.nxextras.ui.fmtTime
import com.nxextras.ui.listStep
import com.nxextras.ui.strW
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The NX skin: NX Redux's own Music Player (nx-handheld workspace/all/musicplayer): its main menu (Resume / Now
 * Playing, Library, Online Radio, Podcasts, Settings), its Files browser and Playlists, the Now Playing pages drawn at
 * the Brick Pro's 1024x768 layout (scale 2.5), and the MENU context menu on every page (Quit App asks whether to keep
 * playing in the background). Music buttons: A play/pause · B back · Left/Right seek 5 s · Down/L1 previous ·
 * Up/R1 next · X shuffle · Y repeat · L2 visualiser · R2 lyrics · Select screen off (Select+A wakes) · Start play in
 * background · Menu controls. Added for the Hammer: Albums, Artists and Songs beside Files and Playlists, and a
 * bitrate badge beside the format badge.
 */
internal sealed interface Scr {
    data object Menu : Scr
    data object Lib : Scr
    data class Files(val f: Folder) : Scr
    data object Albums : Scr
    data class AlbumTracks(val a: Album) : Scr
    data object Artists : Scr
    data class ArtistAlbums(val a: Artist) : Scr
    data object Songs : Scr
    data object Player : Scr
    data object Settings : Scr
    data object Credits : Scr
    data object PlaylistList : Scr
    data class PlaylistTracks(val name: String) : Scr
    data object RadioList : Scr
    data object RadioCountries : Scr
    data class RadioStations(val code: String) : Scr
    data object RadioHelp : Scr
    data object RadioPlaying : Scr
    data object PodMain : Scr
    data object PodManage : Scr
    data object PodTop : Scr
    data class PodSearch(val q: String) : Scr
    data class PodEpisodes(val feedId: String) : Scr
    data object PodPlaying : Scr
    data object PodDownloads : Scr
}

internal class Entry(val s: Scr) { var sel by mutableIntStateOf(0) }

private val SPECTRUM_NAMES = listOf("Vertical", "White", "Rainbow", "Magnitude", "Off")
private val SCREEN_OFF = listOf(60, 90, 120, 0)

/** Everything a page needs: the engine, settings, the page stack and the shared modals. */
internal class Nav(val ctx: Context, val music: Music, val prefs: MusicPrefs, val playlists: Playlists, val exit: () -> Unit, val pick: () -> Unit) {
    val stack = mutableStateListOf(Entry(Scr.Menu))
    val top: Entry get() = stack.last()
    val ov = NxOverlay()
    val dark = DarkScreen()

    fun push(s: Scr) { stack.add(Entry(s)) }
    fun pop() { ov.clearToast(); if (stack.size > 1) stack.removeAt(stack.lastIndex) else quit() }
    /** Back to [pred]'s page if it is on the stack. */
    fun popTo(pred: (Scr) -> Boolean) { ov.clearToast(); while (stack.size > 1 && !pred(top.s)) stack.removeAt(stack.lastIndex) }
    /** A playing page's B: its list page, which it replaces when it was opened from the main menu. */
    fun backTo(s: Scr) {
        if (stack.any { it.s == s }) popTo { it == s } else stack[stack.lastIndex] = Entry(s)
    }
    val scope = kotlinx.coroutines.MainScope()
    /** Whether the main menu had its Resume / Now Playing row last time (its rows shift when it comes or goes). */
    var menuHadFirst: Boolean? = null
    val startedAt = android.os.SystemClock.uptimeMillis()

    /** ModuleCommon_confirmAppExit: while something plays, ask whether it keeps playing after the app closes. */
    fun quit() {
        if (!music.playing) { exit(); return }
        ov.choice("Continue playback in background?", "Music will keep playing after the app exits.",
            onYes = { exit() }, onNo = { music.stop(); exit() })
    }
    val quitItem get() = NxOverlay.Item("Quit App") { quit() }

    fun online(): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    val autoScreenOff: Int get() = prefs.int("nx.screenoff", 60)

    /** The first menu row and the Now Playing route by what is playing (Background_getActive). */
    fun openNowPlaying() {
        if (!music.playing) music.toggle()
        pushSong()
    }
    /** The page of whatever is on, playing or paused. */
    fun pushSong() = when (music.source) {
        Source.RADIO -> push(Scr.RadioPlaying)
        Source.PODCAST -> push(Scr.PodPlaying)
        else -> push(Scr.Player)
    }
}

@Composable
fun NxSkin(music: Music, prefs: MusicPrefs, playlists: Playlists, exit: () -> Unit, pick: () -> Unit, onSong: Boolean) {
    val ctx = LocalContext.current
    val nav = remember { Radio.init(ctx); Podcasts.init(ctx); Nav(ctx, music, prefs, playlists, exit, pick).also { if (onSong && music.hasResume) it.pushSong() } }
    val top = nav.top
    Box(Modifier.fillMaxSize()) {
        when (val s = top.s) {
            Scr.Player -> NxPlayer(nav)
            Scr.Settings -> NxSettings(nav, top)
            Scr.Credits -> Credits(nav)
            Scr.RadioPlaying -> RadioPlaying(nav)
            Scr.RadioHelp -> RadioHelp(nav)
            Scr.PodMain -> PodMain(nav, top)
            Scr.PodTop -> PodShows(nav, top, null)
            is Scr.PodSearch -> PodShows(nav, top, s.q)
            is Scr.PodEpisodes -> PodEpisodes(nav, top, s.feedId)
            Scr.PodPlaying -> PodPlaying(nav)
            Scr.PodDownloads -> PodDownloads(nav, top)
            else -> NxListPages(nav, top)
        }
        NxOverlays(nav.ov)
        val playingPage = top.s == Scr.Player || top.s == Scr.RadioPlaying || top.s == Scr.PodPlaying
        DarkScreenView(nav.dark, if (playingPage) nav.autoScreenOff else 0, music.playing) { music.toggle() }
    }
}

/** One plain NX list page: what it shows and what its buttons do. */
internal class ListSpec(
    val title: String,
    val rows: List<NxRow>,
    val open: (Int) -> Unit,
    val hints: List<Pair<String, String>> = listOf("B" to "Back", "A" to "Select"),
    val context: (Int) -> List<NxOverlay.Item> = { emptyList() },
    val empty: Triple<String, String?, List<Pair<String, String>>>? = null,
    val emptyA: (() -> Unit)? = null,
    val buttons: (PadEvent, Int) -> Boolean = { _, _ -> false },
    val note: List<String> = emptyList(),
    val icons: Boolean = false,
    val back: (() -> Unit)? = null,
)

@Composable
private fun NxListPages(nav: Nav, top: Entry) {
    val music = nav.music
    val lib = music.library
    val spec: ListSpec = when (val s = top.s) {
        Scr.Menu -> menuSpec(nav)
        Scr.Lib -> {
            val items = listOf("Files", "Playlists", "Albums", "Artists", "Songs")
            ListSpec("Music Player | Library", items.map { NxRow(it) }, open = { i ->
                val l = lib
                if (i == 1) nav.push(Scr.PlaylistList)
                else if (l != null) when (i) { 0 -> nav.push(Scr.Files(l.root)); 2 -> nav.push(Scr.Albums); 3 -> nav.push(Scr.Artists); else -> nav.push(Scr.Songs) }
            })
        }
        is Scr.Files -> filesSpec(nav, s.f)
        Scr.Albums -> {
            val albums = lib?.albums.orEmpty()
            ListSpec("Library | Albums", albums.map { NxRow(it.title, it.artist) }, open = { i -> nav.push(Scr.AlbumTracks(albums[i])) })
        }
        is Scr.AlbumTracks -> tracksSpec(nav, "Albums | ${s.a.title}", s.a.tracks) { if (it.trackNo > 0) "%02d  ".format(it.trackNo) + it.title else it.title }
        Scr.Artists -> {
            val artists = lib?.artists.orEmpty()
            ListSpec("Library | Artists", artists.map { NxRow(it.name, "${it.tracks.size}") }, open = { i -> nav.push(Scr.ArtistAlbums(artists[i])) })
        }
        is Scr.ArtistAlbums -> ListSpec("Artists | ${s.a.name}",
            listOf(NxRow("All Songs", iconTag = "play-all")) + s.a.albums.map { NxRow(it.title, if (it.year > 0) "${it.year}" else null) },
            open = { i -> if (i == 0) playAndOpen(nav, s.a.tracks, 0, "Artists | ${s.a.name}") else nav.push(Scr.AlbumTracks(s.a.albums[i - 1])) },
            icons = true)
        Scr.Songs -> tracksSpec(nav, "Library | Songs", lib?.songs.orEmpty(), secondary = { it.artist }) { it.title }
        Scr.PlaylistList -> playlistsSpec(nav)
        is Scr.PlaylistTracks -> playlistTracksSpec(nav, s.name)
        Scr.RadioList -> radioListSpec(nav)
        Scr.RadioCountries -> radioCountriesSpec(nav)
        is Scr.RadioStations -> radioStationsSpec(nav, s.code)
        Scr.PodManage -> podManageSpec(nav)
        else -> ListSpec("", emptyList(), open = {})
    }
    val rows = spec.rows
    val sel = top.sel.coerceIn(0, maxOf(0, rows.size - 1))
    PadHandler(LocalPad.current) { e ->
        if (e.pad == Pad.MENU) {
            // A MENU tap opens the page's context menu (always ending in Quit App).
            if (e.down && !e.repeat) nav.ov.menu(spec.context(sel) + nav.quitItem)
            return@PadHandler true
        }
        if (!e.down) return@PadHandler false
        if (spec.buttons(e, sel)) return@PadHandler true
        when (e.pad) {
            Pad.UP -> top.sel = listStep(top.sel, rows.size, -1)
            Pad.DOWN -> top.sel = listStep(top.sel, rows.size, 1)
            Pad.LEFT, Pad.L1 -> top.sel = listStep(top.sel, rows.size, -8, wrap = false)
            Pad.RIGHT, Pad.R1 -> top.sel = listStep(top.sel, rows.size, 8, wrap = false)
            Pad.A -> if (!e.repeat) { if (rows.isNotEmpty()) spec.open(sel) else spec.emptyA?.invoke() }
            Pad.B -> if (!e.repeat) (spec.back ?: nav::pop)()
            Pad.START -> if (!e.repeat && music.hasResume) nav.openNowPlaying()
            Pad.SELECT -> if (!e.repeat && music.playing) nav.dark.start()
            else -> return@PadHandler false
        }
        true
    }
    val scanning = lib == null && top.s !is Scr.Menu && top.s !is Scr.PlaylistList && !isOnline(top.s)
    val showEmpty = rows.isEmpty() && spec.empty != null
    NxPage(spec.title, if (showEmpty) emptyList() else spec.hints, right = if (lib == null && top.s == Scr.Menu) "Scanning…" else null) {
        when {
            scanning -> Text("Scanning your music…", color = NxColors.hint, fontSize = 16.sp, modifier = Modifier.padding(24.dp))
            lib != null && lib.tracks.isEmpty() && top.s == Scr.Lib ->
                EmptyState("No music files found", "Add music to the Music folder on your SD card", emptyList())
            showEmpty -> spec.empty!!.let { (t, st, h) -> EmptyState(t, st, h) }
            else -> Box(Modifier.fillMaxSize()) {
                NxList(rows, sel, icon = if (spec.icons) { r, on -> FormatIcon(r.iconTag, on) } else null)
                if (spec.note.isNotEmpty()) Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    spec.note.forEach { Text(it, color = NxColors.hint, fontFamily = NxFonts.misans, fontSize = 11.sp) }
                }
            }
        }
    }
}

private fun isOnline(s: Scr) = s is Scr.RadioList || s is Scr.RadioCountries || s is Scr.RadioStations || s is Scr.PodManage

private fun playAndOpen(nav: Nav, tracks: List<Track>, i: Int, source: String) {
    nav.music.play(tracks, i, source)
    nav.push(Scr.Player)
}

/* ---------------------------------------------------------------- main menu (ui_main.c, module_menu.c) */

private fun menuSpec(nav: Nav): ListSpec {
    val music = nav.music
    val first: String? = when {
        music.playing -> "Now Playing: " + when (music.source) { Source.RADIO -> "Radio"; Source.PODCAST -> "Podcast"; Source.MUSIC -> "Music"; else -> "Audio" }
        music.hasResume -> "Resume: " + when (music.source) {
            Source.RADIO -> "Radio"
            Source.PODCAST -> Podcasts.cl.firstOrNull { it.guid == music.podcastGuid }?.episodeTitle ?: "Podcast"
            else -> music.current?.title ?: "Music"
        }
        else -> null
    }
    val items = listOfNotNull(first, "Library", "Online Radio", "Podcasts", "Settings")
    // Keep the cursor on the same row when the first row appears or goes (module_menu.c rebuilds the view).
    // Not while the app is starting up (player connecting, resume restoring): NX builds the menu at launch with the
    // row already there and the cursor on it.
    val has = first != null
    val settled = android.os.SystemClock.uptimeMillis() - nav.startedAt > 1500
    nav.menuHadFirst?.let { had -> if (had != has && settled) nav.stack.firstOrNull()?.let { it.sel = (it.sel + if (has) 1 else -1).coerceAtLeast(0) } }
    nav.menuHadFirst = has
    return ListSpec("Music Player", items.map { NxRow(it) },
        open = { i ->
            when (items[i]) {
                "Library" -> nav.push(Scr.Lib)
                "Online Radio" -> { Radio.refresh(); nav.push(Scr.RadioList) }
                "Podcasts" -> { Podcasts.autoRefresh(nav.online()); nav.push(Scr.PodMain) }
                "Settings" -> nav.push(Scr.Settings)
                else -> nav.openNowPlaying()
            }
        },
        hints = listOf("B" to "Exit", "A" to "Open"),
        context = {
            when {
                music.playing -> listOf(NxOverlay.Item("Stop Playback") { music.stop() })
                music.hasResume -> listOf(NxOverlay.Item("Clear History") { music.clearResume() })
                else -> emptyList()
            }
        },
        back = { nav.quit() })
}

/* ---------------------------------------------------------------- Files (module_player.c browser) */

private fun filesSpec(nav: Nav, f: Folder): ListSpec {
    val playAll = f.tracks.size > 1 || (f.tracks.isEmpty() && f.folders.isNotEmpty() && f.count() > 0)
    val title = if (nav.stack.count { it.s is Scr.Files } <= 1) "Music Player | Files" else "Files | ${f.name}"
    val rows = buildList {
        if (playAll) add(NxRow("Play All", iconTag = "play-all"))
        f.folders.forEach { add(NxRow(it.name, iconTag = "folder")) }
        f.tracks.forEach { add(NxRow(it.file.substringBeforeLast('.'), iconTag = it.format)) }
    }
    fun target(i0: Int): Any? {
        val i = if (playAll) i0 - 1 else i0
        return when { i < 0 -> null; i < f.folders.size -> f.folders[i]; else -> f.tracks.getOrNull(i - f.folders.size) }
    }
    return ListSpec(title, rows, icons = true,
        open = { i0 ->
            if (playAll && i0 == 0) playAndOpen(nav, f.tracks.ifEmpty { f.allTracks() }, 0, "Files | ${f.name}")
            else when (val t = target(i0)) {
                is Folder -> nav.push(Scr.Files(t))
                is Track -> playAndOpen(nav, f.tracks, f.tracks.indexOf(t), "Files | ${f.name}")
            }
        },
        context = { i ->
            when (val t = target(i)) {
                is Folder -> listOf(
                    NxOverlay.Item("Rename Folder") { renameEntry(nav, File(t.path)) },
                    NxOverlay.Item("Delete Folder") { deleteEntry(nav, File(t.path), true) },
                    NxOverlay.Item("Add Folder to Playlist") { addToPlaylist(nav, t.allTracks(), folder = true) })
                is Track -> listOf(
                    NxOverlay.Item("Rename File") { renameEntry(nav, File(t.path)) },
                    NxOverlay.Item("Delete File") { deleteEntry(nav, File(t.path), false) },
                    NxOverlay.Item("Add to Playlist") { addToPlaylist(nav, listOf(t), folder = false) })
                else -> emptyList()
            }
        })
}

private fun tracksSpec(nav: Nav, title: String, tracks: List<Track>, secondary: (Track) -> String? = { null }, label: (Track) -> String) =
    ListSpec(title, tracks.map { NxRow(label(it), secondary(it), iconTag = it.format) }, icons = true,
        open = { i -> playAndOpen(nav, tracks, i, title) },
        context = { i -> tracks.getOrNull(i)?.let { t -> listOf(NxOverlay.Item("Add to Playlist") { addToPlaylist(nav, listOf(t), folder = false) }) }.orEmpty() })

/** rename_browser_entry: the keyboard, prompt "Rename: <name>"; files keep their extension unless typed. */
private fun renameEntry(nav: Nav, f: File) {
    nav.ov.keyboard("Rename: ${f.name}", if (f.isDirectory) f.name else f.nameWithoutExtension) { typed ->
        val n = typed?.trim().orEmpty()
        if (n.isEmpty() || n.contains('/')) return@keyboard
        val ext = if (f.isDirectory) "" else f.extension
        val name = if (ext.isNotEmpty() && !n.endsWith(".$ext", true)) "$n.$ext" else n
        val to = File(f.parentFile, name)
        if (to.path == f.path) return@keyboard
        if (to.exists() || !f.renameTo(to)) { nav.ov.toast("Rename failed"); return@keyboard }
        rescan(nav, listOf(f.path, to.path))
    }
}

private fun deleteEntry(nav: Nav, f: File, dir: Boolean) {
    nav.ov.confirm(if (dir) "Delete Folder?" else "Delete File?", f.name) {
        if (!f.deleteRecursively()) { nav.ov.toast("Delete failed"); return@confirm }
        rescan(nav, listOf(f.path))
    }
}

/** Tell Android's media index about renamed or deleted files, then rebuild the library. */
private fun rescan(nav: Nav, paths: List<String>) {
    MediaScannerConnection.scanFile(nav.ctx, paths.toTypedArray(), null) { _, _ -> }
    // The pages hold the old folder objects: go back to the library, which reopens on the new scan.
    nav.popTo { it == Scr.Lib }
    nav.music.scan()
}

/** add_to_playlist.c: "+ New Playlist" first, then each playlist with its track count. */
internal fun addToPlaylist(nav: Nav, tracks: List<Track>, folder: Boolean) {
    val pls = nav.playlists.all.toList()
    val items = listOf("+ New Playlist" to null) + pls.map { it.name to "${it.ids.size} track${if (it.ids.size == 1) "" else "s"}" }
    fun addTo(name: String) {
        val pl = nav.playlists.all.firstOrNull { it.name == name } ?: return
        val fresh = tracks.map { it.id }.filter { it !in pl.ids }
        if (fresh.isEmpty()) { nav.ov.toast("Already in $name"); return }
        nav.playlists.add(name, fresh)
        nav.ov.toast(if (folder) "Added ${fresh.size} track${if (fresh.size == 1) "" else "s"} to $name" else "Added to $name")
    }
    nav.ov.listDialog("Add to Playlist", items) { i ->
        if (i == 0) nav.ov.keyboard("Playlist name") { n ->
            val name = n?.trim().orEmpty()
            if (name.isEmpty()) return@keyboard
            if (name.contains('/')) { nav.ov.toast("Invalid name"); return@keyboard }
            nav.playlists.create(name)
            addTo(name)
        } else addTo(pls[i - 1].name)
    }
}

/* ---------------------------------------------------------------- Playlists (module_playlist.c, ui_playlist.c) */

private fun newPlaylist(nav: Nav) {
    nav.ov.keyboard("Playlist name") { n ->
        val name = n?.trim().orEmpty()
        when {
            name.isEmpty() -> {}
            name.contains('/') -> nav.ov.toast("Invalid name")
            nav.playlists.create(name) == null -> nav.ov.toast("Already exists")
            else -> nav.ov.toast("Playlist created")
        }
    }
}

private fun playlistsSpec(nav: Nav): ListSpec {
    val pls = nav.playlists.all
    return ListSpec("Music Player | Playlists", pls.map { NxRow("${it.name} (${it.ids.size})") },
        open = { i -> nav.push(Scr.PlaylistTracks(pls[i].name)) },
        empty = Triple("No playlists saved", "Press A to create a playlist", listOf("B" to "Back", "A" to "New")),
        emptyA = { newPlaylist(nav) },
        buttons = { e, _ -> if (e.pad == Pad.Y && !e.repeat) { newPlaylist(nav); true } else false },
        context = { i ->
            val pl = pls.getOrNull(i) ?: return@ListSpec emptyList()
            listOf(
                NxOverlay.Item("Rename Playlist") {
                    nav.ov.keyboard("Playlist name", pl.name) { n ->
                        val name = n?.trim().orEmpty()
                        when {
                            name.isEmpty() || name == pl.name -> {}
                            name.contains('/') -> nav.ov.toast("Invalid name")
                            !nav.playlists.rename(pl.name, name) -> nav.ov.toast("Already exists")
                            else -> nav.ov.toast("Playlist renamed")
                        }
                    }
                },
                NxOverlay.Item("Delete Playlist") {
                    nav.ov.confirm("Delete Playlist?", pl.name) { nav.playlists.delete(pl.name); nav.ov.toast("Playlist deleted") }
                })
        })
}

private fun playlistTracksSpec(nav: Nav, name: String): ListSpec {
    val pl = nav.playlists.all.firstOrNull { it.name == name }
    val tracks = pl?.let { nav.playlists.tracks(it, nav.music.library) }.orEmpty()
    return ListSpec("Music Player | $name", tracks.map { NxRow(it.title, iconTag = it.format) }, icons = true,
        hints = listOf("B" to "Back", "A" to "Play"),
        open = { i -> playAndOpen(nav, tracks, i, "Playlists | $name") },
        empty = Triple("No tracks in playlist", "Add tracks from the music browser", listOf("B" to "Back")),
        context = { i ->
            if (i !in tracks.indices) emptyList()
            else listOf(NxOverlay.Item("Remove from Playlist") {
                nav.ov.confirm("Remove Track?", tracks[i].title) { nav.playlists.remove(name, i); nav.ov.toast("Track removed") }
            })
        })
}

private val iconCache = HashMap<String, ImageBitmap?>()

@Composable
private fun FormatIcon(tag: String?, on: Boolean) {
    val ctx = LocalContext.current
    val name = when (tag) {
        null -> return
        "folder" -> "folder"; "play-all" -> "play-all"
        "MP3" -> "mp3"; "FLAC" -> "flac"; "OGG", "OPUS" -> "ogg"; "WAV" -> "wav"; "M4A", "ALAC" -> "m4a"; "AAC" -> "aac"
        else -> "audio"
    }
    val img = iconCache.getOrPut(name) {
        try { ctx.assets.open("nx/icons/icon-$name.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() } } catch (e: Exception) { null }
    } ?: return
    Image(img, null, Modifier.size(22.dp), colorFilter = ColorFilter.tint(if (on) NxColors.onAccent else NxColors.ink))
}

/* ---------------------------------------------------------------- Settings (ui_settings.c) */

@Composable
private fun NxSettings(nav: Nav, entry: Entry) {
    val music = nav.music; val prefs = nav.prefs
    val so = prefs.int("nx.screenoff", 60)
    val rows = listOf(
        NxRow("Player style", MusicPrefs.styleName(prefs.skin)),
        NxRow("Visualizer", SPECTRUM_NAMES[prefs.int("nx.spectrum", 0)]),
        NxRow("Lyrics", if (prefs.int("nx.lyrics", 0) == 1) "On" else "Off"),
        NxRow("Auto Screen Off", if (so == 0) "Off" else "${so}s"),
        NxRow("Scrobble Log", if (prefs.int("scrobble", 0) == 1) "On" else "Off"),
        NxRow("Clear art cache"),
        NxRow("Clear lyrics cache"),
        NxRow("Rescan library", if (music.library == null) "Scanning…" else "${music.library?.tracks?.size ?: 0} songs"),
        NxRow("Credits"),
    )
    fun change(i: Int, d: Int) {
        when (i) {
            0 -> nav.pick()
            1 -> prefs.setInt("nx.spectrum", ((prefs.int("nx.spectrum", 0) + d) % 5 + 5) % 5)
            2 -> prefs.setInt("nx.lyrics", 1 - prefs.int("nx.lyrics", 0))
            3 -> { val k = SCREEN_OFF.indexOf(so).coerceAtLeast(0); prefs.setInt("nx.screenoff", SCREEN_OFF[((k + d) % 4 + 4) % 4]) }
            4 -> prefs.setInt("scrobble", 1 - prefs.int("scrobble", 0))
            5 -> if (d > 0) { Podcasts.clearArtCache(); nav.ov.toast("Art cache cleared") }
            6 -> if (d > 0) { File(nav.ctx.cacheDir, "lyrics").deleteRecursively(); nav.ov.toast("Lyrics cache cleared") }
            7 -> if (d > 0 && music.library != null) music.scan(full = true)
            8 -> if (d > 0) nav.push(Scr.Credits)
        }
    }
    PadHandler(LocalPad.current) { e ->
        if (e.pad == Pad.MENU) { if (e.down && !e.repeat) nav.ov.menu(listOf(nav.quitItem)); return@PadHandler true }
        if (!e.down) return@PadHandler false
        when (e.pad) {
            Pad.UP -> entry.sel = listStep(entry.sel, rows.size, -1)
            Pad.DOWN -> entry.sel = listStep(entry.sel, rows.size, 1)
            Pad.LEFT -> if (!e.repeat) change(entry.sel, -1)
            Pad.RIGHT, Pad.A -> if (!e.repeat) change(entry.sel, 1)
            Pad.B -> if (!e.repeat) nav.pop()
            else -> return@PadHandler false
        }
        true
    }
    NxPage("Music Player | Settings", listOf("B" to "Back", "←→" to "Change", "A" to "Select")) {
        NxList(rows.mapIndexed { i, r -> if (i == entry.sel && i in 1..4) r.copy(secondary = "‹ ${r.secondary} ›") else r }, entry.sel)
    }
}

/** Whose work this is: assets/credits.txt, for all of NX Extras. */
@Composable
private fun Credits(nav: Nav) {
    val lines = remember {
        try { nav.ctx.assets.open("credits.txt").bufferedReader().use { it.readLines() } } catch (e: Exception) { emptyList() }
    }
    TextPage(nav, "Music Player | Credits", lines)
}

/* ---------------------------------------------------------------- Now Playing (ui_music.c) */

internal const val S = 2.5f                     // the Brick Pro's FIXED_SCALE
internal fun sc(v: Float) = Math.round(v * S).toFloat()
internal val PAD = sc(5f)                       // PADDING
internal val F_XLARGE = sc(36f); internal val F_TITLE = sc(28f); internal val F_MEDIUM = sc(14f)
internal val F_SMALL = sc(12f); internal val F_TINY = sc(10f)
internal val GRAY = NxColors.hint
internal val WHITE = NxColors.ink

@Composable
private fun NxPlayer(nav: Nav) {
    val music = nav.music; val prefs = nav.prefs
    val ctx = LocalContext.current
    val m = rememberTextMeasurer(64)
    val analyzer = remember { SpectrumAnalyzer() }
    var frame by remember { mutableIntStateOf(0) }
    var art by remember { mutableStateOf<ImageBitmap?>(null) }
    var lyrics by remember { mutableStateOf<List<Lyrics.Line>>(emptyList()) }
    var help by remember { mutableStateOf(false) }
    var titleStart by remember { mutableFloatStateOf(0f) }
    val track = music.current
    val lyricsOn = prefs.int("nx.lyrics", 0) == 1

    LaunchedEffect(Unit) {
        while (true) withFrameNanos { music.tick(); analyzer.update(music.playing); frame++ }
    }
    LaunchedEffect(track?.id) {
        art = null
        titleStart = System.nanoTime() / 1e9f
        val t = track ?: return@LaunchedEffect
        art = withContext(Dispatchers.IO) {
            try { albumBackground(ctx.contentResolver.loadThumbnail(t.uri, Size(768, 768), null)) } catch (e: Exception) { null }
        }
    }
    LaunchedEffect(track?.id, lyricsOn) {
        lyrics = emptyList()
        val t = track ?: return@LaunchedEffect
        if (lyricsOn) lyrics = withContext(Dispatchers.IO) { Lyrics.load(ctx, t) }
    }

    PadHandler(LocalPad.current) { e ->
        if (!e.down) return@PadHandler e.pad == Pad.MENU
        if (help) { if (!e.repeat && (e.pad == Pad.B || e.pad == Pad.A || e.pad == Pad.MENU)) help = false; return@PadHandler true }
        when (e.pad) {
            Pad.SELECT -> if (!e.repeat) nav.dark.start()
            Pad.A -> if (!e.repeat) music.toggle()
            Pad.B -> if (!e.repeat) nav.pop()
            Pad.LEFT -> music.seekBy(-5000)
            Pad.RIGHT -> music.seekBy(5000)
            Pad.DOWN, Pad.L1 -> if (!e.repeat) music.prev()
            Pad.UP, Pad.R1 -> if (!e.repeat) music.next()
            Pad.X -> if (!e.repeat) music.shuffleTo(!music.shuffle)
            Pad.Y -> if (!e.repeat) music.repeatTo(if (music.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE)
            Pad.L2 -> if (!e.repeat) prefs.setInt("nx.spectrum", (prefs.int("nx.spectrum", 0) + 1) % 5)
            Pad.R2 -> if (!e.repeat) prefs.setInt("nx.lyrics", 1 - prefs.int("nx.lyrics", 0))
            Pad.START -> if (!e.repeat) nav.exit()
            Pad.MENU -> if (!e.repeat) help = true
            else -> return@PadHandler false
        }
        true
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        LogicalCanvas(1024f, 768f) {
            if (frame < 0) return@LogicalCanvas
            val hw = 1024f; val hh = 768f
            art?.let { drawImage(it) }
            if (track == null) {
                drawStr(m, "Nothing playing", hw / 2, hh / 2 - 30, F_MEDIUM, GRAY, anchor = .5f)
                return@LogicalCanvas
            }
            // === TOP BAR: format badge, sample-rate badge, bitrate badge, track counter
            val top = PAD
            var x = PAD
            fun badge(s: String) {
                val w = strW(m, s, F_TINY) + sc(10f)
                val h = F_TINY * 1.32f + sc(4f)
                drawRect(GRAY, Offset(x, top), GSize(w, h))
                drawRect(Color.Black, Offset(x + 1, top + 1), GSize(w - 2, h - 2))
                drawStr(m, s, x + sc(5f), top, F_TINY, GRAY, boxH = h)
                x += w + sc(4f)
            }
            badge(track.format)
            val src = music.info.sampleRate
            if (src > 0) badge(if (src == music.outputRate) "${khz(src)}kHz" else "${khz(src)}→${khz(music.outputRate)}kHz")
            val kbps = music.info.kbps.takeIf { it > 0 } ?: track.kbps
            if (kbps > 0) badge(if (music.info.bits > 0 && track.format in LOSSLESS) "${music.info.bits}-bit · ${kbps}kbps" else "${kbps}kbps")
            drawStr(m, "%02d - %02d".format(music.index + 1, music.count), x + sc(4f), top, F_TINY, GRAY, boxH = F_TINY * 1.32f + sc(4f))
            // Hardware group: the clock, as NX Redux shows it top right
            drawStr(m, java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date()), hw - PAD, top, F_SMALL, WHITE, anchor = 1f)

            // === TRACK INFO
            var y = sc(50f)
            val maxW = hw - PAD * 2
            drawStr(m, track.artist, PAD, y, F_MEDIUM, GRAY, maxW = maxW)
            y += F_MEDIUM * 1.32f + sc(2f)
            val tw = strW(m, track.title, F_TITLE)
            if (tw > maxW) {
                // NX's marquee: hold 1.5 s, then scroll at ~60 px/s, looping with a gap
                val t = System.nanoTime() / 1e9f - titleStart
                val gap = 80f
                val off = if (t < 1.5f || !music.playing) 0f else ((t - 1.5f) * 60f * S / 2.5f) % (tw + gap)
                clipRect(PAD, y - 4, PAD + maxW, y + F_TITLE * 1.4f) {
                    drawStr(m, track.title, PAD - off, y, F_TITLE, WHITE)
                    drawStr(m, track.title, PAD - off + tw + gap, y, F_TITLE, WHITE)
                }
            } else drawStr(m, track.title, PAD, y, F_TITLE, WHITE)
            y += F_TITLE * 1.32f + sc(2f)
            val specY = hh - sc(90f); val specH = sc(50f)
            if (lyricsOn) {
                val i = lyrics.indexOfLast { it.ms <= music.position }
                if (lyrics.isEmpty()) drawStr(m, "No lyrics", PAD, y, F_SMALL, GRAY)
                else {
                    if (i >= 0) drawStr(m, lyrics[i].text, PAD, y, F_MEDIUM, WHITE, maxW = maxW)
                    lyrics.getOrNull(i + 1)?.let { drawStr(m, it.text, PAD, y + F_MEDIUM * 1.4f, F_SMALL, GRAY, maxW = maxW) }
                }
            } else if (track.album.isNotBlank()) drawStr(m, track.album, PAD, y, F_SMALL, GRAY, maxW = maxW)

            // === SPECTRUM (spectrum.c Spectrum_renderGPU)
            val style = prefs.int("nx.spectrum", 0)
            if (style < 4) {
                val n = analyzer.bars; val bw = maxW / n
                val dw = maxOf(1f, bw.toInt() - 1f)
                for (i in 0 until n) {
                    val mag = analyzer.level[i]
                    val bh = maxOf(2f, (mag * specH * .9f).toInt().toFloat())
                    val bx = PAD + (i * bw).toInt()
                    val by = specY + specH - bh
                    if (style == 0) drawRect(Brush.verticalGradient(listOf(NxColors.accent, NxColors.teal), specY + specH - specH * .9f, specY + specH), Offset(bx, by), GSize(dw, bh))
                    else drawRect(barColor(style, i, n, mag), Offset(bx, by), GSize(dw, bh))
                    val pk = analyzer.peak[i]
                    if (pk > mag + .02f) drawRect(if (style == 0) NxColors.accent else barColor(style, i, n, pk),
                        Offset(bx, specY + specH - (pk * specH * .9f).toInt()), GSize(dw, 2f))
                }
            }

            // === BOTTOM BAR: elapsed (small, white) + length (tiny, grey); SHUFFLE / REPEAT / LYRIC OFF on the right
            val by = hh - sc(35f)
            val pw = drawStr(m, fmtTime(music.position), PAD, by, F_SMALL, WHITE)
            val lenH = F_SMALL * 1.32f - F_TINY * 1.32f
            drawStr(m, fmtTime(music.duration), PAD + pw + sc(6f), by + lenH, F_TINY, GRAY)
            var lx = hw - PAD
            fun label(s: String, on: Boolean, underline: Boolean = true) {
                val w = strW(m, s, F_TINY)
                lx -= w
                drawStr(m, s, lx, by, F_TINY, if (on) WHITE else GRAY)
                if (on && underline) drawRect(WHITE, Offset(lx, by + F_TINY * 1.32f), GSize(w, sc(1f)))
                lx -= sc(12f)
            }
            label("REPEAT", music.repeatMode != Player.REPEAT_MODE_OFF)
            label("SHUFFLE", music.shuffle)
            if (!lyricsOn) label("LYRIC OFF", false, false)
            if (!music.playing) drawStr(m, "PAUSED", hw / 2, by, F_TINY, GRAY, anchor = .5f)
        }
        if (help) ControlsHelp("Music Player", MUSIC_CONTROLS)
    }
}

private val LOSSLESS = setOf("FLAC", "WAV", "ALAC", "AIFF", "APE", "WV", "DSD")

private fun khz(rate: Int) = if (rate % 1000 == 0) "${rate / 1000}" else "%.1f".format(rate / 1000.0)

private fun barColor(style: Int, i: Int, n: Int, mag: Float): Color = when (style) {
    2 -> Color.hsv(i.toFloat() / (n - 1) * 270f, 1f, 1f)
    3 -> if (mag < .5f) Color(mag * 2, 1f, 0f) else Color(1f, 1f - (mag - .5f) * 2, 0f)
    else -> Color.White
}

/** NX's album-art backdrop (ui_album_art.c): the cover at screen height, pushed 25 % off the right edge, faded in along a diagonal to 80 %. */
internal fun albumBackground(src: Bitmap): ImageBitmap {
    val hw = 1024; val hh = 768
    val bg = hh; val bgX = hw - bg + (bg * .25f).toInt(); val gradX = hw - bg
    val scaled = Bitmap.createScaledBitmap(src, bg, bg, true)
    val px = IntArray(bg * bg).also { scaled.getPixels(it, 0, bg, 0, 0, bg, bg) }
    val out = IntArray(hw * hh)
    val feather = bg * .15f
    for (y in 0 until bg) {
        val t = y.toFloat() / bg
        val diag = maxOf(0f, gradX + (bg * .35f) * (1 - t) - bg * .15f - bgX)
        val total = (bg - diag) + feather
        for (x in 0 until bg) {
            val adj = x - diag + feather
            if (adj <= 0 || total <= 0) continue
            var f = minOf(1f, adj / total); f = f * f * (3 - 2 * f)
            val a = (f * .8f * 255).toInt()
            val dx = bgX + x
            if (a > 0 && dx in 0 until hw) out[y * hw + dx] = (a shl 24) or (px[y * bg + x] and 0xFFFFFF)
        }
    }
    return Bitmap.createBitmap(out, hw, hh, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private val MUSIC_CONTROLS = listOf("X" to "Toggle Shuffle", "Y" to "Toggle Repeat", "Up/R1" to "Next Track", "Down/L1" to "Prev Track",
    "Left/Right" to "Seek", "L2" to "Toggle Visualizer", "R2" to "Toggle Lyrics", "Select" to "Screen Off",
    "Select + A" to "Wake Screen", "Start" to "Play in Background")
internal val RADIO_CONTROLS = listOf("Up/R1" to "Next Station", "Down/L1" to "Prev Station", "Select" to "Screen Off",
    "Select + A" to "Wake Screen", "Start" to "Play in Background")
internal val PODCAST_CONTROLS = listOf("Left" to "Rewind 10s", "Right" to "Forward 30s", "Up/Down" to "Playback Speed",
    "Select" to "Screen Off", "Select + A" to "Wake Screen", "Start" to "Play in Background")

/** UI_renderControlsHelp: the page's buttons over a dimmed screen; any of A, B or MENU closes it. */
@Composable
internal fun ControlsHelp(title: String, rows: List<Pair<String, String>>) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .85f)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(420.dp).background(Color(0xFF111111), RoundedCornerShape(14.dp)).padding(20.dp)) {
            Text(title, fontSize = 18.sp)
            Spacer(Modifier.height(10.dp))
            rows.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(k, color = NxColors.ink, fontSize = 14.sp, modifier = Modifier.width(120.dp))
                    Text(v, color = NxColors.hint, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            NxHintBar(listOf("B" to "Close"))
        }
    }
}
