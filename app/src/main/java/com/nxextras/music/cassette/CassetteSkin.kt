package com.nxextras.music.cassette

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.AudioManager
import android.os.BatteryManager
import android.util.Size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import com.nxextras.music.Music
import com.nxextras.music.MusicPrefs
import com.nxextras.music.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.roundToInt

/**
 * The Cassette skin: SideB v1.2.2 (CharlexH/SideB, Apache-2.0), its offline side. The cassette scene, FAV LIST, status
 * bar, notices and button map follow spotify-ui-rs (constants.rs, render.rs, image_ops.rs, playlist_view.rs, input.rs),
 * drawn on SideB's own 1024x768 canvas with its own images. Spotify Connect and the YouTube download pipeline are left
 * out (the official Spotify app covers streaming); the FAV LIST holds the music on the card, as SideB's imports do.
 *
 * Playing: ←/→ previous/next track · ↑/↓ volume · A play/pause · X favourite (twice to remove) · Y FAV LIST ·
 * B twice to exit · MENU exit · SELECT lock (any button wakes; SideB's power-key lock) · START next player style.
 * FAV LIST: ↑/↓ move (wraps, hold repeats) · A play · X twice to remove · B/Y back.
 */

// constants.rs
private const val SCREEN_W = 1024
private const val SCREEN_H = 768
private const val TAPE_BASE_X = 16f
private const val TAPE_BASE_Y = 28f
private const val WINDOW_X = 68f
private const val WINDOW_Y = 68f
private const val WINDOW_W = 888
private const val WINDOW_H = 384
private const val ROTATION_FRAME_COUNT = 30
private const val TAPEROLL_SIZE_STEP = 48
private const val WHEEL_PERIOD_S = 2.0
private const val LEFT_ROLL_CENTER_X = 308f
private const val RIGHT_ROLL_CENTER_X = 716f
private const val ROLL_CENTER_Y = 292f
private const val ROLL_MIN = 200
private const val ROLL_MAX = 432
private const val LEFT_WHEEL_X = 248f
private const val RIGHT_WHEEL_X = 656f
private const val WHEEL_Y = 232f
private const val STATUS_BASELINE_Y = 677f
private const val HINTS_BASELINE_Y = 736f
private const val BAR_ICON_SIZE = 32f
private const val BAR_ICON_Y = 651f
private const val BATTERY_ICON_X = 20f
private const val FAV_ICON_X = 68f   // SideB has its Spotify mark here
private const val PLAY_ICON_MARGIN = 8f
private const val STATUS_BAR_RIGHT_MARGIN = 28f
private const val STATUS_BAR_GAP = 18f
private const val PLAYLIST_MARGIN = 48f
private const val PLAYLIST_W = SCREEN_W - 2 * PLAYLIST_MARGIN
private const val PLAYLIST_ITEM_HEIGHT = 48f
private const val PLAYLIST_HEADER_HEIGHT = 56f
private const val PLAYLIST_FOOTER_HEIGHT = 40f
private const val PLAYLIST_VISIBLE_ITEMS = 12
private const val CONFIRM_MS = 2000L   // app.rs CONFIRM_WINDOW_SECS
private const val NOTICE_MS = 3000L    // app.rs NOTICE_WINDOW_SECS
private const val DEBOUNCE_MS = 500L
private const val SOURCE = "SideB"

private val FOOTER_LABELS = listOf("PREV/NEXT (←/→)", "VOL+/- (↑/↓)", "PLAY/PAUSE (A)", "FAV (X)", "LIST (Y)", "EXIT (B)")
private const val LIST_HINTS = "NAVIGATE (↑/↓)   PLAY (A)   DELETE (X)   BACK (B)"
private const val HINT_GRAY = 0xFF3D3D3D.toInt()

