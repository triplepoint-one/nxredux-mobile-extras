package com.nxextras.music

/* Albums, artists and genres, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/library/library.go and index.go. */

/**
 * The library sorted the way Boombrick does: several discs make one album, an album without an album artist is held
 * together by its folder, and files without tags take their names from the folders (Artist/Album/01 Title). Its songs are
 * copies with those names filled in, so find them by their id.
 */
class Shelf(tracks: List<Track>) {
    class Album(val artist: String, val title: String, val songs: List<Track>) {
        val year = songs.maxOf { it.year }
        val ms = songs.sumOf { it.durationMs }
        internal val added = songs.maxOf { it.added }
        internal val changed = songs.maxOf { it.changed }
        val key get() = AlbumKey(artist, title)
    }
    class Artist(val name: String, val albums: List<Album>) { val count = albums.sumOf { it.songs.size }; val songs get() = albums.flatMap { it.songs } }
    class Genre(val name: String, val songs: List<Track>) { val artists = songs.distinctBy { it.artist }.size; val ms = songs.sumOf { it.durationMs } }

    /** The latest first. */
    val recent: List<Album> = group(tracks.map(::named))
    /** By title; an artist's by year; songs by title; genres by name. */
    val albums: List<Album> = recent.sortedWith(compareBy(NATURAL, Album::title).thenBy(NATURAL, Album::artist))
    val artists: List<Artist> = recent.groupBy { it.artist }.map { (name, l) -> Artist(name, l.sortedWith(compareBy(Album::year).thenBy(NATURAL, Album::title))) }.sortedWith(compareBy(NATURAL, Artist::name))
    val songs: List<Track> = recent.flatMap { it.songs }.sortedWith(compareBy(NATURAL, Track::title).thenBy(NATURAL, Track::artist))
    val genres: List<Genre> = genres(artists)

    private val byKey = recent.associateBy { it.key }
    private val byId = HashMap<Long, Track>().also { m -> recent.forEach { a -> a.songs.forEach { m[it.id] = it } } }
    fun album(artist: String, title: String): Album? = byKey[AlbumKey(artist, title)]
    fun song(id: Long): Track? = byId[id]
    fun albumOf(id: Long): Album? = byId[id]?.let { album(it.albumArtist, it.album) }

