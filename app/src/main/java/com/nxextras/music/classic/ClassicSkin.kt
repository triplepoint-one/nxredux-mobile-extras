package com.nxextras.music.classic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.media.AudioManager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Player
import com.nxextras.core.LocalPad
import com.nxextras.core.Pad
import com.nxextras.core.PadHandler
import com.nxextras.music.Album
import com.nxextras.music.Artist
import com.nxextras.music.Folder
import com.nxextras.music.Music
import com.nxextras.music.MusicPrefs
import com.nxextras.music.Playlists
import com.nxextras.music.SpectrumTap
import com.nxextras.music.Track
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The Classic skin: Trimpod Classic (a Rockbox build for TrimUI, theme 1ST_GEN_REMIX by Monica G., CC-BY-SA 3.0),
 * redrawn from its own skin files on its own 320x240 screen and scaled to the display as Trimpod does, with its
 * ChicagoFLF .fnt fonts, its 36 colour themes, its menus and its keymap:
 * Now Playing: A play/pause (hold: menu) · ←/→ previous/next track · L1/R1 seek 10 s · L2/R2 chapter · B back (hold: home)
 * Lists: ↑/↓ move · ←/→ L1/R1 page · A open (hold A or Start: context menu) · B back (hold: home) · X Now Playing ·
 * Select+A / Select+Y volume.
 */
data class TpTheme(val name: String, val bg: Int, val fg: Int)

private const val DARK = 0x181C18
private const val LIGHT = 0xFFFFFF
val TP_THEMES: List<TpTheme> = listOf(
    "Classic" to (0xD8DCD0 to ("Sepia" to 0x5D4037)), "Silver" to (0xC4C7CC to ("Slate" to 0x37474F)),
    "Slate" to (0x637D8C to ("Gold" to 0xFFD97D)), "Blue" to (0x0094E1 to ("Navy" to 0x002B4A)),
    "Green" to (0xA0CB3B to ("Forest" to 0x2E4A1C)), "Yellow" to (0xFFD400 to ("Navy" to 0x1D3557)),
    "Gold" to (0xFAB71F to ("Espresso" to 0x4E342E)), "Orange" to (0xF08A1C to ("Navy" to 0x1D3557)),
    "Red" to (0xEA323C to ("Cream" to 0xFFF3E0)), "Pink" to (0xEC5298 to ("Berry" to 0x4A0728)),
    "Purple" to (0x9B72B0 to ("Plum" to 0x2A1438)), "Mono Green" to (0xBFCBB0 to ("Pixel" to 0x0F380F)),
).flatMap { (n, v) -> listOf(TpTheme("$n Dark", v.first, DARK), TpTheme("$n Light", v.first, LIGHT), TpTheme("$n ${v.second.first}", v.first, v.second.second)) }
private val DEFAULT_THEME = TP_THEMES.indexOfFirst { it.name == "Slate Dark" }   // the theme's own cfg: 637D8C / 181C18

/** Trimpod's root entries that Settings > Menu can switch on (Music and Playlists by default). */
private val ROOT_OPTIONS = listOf("Music", "Artists", "Albums", "Songs", "Playlists", "Shuffle All")
private val ROOT_DEFAULT = setOf("Music", "Playlists")

private class Assets(ctx: Context) {
    val f18 = font(ctx, "18"); val f20 = font(ctx, "20"); val f24 = font(ctx, "24")
    val battery = mono(ctx, "battery"); val playmodes = mono(ctx, "playmodes"); val pb = mono(ctx, "pb")
    val pbBack = mono(ctx, "pb_back")

    private fun font(ctx: Context, px: String) = RbFont(ctx.assets.open("classic/$px-ChicagoFLF.fnt").use { it.readBytes() })

    /** Rockbox draws a 1-bit skin image in the theme's ink: dark pixels take the foreground, light ones stay clear. */
    private fun mono(ctx: Context, name: String): Bitmap {
        val src = ctx.assets.open("classic/$name.bmp").use { BitmapFactory.decodeStream(it) }
        val px = IntArray(src.width * src.height).also { src.getPixels(it, 0, src.width, 0, 0, src.width, src.height) }
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ALPHA_8)
        out.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(ByteArray(px.size) { i ->
            val c = px[i]; val l = ((c shr 16 and 255) + (c shr 8 and 255) + (c and 255)) / 3
            if (l < 128) 0xFF.toByte() else 0
        }))
        return out
    }

    companion object { @Volatile private var inst: Assets? = null; fun get(ctx: Context) = inst ?: Assets(ctx.applicationContext).also { inst = it } }
}