private class Assets(private val ctx: Context) {
    private fun png(n: String): Bitmap = ctx.assets.open("cassette/$n.png").use { BitmapFactory.decodeStream(it) }
    val tapeBase = png("tapeBase"); val tapeA = png("tapeA"); val wheel = png("wheel")
    val playing = png("play"); val paused = png("pause")
    val favOn = png("fav_on"); val favOff = png("fav_off")
    val bat = listOf("bat0", "bat25", "bat50", "bat75", "bat100", "bat_charging").map(::png)
    val font: Typeface = Typeface.createFromAsset(ctx.assets, "cassette/JetBrainsMono-Regular.ttf")
    /** image_ops.rs roll_cache_sizes(): the taperoll at each quantized size. */
    val rolls: Map<Int, Bitmap> = png("taperoll").let { src ->
        val sizes = generateSequence(ROLL_MIN) { it + TAPEROLL_SIZE_STEP }.takeWhile { it < ROLL_MAX }.toList() + ROLL_MAX
        sizes.associateWith { Bitmap.createScaledBitmap(src, it, it, true) }
    }
    /** cover_mask.png as one alpha per window pixel: luma × alpha (image_ops.rs build_masked_cover). */
    val mask: IntArray = png("cover_mask").let { m ->
        val px = IntArray(m.width * m.height).also { m.getPixels(it, 0, m.width, 0, 0, m.width, m.height) }
        IntArray(WINDOW_W * WINDOW_H) { i ->
            val x = i % WINDOW_W * m.width / WINDOW_W; val y = i / WINDOW_W * m.height / WINDOW_H
            val c = px[y.coerceAtMost(m.height - 1) * m.width + x.coerceAtMost(m.width - 1)]
            val luma = (299 * (c shr 16 and 255) + 587 * (c shr 8 and 255) + 114 * (c and 255)) / 1000
            luma * (c ushr 24) / 255
        }
    }

    companion object { @Volatile private var inst: Assets? = null; fun get(ctx: Context) = inst ?: Assets(ctx.applicationContext).also { inst = it } }
}

/** image_ops.rs build_masked_cover: centre-crop to the label window, alpha from the mask. */
private fun maskedCover(src: Bitmap, mask: IntArray): Bitmap {
    val out = Bitmap.createBitmap(WINDOW_W, WINDOW_H, Bitmap.Config.ARGB_8888)
    val scale = maxOf(WINDOW_W.toFloat() / src.width, WINDOW_H.toFloat() / src.height)
    val cw = WINDOW_W / scale; val ch = WINDOW_H / scale
    val x0 = (src.width - cw) / 2; val y0 = (src.height - ch) / 2
    Canvas(out).drawBitmap(src, Rect(x0.toInt(), y0.toInt(), (x0 + cw).toInt(), (y0 + ch).toInt()),
        Rect(0, 0, WINDOW_W, WINDOW_H), Paint(Paint.FILTER_BITMAP_FLAG))
    val px = IntArray(WINDOW_W * WINDOW_H)
    out.getPixels(px, 0, WINDOW_W, 0, 0, WINDOW_W, WINDOW_H)
    for (i in px.indices) { val a = (px[i] ushr 24) * mask[i] / 255; px[i] = (a shl 24) or (px[i] and 0xFFFFFF) }
    out.setPixels(px, 0, WINDOW_W, 0, 0, WINDOW_W, WINDOW_H)
    return out
}

private fun quantizeRoll(size: Int): Int {
    val s = size.coerceIn(ROLL_MIN, ROLL_MAX)
    if (s == ROLL_MAX) return ROLL_MAX
    return (ROLL_MIN + ((s - ROLL_MIN).toDouble() / TAPEROLL_SIZE_STEP).roundToInt() * TAPEROLL_SIZE_STEP).coerceAtMost(ROLL_MAX)
}

private fun frameIndex(angle: Double, count: Int): Int {
    val t = 2 * PI
    var turn = angle % t; if (turn < 0) turn += t
    return (turn / t * count).roundToInt() % count
}

private fun fmt(ms: Long): String { val s = maxOf(0L, ms) / 1000; return "%d:%02d".format(s / 60, s % 60) }

