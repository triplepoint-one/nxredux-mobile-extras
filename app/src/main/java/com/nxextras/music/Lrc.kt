package com.nxextras.music

/* Lyrics and their times, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/lyrics/lrc.go. */

/** A song's lyrics. [synced] when the lines have times. */
class Lrc(val lines: List<Line>, val synced: Boolean) {
    /** A part of a line with a start of its own. One without text ends the word before it. */
    data class Word(val start: Long, val text: String)
    data class Line(val start: Long, val text: String, val words: List<Word>? = null)

    /**
     * The line being sung at [ms], -1 before the first one, and how much of it has been sung, from 0 to 1: by its words
     * where they have times, otherwise evenly until the next line starts, over ten seconds at most.
     */
    fun at(ms: Long): Pair<Int, Double> {
        if (!synced) return -1 to 0.0
        val i = lines.indexOfLast { it.start <= ms }
        if (i < 0) return -1 to 0.0
        val l = lines[i]
        val end = if (i < lines.lastIndex) minOf(lines[i + 1].start, l.start + 10_000) else l.start + 5_000
        return i to when {
            !l.words.isNullOrEmpty() -> sung(l.words, ms, end)
            end <= l.start -> 1.0
            else -> ((ms - l.start).toDouble() / (end - l.start)).coerceAtMost(1.0)
        }
    }

    private fun sung(words: List<Word>, ms: Long, end: Long): Double {
        val total = words.sumOf { it.text.length }
        if (total == 0) return 1.0
        var done = 0.0
        for ((k, w) in words.withIndex()) {
            if (ms < w.start) break
            val stop = if (k < words.lastIndex) words[k + 1].start else end
            if (ms >= stop || stop <= w.start) { done += w.text.length; continue }
            done += w.text.length * (ms - w.start).toDouble() / (stop - w.start)
            break
        }
        return done / total
    }

    companion object {
        private val STAMP = Regex("""^\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
        private val TAG = Regex("""^\[([a-zA-Z#]+):(.*)]$""")
        private val WORD = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")

        /**
         * Reads an LRC file or plain text. A line starts with its time, several times repeat it, `[offset:ms]` moves all
         * of them (a positive one shows them sooner), `<mm:ss.xx>` times single words, and other tags are skipped.
         * Without times, or with the same time on every line, it's plain text.
         */
        fun parse(text: String): Lrc {
            var timed = ArrayList<Line>()
            var plain = ArrayList<String>()
            var offset = 0L
            for (raw in text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
                var s = raw.trim()
                val at = ArrayList<Long>()
                while (true) { val m = STAMP.find(s) ?: break; at += clock(m); s = s.substring(m.value.length) }
                if (at.isEmpty()) {
                    val tag = TAG.find(s)
                    if (tag == null) plain += s
                    else if (tag.groupValues[1].equals("offset", true)) tag.groupValues[2].trim().removePrefix("+").toLongOrNull()?.let { offset = it }
                    continue
                }
                val (words, line) = words(s.trim(), at[0])
                // Times inside a line that repeats only fit one of the repeats.
                for (t in at) timed += Line(t, line, words.takeIf { at.size == 1 })
            }
            if (timed.size > 1 && timed.all { it.start == timed[0].start }) {
                plain = timed.mapTo(ArrayList()) { it.text }
                timed = ArrayList()
            }
            if (timed.isEmpty()) return Lrc(plain.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }.map { Line(0, it) }, false)
            fun Long.moved() = (this - offset).coerceAtLeast(0)
            return Lrc(timed.map { l -> l.copy(start = l.start.moved(), words = l.words?.map { it.copy(start = it.start.moved()) }) }.sortedBy { it.start }, true)
        }

        private fun clock(m: MatchResult): Long {
            val (min, s, f) = m.destructured
            return min.toLong() * 60_000 + s.toLong() * 1000 + if (f.isEmpty()) 0 else f.padEnd(3, '0').toLong()
        }

        /** Takes the word times out of a line: the words in their order, and the text without the marks. */
        private fun words(s: String, start: Long): Pair<List<Word>?, String> {
            val marks = WORD.findAll(s).toList()
            if (marks.isEmpty()) return null to s
            val out = ArrayList<Word>()
            s.substring(0, marks[0].range.first).let { if (it.isNotEmpty()) out += Word(start, it) }
            for ((i, m) in marks.withIndex()) out += Word(clock(m), s.substring(m.range.last + 1, marks.getOrNull(i + 1)?.range?.first ?: s.length))
            out.sortBy { it.start }
            out[0] = out[0].let { it.copy(text = it.text.trimStart()) }
            val last = out.indexOfLast { it.text.isNotBlank() }
            if (last >= 0) { out[last] = out[last].let { it.copy(text = it.text.trimEnd()) }; for (i in last + 1..out.lastIndex) out[i] = out[i].copy(text = "") }
            return out to out.joinToString("") { it.text }.trim()
        }
    }
}
