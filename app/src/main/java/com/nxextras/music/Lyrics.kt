package com.nxextras.music

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Synced lyrics as NX Redux fetches them: LRCLIB by artist, title and length, cached on the device. */
object Lyrics {
    data class Line(val ms: Long, val text: String)

    fun parse(lrc: String): List<Line> {
        val re = Regex("""\[(\d+):(\d+)(?:[.:](\d+))?]""")
        val out = ArrayList<Line>()
        for (raw in lrc.lines()) {
            val tags = re.findAll(raw).toList()
            if (tags.isEmpty()) continue
            val text = raw.substring(tags.last().range.last + 1).trim()
            for (t in tags) {
                val (m, s, f) = t.destructured
                val frac = if (f.isEmpty()) 0L else (f.padEnd(3, '0').take(3)).toLong()
                out += Line(m.toLong() * 60000 + s.toLong() * 1000 + frac, text)
            }
        }
        return out.sortedBy { it.ms }
    }

    /** Blocking: call off the main thread. */
    fun load(ctx: Context, t: Track): List<Line> {
        val dir = File(ctx.cacheDir, "lyrics").apply { mkdirs() }
        val cache = File(dir, "${t.id}.lrc")
        if (cache.exists()) return parse(cache.readText())
        return try {
            val q = "artist_name=" + enc(t.artist) + "&track_name=" + enc(t.title) +
 "&duration=" + (t.durationMs / 1000)
            val c = URL("https://lrclib.net/api/get?$q").openConnection() as HttpURLConnection
            c.connectTimeout = 6000; c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "NX-Extras/1.0 (Music; Android)")
            if (c.responseCode != 200) return emptyList<Line>().also { cache.writeText("") }
            val body = c.inputStream.bufferedReader().readText()
            val lrc = JSONObject(body).optString("syncedLyrics", "")
            cache.writeText(lrc)
            parse(lrc)
        } catch (e: Exception) { emptyList() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
