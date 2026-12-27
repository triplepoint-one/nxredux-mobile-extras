package com.nxextras.feeds

/*
 * NextFeed's RSS 2.0 / Atom reader (MIT, Eric Reinsmidt), ported string-for-string: the same tag search, entity
 * table, tag stripping, date formats, hero-image rules and field size limits, so a feed reads the same as on the Brick.
 */

class Article(
    var title: String = "", var link: String = "", var description: String = "",
    var pubDate: String = "", var domain: String = "", var imageUrl: String = "",
)

object FeedParser {
    const val MAX_ARTICLES = 32
    private const val MAX_TITLE = 512
    private const val MAX_URL = 512
    private const val MAX_DESC = 4096
    private const val MAX_DATE = 64
    private const val MAX_DOMAIN = 128
    private const val MAX_IMAGE_URL = 1024
    private const val MIN_USEFUL_DESC = 50

    /** strncpy into a char[size]: at most size-1 bytes of UTF-8 (cut on a character boundary). */
    fun cap(s: String, size: Int): String {
        val max = size - 1
        if (s.length <= max / 4) return s
        val b = s.toByteArray(Charsets.UTF_8)
        if (b.size <= max) return s
        var n = max
        while (n > 0 && (b[n].toInt() and 0xC0) == 0x80) n--
        return String(b, 0, n, Charsets.UTF_8)
    }

    fun trim(s: String) = s.trim { it == ' ' || it == '\t' || it == '\r' || it == '\n' }

    private val NAMED = listOf(
        "&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'",
        "&ldquo;" to "\"", "&rdquo;" to "\"", "&lsquo;" to "'", "&rsquo;" to "'", "&mdash;" to "--", "&ndash;" to "-",
        "&hellip;" to "...", "&nbsp;" to " ", "&copy;" to "(c)", "&reg;" to "(R)", "&trade;" to "TM")

    fun decodeEntities(s: String): String {
        if (s.indexOf('&') < 0) return s
        val out = StringBuilder(s.length)
        var r = 0
        while (r < s.length) {
            if (s[r] != '&') { out.append(s[r]); r++; continue }
            val named = NAMED.firstOrNull { s.startsWith(it.first, r) }
            if (named != null) { out.append(named.second); r += named.first.length; continue }
            if (r + 1 < s.length && s[r + 1] == '#') {
                val hex = r + 2 < s.length && (s[r + 2] == 'x' || s[r + 2] == 'X')
                var p = if (hex) r + 3 else r + 2
                val start = p
                while (p < s.length && (if (hex) s[p].isLetterOrDigit() && s[p].lowercaseChar() in "0123456789abcdef" else s[p].isDigit())) p++
                val cp = if (p > start) s.substring(start, p).toLongOrNull(if (hex) 16 else 10) ?: 0L else 0L
                if (p < s.length && s[p] == ';' && cp > 0) {
                    out.append(when (cp.toInt()) {
                        in 1..127 -> cp.toInt().toChar().toString()
                        8216, 8217 -> "'"
                        8220, 8221 -> "\""
                        8211 -> "-"
                        8212 -> "--"
                        8230 -> "..."
                        160 -> " "
                        169 -> "(c)"
                        174 -> "(R)"
                        8226 -> "*"
                        8364 -> "E"
                        163 -> "L"
                        else -> "?"
                    })
                    r = p + 1
                } else { out.append(s[r]); r++ }
                continue
            }
            out.append(s[r]); r++
        }
        return out.toString()
    }

    fun stripTags(s: String): String {
        val out = StringBuilder(s.length)
        var inTag = false; var inCdata = false
        var r = 0
        while (r < s.length) {
            if (s.startsWith("<![CDATA[", r)) { r += 9; inCdata = true; continue }
            if (inCdata && s.startsWith("]]>", r)) { r += 3; inCdata = false; continue }
            val ch = s[r]
            if (ch == '<') { inTag = true; r++; continue }
            if (ch == '>' && inTag) { inTag = false; r++; continue }
            if (!inTag) out.append(ch)
            r++
        }
        return out.toString()
    }

    fun domain(url: String): String {
        if (url.isEmpty()) return ""
        var start = url.indexOf("://").let { if (it >= 0) it + 3 else 0 }
        if (url.startsWith("www.", start)) start += 4
        val end = url.indexOf('/', start).let { if (it < 0) url.length else it }
        return cap(url.substring(start, end), MAX_DOMAIN)
    }