/** render.rs truncate_chars_with_ellipsis */
private fun ellipsize(s: String, max: Int): String {
    val cps = s.codePoints().toArray()
    if (cps.size <= max) return s
    if (max <= 1) return "…"
    return String(cps, 0, max - 1) + "…"
}

/** playlist_view.rs truncate_str */
private fun truncate(s: String, max: Int): String {
    val cps = s.codePoints().toArray()
    return if (cps.size <= max) s else String(cps, 0, max - 3) + "..."
}

private class Confirm(val kind: String, val until: Long)

@Composable
fun CassetteSkin(music: Music, prefs: MusicPrefs, exit: () -> Unit) {
    val ctx = LocalContext.current
    val a = remember { Assets.get(ctx) }
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val battery = remember { ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager }
    val frameBmp = remember { Bitmap.createBitmap(SCREEN_W, SCREEN_H, Bitmap.Config.ARGB_8888) }
    var frame by remember { mutableLongStateOf(0L) }
    var angle by remember { mutableStateOf(0.0) }
    var listOpen by remember { mutableStateOf(false) }
    var listSel by remember { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var notice by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var locked by remember { mutableStateOf(false) }
    var lastA by remember { mutableLongStateOf(0L) }
    var cover by remember { mutableStateOf<Bitmap?>(null) }
    // Tracks taken off the FAV LIST (by path). The files stay on the card; X puts a track back.
    var removed by remember { mutableStateOf(prefs.str("cassette.removed", "").split('\n').filter { it.isNotEmpty() }.toSet()) }
    fun saveRemoved(s: Set<String>) { removed = s; prefs.setStr("cassette.removed", s.joinToString("\n")) }

    val lib = music.library
    val entries: List<Track> = remember(lib, removed) { lib?.songs?.filter { it.path !in removed }.orEmpty() }
    val track: Track? = music.current.takeIf { music.source == com.nxextras.music.Source.MUSIC }
    val local = track != null && music.count > 0
    fun now() = System.currentTimeMillis()
    fun notify(msg: String) { notice = msg to now() + NOTICE_MS }
    fun confirmActive(kind: String) = confirm?.let { it.kind == kind && now() < it.until } == true

    /** StartLocalPlayback / start_shuffled_with_first: the whole FAV LIST, shuffled, looping, [first] first. */
    fun startTape(first: Track?) {
        if (entries.isEmpty()) { notify("No local tracks"); return }
        val start = first?.let { entries.indexOf(it) }?.takeIf { it >= 0 } ?: entries.indices.random()
        music.play(entries, start, SOURCE, shuffled = true)
        music.repeatTo(Player.REPEAT_MODE_ALL)
    }

    LaunchedEffect(Unit) {
        var last = System.nanoTime()
        while (true) withFrameNanos { t ->
            val dt = (t - last) / 1e9; last = t
            music.tick()
            if (music.playing && !locked) angle = (angle + 2 * PI * dt / WHEEL_PERIOD_S) % (2 * PI)
            frame = t
        }
    }
    LaunchedEffect(track?.id) {
        cover = null
        val t = track ?: return@LaunchedEffect
        cover = withContext(Dispatchers.IO) {
            try { maskedCover(ctx.contentResolver.loadThumbnail(t.uri, Size(WINDOW_W, WINDOW_W), null), a.mask) } catch (e: Exception) { null }
        }
    }

    PadHandler(LocalPad.current) { e ->
        if (!e.down) return@PadHandler true
        if (locked) { if (!e.repeat) locked = false; return@PadHandler true }   // wake_locked_screen_if_needed
        if (e.pad == Pad.MENU) { if (!e.repeat) exit(); return@PadHandler true }   // handle_menu_exit_input
        if (listOpen) {
            val n = entries.size
            when (e.pad) {
                Pad.UP -> if (n > 0) listSel = if (listSel == 0) n - 1 else listSel - 1
                Pad.DOWN -> if (n > 0) listSel = if (listSel + 1 >= n) 0 else listSel + 1
                Pad.B, Pad.Y -> if (!e.repeat) { listOpen = false; confirm = null }
                Pad.A -> if (!e.repeat) entries.getOrNull(listSel)?.let { t ->
                    val active = local && music.queueSource == SOURCE
                    if (!(active && music.jumpTo(t))) startTape(t)
                    listOpen = false
                }
                Pad.X -> if (!e.repeat) entries.getOrNull(listSel)?.let { t ->
                    val kind = "remove:" + t.path
                    if (confirmActive(kind)) {
                        confirm = null
                        saveRemoved(removed + t.path)
                        if (listSel >= n - 1) listSel = maxOf(0, n - 2)
                    } else confirm = Confirm(kind, now() + CONFIRM_MS)
                }
                else -> {}
            }
            return@PadHandler true
        }
        if (e.repeat && e.pad != Pad.UP && e.pad != Pad.DOWN) return@PadHandler true
        when (e.pad) {
            Pad.A -> if (now() - lastA > DEBOUNCE_MS) {
                lastA = now()
                if (local) music.toggle() else startTape(null)
            }
            Pad.B -> if (confirmActive("exit")) { confirm = null; exit() } else confirm = Confirm("exit", now() + CONFIRM_MS)
            Pad.X -> track?.let { t ->
                if (t.path !in removed) {
                    val kind = "remove:" + t.path
                    if (confirmActive(kind)) { confirm = null; saveRemoved(removed + t.path) } else confirm = Confirm(kind, now() + CONFIRM_MS)
                } else saveRemoved(removed - t.path)
            }
            Pad.Y -> {
                listOpen = true
                if (listSel >= entries.size) listSel = 0
            }
            Pad.LEFT -> if (local) music.skipTrack(-1)
            Pad.RIGHT -> if (local) music.skipTrack(1)
            Pad.UP -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
            Pad.DOWN -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
            Pad.SELECT -> { if (music.playing) music.toggle(); confirm = null; locked = true }   // InputAction::LockScreen
            Pad.START -> {
                val skins = MusicPrefs.SKINS
                val k = skins.indexOfFirst { it.first == prefs.skin }
                prefs.skin = skins[(k + 1) % skins.size].first
            }
            else -> {}
        }
        true
    }

    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        if (frame < 0) return@Canvas
        val c = Canvas(frameBmp)
        val t = now()
        if (confirm?.let { t >= it.until } == true) confirm = null
        if (notice?.let { t >= it.second } == true) notice = null
        if (locked) c.drawColor(Color.BLACK)
        else {
            val msg = confirm?.let { if (it.kind == "exit") "Press B again to exit" else "Press X again to remove favorite" }
            val bat = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val charging = battery.isCharging
            val batIcon = if (charging) a.bat[5] else when { bat >= 80 -> a.bat[4]; bat >= 60 -> a.bat[3]; bat >= 40 -> a.bat[2]; bat >= 20 -> a.bat[1]; else -> a.bat[0] }
            if (local) drawPlaying(c, a, music, track!!, cover, angle, msg, batIcon, track.path !in removed)
            else drawWaiting(c, a, when { lib == null -> "Loading Tape"; lib.tracks.isEmpty() -> "Waiting for MP3 import"; else -> "Press A to play" },
                exitHint = lib != null, msg = msg, batIcon = batIcon)
            notice?.let { drawNotice(c, a, it.first) }
            if (listOpen) drawList(c, a, entries, listSel, track, msg?.takeIf { confirm?.kind?.startsWith("remove:") == true })
        }
        drawIntoCanvas { cv ->
            val s = minOf(size.width / SCREEN_W, size.height / SCREEN_H)
            val w = SCREEN_W * s; val h = SCREEN_H * s
            val ox = (size.width - w) / 2; val oy = (size.height - h) / 2
            cv.nativeCanvas.drawColor(Color.BLACK)
            cv.nativeCanvas.drawBitmap(frameBmp, null, RectF(ox, oy, ox + w, oy + h), SCALE_PAINT)
        }
    }
}