private class Item(val label: String, val chevron: Boolean = false, val value: String? = null,
                   val hold: (() -> Unit)? = null, val change: ((Int) -> Unit)? = null, val open: () -> Unit = {})

private sealed interface Page {
    data object Root : Page
    data class Dir(val f: Folder, val title: String) : Page
    data object Artists : Page
    data class ArtistP(val a: Artist) : Page
    data object Albums : Page
    data class AlbumP(val a: Album) : Page
    data class SongsP(val title: String, val tracks: List<Track>) : Page
    data object PlaylistsP : Page
    data class PlaylistP(val name: String) : Page
    data object Settings : Page
    data object MenuSet : Page
    data object LibrarySet : Page
    data object Power : Page
    data class Message(val title: String, val lines: List<String>) : Page
    data object About : Page
    data object Wps : Page
    data class Context(val title: String, val items: List<Pair<String, () -> Unit>>) : Page
}

private class Entry(val p: Page) { var sel by mutableIntStateOf(0); var first by mutableIntStateOf(0) }

@Composable
fun ClassicSkin(music: Music, prefs: MusicPrefs, playlists: Playlists, exit: () -> Unit) {
    val ctx = LocalContext.current
    val assets = remember { Assets.get(ctx) }
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val stack = remember { mutableStateListOf(Entry(Page.Root)) }
    val top = stack.last()
    var frame by remember { mutableLongStateOf(0L) }
    var selectHeld by remember { mutableStateOf(false) }
    var volKey by remember { mutableStateOf<Pad?>(null) }   // the A or Y that SELECT turned into a volume key
    var aDownAt by remember { mutableLongStateOf(0L) }
    var bDownAt by remember { mutableLongStateOf(0L) }
    var holdFired by remember { mutableStateOf(false) }
    var lastVol by remember { mutableIntStateOf(-1) }
    var volShownAt by remember { mutableLongStateOf(0L) }
    var pageStart by remember { mutableLongStateOf(System.nanoTime()) }
    val spectrum = remember { TpSpectrum() }
    val frameBmp = remember { Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888) }
    val theme = TP_THEMES[prefs.int("tp.theme", DEFAULT_THEME).coerceIn(0, TP_THEMES.lastIndex)]
    val roots = ROOT_OPTIONS.filter { prefs.int("tp.root.$it", if (it in ROOT_DEFAULT) 1 else 0) == 1 }

    fun push(p: Page) { stack.add(Entry(p)); pageStart = System.nanoTime() }
    fun pop() { if (stack.size > 1) { stack.removeAt(stack.lastIndex); pageStart = System.nanoTime() } }
    fun home() { while (stack.size > 1) stack.removeAt(stack.lastIndex); pageStart = System.nanoTime() }
    fun wps() { if (top.p != Page.Wps) push(Page.Wps) }
    fun play(tracks: List<Track>, i: Int, source: String, shuffled: Boolean = false) {
        if (tracks.isEmpty()) return
        if (!shuffled && music.shuffle) music.shuffleTo(false)
        music.play(tracks, i, source, shuffled); wps()
    }
    /** Hold A on a folder, artist or album: [song] null, every item acts on all [tracks]. On a song: Play starts the
     *  list at that song, queue and playlist take only the song (as Rockbox's context menu does). */
    fun trackMenu(title: String, tracks: List<Track>, start: Int = 0, song: Track? = null): Page.Context {
        val picked = song?.let { listOf(it) } ?: tracks
        return Page.Context(title, listOf(
            "Play" to { pop(); play(tracks, start, title) },
            "Play Shuffled" to { pop(); play(tracks, 0, title, shuffled = true) },
            "Add to Play Queue" to { pop(); music.enqueue(picked) },
            "Add to Playlist" to {
                pop()
                push(Page.Context("Add to Playlist", playlists.all.map { pl -> pl.name to { playlists.add(pl.name, picked.map { it.id }); pop() } } +
                    ("+ Add Playlist" to { val pl = playlists.create(); playlists.add(pl.name, picked.map { it.id }); pop() })))
            },
        ))
    }
    fun songItems(title: String, tracks: List<Track>) = tracks.mapIndexed { i, t ->
        Item(t.title, hold = { push(trackMenu(t.title, tracks, i, t)) }) { play(tracks, i, title) }
    }

    val lib = music.library
    val items: List<Item>? = when (val p = top.p) {
        Page.Root -> buildList {
            roots.forEach { r ->
                when (r) {
                    "Music" -> add(Item("Music", true) { lib?.let { push(Page.Dir(it.root, "Music")) } })
                    "Artists" -> add(Item("Artists", true) { push(Page.Artists) })
                    "Albums" -> add(Item("Albums", true) { push(Page.Albums) })
                    "Songs" -> add(Item("Songs", true) { lib?.let { push(Page.SongsP("Songs", it.songs)) } })
                    "Playlists" -> add(Item("Playlists", true) { push(Page.PlaylistsP) })
                    "Shuffle All" -> add(Item("Shuffle All") { lib?.tracks?.takeIf { it.isNotEmpty() }?.let { play(it, it.indices.random(), "Shuffle All", shuffled = true) } })
                }
            }
            add(Item("Settings", true) { push(Page.Settings) })
            add(Item("Exit") { exit() })
            if (music.count > 0) add(Item(if (music.playing) "Now Playing" else "Resume Playback") { if (!music.playing) music.toggle(); wps() })
        }
        is Page.Dir -> {
            val f = p.f
            if (f.folders.isEmpty() && f.tracks.isEmpty()) null
            else f.folders.map { sub -> Item(sub.name, true, hold = { push(trackMenu(sub.name, sub.allTracks())) }) { push(Page.Dir(sub, sub.name)) } } +
                f.tracks.mapIndexed { i, t -> Item(t.file.substringBeforeLast('.'), hold = { push(trackMenu(t.title, f.tracks, i, t)) }) { play(f.tracks, i, p.title) } }
        }
        Page.Artists -> lib?.artists?.map { a -> Item(a.name, true, hold = { push(trackMenu(a.name, a.tracks)) }) { push(Page.ArtistP(a)) } }
        is Page.ArtistP -> listOf(Item("All Songs", true) { push(Page.SongsP("All Songs", p.a.tracks)) }) +
            p.a.albums.map { al -> Item(al.title, true, hold = { push(trackMenu(al.title, al.tracks)) }) { push(Page.AlbumP(al)) } }
        Page.Albums -> lib?.albums?.map { al -> Item(al.title, true, hold = { push(trackMenu(al.title, al.tracks)) }) { push(Page.AlbumP(al)) } }
        is Page.AlbumP -> songItems(p.a.title, p.a.tracks)
        is Page.SongsP -> songItems(p.title, p.tracks)
        Page.PlaylistsP -> playlists.all.map { pl ->
            Item(pl.name, true, hold = { push(Page.Context(pl.name, listOf(
                "Play" to { pop(); play(playlists.tracks(pl, lib), 0, pl.name) },
                "Play Shuffled" to { pop(); play(playlists.tracks(pl, lib), 0, pl.name, true) },
                "Delete Playlist" to { pop(); playlists.delete(pl.name) }))) }) { push(Page.PlaylistP(pl.name)) }
        } + Item("+ Add Playlist") { playlists.create() }
        is Page.PlaylistP -> {
            val pl = playlists.all.firstOrNull { it.name == p.name }
            val tracks = pl?.let { playlists.tracks(it, lib) }.orEmpty()
            if (tracks.isEmpty()) null else tracks.mapIndexed { i, t ->
                Item(t.title, hold = { push(Page.Context(t.title, listOf(
                    "Play" to { pop(); play(tracks, i, p.name) },
                    "Remove from Playlist" to { pop(); playlists.remove(p.name, i) }))) }) { play(tracks, i, p.name) }
            }
        }
        Page.Settings -> listOf(
            Item("Menu", true) { push(Page.MenuSet) },
            Item("Library", true) { push(Page.LibrarySet) },
            Item("Power", true) { push(Page.Power) },
            Item("Controls", true) { push(Page.Message("Controls", listOf("B - Back/Cancel", "A - Play/Enter", "Hold A - Context Menus", "L1/R1 - Seek 10s"))) },
            Item("About", true) { push(Page.About) },
            Item("Player Style", value = "Classic", change = { d -> cycleSkin(prefs, d) }) { cycleSkin(prefs, 1) },
        )
        Page.MenuSet -> ROOT_OPTIONS.map { r ->
            val on = r in roots
            val flip = { _: Int -> prefs.setInt("tp.root.$r", if (on) 0 else 1) }
            Item(r, value = if (on) "On" else "Off", change = flip) { flip(1) }
        }
        Page.LibrarySet -> listOf(Item("Rescan Library", value = if (lib == null) "Scanning" else "${lib.tracks.size}") { if (lib != null) music.scan(full = true) })
        Page.Power -> {
            val i = prefs.int("tp.theme", DEFAULT_THEME)
            val step = { d: Int -> prefs.setInt("tp.theme", ((i + d) % TP_THEMES.size + TP_THEMES.size) % TP_THEMES.size) }
            listOf(Item("Theme", value = TP_THEMES[i].name, change = step) { step(1) })
        }
        is Page.Context -> p.items.map { (label, act) -> Item(label) { act() } }
        is Page.Message, Page.About, Page.Wps -> null
    }

    val title = when (val p = top.p) {
        Page.Root -> "Trimpod Classic"
        is Page.Dir -> p.title; Page.Artists -> "Artists"; is Page.ArtistP -> p.a.name; Page.Albums -> "Albums"
        is Page.AlbumP -> p.a.title; is Page.SongsP -> p.title; Page.PlaylistsP -> "Playlists"; is Page.PlaylistP -> p.name
        Page.Settings -> "Settings"; Page.MenuSet -> "Menu"; Page.LibrarySet -> "Library"; Page.Power -> "Power"
        is Page.Message -> p.title; Page.About -> "About"; is Page.Context -> p.title
        Page.Wps -> if (music.queueSource.isNotBlank() && (System.nanoTime() / 5_000_000_000L) % 2 == 1L) music.queueSource.substringAfterLast(" | ") else "Now Playing"
    }

    LaunchedEffect(Unit) {
        while (true) withFrameNanos {
            frame = it
            music.tick()
            spectrum.update(music.playing)
            val v = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (lastVol >= 0 && v != lastVol) volShownAt = System.nanoTime()
            lastVol = v
        }
    }
    // Hold A (0.5 s) opens the context menu; hold B (1 s) goes home, as Trimpod.
    LaunchedEffect(aDownAt) {
        if (aDownAt == 0L) return@LaunchedEffect
        delay(500)
        if (aDownAt != 0L && !holdFired) {
            holdFired = true
            if (top.p == Page.Wps) push(Page.Context("Now Playing", listOf(
                "Shuffle: " + (if (music.shuffle) "On" else "Off") to { music.shuffleTo(!music.shuffle); pop() },
                "Repeat: " + when (music.repeatMode) { Player.REPEAT_MODE_ALL -> "All"; Player.REPEAT_MODE_ONE -> "One"; else -> "Off" } to {
                    music.repeatTo((music.repeatMode + 1) % 3); pop() })))
            else items?.getOrNull(top.sel)?.hold?.invoke()
        }
    }
    LaunchedEffect(bDownAt) {
        if (bDownAt == 0L) return@LaunchedEffect
        delay(1000)
        if (bDownAt != 0L && !holdFired) { holdFired = true; home() }
    }

    val rows = 7   // 170 px list viewport / 24 px rows
    fun move(d: Int, wrap: Boolean) {
        val n = items?.size ?: return
        if (n == 0) return
        var s = top.sel + d
        s = if (wrap) ((s % n) + n) % n else s.coerceIn(0, n - 1)
        top.sel = s
        if (s < top.first) top.first = s
        if (s >= top.first + rows) top.first = s - rows + 1
    }

    PadHandler(LocalPad.current) { e ->
        if (e.pad == Pad.SELECT) { selectHeld = e.down; return@PadHandler true }
        if (e.pad == volKey) { if (!e.down) volKey = null; return@PadHandler true }   // its release must not play/pause
        if (selectHeld && e.down && !e.repeat && (e.pad == Pad.A || e.pad == Pad.Y)) {
            volKey = e.pad
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (e.pad == Pad.A) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
            return@PadHandler true
        }
        val wpsPage = top.p == Page.Wps
        when (e.pad) {
            Pad.A -> {
                if (e.down && !e.repeat) { holdFired = false; aDownAt = System.nanoTime() }
                else if (!e.down && aDownAt != 0L) {   // a release whose press we never saw (NX's launch press) does nothing
                    val fired = holdFired; aDownAt = 0L
                    if (!fired) {
                        if (wpsPage) music.toggle() else items?.getOrNull(top.sel)?.open?.invoke()
                    }
                }
            }
            Pad.B -> {
                if (e.down && !e.repeat) { holdFired = false; bDownAt = System.nanoTime() }
                else if (!e.down && bDownAt != 0L) { val fired = holdFired; bDownAt = 0L; if (!fired) { if (stack.size > 1) pop() } }
            }
            Pad.UP -> if (e.down) move(-1, !e.repeat)
            Pad.DOWN -> if (e.down) move(1, !e.repeat)
            Pad.LEFT -> if (wpsPage) { if (!e.down) music.prev() } else if (e.down) {
                val ch = items?.getOrNull(top.sel)?.change
                if (ch != null && !e.repeat) ch(-1) else move(-rows, false)
            }
            Pad.RIGHT -> if (wpsPage) { if (!e.down) music.next() } else if (e.down) {
                val ch = items?.getOrNull(top.sel)?.change
                if (ch != null && !e.repeat) ch(1) else move(rows, false)
            }
            Pad.L1 -> if (wpsPage) { if (!e.down) music.seekBy(-10_000) } else if (e.down) move(-rows, false)
            Pad.R1 -> if (wpsPage) { if (!e.down) music.seekBy(10_000) } else if (e.down) move(rows, false)
            Pad.X -> if (e.down && !e.repeat && !wpsPage && music.count > 0) wps()
            Pad.START -> if (e.down && !e.repeat && !wpsPage) items?.getOrNull(top.sel)?.hold?.invoke()
            Pad.MENU -> if (e.down && !e.repeat) exit()
            else -> {}
        }
        true
    }

    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        if (frame < 0) return@Canvas
        val c = Canvas(frameBmp)
        render(c, assets, theme, title, top, items, music, spectrum, System.nanoTime(),
            volume = if (System.nanoTime() - volShownAt < 1_000_000_000L) audio.getStreamVolume(AudioManager.STREAM_MUSIC) to audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) else null,
            pageStart = pageStart)
        drawIntoCanvas { cv ->
            val s = minOf(size.width / 320f, size.height / 240f)
            val w = 320 * s; val h = 240 * s
            val ox = (size.width - w) / 2; val oy = (size.height - h) / 2
            cv.nativeCanvas.drawColor(android.graphics.Color.BLACK)
            cv.nativeCanvas.drawBitmap(frameBmp, null, RectF(ox, oy, ox + w, oy + h), SCALE_PAINT)
        }
    }
}

