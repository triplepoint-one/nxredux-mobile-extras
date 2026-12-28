package com.nxextras.music.boombrick

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.MediaItem
import com.nxextras.core.LocalPad
import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.core.PadHandler
import com.nxextras.core.PadRouter
import com.nxextras.core.Storage as Card
import com.nxextras.music.Desk
import com.nxextras.music.EqSetting
import com.nxextras.music.Live
import com.nxextras.music.Music
import com.nxextras.music.MusicPrefs
import com.nxextras.music.Outlet
import com.nxextras.music.Output
import com.nxextras.music.Radio
import com.nxextras.music.Shelf
import com.nxextras.music.Sleep
import com.nxextras.music.Station
import com.nxextras.music.Tags
import com.nxextras.music.Track
import com.nxextras.music.station
import com.nxextras.music.toItem
import java.io.File
import java.util.Date
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The Boombrick look: the player by ujjwal313 (GPL-3.0), written again for Android after version 0.7.1. It has the player's
 * own pages, buttons and texts. This is internal/app/app.go: it holds the pages, the colour, and what the top line shows.
 */
class Boombrick(private val ctx: Context, private val music: Music, private val prefs: MusicPrefs, private val pads: PadRouter, private val exit: () -> Unit, private val pick: () -> Unit) : Host {
    private val net = ctx.getSystemService(ConnectivityManager::class.java)
    private val battery = ctx.getSystemService(BatteryManager::class.java)
    private val poke = Channel<Unit>(Channel.CONFLATED)
    /** There's something new to draw. */
    fun wake() { poke.trySend(Unit) }

    private val covers = Covers(ctx, ::online, ::wake)
    private val ui = Ui(ctx, covers)
    private val fade = AccentFade(Look.of(prefs.str(MusicPrefs.LOOK, "")).plain)
    private var dressed = false
    private var shelf: Shelf? = null

    private val finder = LyricsFinder(File(ctx.cacheDir, "words"), { Tags.lyrics(Tags.read(it)) }, ::online, { knobs.on(Extra.WORDS) }, Lrclib()::find, newestFirst(1), ctx.mainExecutor, ::wake)

    private val song: NowPlaying = NowPlaying({ Desk.deck }, ::now, { shell.show(lyrics, SystemClock.uptimeMillis()) }, pads::held)
    private val lyrics: LyricsPage = LyricsPage({ Desk.deck }, ::now, finder::get, ::openSong, pads::held, { knobs.on(Extra.WORDS) }) { knobs.switch(Extra.WORDS, true) }
    private val queue = Queue({ Desk.deck }, { Desk.reel }, ::what, ::now)
    init { Radio.init(ctx); Radio.refresh() }          // before the pages below look for saved stations
    private val late = SystemClock.uptimeMillis() + 600
    private val air = Air(this, Stations(newestFirst(1), ctx.mainExecutor, ::wake, SystemClock::elapsedRealtime), kept(), { connected }, { shell.pop(SystemClock.uptimeMillis()) }, ::say)
    private val home = Home(this, late)
    private val library = LibraryTab(this, late)
    private val shell: Shell = Shell(listOf(home, library, RadioTab(air)))

    private val knobs = Knobs()
    private val eq = EqPage(knobs)
    private val space = Space(listOf(Space.Part("Covers", covers::size, covers::empty, covers::forget), Space.Part("Lyrics", finder::size, finder::empty, finder::clear)), inOrder(), ctx.mainExecutor, ::wake)
    private val settings = Settings(knobs, eq, space)
    private val dark = Dark({ Desk.deck?.prev() }, { Desk.deck?.toggle() }, { Desk.deck?.next() })

    init {
        shell.over(Pad.START, song) { now().any }
        shell.over(Pad.SELECT, queue)
        shell.menu = QuickMenu(knobs, eq, settings)
        extras()
    }