private val SCALE_PAINT = Paint(Paint.FILTER_BITMAP_FLAG)
private val BMP = Paint(Paint.FILTER_BITMAP_FLAG)
private val FILL = Paint()
private val TEXT = Paint(Paint.ANTI_ALIAS_FLAG)

private fun text(a: Assets, size: Float, color: Int): Paint = TEXT.apply { typeface = a.font; textSize = size; this.color = color }
private fun large(a: Assets, color: Int = Color.WHITE) = text(a, 28f, color)
private fun small(a: Assets, color: Int = Color.WHITE) = text(a, 20f, color)

private fun rect(c: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int) { FILL.color = color; c.drawRect(x, y, x + w, y + h, FILL) }

/** render.rs draw_footer_hints: six labels spread from x=28 to the right edge. */
private fun footerHints(c: Canvas, a: Assets) {
    val p = small(a, HINT_GRAY)
    val total = FOOTER_LABELS.sumOf { p.measureText(it).roundToInt() }
    val avail = (SCREEN_W - 56) - total
    val gap = if (avail > 0) avail / (FOOTER_LABELS.size - 1) else 4
    var x = 28f
    for (l in FOOTER_LABELS) { c.drawText(l, x, HINTS_BASELINE_Y, p); x += p.measureText(l).roundToInt() + gap }
}