private fun cycleSkin(prefs: MusicPrefs, d: Int) {
    val s = MusicPrefs.SKINS; val k = s.indexOfFirst { it.first == prefs.skin }
    prefs.skin = s[((k + d) % s.size + s.size) % s.size].first
}

private val SCALE_PAINT = Paint().apply { isFilterBitmap = true }
private val inkPaint = Paint()
private val fillPaint = Paint()

private fun render(c: Canvas, a: Assets, th: TpTheme, title: String, top: Entry, items: List<Item>?, music: Music,
                   spec: TpSpectrum, now: Long, volume: Pair<Int, Int>?, pageStart: Long) {
    val bg = 0xFF000000.toInt() or th.bg; val fg = 0xFF000000.toInt() or th.fg
    c.drawColor(bg)
    inkPaint.color = fg; fillPaint.color = fg
    val t = (now - pageStart) / 1e9f

    // Status bar (1ST_GEN_REMIX.sbs): play mode, centred title, battery, the rule
    if (music.count > 0) {
        val frameI = if (music.playing) 1 else 2
        c.drawBitmap(a.playmodes, Rect(0, frameI * 22, 22, frameI * 22 + 22), Rect(10, 7, 32, 29), inkPaint)
    }
    scroll(c, a.f20, title, 65f, 8f, 190f, inkPaint, t, center = true)
    val batt = batteryLevel()
    val bi = when { batt > 75 -> 4; batt > 50 -> 3; batt > 25 -> 2; batt > 10 -> 1; else -> 0 }
    c.drawBitmap(a.battery, Rect(0, bi * 18, 40, bi * 18 + 18), Rect(274, 9, 314, 27), inkPaint)
    c.drawRect(5f, 36f, 315f, 38f, fillPaint)

    val p = top.p
    if (p == Page.Wps) { wps(c, a, music, spec, fg, bg, volume, now); return }

    if (p is Page.Message || p == Page.About || items == null) {
        val lines = when (p) {
            is Page.Message -> p.lines
            Page.About -> listOf("Trimpod Classic", "ported to NX Extras", "", "ORIGINAL BY", "Werewolf Camp", "", "BASED ON", "Rockbox", "",
                "THEME", "1ST_GEN_REMIX", "Monica G.", "", "FONT", "ChicagoFLF", "Robin Casady")
            is Page.PlaylistP -> listOf("Playlist is empty", "", "Hold A on any song", "to add it to a playlist")
            else -> listOf(if (music.library == null) "Scanning Library" else "(empty)")
        }
        val lineH = a.f18.height + 2
        val total = lines.size * lineH
        var y = if (p == Page.About && total > 170) 45f + 170f - ((t * 16f) % (total + 170f)) else 45f + (170 - total) / 2f
        c.save(); c.clipRect(5f, 45f, 315f, 215f)
        for (l in lines) { val f = if (p == Page.About && l == "Trimpod Classic") a.f24 else a.f18
            f.draw(c, l, 160f - f.width(l) / 2f, y, inkPaint); y += lineH }
        c.restore()
    } else {
        // The list viewport (5,45,310,170), 24 px rows, inverse-bar selector, ">" chevrons
        val f = a.f24
        val rowH = f.height
        for (r in 0 until 7) {
            val i = top.first + r
            if (i >= items.size) break
            val it = items[i]
            val y = 45f + r * rowH
            val sel = i == top.sel
            val paint = if (sel) Paint().apply { color = bg } else inkPaint
            if (sel) c.drawRect(5f, y, 315f, y + rowH, fillPaint)
            var right = 313f
            if (it.chevron) { right -= f.width(">"); f.draw(c, ">", right, y, paint); right -= 4f }
            if (it.value != null) { val w = f.width(it.value).toFloat(); right -= w; f.draw(c, it.value, right, y, paint); right -= 6f }
            if (sel) scroll(c, f, it.label, 7f, y, right - 7f, paint, t) else clipped(c, f, it.label, 7f, y, right - 7f, paint)
        }
    }

    // Bottom scroller: the playing song on every menu screen
    if (music.playing) music.current?.let { cur ->
        scroll(c, a.f18, cur.title + (if (cur.artist.isNotBlank()) " - ${cur.artist}" else ""), 5f, 218f, 310f, inkPaint, t, center = true)
    }
}

