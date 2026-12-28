package com.nxextras.core

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * A libcurl-like GET for the paks' fetch_url: follows up to 10 redirects (http <-> https too, which
 * HttpURLConnection won't do by itself), 10 s to connect, 30 s to read, and like curl it succeeds on any HTTP status
 * as long as a response came back. Throws on a network error, and when more than [most] bytes come.
 */
object Net {
    class Response(val code: Int, val body: ByteArray) { val text get() = body.toString(Charsets.UTF_8) }

    fun get(url: String, userAgent: String, most: Int = Int.MAX_VALUE): Response {
        var u = URL(url)
        repeat(11) {
            val c = u.openConnection() as HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 30000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", userAgent)
            try {
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: return Response(code, ByteArray(0))
                    u = URL(u, loc)
                    return@repeat
                }
                val s = if (code >= 400) c.errorStream else c.inputStream
                return Response(code, s?.use { read(it, most) } ?: ByteArray(0))
            } finally { c.disconnect() }
        }
        throw IOException("too many redirects")
    }

    private fun read(s: InputStream, most: Int): ByteArray {
        val out = ByteArrayOutputStream(); val b = ByteArray(16384)
        while (true) {
            val n = s.read(b); if (n < 0) return out.toByteArray()
            out.write(b, 0, n); if (out.size() > most) throw IOException("more than $most bytes")
        }
    }
}