    companion object {
        const val VARIOUS = "Various Artists"
        const val UNKNOWN_ALBUM = "Unknown Album"

        // A disc is "CD", "Disc" or "Disk" and its number: "Disc 2", "CD.2", "disk_3", "[Disc 1]". Japanese names use wide spaces and brackets.
        private const val SP = """[\s\p{Zs}]"""
        private const val OPEN = """[\[(（［【]"""
        private const val CLOSE = """[\])）］】]"""
        private const val DASH = """[-–—_:,：]"""
        private const val WORD = """(?:cd|disc|disk)"""
        private const val NUM = """[\s\p{Zs}._-]*(\d{1,3})"""
        /** A disc's folder. "CD 1 Classics" and "Disc 2.0 Remixes" are albums, and so is "CD 01 - Abbey Road". */
        private val DISC_FOLDER = Regex("""^$OPEN?$SP*(?:$WORD$NUM(?:$SP*$|$SP*$CLOSE|$SP+of$SP*\d|$SP*$OPEN)|(?:disc|disk)$NUM$SP*$DASH)""", RegexOption.IGNORE_CASE)
        /** An album's name that ends with its disc: "Copper Season (Disc 1)", "Copper Season [CD2]", "Copper Season - Disc 2". */
        private val ALBUM_DISC = Regex("""^(.*?\S)(?:$SP*$DASH?$SP*$OPEN$SP*$WORD$NUM(?:$SP+of$SP*\d+)?$SP*$CLOSE|(?:$SP*$DASH$SP*|$SP+)$WORD$NUM(?:$SP+of$SP*\d+)?)$SP*$""", RegexOption.IGNORE_CASE)
        private fun MatchResult.number(from: Int) = groupValues.drop(from).firstOrNull { it.isNotEmpty() }?.toInt() ?: 0
        private fun String.bare() = trim { it.isWhitespace() || it == '\u00a0' || it == '\u3000' }

        /** An album's name without the disc it ends with, and that disc, or 0. */
        fun splitDisc(album: String): Pair<String, Int> {
            val m = ALBUM_DISC.find(album) ?: return album to 0
            val n = m.number(2)
            return if (n > 0) m.groupValues[1].bare() to n else album to 0
        }

        /** The folder an album's files are in, which isn't the one of a disc inside it. */
        fun albumDir(path: String): String {
            val dir = path.substringBeforeLast('/')
            return if (DISC_FOLDER.containsMatchIn(dir.substringAfterLast('/'))) dir.substringBeforeLast('/') else dir
        }
        /** The same for telling albums apart: "Copper Season (Disc 1)" and "(Disc 2)" side by side are one. */
        private fun groupDir(path: String): String = albumDir(path).let { it.substringBeforeLast('/', "") + "/" + splitDisc(it.substringAfterLast('/')).first }

        /** A path from the Music folder on, or from the top of the card when the file is somewhere else. */
        fun inMusic(path: String): String {
            val i = path.indexOf("/Music/", ignoreCase = true)
            return if (i >= 0) path.substring(i + 7) else path.replace(Regex("^/storage/(?:emulated/\\d+|[^/]+)/"), "")
        }

        /** A track with its names filled in from the folders where the file has no tags, and its disc from wherever it says so best. */
        private fun named(t: Track): Track {
            val dirs = inMusic(t.path).split('/').dropLast(1).toMutableList()
            var folderDisc = 0
            dirs.lastOrNull()?.let { DISC_FOLDER.find(it) }?.let { folderDisc = it.number(1); dirs.removeAt(dirs.lastIndex) }
            var album = dirs.lastOrNull() ?: UNKNOWN_ALBUM
            val stem = t.path.substringAfterLast('/').substringBeforeLast('.')
            // Android puts the folder's name where the album tag is missing, and the file's name where the title is.
            val tagged = t.album.isNotBlank() && t.album != t.path.substringBeforeLast('/').substringAfterLast('/')
            val (name, disc) = splitDisc(if (tagged) t.album else album)
            album = name
            if (folderDisc == 0 && dirs.isNotEmpty()) folderDisc = splitDisc(dirs.last()).second
            if (folderDisc == 0) folderDisc = disc
            val (nameDisc, number, title) = splitNumber(stem)
            val untitled = t.title == stem
            return t.copy(
                title = if (untitled) title else t.title,
                artist = if (t.artist != Library.UNKNOWN_ARTIST) t.artist else if (dirs.size >= 2) dirs[dirs.size - 2] else Library.UNKNOWN_ARTIST,
                album = album, trackNo = if (t.trackNo > 0) t.trackNo else number,
                discNo = if (folderDisc > 0) folderDisc else if (t.discNo > 0) t.discNo else nameDisc)
        }

        /** "07 Title", "07 - Title" and "1-07 Title" give the disc, the number and "Title". A name that is only a number stays as it is. */
        private fun splitNumber(name: String): Triple<Int, Int, String> {
            val m = Regex("""^(\d{1,3})(?:-(\d{1,3}))?(?!\d)[ .\-_]+(.+)$""").find(name) ?: return Triple(0, 0, name)
            val (a, b, rest) = m.destructured
            return if (b.isEmpty()) Triple(0, a.toInt(), rest) else Triple(a.toInt(), b.toInt(), rest)
        }

        private fun group(tracks: List<Track>): List<Album> {
            data class Key(val artist: String, val dir: String, val album: String)
            val inOrder = compareBy(Track::discNo).thenBy(Track::trackNo).thenBy(Track::title)
            return tracks.sortedWith(inOrder)
                .groupBy { Key(it.albumArtist, if (it.albumArtist.isEmpty()) groupDir(it.path) else "", it.album) }
                // Without an album artist it's the artist all its songs share. Two groups with the same name and artist are one album.
                .map { (k, l) -> k.artist.ifEmpty { l[0].artist.takeIf { a -> l.all { it.artist == a } } ?: VARIOUS } to l }
                .groupBy({ (artist, l) -> AlbumKey(artist, l[0].album) }, { it.second })
                .map { (k, l) -> Album(k.artist, k.album, l.flatten().sortedWith(inOrder).map { it.copy(albumArtist = k.artist) }) }
                .sortedWith(compareByDescending(Album::added).thenByDescending(Album::changed))
        }

        /** Tagged genres; a file can have several, and "rock" and "Rock" are one. */
        private fun genres(artists: List<Artist>): List<Genre> {
            val by = LinkedHashMap<String, Pair<String, ArrayList<Track>>>()
            for (t in artists.flatMap { it.songs }) t.genre.split(';', '\u0000').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
                .forEach { by.getOrPut(it.lowercase()) { it to ArrayList() }.second += t }
            return by.values.map { (name, l) -> Genre(name, l) }.sortedWith(compareBy(NATURAL, Genre::name))
        }

        /** As people read names: big and small letters are the same, and "Track 2" comes before "Track 10". */
        val NATURAL = Comparator<String> { a, b ->
            var i = 0; var j = 0
            while (i < a.length && j < b.length) {
                if (a[i] in '0'..'9' && b[j] in '0'..'9') {
                    val x = a.drop(i).takeWhile { it in '0'..'9' }; val y = b.drop(j).takeWhile { it in '0'..'9' }
                    val p = x.trimStart('0'); val q = y.trimStart('0')
                    val c = if (p.length != q.length) p.length - q.length else p.compareTo(q)
                    if (c != 0) return@Comparator c
                    i += x.length; j += y.length
                } else {
                    val c = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
                    if (c != 0) return@Comparator c
                    i++; j++
                }
            }
            (a.length - i) - (b.length - j)
        }
    }
}
