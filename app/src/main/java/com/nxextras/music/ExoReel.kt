package com.nxextras.music

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder

private const val ADDED = "added"
/** The same song as one that was put in between, see [Reel.added]. */
fun MediaItem.added(): MediaItem = buildUpon().setTag(ADDED).build()

/** ExoPlayer as the [Deck] sees it. To be used on the player's thread, like the player itself. */
@OptIn(UnstableApi::class)
class ExoReel(private val p: ExoPlayer) : Reel<MediaItem> {
    /** A station's stream has ended and the player has stopped there, as [holdAtEnd] asked. The listener didn't. */
    private var broke = false

    init {
        p.addListener(object : Player.Listener {
            override fun onTimelineChanged(t: Timeline, reason: Int) { if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) version++ }
            override fun onShuffleModeEnabledChanged(on: Boolean) { version++ }
            override fun onPlayWhenReadyChanged(on: Boolean, reason: Int) {
                broke = !on && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && live(at)
            }
        })
    }

    override var version = 0; private set
    override val count get() = p.mediaItemCount
    override val at get() = p.currentMediaItemIndex
    override val ms get() = p.currentPosition.coerceAtLeast(0)
    override val length get() = p.duration.coerceAtLeast(0)
    override val on get() = p.playWhenReady || broke
    override val ended get() = p.playbackState == Player.STATE_ENDED
    override val flows get() = p.isPlaying
    override val down get() = broke || ended || p.playerError != null
    override val shuffled get() = p.shuffleModeEnabled
    override val order: IntArray get() {
        val t = p.currentTimeline
        if (!p.shuffleModeEnabled || t.isEmpty) return IntArray(count) { it }
        var i = t.getFirstWindowIndex(true)
        return IntArray(t.windowCount) { val now = i; i = t.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true); now }
    }
    override var repeat: Repeat
        get() = when (p.repeatMode) { Player.REPEAT_MODE_ONE -> Repeat.ONE; Player.REPEAT_MODE_ALL -> Repeat.ALL; else -> Repeat.OFF }
        set(r) { p.repeatMode = when (r) { Repeat.ONE -> Player.REPEAT_MODE_ONE; Repeat.ALL -> Player.REPEAT_MODE_ALL; Repeat.OFF -> Player.REPEAT_MODE_OFF } }

    fun item(i: Int): MediaItem = p.getMediaItemAt(i)
    /** What a station says it plays, as it was sent. */
    val says: String get() = p.mediaMetadata.title?.toString().orEmpty()
    /** The sample rate of what's being decoded, or 0. */
    val rate: Int get() = p.audioFormat?.sampleRate?.coerceAtLeast(0) ?: 0

    override fun id(i: Int) = p.getMediaItemAt(i).mediaId.toLongOrNull() ?: 0
    override fun album(i: Int): AlbumKey = p.getMediaItemAt(i).mediaMetadata.let { AlbumKey((it.albumArtist ?: it.artist)?.toString().orEmpty(), it.albumTitle?.toString().orEmpty()) }
    override fun live(i: Int) = i in 0 until count && p.getMediaItemAt(i).mediaId.startsWith(Music.RADIO)
    override fun name(i: Int) = p.getMediaItemAt(i).mediaMetadata.let { it.station ?: it.title }?.toString().orEmpty()

    override fun put(items: List<MediaItem>, start: Int, ms: Long) { broke = false; p.setPlaybackSpeed(1f); p.setMediaItems(items, start, ms); p.prepare() }
    override fun added(i: Int) = p.getMediaItemAt(i).localConfiguration?.tag == ADDED
    override fun add(place: Int, items: List<MediaItem>) = p.addMediaItems(place, items.map { it.added() })
    override fun remove(i: Int) = p.removeMediaItem(i)
    override fun move(from: Int, to: Int) = p.moveMediaItem(from, to)
    override fun order(o: IntArray?) {
        if (o != null) p.setShuffleOrder(DefaultShuffleOrder(o, System.nanoTime()))
        p.shuffleModeEnabled = o != null
    }
    override fun go(i: Int, ms: Long, load: Boolean) {
        broke = false
        if (!load || live(i)) p.stop()      // a stream is opened anew, there's nothing in it to go back to
        p.seekTo(i, if (live(i)) C.TIME_UNSET else ms)
        if (load && p.playbackState == Player.STATE_IDLE) p.prepare()
    }
    override fun play() { broke = false; if (p.playbackState == Player.STATE_IDLE) p.prepare(); p.play() }
    override fun pause() { broke = false; p.pause() }
    override fun close() { pause(); p.stop() }
    override fun volume(v: Float) { p.volume = v }
    override fun holdAtEnd(on: Boolean) { if (p.pauseAtEndOfMediaItems != on) p.pauseAtEndOfMediaItems = on }
}