private fun drawRoll(c: Canvas, a: Assets, cx: Float, size: Int, angle: Double) {
    val q = quantizeRoll(size)
    val bmp = a.rolls[q] ?: return
    val step = frameIndex(angle, ROTATION_FRAME_COUNT) * 360f / ROTATION_FRAME_COUNT
    c.save(); c.rotate(step, cx, ROLL_CENTER_Y)
    c.drawBitmap(bmp, cx - q / 2f, ROLL_CENTER_Y - q / 2f, BMP)
    c.restore()
}

private fun drawWheel(c: Canvas, a: Assets, x: Float, angle: Double) {
    val step = frameIndex(angle, ROTATION_FRAME_COUNT) * 360f / ROTATION_FRAME_COUNT
    c.save(); c.rotate(step, x + a.wheel.width / 2f, WHEEL_Y + a.wheel.height / 2f)
    c.drawBitmap(a.wheel, x, WHEEL_Y, BMP)
    c.restore()
}

private fun drawCassette(c: Canvas, a: Assets, progress: Double, angle: Double, cover: Bitmap?) {
    val p = progress.coerceIn(0.0, 1.0)
    val left = ROLL_MIN + ((ROLL_MAX - ROLL_MIN) * p).roundToInt()
    val right = ROLL_MAX - ((ROLL_MAX - ROLL_MIN) * p).roundToInt()
    drawRoll(c, a, LEFT_ROLL_CENTER_X, left, angle)
    drawRoll(c, a, RIGHT_ROLL_CENTER_X, right, angle)
    drawWheel(c, a, LEFT_WHEEL_X, angle)
    drawWheel(c, a, RIGHT_WHEEL_X, angle)
    c.drawBitmap(a.tapeBase, TAPE_BASE_X, TAPE_BASE_Y, BMP)   // build_cassette_foreground: tapeBase + tapeA
    c.drawBitmap(a.tapeA, WINDOW_X, WINDOW_Y, BMP)
    cover?.let { c.drawBitmap(it, WINDOW_X, WINDOW_Y, BMP) }   // the cover stays above the foreground
}

