package com.nxextras.music.boombrick

import java.util.Locale
import kotlin.math.max

/* Times, counts and sizes, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/screens/tracks.go and storage.go. */

/** Minutes and seconds, never hours: 72:05. */
fun clock(ms: Long): String { val s = max(ms, 0) / 1000; return "${s / 60}:${(s % 60).toString().padStart(2, '0')}" }

/** 46 min, or 2 h 5 min. Nothing when the length isn't known. */
fun span(ms: Long): String { val m = max(ms / 60_000, 1); return if (ms <= 0) "" else if (m < 60) "$m min" else "${m / 60} h ${m % 60} min" }

fun songsAndTime(n: Int, ms: Long): String = listOf(many(n, "song"), span(ms)).filter { it.isNotEmpty() }.joinToString(" · ")

fun count(n: Int): String = "%,d".format(Locale.US, n)
fun many(n: Int, word: String): String = count(n) + " " + word + if (n == 1) "" else "s"

fun size(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(Locale.US, bytes / 1073741824.0)
    bytes >= 1L shl 20 -> "%.1f MB".format(Locale.US, bytes / 1048576.0)
    else -> "${(bytes + 1023) / 1024} KB"
}