    private val MONTHS = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** "%d %15s %d %d:%d" after the comma, or ISO "%d-%d-%dT%d:%d" -> "May 3, 2026 12:00". */
    fun date(raw: String): String {
        if (raw.isEmpty()) return ""
        if (raw[0] in '0'..'9') {
            val m = Regex("""^\s*(-?\d+)-(-?\d+)-(-?\d+)(?:T(-?\d+):(-?\d+))?""").find(raw) ?: return ""
            val y = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt(); val d = m.groupValues[3].toInt()
            val h = m.groupValues[4].toIntOrNull() ?: 0; val mi = m.groupValues[5].toIntOrNull() ?: 0
            if (mo !in 1..12 || d <= 0 || y <= 0) return ""
            return String.format(java.util.Locale.US, "%s %d, %d %02d:%02d", MONTHS[mo - 1], d, y, h, mi)
        }
        val comma = raw.indexOf(',')
        val p = if (comma >= 0) raw.substring(comma + 1).trimStart(' ') else raw
        val m = Regex("""^\s*(-?\d+)\s+(\S{1,15})\s+(-?\d+)(?:\s+(-?\d+):(-?\d+))?""").find(p) ?: return ""
        val day = m.groupValues[1].toInt(); val mon = MONTHS.indexOfFirst { m.groupValues[2].startsWith(it, ignoreCase = true) } + 1
        val year = m.groupValues[3].toInt()
        val h = m.groupValues[4].toIntOrNull() ?: 0; val mi = m.groupValues[5].toIntOrNull() ?: 0
        if (mon <= 0 || day <= 0 || year <= 0) return ""
        return String.format(java.util.Locale.US, "%s %d, %d %02d:%02d", MONTHS[mon - 1], day, year, h, mi)
    }

    fun usefulDescription(d: String) = d.toByteArray().size >= MIN_USEFUL_DESC && !d.equals("Comments", ignoreCase = true)

    /** extract_tag: first "<tag>" or "<tag ", up to "</tag>". Returns the content and where the close tag ends. */
    private fun tag(xml: String, name: String, size: Int): Pair<String, Int>? {
        val a = xml.indexOf("<$name>"); val b = xml.indexOf("<$name ")
        val start = when { a < 0 && b < 0 -> return null; a < 0 -> b; b < 0 -> a; else -> minOf(a, b) }
        val cs = xml.indexOf('>', start).let { if (it < 0) return null else it + 1 }
        val close = "</$name>"
        val end = xml.indexOf(close, cs).let { if (it < 0) return null else it }
        return Pair(cap(xml.substring(cs, end), size), end + close.length)
    }

    private fun atomLink(xml: String): String {
        var out = ""
        var link = 0
        while (true) {
            link = xml.indexOf("<link", link); if (link < 0) return out
            val tagEnd = xml.indexOf('>', link); if (tagEnd < 0) return out
            val href = xml.indexOf("href=\"", link)
            if (href in 0 until tagEnd) {
                val hs = href + 6
                val he = xml.indexOf('"', hs)
                if (he >= 0 && he < tagEnd + 50) {
                    out = cap(xml.substring(hs, he), MAX_URL)
                    if (out.isNotEmpty()) return out
                }
            }
            link = tagEnd + 1
        }
    }

    private fun isImageName(u: String) = listOf(".jpg", ".jpeg", ".png", ".webp", ".gif").any { u.contains(it) }

    private fun enclosureImage(xml: String): String {
        var enc = 0
        while (true) {
            enc = xml.indexOf("<enclosure", enc); if (enc < 0) return ""
            val tagEnd = xml.indexOf('>', enc); if (tagEnd < 0) return ""
            val type = xml.indexOf("type=\"", enc)
            val img = xml.indexOf("image/", maxOf(type, 0))
            val isImage = type in 0 until tagEnd && img in 0 until tagEnd
            val url = xml.indexOf("url=\"", enc)
            if (url in 0 until tagEnd) {
                val us = url + 5
                val ue = xml.indexOf('"', us)
                if (ue >= 0 && ue < tagEnd + 200) {
                    // C tests strstr(url, ".jpg") on the rest of the item from the URL on, not just the URL
                    if (isImage || isImageName(xml.substring(us))) return cap(xml.substring(us, ue), MAX_IMAGE_URL)
                }
            }
            enc = tagEnd + 1
        }
    }