private fun drawPlaying(c: Canvas, a: Assets, music: Music, t: Track, cover: Bitmap?, angle: Double, msg: String?, batIcon: Bitmap, fav: Boolean) {
    c.drawColor(Color.BLACK)
    footerHints(c, a)
    val dur = if (music.duration > 0) music.duration else t.durationMs
    drawCassette(c, a, if (dur > 0) music.position.toDouble() / dur else 0.0, angle, cover)
    if (msg != null) {
        val p = large(a, Color.rgb(200, 200, 200))
        c.drawText(msg, (SCREEN_W - p.measureText(msg)).coerceAtLeast(0f) / 2, STATUS_BASELINE_Y, p)
        return
    }
    c.drawBitmap(batIcon, BATTERY_ICON_X, BAR_ICON_Y, BMP)
    c.drawBitmap(if (fav) a.favOn else a.favOff, FAV_ICON_X, BAR_ICON_Y, BMP)
    val p = large(a)
    val remaining = fmt(dur - music.position)
    val timeX = SCREEN_W - STATUS_BAR_RIGHT_MARGIN - p.measureText(remaining).roundToInt()
    c.drawText(remaining, timeX, STATUS_BASELINE_Y, p)
    val playX = timeX - PLAY_ICON_MARGIN - BAR_ICON_SIZE
    c.drawBitmap(if (music.playing) a.playing else a.paused, playX, BAR_ICON_Y, BMP)
    val left = FAV_ICON_X + BAR_ICON_SIZE + STATUS_BAR_GAP
    val right = playX - STATUS_BAR_GAP
    val name = t.title.trim(); val artist = t.artist.trim().takeIf { it != com.nxextras.music.Library.UNKNOWN_ARTIST }.orEmpty()
    val full = when { artist.isEmpty() -> name; name.isEmpty() -> artist; else -> "$name - $artist" }
    var info: String? = null
    for (n in 30 downTo 1) { val s = ellipsize(full, n); if (p.measureText(s) <= right - left) { info = s; break } }
    info?.let { c.drawText(it, left + ((right - left) - p.measureText(it)).coerceAtLeast(0f) / 2, STATUS_BASELINE_Y, p) }
}

/** render.rs rebuild_waiting_scene + draw_waiting_footer. */
private fun drawWaiting(c: Canvas, a: Assets, message: String, exitHint: Boolean, msg: String?, batIcon: Bitmap) {
    c.drawColor(Color.BLACK)
    drawCassette(c, a, 0.0, 0.0, null)
    rect(c, 0f, STATUS_BASELINE_Y - 32, SCREEN_W.toFloat(), SCREEN_H - (STATUS_BASELINE_Y - 32), Color.BLACK)
    if (msg != null) {
        val p = large(a, Color.rgb(200, 200, 200))
        c.drawText(msg, (SCREEN_W - p.measureText(msg)) / 2, STATUS_BASELINE_Y, p)
    } else {
        val p = large(a)
        c.drawText(message, SCREEN_W / 2f - p.measureText(message) / 2, STATUS_BASELINE_Y, p)
        c.drawBitmap(batIcon, BATTERY_ICON_X, BAR_ICON_Y, BMP)
    }
    if (exitHint) { val s = small(a); c.drawText("EXIT [B]", SCREEN_W / 2f - s.measureText("EXIT [B]") / 2, HINTS_BASELINE_Y, s) }
}

/** render.rs draw_footer_notice */
private fun drawNotice(c: Canvas, a: Assets, msg: String) {
    rect(c, 0f, HINTS_BASELINE_Y - 28, SCREEN_W.toFloat(), SCREEN_H - (HINTS_BASELINE_Y - 28), Color.BLACK)
    val p = small(a)
    c.drawText(msg, (SCREEN_W - p.measureText(msg)).coerceAtLeast(0f) / 2, HINTS_BASELINE_Y, p)
}

