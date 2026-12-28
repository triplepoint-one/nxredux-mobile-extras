package com.nxextras.music

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File

/** One audio file as MediaStore knows it, plus what the players show (format, bitrate). */
data class Track(
    val id: Long,
    val path: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val albumArtist: String,
    val trackNo: Int,
    val discNo: Int,
    val year: Int,
    val durationMs: Long,
    val sizeBytes: Long,
    val mime: String,
    val bitrate: Int,          // bits per second; 0 if unknown
    val genre: String = "",    // as tagged: one, or several with ";" between them
    val added: Long = 0,       // when Android first saw the file, in seconds
    val changed: Long = 0,     // when the file was last written, in seconds
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), id)
    val file: String get() = path.substringAfterLast('/')
    val dir: String get() = path.substringBeforeLast('/', "")
    val ext: String get() = file.substringAfterLast('.', "").lowercase()

    /** NX Redux's format badge words (ui_utils.c get_format_name), extended with the formats Android also plays. */
    val format: String get() = when (ext) {
        "mp3" -> "MP3"; "flac" -> "FLAC"; "ogg", "oga" -> "OGG"; "wav" -> "WAV"; "opus" -> "OPUS"
        "m4a", "m4b", "mp4" -> if (mime.contains("alac")) "ALAC" else "M4A"
        "aac" -> "AAC"; "mod", "xm", "s3m", "it" -> "MOD"; "aif", "aiff" -> "AIFF"; "wma" -> "WMA"; "ape" -> "APE"
        "dsf", "dff" -> "DSD"; "wv" -> "WV"
        else -> ext.uppercase().ifEmpty { "---" }
    }

    /** kbps: MediaStore's figure, or the file's average from its size and length. */
    val kbps: Int get() = when {
        bitrate > 0 -> bitrate / 1000
        durationMs > 0 && sizeBytes > 0 -> (sizeBytes * 8 / durationMs).toInt()
        else -> 0
    }
}

class Folder(val path: String, val name: String) {
    val folders = ArrayList<Folder>()
    val tracks = ArrayList<Track>()
    fun allTracks(): List<Track> = tracks + folders.flatMap { it.allTracks() }
    fun count(): Int = tracks.size + folders.sumOf { it.count() }
}

data class Album(val id: Long, val title: String, val artist: String, val year: Int, val tracks: List<Track>)
data class Artist(val name: String, val albums: List<Album>, val tracks: List<Track>)

class Library(val tracks: List<Track>) {
    val byId = tracks.associateBy { it.id }
    val root: Folder = buildTree(tracks)
    val albums: List<Album> = tracks.groupBy { it.albumId }.map { (id, t) ->
        val s = t.sortedWith(compareBy({ it.discNo }, { it.trackNo }, { it.file.lowercase() }))
        Album(id, s.first().album.ifBlank { s.first().dir.substringAfterLast('/') },
            s.first().albumArtist.ifBlank { s.first().artist }, s.maxOf { it.year }, s)
    }.sortedBy { it.title.lowercase() }
    val artists: List<Artist> = tracks.groupBy { (it.albumArtist.ifBlank { it.artist }).ifBlank { UNKNOWN_ARTIST } }
        .map { (name, t) -> Artist(name, albums.filter { a -> t.any { it.albumId == a.id } }, t.sortedBy { it.title.lowercase() }) }
        .sortedBy { it.name.lowercase() }
    val songs: List<Track> = tracks.sortedBy { it.title.lowercase() }

