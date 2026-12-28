package com.nxextras.music

import java.util.Locale

/** A file in the card's Podcasts folder. */
class PodFile(val folder: String, val name: String, val bytes: Long, val at: Long)

/** A finished download: something to play, or to delete. */
class SavedEpisode(val feed: Podcasts.Feed, val ep: Podcasts.Episode, val file: PodFile)

/** What the files in the Podcasts folder are. Their names are all there is to go by, so this is where they're made too. */
object PodcastFiles {
    private const val END = ".mp3"
    private const val GONE = "card:"

    /** podcast.c sanitize_for_filename. */
    fun safe(s: String): String {
        val bad = "/\\:*?\"<>|'`$!&;(){}[]#~"
        val out = s.map { if (it in bad) '_' else it }.joinToString("").take(200)
        return if (out.isEmpty() || out == "." || out == "..") "_" else out
    }

    fun folderOf(feed: Podcasts.Feed) = safe(feed.title)
    fun nameOf(ep: Podcasts.Episode) = safe(ep.title) + END

    /**
     * Every finished download, the newest first. A file whose episode has dropped out of the feed, or whose podcast is
     * gone or has a new name, goes by the name it has on the card.
     */
    fun list(files: List<PodFile>, subs: List<Podcasts.Feed>, episodes: (Podcasts.Feed) -> List<Podcasts.Episode>): List<SavedEpisode> {
        // A Mac leaves a "._name" next to every file it puts on a card.
        val whole = files.filter { it.folder.isNotEmpty() && it.name.endsWith(END) && !it.name.startsWith("._") && it.bytes > 0 }
        return whole.groupBy { it.folder }.flatMap { (folder, inside) ->
            val sub = subs.firstOrNull { same(folderOf(it), folder) }
            val feed = sub ?: Podcasts.Feed(GONE + folder, "", folder, "", "", "", "", inside.size, 0)
            val known = HashMap<String, Podcasts.Episode>()
            if (sub != null) for (e in episodes(sub)) known.putIfAbsent(nameOf(e), e)
            inside.map { SavedEpisode(feed, known[it.name] ?: Podcasts.Episode("file:" + it.name, it.name.removeSuffix(END), "", "", 0, 0, false), it) }
        }.sortedByDescending { it.file.at }
    }

    /** Cards drop the dots and spaces at the end of a folder's name, and capitals are all the same to them. */
    private fun same(a: String, b: String) = a.trimEnd('.', ' ').equals(b.trimEnd('.', ' '), ignoreCase = true)

    /** Whether this podcast is only a folder on the card, without a subscription. */
    fun orphan(feedId: String) = feedId.startsWith(GONE)

    /** Where [key] is among [keys] now, or, once it's gone, the row that took its place. */
    fun row(keys: List<String>, key: String?, sel: Int): Int = keys.indexOf(key).let { if (it >= 0) it else sel.coerceIn(0, maxOf(0, keys.size - 1)) }

    /** A row's second line: the podcast, how far you got and how much room it takes. */
    fun line(show: String, progress: Int, duration: Int, bytes: Long): String {
        val time = when {
            progress > 0 && duration > 0 -> "${hms(progress)}/${hms(duration)}"
            progress > 0 -> "from ${hms(progress)}"
            duration > 0 -> hms(duration)
            else -> null
        }
        return listOfNotNull(show, time, size(bytes)).joinToString(" | ")
    }

    fun hms(sec: Int) = if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%02d:%02d".format(sec / 60, sec % 60)

    fun size(bytes: Long): String {
        val mb = bytes / 1048576.0
        return when {
            mb >= 1000 -> "%.1f GB".format(Locale.US, mb / 1024)
            mb >= 10 -> "%.0f MB".format(Locale.US, mb)
            mb >= 1 -> "%.1f MB".format(Locale.US, mb)
            else -> "%.0f KB".format(Locale.US, bytes / 1024.0)
        }
    }
}
