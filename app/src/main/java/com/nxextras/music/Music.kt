package com.nxextras.music

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What is playing: NX Redux's background sources (Background_getActive). */
enum class Source { NONE, MUSIC, RADIO, PODCAST }

/** What the decoder reports for the playing file: the badges NX Redux and the other skins show. */
data class StreamInfo(val sampleRate: Int = 0, val bits: Int = 0, val channels: Int = 0, val kbps: Int = 0)

/**
 * The one music engine every skin drives: the library, the queue and the transport. Skins only differ in looks,
 * buttons and features, so switching skin keeps the song playing.
 */
class Music(private val ctx: Context) {
    var library by mutableStateOf<Library?>(null); private set
    var controller by mutableStateOf<MediaController?>(null); private set
    var current by mutableStateOf<Track?>(null); private set
    var playing by mutableStateOf(false); private set
    var shuffle by mutableStateOf(false); private set
    var repeatMode by mutableIntStateOf(Player.REPEAT_MODE_OFF); private set
    var index by mutableIntStateOf(0); private set
    var count by mutableIntStateOf(0); private set
    var position by mutableLongStateOf(0L); private set
    var duration by mutableLongStateOf(0L); private set
    var info by mutableStateOf(StreamInfo()); private set
    var queueSource by mutableStateOf(""); private set   // where the queue came from ("Files | Rock"), for headers
    var source by mutableStateOf(Source.NONE); private set
    // Online Radio
    var station by mutableStateOf<Station?>(null); private set
    var stationIndex by mutableIntStateOf(-1); private set
    var radioTitle by mutableStateOf(""); private set      // from the stream's ICY title ("Artist - Title")
    var radioArtist by mutableStateOf(""); private set
    var radioStatus by mutableStateOf(""); private set     // connecting / buffering / streaming / error (ui_radio.c)
    var radioError by mutableStateOf(""); private set
    var radioKbps by mutableIntStateOf(0); private set
    var bufferPct by mutableIntStateOf(0); private set
    private var radioStarted = false
    // Podcasts
    var podcastFeedId by mutableStateOf(""); private set
    var podcastGuid by mutableStateOf(""); private set
    var speed by mutableFloatStateOf(1f); private set
    var ended by mutableStateOf(false); private set
    val outputRate: Int = (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
        .getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs = ctx.getSharedPreferences("music", Context.MODE_PRIVATE)
    private var queue: List<Track> = emptyList()
    private var restored = false

    /** [full]: also walk the Music folders for files Android's media index has not picked up (Settings > Rescan). */
    fun scan(full: Boolean = false) = scope.launch {
        val old = library
        if (full) library = null
        library = withContext(Dispatchers.IO) {
            if (full) Library.indexFolders(ctx, old)
            Library.scan(ctx)
        }
        restore()
    }

    fun connect() {
        if (controller != null) return
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            val c = future.get()
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = sync()
            })
            controller = c
            sync()
            restore()
        }, ContextCompat.getMainExecutor(ctx))
    }

    fun release() { save(); controller?.release(); controller = null }

    /** Polled by the skins each frame-ish; cheap. */
    fun tick() {
        val c = controller ?: return
        position = c.currentPosition.coerceAtLeast(0)
        val d = c.duration
        duration = if (d > 0) d else current?.durationMs ?: 0
        if (source == Source.RADIO) {
            // The stream buffer: ExoPlayer's buffered audio against a 10 s scale, as NX's ring-buffer bar.
            bufferPct = (c.totalBufferedDuration * 100 / 10_000).toInt().coerceIn(0, 100)
            radioKbps = Live.kbps
            radioStatus = when {
                c.playerError != null -> "error"
                c.isPlaying -> { radioStarted = true; "streaming" }
                c.playWhenReady && c.playbackState == Player.STATE_BUFFERING -> if (!radioStarted) "connecting" else if (bufferPct < 50) "buffering" else "streaming"
                c.playWhenReady && c.playbackState == Player.STATE_IDLE -> "connecting"
                else -> ""
            }
        }
    }

    private fun sync() {
        val c = controller ?: return
        playing = c.isPlaying || (c.playWhenReady && c.playbackState == Player.STATE_BUFFERING)
        shuffle = c.shuffleModeEnabled
        repeatMode = c.repeatMode
        index = c.currentMediaItemIndex
        count = c.mediaItemCount
        speed = c.playbackParameters.speed
        ended = c.playbackState == Player.STATE_ENDED
        val mid = c.currentMediaItem?.mediaId
        source = when {
            mid == null -> Source.NONE
            mid.startsWith(RADIO) -> Source.RADIO
            mid.startsWith(PODCAST) -> Source.PODCAST
            else -> Source.MUSIC
        }
        if (source == Source.RADIO) {
            val url = mid!!.removePrefix(RADIO)
            val i = Radio.stations.indexOfFirst { it.url == url }
            stationIndex = i
            if (i >= 0) station = Radio.stations[i]
            val (a, t) = Radio.splitIcy(c.mediaMetadata.title?.toString())
            radioArtist = a; radioTitle = t
            radioError = c.playerError?.let { e ->
                if (e.errorCode in 2000..2999) "Connection failed" else "Playback error"
            } ?: ""
        }
        if (source == Source.PODCAST) {
            val (f, g) = mid!!.removePrefix(PODCAST).split('\n', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            podcastFeedId = f; podcastGuid = g
        }
        val id = mid?.toLongOrNull()
        val t = id?.let { library?.byId?.get(it) ?: queue.firstOrNull { q -> q.id == it } }
        val changed = t != current
        if (changed) { current = t; readInfo(t) }
        tick()
        if (changed || !c.isPlaying) save()   // a new track or a pause: Resume survives the app being killed
    }

    private fun readInfo(t: Track?) {
        info = StreamInfo(kbps = t?.kbps ?: 0)
        if (t == null) return
        scope.launch {
            val i = withContext(Dispatchers.IO) {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(ctx, t.uri)
                    StreamInfo(
                        sampleRate = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull() ?: 0,
                        bits = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull() ?: 0,
                        channels = 0,
                        kbps = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()?.div(1000)) ?: t.kbps,
                    )
                } catch (e: Exception) { StreamInfo(kbps = t.kbps) } finally { r.release() }
            }
            if (current == t) info = i
        }
    }

    fun play(tracks: List<Track>, start: Int, source: String = "", shuffled: Boolean = false) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        queue = tracks
        queueSource = source
        c.setPlaybackSpeed(1f)
        c.setMediaItems(tracks.map { it.toItem() }, start.coerceIn(0, tracks.size - 1), 0L)
        if (shuffled) c.shuffleModeEnabled = true
        c.prepare()
        c.play()
    }

    /** After a song it couldn't play the player sleeps, and seeking alone doesn't wake it. */
    private fun MediaController.wake() { if (playbackState == Player.STATE_IDLE) prepare() }
    fun toggle() { controller?.let { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_ENDED) it.seekTo(0, 0); it.wake(); it.play() } } }
    fun next() { controller?.let { if (it.hasNextMediaItem()) { it.seekToNextMediaItem(); it.wake() } } }
    /** Previous track; like NX Redux and Rockbox, past 3 s it restarts the current one instead. */
    fun prev() { controller?.let { if (it.currentPosition > 3000 || !it.hasPreviousMediaItem()) it.seekTo(0) else it.seekToPreviousMediaItem(); it.wake() } }
    /** A tape's skip: always the neighbouring track, wrapping at both ends (SideB's local_player next/prev). */
    fun skipTrack(d: Int) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        val tl = c.currentTimeline
        if (tl.isEmpty) return
        val i = c.currentMediaItemIndex
        var j = if (d > 0) tl.getNextWindowIndex(i, Player.REPEAT_MODE_ALL, c.shuffleModeEnabled)
                else tl.getPreviousWindowIndex(i, Player.REPEAT_MODE_ALL, c.shuffleModeEnabled)
        if (j == androidx.media3.common.C.INDEX_UNSET) j = i
        c.seekTo(j, 0L)
        c.wake()
        c.play()
    }

    /** Plays [t] inside the current queue if it is there; false if it is not. */
    fun jumpTo(t: Track): Boolean {
        val c = controller ?: return false
        val i = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == t.id.toString() } ?: return false
        c.seekTo(i, 0L)
        c.wake()
        c.play()
        return true
    }

    fun seekBy(ms: Long) { controller?.let { it.seekTo((it.currentPosition + ms).coerceIn(0, maxOf(0, it.duration))) ; tick() } }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }
    fun shuffleTo(on: Boolean) { controller?.shuffleModeEnabled = on }
    fun repeatTo(mode: Int) { controller?.repeatMode = mode }
    fun enqueue(tracks: List<Track>) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        if (c.mediaItemCount == 0) { play(tracks, 0); return }
        queue = queue + tracks
        c.addMediaItems(tracks.map { it.toItem() })
    }
    fun stop() { controller?.let { it.stop(); it.clearMediaItems() } }

    /** "Stop Playback" / "Clear History" on the main menu: stops and forgets the Resume entry. */
    fun clearResume() { stop(); prefs.edit().remove("queue").remove("index").remove("pos").remove("source").apply() }

    /** MusicClient_loadRadio: one live item; the ICY title arrives as the item's title. */
    fun playRadio(index: Int) {
        val c = controller ?: return
        val s = Radio.stations.getOrNull(index) ?: return
        station = s; stationIndex = index
        radioTitle = ""; radioArtist = ""; radioStarted = false; Live.kbps = 0
        val item = MediaItem.Builder()
            .setMediaId(RADIO + s.url)
            .setUri(s.url)
            .setMimeType(if (s.url.contains(".m3u8", true)) MimeTypes.APPLICATION_M3U8 else null)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(s.url)).build())
            .setMediaMetadata(MediaMetadata.Builder().setStation(s.name).setGenre(s.genre).setAlbumTitle(s.name).build())
            .build()
        c.setPlaybackSpeed(1f)
        c.setMediaItem(item)
        c.prepare()
        c.play()
    }

    fun nextStation(d: Int) {
        val n = Radio.stations.size
        if (n > 1) playRadio(((if (stationIndex < 0) 0 else stationIndex) + d + n) % n)
    }

    /** Plays a downloaded episode from [startMs] at the podcast speed. */
    fun playPodcast(feed: Podcasts.Feed, ep: Podcasts.Episode, file: java.io.File, startMs: Long, rate: Float) {
        val c = controller ?: return
        podcastFeedId = feed.id; podcastGuid = ep.guid
        val uri = Uri.fromFile(file)
        val item = MediaItem.Builder()
            .setMediaId(PODCAST + feed.id + "\n" + ep.guid)
            .setUri(uri)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
            .setMediaMetadata(MediaMetadata.Builder().setTitle(ep.title).setArtist(feed.title).setAlbumTitle(feed.title).build())
            .build()
        c.setMediaItem(item, startMs)
        c.setPlaybackSpeed(rate)
        c.prepare()
        c.play()
    }

    fun changeSpeed(f: Float) { controller?.setPlaybackSpeed(f); speed = f }

    fun queueTracks(): List<Track> {
        val c = controller ?: return emptyList()
        val lib = library
        return (0 until c.mediaItemCount).mapNotNull { i -> c.getMediaItemAt(i).mediaId.toLongOrNull()?.let { id -> lib?.byId?.get(id) } }
    }

    private fun save() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        if (c.currentMediaItem?.mediaId?.toLongOrNull() == null) return   // radio and podcasts aren't music resumes
        val ids = (0 until c.mediaItemCount).joinToString(",") { c.getMediaItemAt(it).mediaId }
        prefs.edit().putString("queue", ids).putInt("index", c.currentMediaItemIndex)
            .putLong("pos", c.currentPosition).putString("source", queueSource).apply()
    }

    /** NX Redux's Resume: the last queue comes back paused where it stopped. */
    private fun restore() {
        val c = controller ?: return
        val lib = library ?: return
        if (restored) return
        restored = true
        if (c.mediaItemCount > 0) { sync(); return }
        val ids = prefs.getString("queue", null)?.split(",")?.mapNotNull { it.toLongOrNull() } ?: return
        val tracks = ids.mapNotNull { lib.byId[it] }
        if (tracks.isEmpty()) return
        queue = tracks
        queueSource = prefs.getString("source", "") ?: ""
        c.setMediaItems(tracks.map { it.toItem() }, prefs.getInt("index", 0).coerceIn(0, tracks.size - 1), prefs.getLong("pos", 0))
        c.prepare()
    }

    val hasResume: Boolean get() = count > 0

    companion object {
        const val RADIO = "radio:"
        const val PODCAST = "podcast:"
    }
}

fun Track.toItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri)
    .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
    .setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).setAlbumArtist(albumArtist)
            .setTrackNumber(trackNo).setArtworkUri(Uri.parse("content://media/external/audio/albumart/$albumId")).build()
    )
    .build()