    companion object {
        const val UNKNOWN_ARTIST = "Unknown Artist"
        /** What a tag says. Some taggers leave blanks around it, which sort and line up badly. */
        internal fun said(tag: String?): String = tag.orEmpty().trim().takeIf { it != "<unknown>" }.orEmpty()
        /** What the player can open. AIFF, WMA, WavPack and APE stay off the lists, because Media3 can't read them. */
        private val AUDIO_EXT = setOf("mp3", "flac", "ogg", "oga", "opus", "wav", "m4a", "m4b", "aac", "mp4")

        /** The folders a full rescan walks: Music on the SD card and on the internal storage. */
        private fun musicDirs(ctx: Context): List<File> = listOf(
            File(com.nxextras.core.Storage.sdRoot(ctx), "Music"),
            File(android.os.Environment.getExternalStorageDirectory(), "Music"),
        ).distinctBy { it.absolutePath }.filter { it.isDirectory }

        /**
         * Rescan, as NX's: walks the Music folders and has Android's media index pick up files it has not seen yet
         * (copied on with a card reader while the card was in the device) and drop files that are gone. Blocking;
         * call it off the main thread. [known] is the current library.
         */
        fun indexFolders(ctx: Context, known: Library?) {
            val have = known?.tracks?.mapTo(HashSet()) { it.path } ?: HashSet()
            val paths = ArrayList<String>()
            for (dir in musicDirs(ctx)) dir.walkTopDown().onEnter { !it.name.startsWith(".") }
                .filter { it.isFile && it.extension.lowercase() in AUDIO_EXT && it.absolutePath !in have }
                .forEach { paths += it.absolutePath }
            known?.tracks?.forEach { if (!File(it.path).exists()) paths += it.path }
            if (paths.isEmpty()) return
            val done = java.util.concurrent.CountDownLatch(paths.size)
            android.media.MediaScannerConnection.scanFile(ctx, paths.toTypedArray(), null) { _, _ -> done.countDown() }
            done.await(60, java.util.concurrent.TimeUnit.SECONDS)
        }

        fun scan(ctx: Context): Library {
            val out = ArrayList<Track>()
            val cols = arrayOf(
                MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.ALBUM_ARTIST, MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.YEAR,
                MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.BITRATE, MediaStore.Audio.Media.DISC_NUMBER, MediaStore.Audio.Media.GENRE,
                MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DATE_MODIFIED,
            )
            val uri = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            // Downloaded podcast episodes live in the card's Podcasts folder and only show under Podcasts, as in NX.
            val podcasts = java.io.File(com.nxextras.core.Storage.sdRoot(ctx), "Podcasts").absolutePath + "/"
            ctx.contentResolver.query(uri, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val path = c.getString(1) ?: continue
                    if (path.substringAfterLast('.').lowercase() !in AUDIO_EXT) continue
                    if (path.startsWith(podcasts)) continue
                    val id = c.getLong(0)
                    val rawTrack = c.getInt(7)
                    out += Track(
                        id = id, path = path,
                        title = said(c.getString(2)).ifEmpty { File(path).nameWithoutExtension },
                        artist = said(c.getString(3)).ifEmpty { UNKNOWN_ARTIST },
                        album = said(c.getString(4)), albumId = c.getLong(5), albumArtist = said(c.getString(6)),
                        trackNo = if (rawTrack >= 1000) rawTrack % 1000 else rawTrack, year = c.getInt(8),
                        durationMs = c.getLong(9), sizeBytes = c.getLong(10), mime = c.getString(11) ?: "",
                        bitrate = c.getInt(12),
                        discNo = c.getString(13)?.substringBefore('/')?.toIntOrNull() ?: (if (rawTrack >= 1000) rawTrack / 1000 else 0),
                        genre = c.getString(14) ?: "", added = c.getLong(15), changed = c.getLong(16),
                    )
                }
            }
            return Library(out)
        }

        /** Folders as on the card. The root is the deepest folder that holds everything ("Music"), as NX's Files page. */
        private fun buildTree(tracks: List<Track>): Folder {
            if (tracks.isEmpty()) return Folder("/", "Files")
            var prefix = tracks.first().dir
            for (t in tracks) while (!(t.dir == prefix || t.dir.startsWith("$prefix/"))) prefix = prefix.substringBeforeLast('/', "")
            val root = Folder(prefix, prefix.substringAfterLast('/').ifEmpty { "Files" })
            val map = HashMap<String, Folder>().apply { put(prefix, root) }
            fun folder(path: String): Folder = map.getOrPut(path) {
                val parent = folder(path.substringBeforeLast('/'))
                Folder(path, path.substringAfterLast('/')).also { parent.folders += it }
            }
            for (t in tracks) folder(t.dir).tracks += t
            fun sort(f: Folder) {
                f.folders.sortBy { it.name.lowercase() }
                f.tracks.sortWith(compareBy({ it.discNo }, { it.file.lowercase() }))
                f.folders.forEach(::sort)
            }
            sort(root)
            return root
        }
    }
}