/** playlist_view.rs render_playlist_overlay */
private fun drawList(c: Canvas, a: Assets, entries: List<Track>, sel: Int, playing: Track?, confirm: String?) {
    c.drawColor(Color.BLACK)
    val title = "FAV LIST (${entries.size})"
    val tp = large(a)
    c.drawText(title, (SCREEN_W - tp.measureText(title)) / 2, PLAYLIST_MARGIN + 40, tp)
    rect(c, PLAYLIST_MARGIN, PLAYLIST_MARGIN + PLAYLIST_HEADER_HEIGHT - 2, PLAYLIST_W, 1f, Color.rgb(100, 100, 100))
    if (entries.isEmpty()) {
        val m = "No favorites yet. Press X to add songs."
        val p = large(a, Color.rgb(150, 150, 150))
        c.drawText(m, (SCREEN_W - p.measureText(m)) / 2, SCREEN_H / 2f, p)
    } else {
        val n = entries.size; val half = PLAYLIST_VISIBLE_ITEMS / 2
        val scroll = when { n <= PLAYLIST_VISIBLE_ITEMS || sel < half -> 0; sel >= n - half -> n - PLAYLIST_VISIBLE_ITEMS; else -> sel - half }
        val y0 = PLAYLIST_MARGIN + PLAYLIST_HEADER_HEIGHT + 4
        for (i in 0 until PLAYLIST_VISIBLE_ITEMS) {
            val idx = scroll + i
            if (idx >= n) break
            val e = entries[idx]
            val y = y0 + i * PLAYLIST_ITEM_HEIGHT
            val on = idx == sel
            if (on) rect(c, PLAYLIST_MARGIN, y, PLAYLIST_W, PLAYLIST_ITEM_HEIGHT - 2, Color.WHITE)
            val textX = PLAYLIST_MARGIN + 16
            if (playing?.id == e.id) {
                // a 10x20 play triangle, 8 px before the name, its three corners trimmed
                FILL.color = if (on) Color.BLACK else Color.WHITE
                val cy = y + PLAYLIST_ITEM_HEIGHT / 2 - 1
                for (dy in -10..10) {
                    val w = (11 - kotlin.math.abs(dy)) * 10 / 11
                    for (dx in 0 until w) {
                        val trim = (dy <= -9 && dx == 0) || (dy >= 9 && dx == 0) || (dx == w - 1 && kotlin.math.abs(dy) <= 1)
                        if (!trim) c.drawRect(textX + dx, cy + dy, textX + dx + 1, cy + dy + 1, FILL)
                    }
                }
            }
            val nameP = large(a, if (on) Color.BLACK else Color.WHITE)
            c.drawText(truncate(e.title, 28), textX + 10 + 8, y + 32, nameP)
            val artist = truncate(e.artist, 16)
            val ap = large(a, if (on) Color.rgb(60, 60, 60) else Color.rgb(170, 170, 170))
            c.drawText(artist, PLAYLIST_MARGIN + PLAYLIST_W - 60 - ap.measureText(artist).roundToInt(), y + 32, ap)
            FILL.color = Color.rgb(80, 200, 80)   // downloaded: green dot
            c.drawCircle(PLAYLIST_MARGIN + PLAYLIST_W - 32, y + PLAYLIST_ITEM_HEIGHT / 2 - 2, 6f, FILL)
        }
        if (n > PLAYLIST_VISIBLE_ITEMS) {
            val barH = PLAYLIST_VISIBLE_ITEMS * PLAYLIST_ITEM_HEIGHT
            val thumbH = maxOf(barH * PLAYLIST_VISIBLE_ITEMS / n, 20f)
            val off = (barH - thumbH) * scroll / (n - PLAYLIST_VISIBLE_ITEMS)
            val bx = PLAYLIST_MARGIN + PLAYLIST_W - 6
            rect(c, bx, y0, 4f, barH, Color.argb(200, 60, 60, 60))
            rect(c, bx, y0 + off, 4f, thumbH, Color.argb(220, 180, 180, 180))
        }
    }
    rect(c, PLAYLIST_MARGIN, SCREEN_H - PLAYLIST_MARGIN - 4 - PLAYLIST_FOOTER_HEIGHT + 12, PLAYLIST_W, 1f, Color.rgb(100, 100, 100))
    val hints = confirm ?: LIST_HINTS
    val hp = small(a, if (confirm != null) Color.WHITE else HINT_GRAY)
    c.drawText(hints, (SCREEN_W - hp.measureText(hints)) / 2, HINTS_BASELINE_Y, hp)
}