private fun wps(c: Canvas, a: Assets, music: Music, spec: TpSpectrum, fg: Int, bg: Int, volume: Pair<Int, Int>?, now: Long) {
    val cur = music.current ?: run { a.f24.draw(c, "Nothing playing", 160f - a.f24.width("Nothing playing") / 2f, 100f, inkPaint); return }
    val t = now / 1e9f
    a.f18.draw(c, "${music.index + 1} of ${music.count}", 8f, 46f, inkPaint)
    scroll(c, a.f24, cur.title, 10f, 62f, 300f, inkPaint, t % 1000f, center = true)
    scroll(c, a.f24, cur.artist, 10f, 91f, 300f, inkPaint, t % 1000f, center = true)
    scroll(c, a.f24, cur.album, 10f, 119f, 300f, inkPaint, t % 1000f, center = true)
    // Spectrum (trimpod_spectrum.c): 16 bottom-anchored bars, 1 px gaps
    val W = 280; val H = 36; val gap = 1; val bw = (W - 15 * gap) / 16
    for (b in 0 until 16) {
        var bh = (spec.level[b] * (H - 1) + .5f).toInt()
        if (bh < 1 && spec.level[b] > .02f) bh = 1
        if (bh > 0) { val bx = 20f + b * (bw + gap); c.drawRect(bx, 152f + H - bh, bx + bw, 152f + H, fillPaint) }
    }
    if (volume != null) {
        bar(c, a, volume.first.toFloat() / maxOf(1, volume.second))
        val s = "Volume ${volume.first}/${volume.second}"
        a.f24.draw(c, s, 160f - a.f24.width(s) / 2f, 210f, inkPaint)
    } else {
        val d = music.duration
        bar(c, a, if (d > 0) music.position.toFloat() / d else 0f)
        a.f24.draw(c, tp(music.position), 20f, 210f, inkPaint)
        val rem = "-" + tp(maxOf(0, d - music.position))
        a.f24.draw(c, rem, 300f - a.f24.width(rem), 210f, inkPaint)
    }
}