    /** What's switched off isn't there, and asks nobody. */
    private fun extras() {
        val radio = knobs.on(Extra.RADIO)
        shell.shown = if (radio) null else listOf(0, 1)
        ui.names = listOf("Home", "Library", "Radio").take(if (radio) 3 else 2)
        covers.search = knobs.on(Extra.COVERS)
    }

    private inner class Knobs : Controls {
        private val timer get() = Desk.deck?.sleep
        override val sleep get() = timer?.mode ?: Sleep.OFF
        override val sleepLeft get() = timer?.leftMs ?: 0
        override fun sleep(m: Sleep) { timer?.set(m) }
        override val live get() = Desk.deck?.live == true
        override val playing get() = Desk.deck?.playing == true
        override var levelling get() = prefs.int(MusicPrefs.LEVELLING, 1) == 1; set(v) = prefs.setInt(MusicPrefs.LEVELLING, if (v) 1 else 0)
        override var look get() = prefs.str(MusicPrefs.LOOK, ""); set(v) = prefs.setStr(MusicPrefs.LOOK, v)
        override fun on(x: Extra) = prefs.int(x.key, if (x.first) 1 else 0) == 1
        override fun switch(x: Extra, on: Boolean) { prefs.setInt(x.key, if (on) 1 else 0); if (x == Extra.WORDS && on) finder.clear(); extras(); refresh() }
        override val hunting get() = huntWords(covers.hunt, connected)
        override val outlet get() = Desk.outlet
        override fun curve(o: Output) = EqSetting.parse(prefs.str(o.key, ""))
        override fun curve(o: Output, s: EqSetting) = prefs.setStr(o.key, s.toString())
        override fun screenOff() { dark.on = true; light() }
        override fun leave() = exit()
        override fun queue() = shell.show(queue, SystemClock.uptimeMillis())
        override fun quit() { timer?.set(Sleep.OFF); if (playing) Desk.deck?.toggle(); exit() }
        override fun style() = pick()
        override val songs get() = music.library?.tracks?.size
        override fun rescan() = this@Boombrick.rescan()
        override fun open(p: Page) = shell.lay(p, SystemClock.uptimeMillis())
        override fun say(s: String) = this@Boombrick.say(s)
        override val card get() = this@Boombrick.card()
        override val version = "NX Extras " + ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty()
        override val device: String = Build.MODEL
    }

    private var music3 = 0L; private var card3: Card3? = null; private var cardAt = 0L
    /** The card is looked at every ten seconds at most. */
    private fun card(): Card3 {
        val at = SystemClock.uptimeMillis()
        card3?.let { if (at - cardAt < 10_000) return it }
        val root = Card.sdRoot(ctx)
        val s = runCatching { StatFs(root.path) }.getOrNull()
        cardAt = at
        return Card3(if (Environment.isExternalStorageRemovable(root)) "SD card" else "Storage", s?.totalBytes ?: 0, s?.availableBytes ?: 0, music3).also { card3 = it }
    }

