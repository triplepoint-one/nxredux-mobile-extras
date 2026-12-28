package com.nxextras.music

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.extractor.metadata.icy.IcyHeaders
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.nxextras.core.Shared
import com.nxextras.core.Storage
import java.io.File

/** What the player knows that a MediaController can't ask: the live stream's bitrate (same process as the UI). */
object Live { @Volatile var kbps = 0 }

/** The Boombrick style's line to the player. It's in the same process, so its page talks to the [Deck] itself. */
object Desk {
    /** Null while the service isn't up. */
    var deck by mutableStateOf<Deck<MediaItem>?>(null); internal set
    var reel: ExoReel? = null; internal set
    /** Where the sound comes out. */
    var outlet by mutableStateOf(Outlet(Output.SPEAKER, "Speaker")); internal set
    /** Shows what the player has to say, while the page is open. */
    var say: (String) -> Unit = {}
}

/**
 * Plays in the background like NX Redux's musicplayerd: music carries on in NX and in games (no audio-focus ducking
 * or pausing), stops when headphones are pulled.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var scrobbler: Scrobbler
    private var podcastSaved = 0L

    private class TapRenderers(ctx: Context, private val stage: Stage) : DefaultRenderersFactory(ctx) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink {
            val first = StageProcessor(stage)
            return StageSink(DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf(first, TeeAudioProcessor(SpectrumTap)))
                .setEnableFloatOutput(false)
                .build(), stage, first)
        }
    }
    private val stage = Stage()
    private lateinit var deck: Deck<MediaItem>
    private lateinit var reel: ExoReel
    private val keep by lazy { Keep(this) }
    private var kept = 0L
    private val skins by lazy { getSharedPreferences("skins", MODE_PRIVATE) }
    private val audio by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private val boombrick get() = skins.getString("skin", null) == MusicPrefs.SKIN_BOOMBRICK

    /** The equaliser, the levelling and the care for a station belong to the Boombrick style. The others play as they always did. A sleep timer that's running still stops the music in them: whoever set it wants to sleep. */
    private val tune = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> tune() }
    private fun tune() {
        val on = boombrick
        stage.level = on && skins.getInt(MusicPrefs.LEVELLING, 1) == 1
        stage.album = on && deck.oneAlbum
        stage.curve = if (on) EqSetting.parse(skins.getString(Desk.outlet.kind.key, null) ?: "").curve else Equaliser.FLAT
        if (on) deck.adopt()
    }
    /** The queue and the place in it: with every new song, every pause, every change to the queue, and every 30 seconds. */
    private fun keep() { kept = SystemClock.elapsedRealtime(); keep.save(reel) }
    private val keepNow = Runnable { keep() }
    /** The same once what's being changed is all changed. */
    private fun keepSoon() { handler.removeCallbacks(keepNow); handler.post(keepNow) }

    private val outputs = object : AudioDeviceCallback() {
        private fun look() { Desk.outlet = Outputs.pick(audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type to it.productName?.toString().orEmpty() }); tune() }
        override fun onAudioDevicesAdded(d: Array<out AudioDeviceInfo>?) = look()
        override fun onAudioDevicesRemoved(d: Array<out AudioDeviceInfo>?) = look()
    }
    private val watch = object : Runnable {
        override fun run() { handler.removeCallbacks(this); handler.postDelayed(this, deck.tick()) }
    }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this, TapRenderers(this, stage))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        SpectrumTap.lights = Shared.levels(this)?.apply { playing(false, SystemClock.uptimeMillis()); clear() }
        Podcasts.init(this)
        reel = ExoReel(player)
        val net = getSystemService(ConnectivityManager::class.java)
        deck = Deck(reel, SystemClock::elapsedRealtime, { net.activeNetwork != null }) { Desk.say(it) }
        Desk.reel = reel; Desk.deck = deck
        scrobbler = Scrobbler(File(Storage.sdRoot(this), ".scrobbler.log"), getSharedPreferences("skins", MODE_PRIVATE))
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioInputFormatChanged(t: AnalyticsListener.EventTime, f: Format, d: DecoderReuseEvaluation?) {
                val b = listOf(f.averageBitrate, f.bitrate, f.peakBitrate).firstOrNull { it > 0 } ?: 0
                if (b > 0) Live.kbps = b / 1000
            }
            override fun onAudioTrackInitialized(t: AnalyticsListener.EventTime, c: AudioSink.AudioTrackConfig) {
                val frame = 2 * Integer.bitCount(c.channelConfig)       // the sink always plays 16 bit
                if (frame > 0 && c.sampleRate > 0) SpectrumTap.aheadMs = (c.bufferSize * 1000L / (frame * c.sampleRate)).toInt()
            }
            override fun onMetadata(t: AnalyticsListener.EventTime, m: Metadata) {
                for (i in 0 until m.length()) (m.get(i) as? IcyHeaders)?.let { h -> if (h.bitrate > 0 && Live.kbps == 0) Live.kbps = if (h.bitrate >= 1000) h.bitrate / 1000 else h.bitrate }
            }
        })
        player.addListener(object : Player.Listener {
            private var skipped = 0
            /** A song this console can't decode doesn't hold up the queue. Radio and podcasts show their error instead. */
            private fun skipSong() {
                if (player.currentMediaItem?.mediaId?.toLongOrNull() == null) return
                if (++skipped >= player.mediaItemCount || !player.hasNextMediaItem()) { player.pause(); return }
                player.seekToNextMediaItem()
                player.prepare()
            }
            override fun onPlayerError(error: PlaybackException) = skipSong()
            override fun onTracksChanged(tracks: Tracks) {
                if (!tracks.containsType(C.TRACK_TYPE_AUDIO)) return
                if (tracks.isTypeSupported(C.TRACK_TYPE_AUDIO)) skipped = 0 else skipSong()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                SpectrumTap.lights?.playing(isPlaying, SystemClock.uptimeMillis())
                if (!isPlaying) { savePodcast(player, force = true); keep() }
            }
            override fun onPlaybackStateChanged(state: Int) {
                // A finished episode is marked played and leaves Continue Listening.
                if (state == Player.STATE_ENDED) podcastOf(player)?.let { (f, g) -> Podcasts.setPlayed(f, g, true) }
            }
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) { scrobbler.reset(item?.mediaId); keepSoon() }
            override fun onTimelineChanged(t: Timeline, reason: Int) { if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) keepSoon() }
            override fun onShuffleModeEnabledChanged(on: Boolean) = keepSoon()
            override fun onRepeatModeChanged(mode: Int) = keepSoon()
            override fun onPositionDiscontinuity(o: Player.PositionInfo, n: Player.PositionInfo, reason: Int) {
                // Repeat One starts the same song again: that's a new play for the scrobbler.
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION && o.mediaItemIndex == n.mediaItemIndex) scrobbler.reset(player.currentMediaItem?.mediaId)
            }
        })
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(on: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && !deck.live) deck.sleep.songEnded()
            }
            override fun onEvents(p: Player, e: Player.Events) {
                if (e.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_PLAY_WHEN_READY_CHANGED)) tune()
                watch.run()
            }
        })
        skins.registerOnSharedPreferenceChangeListener(tune)
        audio.registerAudioDeviceCallback(outputs, handler)
        watch.run()
        handler.post(object : Runnable {
            override fun run() {
                scrobbler.tick(player)
                savePodcast(player, force = false)
                if (player.isPlaying && SystemClock.elapsedRealtime() - kept >= 30_000) keep()
                handler.postDelayed(this, 1000)
            }
        })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MusicActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(object : MediaSession.Callback {
                // Items from the controller arrive without their URI; it travels in the request metadata.
                override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, items: MutableList<MediaItem>)
                        : ListenableFuture<MutableList<MediaItem>> =
                    Futures.immediateFuture(items.map { it.buildUpon().setUri(it.requestMetadata.mediaUri ?: Uri.parse(it.mediaId)).build() }.toMutableList())
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    private fun podcastOf(p: Player): Pair<String, String>? {
        val id = p.currentMediaItem?.mediaId ?: return null
        if (!id.startsWith(Music.PODCAST)) return null
        val parts = id.removePrefix(Music.PODCAST).split('\n', limit = 2)
        return parts[0] to parts.getOrElse(1) { "" }
    }

    /** Listening progress: every 5 s while playing, and whenever playback pauses. */
    private fun savePodcast(p: Player, force: Boolean) {
        val (f, g) = podcastOf(p) ?: return
        if (p.playbackState == Player.STATE_ENDED) return
        val now = SystemClock.elapsedRealtime()
        if (!force && (!p.isPlaying || now - podcastSaved < 5000)) return
        podcastSaved = now
        Podcasts.setProgress(f, g, (p.currentPosition / 1000).toInt())
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        skins.unregisterOnSharedPreferenceChangeListener(tune)
        audio.unregisterAudioDeviceCallback(outputs)
        Desk.deck = null; Desk.reel = null
        handler.removeCallbacksAndMessages(null)
        session?.run { savePodcast(player, force = true); keep(); player.release(); release() }
        session = null
        SpectrumTap.lights?.playing(false, SystemClock.uptimeMillis())
        SpectrumTap.lights = null
        super.onDestroy()
    }
}