    private fun mediaImage(xml: String): String {
        val tags = listOf("media:content", "media:thumbnail")
        for ((t, name) in tags.withIndex()) {
            var pos = 0
            while (true) {
                pos = xml.indexOf("<$name", pos); if (pos < 0) break
                val tagEnd = xml.indexOf('>', pos); if (tagEnd < 0) break
                val url = xml.indexOf("url=\"", pos)
                if (url in 0 until tagEnd) {
                    val us = url + 5
                    val ue = xml.indexOf('"', us)
                    if (ue >= 0) {
                        val medium = xml.indexOf("medium=\"image\"", pos)
                        var isImage = medium in 0 until tagEnd
                        if (!isImage) isImage = isImageName(xml.substring(us))
                        if (!isImage && t == 1) isImage = true
                        if (isImage && ue > us) return cap(xml.substring(us, ue), MAX_IMAGE_URL)
                    }
                }
                pos = tagEnd + 1
            }
        }
        return ""
    }

    private fun imgFromHtml(html: String): String {
        var img = html.indexOf("<img"); if (img < 0) img = html.indexOf("<IMG"); if (img < 0) return ""
        val tagEnd = html.indexOf('>', img); if (tagEnd < 0) return ""
        val dq = html.indexOf("src=\"", img)
        if (dq < 0 || dq > tagEnd) {
            val sq = html.indexOf("src='", img)
            if (sq < 0 || sq > tagEnd) return ""
            val e = html.indexOf('\'', sq + 5); if (e < 0) return ""
            return cap(html.substring(sq + 5, e), MAX_IMAGE_URL)
        }
        val e = html.indexOf('"', dq + 5); if (e < 0) return ""
        return cap(html.substring(dq + 5, e), MAX_IMAGE_URL)
    }

    private fun articleImage(item: String, description: String): String {
        var out = enclosureImage(item)
        if (out.isEmpty()) out = mediaImage(item)
        if (out.isEmpty() && description.isNotEmpty()) out = imgFromHtml(description)
        if (out.isNotEmpty() && (out.contains("preview.redd.it") || out.contains("external-preview.redd.it")))
            out = out.replaceFirst("width=140", "width=640")
        return out
    }

    fun parse(xml: String?): List<Article> {
        val out = ArrayList<Article>()
        if (xml.isNullOrEmpty()) return out
        val atom = xml.contains("<feed")
        val rss = xml.contains("<rss") || xml.contains("<channel")
        if (!atom && !rss) return out
        val item = if (atom) "entry" else "item"
        val close = "</$item>"
        var pos = 0
        while (out.size < MAX_ARTICLES) {
            val a = xml.indexOf("<$item>", pos); val b = xml.indexOf("<$item ", pos)
            val start = when { a < 0 && b < 0 -> break; a < 0 -> b; b < 0 -> a; else -> minOf(a, b) }
            val endTag = xml.indexOf(close, start); if (endTag < 0) break
            val end = endTag + close.length
            val buf = xml.substring(start, end)
            val art = Article()
            art.title = tag(buf, "title", MAX_TITLE)?.first ?: ""
            art.link = if (atom) atomLink(buf) else tag(buf, "link", MAX_URL)?.first ?: ""
            art.description = if (atom) (tag(buf, "summary", MAX_DESC) ?: tag(buf, "content", MAX_DESC))?.first ?: ""
                              else tag(buf, "description", MAX_DESC)?.first ?: ""
            val rawDate = if (atom) (tag(buf, "published", 256) ?: tag(buf, "updated", 256))?.first ?: ""
                          else tag(buf, "pubDate", 256)?.first ?: ""
            art.imageUrl = decodeEntities(articleImage(buf, art.description))
            art.title = trim(decodeEntities(stripTags(decodeEntities(art.title))))
            art.description = trim(decodeEntities(stripTags(decodeEntities(art.description))))
            art.link = trim(decodeEntities(decodeEntities(art.link)))
            art.pubDate = cap(date(rawDate), MAX_DATE)
            art.domain = domain(art.link)
            if (art.title.isNotEmpty()) out.add(art)
            pos = end
        }
        return out
    }

    /** count_cached_articles: every "<entry" or "<item" in the cached file. */
    fun countItems(xml: String): Int {
        val t = if (xml.contains("<feed")) "<entry" else "<item"
        var n = 0; var p = 0
        while (true) { p = xml.indexOf(t, p); if (p < 0) break; n++; p++ }
        return n
    }
}