    /** While the screen is dark Android is kept awake as long as there's music, because the buttons wouldn't come through otherwise. */
    fun light() {
        val w = (ctx as? Activity)?.window ?: return
        w.attributes = w.attributes.apply { screenBrightness = if (dark.on) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        if (dark.on && knobs.playing) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    /** The page went out of sight: it's lit again when it comes back. */
    fun undark() { if (dark.on) { dark.on = false; light(); wake() } }

    /** The lyrics of this song and the next are there by the time somebody wants to see them. */
    fun ahead() {
        val r = Desk.reel ?: return; val d = Desk.deck ?: return
        for (i in listOf(d.upcoming(), r.at)) if (i in 0 until r.count) what(i).song?.takeIf { it.id > 0 }?.let { finder.get(it.toFind(0)) }
    }

    fun online() = net.activeNetwork != null

    /* ------------------------------------------------------------------------------------------------ the music */

    fun filled(s: Shelf, bytes: Long) { shelf = s; music3 = bytes; card3 = null; library.set(s); refresh() }
    /** Home again, after there's new music, another saved station, or you've got further in an album. */
    fun refresh() { shelf?.let { home.set(homeStrips(it, music.keep.albums(), if (knobs.on(Extra.RADIO)) air.saved.list else emptyList(), this)); wake() } }

    override val playing: Long get() = Desk.reel?.let { if (it.count == 0) 0 else it.id(it.at) } ?: 0
    override val tuned: String get() = Desk.reel?.let { if (it.count == 0) null else it.item(it.at).station()?.url }.orEmpty()
    /** The stations in the NX look's file, so that all looks have the same ones. */
    private fun kept() = object : Saved {
        private var all = listOf<Station>(); private var turned = listOf<Station>()
        override val list: List<Station> get() { val l = Radio.stations.toList(); if (l !== all) { all = l; turned = l.asReversed() }; return turned }
        override fun has(s: Station) = Radio.exists(s.url)
        override fun toggle(s: Station): Boolean { val on = !has(s); if (on) Radio.add(s) else Radio.removeByUrl(s.url); return on }
    }
    override fun play(songs: List<Track>, at: Int, ms: Long) = start(songs.map { it.toItem() }, at, ms, false)
    override fun shuffle(songs: List<Track>) = start(songs.map { it.toItem() }, songs.indices.random(), 0, true)
    override fun listen(stations: List<Station>, at: Int) = start(stations.map { it.toItem() }, at, 0, false)
    private fun start(items: List<MediaItem>, at: Int, ms: Long, mixed: Boolean) { Desk.deck?.let { it.shuffle(mixed); it.play(items, at, ms) } }
    override fun enqueue(songs: List<Track>) { Desk.deck?.let { it.enqueue(songs.map { t -> t.toItem() }); say("Up next. SELECT opens the queue") } }
    override fun rescan() { music.scan(full = true); say("Scanning the SD card") }
    override fun push(p: Page) = shell.push(p, SystemClock.uptimeMillis())

    /** What plays, as the pages see it. */
    fun now(): Now {
        val r = Desk.reel; val d = Desk.deck
        if (r == null || d == null || r.count == 0) return Now()
        val n = what(r.at)
        return if (n.station != null) Now(null, n.station, songOf(r.says, n.station.name), d.playing, kbps = Live.kbps, opening = d.opening, stalled = d.stalled)
        else Now(n.song, null, "", d.playing, r.ms, if (r.length > 0) r.length else n.length, r.shuffled, r.repeat, r.rate)
    }

    /** The song or the station at a place in the queue. */
    private fun what(i: Int): Now {
        val r = Desk.reel ?: return Now()
        val item = r.item(i); val id = r.id(i)
        item.station()?.let { return Now(station = it) }
        val song = shelf?.song(id) ?: music.library?.byId?.get(id) ?: item.mediaMetadata.let {
            // A podcast from another style.
            Track(0, item.requestMetadata.mediaUri?.path.orEmpty(), it.title?.toString().orEmpty(), it.artist?.toString().orEmpty(), it.albumTitle?.toString().orEmpty(), 0, "", 0, 0, 0, 0, 0, "", 0)
        }
        return Now(song, length = song.durationMs)
    }

    fun say(s: String) { shell.toast(s, SystemClock.uptimeMillis()); wake() }
    fun openSong() { if (now().any) shell.show(song, SystemClock.uptimeMillis()) }

    fun onPad(e: PadEvent): Boolean {
        if (dark.onPad(e)) { light(); wake(); return true }
        if (shell.onPad(e, SystemClock.uptimeMillis())) wake()
        return true
    }

    /* ------------------------------------------------------------------------------------------------ drawing */

    private var read = 0L; private var percent = -1; private var connected = true
    private fun status(n: Now, at: Long): Status {
        // The battery and the connection are looked at every ten seconds at most.
        if (read == 0L || at - read >= 10_000) { read = at; percent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 } ?: -1; connected = online() }
        val o = Desk.outlet
        return Status(DateFormat.getTimeFormat(ctx).format(Date()), n.title, connected, if (o.kind == Output.BLUETOOTH) o.name else "", percent)
    }
    fun connectionChanged() { read = 0; wake() }

    fun draw(c: Canvas, w: Float, h: Float) {
        if (dark.on) { c.drawColor(Color.BLACK); return }
        val at = SystemClock.uptimeMillis(); val n = now()
        ui.status = status(n, at)
        val cover = n.art.cover
        val l = Look.of(prefs.str(MusicPrefs.LOOK, ""))
        if (l != Theme.look || !dressed) { ui.look(l); dressed = true }
        if (!l.covers || cover == null) fade.set(l.plain, at) else covers.accent(cover)?.let { fade.set(l.accent(it), at) }
        ui.frame(c, w, h, at, fade) { shell.draw(ui) }
    }
    val said: String get() = if (dark.on) "The screen is off" else ui.said.joinToString("\n")

    private fun moving(at: Long) = !dark.on && (ui.busy || fade.moving(at) || shell.moving(at))

    /** Draws as long as something moves, and then sleeps until there's news, or the clock at the top goes on. */
    suspend fun run(frame: (Long) -> Unit, still: () -> Unit) {
        while (true) {
            do {
                while (poke.tryReceive().isSuccess) { /* it's drawn now */ }
                withFrameMillis(frame)
                withFrameMillis { }         // by now the picture above has been drawn
            } while (moving(SystemClock.uptimeMillis()))
            still()
            val at = SystemClock.uptimeMillis()
            if (dark.on) { poke.receive(); continue }
            val wait = min(shell.wakeAt(at) - at, 60_000 - System.currentTimeMillis() % 60_000)
            if (wait > 0) withTimeoutOrNull(wait) { poke.receive() }
        }
    }
    fun rest() = covers.rest()
}

@Composable
fun BoombrickSkin(music: Music, prefs: MusicPrefs, exit: () -> Unit, pick: () -> Unit, onSong: Boolean) {
    val ctx = LocalContext.current
    val pads = LocalPad.current
    val app = remember { Boombrick(ctx, music, prefs, pads, exit, pick) }
    var frame by remember { mutableLongStateOf(0L) }
    var words by remember { mutableStateOf("") }

    DisposableEffect(app) {
        val net = ctx.getSystemService(ConnectivityManager::class.java)
        val main = ctx.mainExecutor
        val watch = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) { main.execute(app::connectionChanged) }
            override fun onLost(n: Network) { main.execute(app::connectionChanged) }
        }
        net.registerDefaultNetworkCallback(watch)
        Desk.say = app::say
        val places = music.keep.watch(app::refresh)
        val seen = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) app.undark() }
        val life = (ctx as? LifecycleOwner)?.lifecycle
        life?.addObserver(seen)
        onDispose { life?.removeObserver(seen); app.undark(); music.keep.unwatch(places); net.unregisterNetworkCallback(watch); Desk.say = {}; app.rest() }
    }
    LaunchedEffect(app) { snapshotFlow { music.library }.collect { l ->
        // While the card is read again the pages keep what they have.
        if (l != null) app.filled(withContext(Dispatchers.Default) { Shelf(l.tracks) }, l.tracks.sumOf { it.sizeBytes })
    } }
    LaunchedEffect(app) {
        snapshotFlow { listOf(music.current, music.playing, music.station, music.radioTitle, music.count, music.shuffle, music.repeatMode, Desk.deck, Desk.outlet) }.collect { app.wake(); app.light(); app.ahead() }
    }
    LaunchedEffect(app) { snapshotFlow { Radio.stations.toList() }.collect { app.refresh() } }
    LaunchedEffect(app) { if (onSong) app.openSong() }
    LaunchedEffect(app) { app.run({ frame = it }, { words = app.said }) }
    PadHandler(pads) { app.onPad(it) }
    Spacer(Modifier.fillMaxSize().semantics { contentDescription = words }.drawBehind {
        frame
        drawIntoCanvas { app.draw(it.nativeCanvas, size.width, size.height) }
    })
}