/**
 * The Music Player Scrobbler pak, built in: songs played long enough go to an Audioscrobbler 1.1 log at the card's
 * root (.scrobbler.log), for a PC uploader to send to Last.fm or ListenBrainz. A song counts once half of it (or 4
 * minutes) has actually played; songs under 30 s don't count; the time is when it started. Off unless turned on.
 */
private class Scrobbler(private val log: File, private val prefs: android.content.SharedPreferences) {
    private var mediaId: String? = null
    private var started = 0L
    private var playedMs = 0L
    private var last = SystemClock.elapsedRealtime()
    private var done = false

    fun reset(id: String?) { mediaId = id; started = 0; playedMs = 0; done = false }

    fun tick(p: Player) {
        val now = SystemClock.elapsedRealtime()
        val dt = (now - last).coerceIn(0, 2000); last = now
        val id = p.currentMediaItem?.mediaId
        if (id != mediaId) reset(id)
        if (id?.toLongOrNull() == null || !p.isPlaying) return
        if (started == 0L) started = System.currentTimeMillis() / 1000
        playedMs += dt
        if (done || prefs.getInt("scrobble", 0) == 0) return
        val dur = if (p.duration > 0) p.duration / 1000 else 0
        if (dur in 1..29) return
        val need = if (dur > 0) minOf(dur / 2, 240) else 240
        if (playedMs / 1000 < need) return
        done = true
        val m = p.mediaMetadata
        val artist = m.artist?.toString().orEmpty()
        val title = m.title?.toString().orEmpty()
        if (artist.isBlank() || artist == Library.UNKNOWN_ARTIST || title.isBlank() || started < 1577836800L) return
        fun f(s: Any?) = s?.toString().orEmpty().replace('\t', ' ').replace('\n', ' ')
        val line = "${f(artist)}\t${f(m.albumTitle)}\t${f(title)}\t${m.trackNumber?.takeIf { it > 0 } ?: ""}\t${if (dur > 0) dur else ""}\tL\t$started\t\n"
        try {
            val fresh = !log.exists() || log.length() == 0L
            log.parentFile?.mkdirs()
            log.appendText((if (fresh) "#AUDIOSCROBBLER/1.1\n#TZ/UTC\n#CLIENT/NX Extras Music Player Scrobbler\n" else "") + line)
        } catch (e: Exception) {}
    }
}