/** %pb(0,0,-,14,PBB,backdrop,PB): the outline pill behind, the solid pill revealed up to the position. */
private fun bar(c: Canvas, a: Assets, frac: Float) {
    c.drawBitmap(a.pb, 20f, 192f, inkPaint)
    val w = (280 * frac.coerceIn(0f, 1f)).toInt()
    if (w > 0) c.drawBitmap(a.pbBack, Rect(0, 0, w, 14), Rect(20, 192, 20 + w, 206), inkPaint)
}

private fun tp(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

private fun clipped(c: Canvas, f: RbFont, s: String, x: Float, y: Float, w: Float, p: Paint) {
    c.save(); c.clipRect(x, y, x + w, y + f.height); f.draw(c, s, x, y, p); c.restore()
}

/** Rockbox's %s line scroll: still for a second, then glide left to the end, pause, and start again. */
private fun scroll(c: Canvas, f: RbFont, s: String, x: Float, y: Float, w: Float, p: Paint, t: Float, center: Boolean = false) {
    if (s.isEmpty()) return
    val tw = f.width(s)
    if (tw <= w) { f.draw(c, s, if (center) x + (w - tw) / 2f else x, y, p); return }
    val over = tw - w; val speed = 40f
    val cycle = 1f + over / speed + 1f
    val k = t % cycle
    val off = ((k - 1f) * speed).coerceIn(0f, over)
    c.save(); c.clipRect(x, y, x + w, y + f.height); f.draw(c, s, x - off, y, p); c.restore()
}

private var battCache = 100 to 0L
private fun batteryLevel(): Int {
    val now = System.currentTimeMillis()
    if (now - battCache.second > 30_000) {
        val lvl = try { java.io.File("/sys/class/power_supply/battery/capacity").readText().trim().toInt() } catch (e: Exception) { battCache.first }
        battCache = lvl to now
    }
    return battCache.first
}

/** Trimpod's spectrum (trimpod_spectrum.c): 16 Goertzel bands 60 Hz-14 kHz, +12 dB/decade tilt, fast attack, 0.72 decay. */
private class TpSpectrum {
    val level = FloatArray(16)
    private val n = 512
    private val win = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / (n - 1))).toFloat() }
    private val buf = FloatArray(n)
    private val coeff = FloatArray(16); private val gain = FloatArray(16)
    private var rate = 0

    fun update(playing: Boolean) {
        val sr = SpectrumTap.sampleRate
        if (sr != rate) {
            rate = sr
            for (b in 0 until 16) {
                val f = 60f * (14000f / 60f).pow(b / 15f)
                coeff[b] = (2 * cos(2 * PI * f / sr)).toFloat()
                gain[b] = 10f.pow(12f * log10(f / 60f) / 20f)
            }
        }
        val fresh = playing && System.nanoTime() - SpectrumTap.stamp < 500_000_000L
        if (fresh) SpectrumTap.latest(buf) else buf.fill(0f)
        for (b in 0 until 16) {
            var s1 = 0f; var s2 = 0f; val k = coeff[b]
            for (i in 0 until n) { val s0 = buf[i] * win[i] + k * s1 - s2; s2 = s1; s1 = s0 }
            val power = s1 * s1 + s2 * s2 - k * s1 * s2
            val mag = (if (power > 0) sqrt(power) else 0f) / (n * .25f) * gain[b]
            val v = log10(1f + mag * 40f).coerceIn(0f, 1f)
            level[b] = if (v >= level[b]) v else level[b] * .72f + v * .28f
        }
    }
}
