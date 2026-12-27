package com.nxextras.racing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import com.nxextras.ui.NxFonts
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * RaceSlate's screens (main.c: draw_header, draw_next, draw_calendar, draw_standings, draw_detail, draw_about,
 * draw_profile_chart) on a 1024x768 canvas with the pak's coordinates, colours and Barlow Condensed sizes.
 * Text is placed by its top edge like an SDL_ttf blit.
 */
class RacingRender(private val ctx: Context) {
    private val WHITE = rgb(245, 242, 238); private val MUTED = rgb(153, 157, 166)
    private val RED = rgb(255, 38, 50); private val PANEL = rgb(22, 24, 29)
    private val RULE = rgb(55, 58, 65); private val HEAD = rgb(18, 20, 24); private val SEL = rgb(44, 46, 53)
    val BG = rgb(9, 10, 13)

    inner class Font(px: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = px.toFloat(); isSubpixelText = true }
        val ascent = -paint.fontMetrics.ascent
        val height = paint.fontMetrics.descent - paint.fontMetrics.ascent
        fun w(s: String) = paint.measureText(s)
    }

    private val face: Typeface = NxFonts.typeface("BarlowCondensed-SemiBold.ttf") ?: Typeface.DEFAULT_BOLD
    private val sizes = arrayOf(intArrayOf(86, 42, 17, 28, 23), intArrayOf(90, 44, 18, 30, 24), intArrayOf(94, 46, 19, 32, 25))
    private lateinit var display: Font; private lateinit var heading: Font; private lateinit var small: Font
    private lateinit var metric: Font; private lateinit var table: Font
    private var sizeIndex = -1
    private val fillPaint = Paint()
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f }
    private val trackPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { colorFilter = PorterDuffColorFilter(RED, PorterDuff.Mode.SRC_IN) }
    private val tracks = HashMap<String, Bitmap?>()
    private lateinit var c: Canvas
    private lateinit var rt: RacingRuntime

    private fun loadFonts(i: Int) {
        if (i == sizeIndex) return
        val s = sizes[i]; display = Font(s[0]); heading = Font(s[1]); small = Font(s[2]); metric = Font(s[3]); table = Font(s[4]); sizeIndex = i
    }

    private fun text(f: Font, s: String, x: Int, y: Int, color: Int) {
        if (s.isEmpty()) return
        f.paint.color = color; c.drawText(s, x.toFloat(), y + f.ascent, f.paint)
    }
    private fun textCenterY(f: Font, s: String, x: Int, top: Int, h: Int, color: Int) = text(f, s, x, top + ((h - f.height) / 2).toInt(), color)
    private fun textRightCenterY(f: Font, s: String, right: Int, top: Int, h: Int, color: Int) =
        text(f, s, right - f.w(s).toInt(), top + ((h - f.height) / 2).toInt(), color)
    private fun fill(x: Int, y: Int, w: Int, h: Int, color: Int) {
        fillPaint.color = color; c.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), fillPaint)
    }

    private fun points(p: Double): String = if (abs(p - Math.round(p).toDouble()) < 0.001) String.format(Locale.US, "%.0f", p) else String.format(Locale.US, "%.1f", p)

    private fun teamColor(id: String): Int = when (id) {
        "ferrari" -> rgb(232, 0, 45); "mclaren" -> rgb(255, 128, 0); "mercedes" -> rgb(0, 215, 182)
        "red_bull" -> rgb(54, 113, 198); "aston_martin" -> rgb(34, 153, 113); "alpine" -> rgb(255, 135, 188)
        "williams" -> rgb(0, 160, 222); "haas" -> rgb(182, 186, 189); "rb" -> rgb(102, 146, 255)
        "audi" -> rgb(217, 255, 0); "cadillac" -> rgb(212, 175, 55); else -> MUTED
    }

    private fun classificationResult(cl: Classification, i: Int): String {
        val e = cl.entries[i]
        return if (cl.kind == ResultKind.QUALIFYING) {
            val lap = e.q3.ifEmpty { e.q2.ifEmpty { e.q1 } }
            lap.ifEmpty { e.status }
        } else if (i == 0 && e.time.isNotEmpty()) e.time
        else if (cl.entries.isNotEmpty() && cl.entries[0].laps > e.laps) { val gap = cl.entries[0].laps - e.laps; "+$gap ${if (gap == 1) "LAP" else "LAPS"}" }
        else if (e.time.isNotEmpty()) (if (e.time[0] != '+') "+" else "") + e.time
        else e.status
    }

    // ---- times (format_time, format_event_time, format_event_short_time)

    private val longFmt = DateTimeFormatter.ofPattern("dd MMM yyyy  HH:mm", Locale.US)
    private val tbdFmt = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.US)
    private val shortFmt = DateTimeFormatter.ofPattern("dd MMM  HH:mm", Locale.US)
    private val shortTbd = DateTimeFormatter.ofPattern("dd MMM", Locale.US)
    private fun at(t: Long, zone: ZoneId) = Instant.ofEpochSecond(t).atZone(zone)

    private fun eventTime(e: RsEvent, t: Long): String = when {
        e.timeEstimated -> tbdFmt.format(at(t, ZoneOffset.UTC)) + "  /  TIME TBD"
        !rt.app.trackTime -> longFmt.format(at(t, ZoneId.systemDefault()))
        else -> longFmt.format(at(t + TrackTime.offset(e.circuitId, t), ZoneOffset.UTC))
    }.uppercase(Locale.US)

    private fun eventShortTime(e: RsEvent, t: Long): String {
        val shifted = t + if (rt.app.trackTime) TrackTime.offset(e.circuitId, t) else 0
        return when {
            e.timeEstimated -> shortTbd.format(at(shifted, ZoneOffset.UTC)) + "  TIME TBD"
            rt.app.trackTime -> shortFmt.format(at(shifted, ZoneOffset.UTC))
            else -> shortFmt.format(at(shifted, ZoneId.systemDefault()))
        }.uppercase(Locale.US)
    }

    // ---- screens

    fun render(canvas: Canvas, runtime: RacingRuntime) {
        c = canvas; rt = runtime
        loadFonts(rt.textSize)
        fill(0, 0, 1024, 768, BG)
        header()
        when (rt.app.route) { Route.NEXT -> next(); Route.CALENDAR -> calendar(); Route.STANDINGS -> standings() }
        fill(38, 710, 948, 1, RULE)
        text(small, rt.status, 42, 724, MUTED)
        footer()
        when (rt.app.overlay) { Overlay.ABOUT, Overlay.DISCLAIMER -> about(); Overlay.DETAIL -> detail(); else -> {} }
    }

    private fun header() {
        val tabs = arrayOf("NEXT", "CALENDAR", "STANDINGS")
        text(heading, "RACING", 38, 24, WHITE)
        text(small, "INDEPENDENT SEASON COMPANION", 40, 67, MUTED)
        for (i in 0..2) {
            val x = 610 + i * 130
            text(small, tabs[i], x, 46, if (i == rt.app.route.ordinal) WHITE else MUTED)
            if (i == rt.app.route.ordinal) fill(x, 72, 92, 4, RED)
        }
        fill(38, 92, 948, 1, RULE)
    }

    private fun footer() {
        val hints = if (rt.app.route == Route.NEXT) listOf("X" to "TIMEZONE", "L1/R1" to "PAGE", "Y" to "REFRESH", "START" to "SETTINGS", "MENU" to "EXIT")
            else listOf("L1/R1" to "PAGE", "D-PAD" to "NAV", "Y" to "REFRESH", "START" to "SETTINGS", "MENU" to "EXIT")
        var total = 0
        hints.forEachIndexed { i, (k, l) -> total += small.w(k).toInt() + 5 + small.w(l).toInt() + if (i + 1 < hints.size) 18 else 0 }
        var x = 986 - total
        for ((k, l) in hints) {
            text(small, k, x, 724, WHITE); x += small.w(k).toInt() + 5
            text(small, l, x, 724, MUTED); x += small.w(l).toInt() + 18
        }
    }

    private fun trackBitmap(id: String): Bitmap? = tracks.getOrPut(id) {
        try { ctx.assets.open("racing/circuits/$id.png").use { BitmapFactory.decodeStream(it) } } catch (e: Exception) { null }
    }

    private fun track(e: RsEvent, x: Int, y: Int, w: Int, h: Int) {
        val entry = if (rt.season.season != rt.latestSeason) RacingDecode.atlasNearest(rt.atlas, rt.season.season, e.round, e.latitude, e.longitude) else null
        val bmp = (entry?.let { trackBitmap(it.assetId) }) ?: trackBitmap(e.circuitId) ?: return
        c.drawBitmap(bmp, null, RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()), trackPaint)
    }

    private fun next() {
        val now = rt.now()
        if (rt.season.events.isEmpty()) { noData(); return }
        val n = rt.season.next(now)
        if (n == null) {
            text(display, "SEASON COMPLETE", 42, 150, WHITE)
            text(table, "FINAL STANDINGS REMAIN AVAILABLE", 44, 244, MUTED)
            return
        }
        val (e, s) = n
        text(small, String.format(Locale.US, "ROUND %02d  /  %s", e.round, e.country), 44, 128, RED)
        text(display, e.locality, 42, 156, WHITE)
        text(heading, e.name, 45, 248, MUTED)
        text(small, "NEXT SESSION", 46, 318, MUTED)
        text(heading, s.kind.label, 44, 343, WHITE)
        text(metric, eventTime(e, s.startsAt), 45, 392, WHITE)
        val d = s.startsAt - now
        val countdown = String.format(Locale.US, "%02dD  %02dH  %02dM", d / 86400, (d / 3600) % 24, (d / 60) % 60)
        fill(42, 466, 538, 184, PANEL)
        text(small, "STARTS IN", 64, 482, MUTED)
        text(heading, countdown, 63, 514, WHITE)
        fill(64, 580, 494, 1, RULE)
        val following = e.sessions.firstOrNull { it.startsAt > s.startsAt }
        text(small, "FOLLOWING", 64, 594, MUTED)
        text(small, following?.let { "${it.kind.label}  /  ${eventTime(e, it.startsAt)}" } ?: "FINAL SESSION OF THE WEEKEND", 64, 620, WHITE)
        track(e, 620, 122, 360, 360)
        text(small, e.circuitName, 654, 486, WHITE)
        text(small, String.format(Locale.US, "%.4f, %.4f  /  %s", e.latitude, e.longitude, if (rt.app.trackTime) "TRACK TIME" else "YOUR TIME"), 654, 516, MUTED)
        val w = rt.weather.nearest(s.startsAt)
        fill(620, 558, 366, 92, PANEL)
        text(small, "SESSION FORECAST  /  OPEN-METEO  /  " + (if (w != null) (if (rt.weatherLive) "LIVE" else "CACHED") else if (rt.weather.points.isNotEmpty()) "OUT OF RANGE" else "NO DATA"), 640, 570, MUTED)
        if (w != null) {
            text(small, "TEMP", 640, 594, MUTED); text(metric, String.format(Locale.US, "%.1f°C", w.temperatureC), 640, 610, WHITE)
            text(small, "RAIN", 758, 594, MUTED); text(metric, "${w.rainProbability}%", 758, 610, WHITE)
            text(small, "WIND KM/H", 856, 594, MUTED); text(metric, String.format(Locale.US, "%.1f", w.windKmh), 856, 610, WHITE)
        } else text(metric, "UNAVAILABLE  /  PRESS Y", 640, 606, MUTED)
    }

    /** Nothing downloaded yet: the app ships without race data (see RacingRuntime). */
    private fun noData() {
        text(display, "NO RACE DATA YET", 42, 150, WHITE)
        text(table, "IT COMES FROM JOLPICA THE FIRST TIME YOU'RE ONLINE. Y TRIES AGAIN.", 44, 244, MUTED)
    }

    private fun calendar() {
        if (rt.season.events.isEmpty()) { noData(); return }
        val cursor = rt.app.cursor
        val first = if (cursor > 7) cursor - 7 else 0
        text(heading, "${rt.season.season} RACE CALENDAR", 42, 112, WHITE)
        text(small, "L2 / R2  SEASON", 844, 138, MUTED)
        fill(38, 174, 948, 26, HEAD)
        text(small, "RD", 52, 177, MUTED); text(small, "COUNTRY", 108, 177, MUTED); text(small, "VENUE", 284, 177, MUTED)
        text(small, if (rt.app.trackTime) "RACE / TRACK TIME" else "RACE / YOUR TIME", 530, 177, MUTED)
        var row = 0
        while (row < 10 && first + row < rt.season.events.size) {
            val e = rt.season.events[first + row]
            val race = e.sessions.last()
            val top = 204 + row * 44
            val color = if (first + row == cursor) WHITE else MUTED
            if (first + row == cursor) fill(38, top, 948, 40, SEL)
            textRightCenterY(table, String.format(Locale.US, "%02d", e.round), 78, top, 40, color)
            textCenterY(table, e.country, 108, top, 40, color)
            textCenterY(table, e.locality, 284, top, 40, color)
            textCenterY(table, eventTime(e, race.startsAt), 530, top, 40, color)
            row++
        }
    }

    private fun standings() {
        if (rt.standings.drivers.isEmpty()) { noData(); return }
        val cursor = rt.app.cursor
        val first = if (cursor > 8) cursor - 8 else 0
        val cons = rt.app.standingsMode == StandingsMode.CONSTRUCTORS
        val st = rt.standings
        text(heading, "${rt.season.season} ${if (cons) "CONSTRUCTOR" else "DRIVER"} STANDINGS", 42, 112, WHITE)
        text(small, "L2 / R2 SEASON   X TABLE", 780, 138, MUTED)
        fill(38, 174, 948, 26, HEAD); text(small, "POS", 52, 177, MUTED)
        if (cons) { text(small, "CONSTRUCTOR", 108, 177, MUTED); textRightCenterY(small, "WINS", 700, 174, 26, MUTED); textRightCenterY(small, "POINTS", 870, 174, 26, MUTED) }
        else { text(small, "CODE", 108, 177, MUTED); text(small, "DRIVER", 176, 177, MUTED); text(small, "CONSTRUCTOR", 430, 177, MUTED); textRightCenterY(small, "POINTS", 870, 174, 26, MUTED) }
        if (cons && st.constructors.isEmpty()) { text(table, "NO CONSTRUCTOR CHAMPIONSHIP BEFORE 1958", 108, 238, MUTED); return }
        for (row in 0 until 11) {
            val i = first + row
            val top = 204 + row * 40
            val color = if (i == cursor) WHITE else MUTED
            if ((!cons && i >= st.drivers.size) || (cons && i >= st.constructors.size)) break
            if (i == cursor) fill(38, top, 948, 36, SEL)
            if (cons) {
                val e = st.constructors[i]
                if (e.id == rt.favoriteConstructor) textCenterY(table, "*", 42, top, 36, RED)
                textRightCenterY(table, String.format(Locale.US, "%02d", e.position), 78, top, 36, color)
                textCenterY(table, e.name, 108, top, 36, color)
                textRightCenterY(table, "${e.wins}", 700, top, 36, color)
                textRightCenterY(table, points(e.points), 870, top, 36, color)
            } else {
                val e = st.drivers[i]
                if (e.id == rt.favoriteDriver) textCenterY(table, "*", 42, top, 36, RED)
                textRightCenterY(table, String.format(Locale.US, "%02d", e.position), 78, top, 36, color)
                textCenterY(table, e.code, 108, top, 36, color)
                textCenterY(table, e.familyName, 176, top, 36, color)
                textCenterY(table, e.constructorName, 430, top, 36, color)
                textRightCenterY(table, points(e.points), 870, top, 36, color)
            }
        }
    }

    private fun about() {
        fill(160, 116, 704, 536, HEAD)
        text(heading, if (rt.firstLaunch) "WELCOME TO RACING" else "SETTINGS & ABOUT", 204, 154, WHITE)
        text(table, "AN UNOFFICIAL, NON-COMMERCIAL SEASON COMPANION.", 204, 222, WHITE)
        text(small, "Not associated with Formula 1, FIA, teams, drivers, or circuits.", 204, 264, MUTED)
        if (!rt.firstLaunch) {
            val labels = arrayOf("HAPTICS", "TEXT SIZE", "CLEAR DOWNLOADED CACHE", "LICENSES & ATTRIBUTION")
            for (row in labels.indices) {
                val y = 292 + row * 48
                val color = if (row == rt.app.settingsCursor) WHITE else MUTED
                if (row == rt.app.settingsCursor) fill(196, y - 7, 632, 40, SEL)
                text(table, labels[row], 212, y, color)
                if (row == 0) textRightCenterY(table, if (rt.hapticAvailable) (if (rt.haptics) "ON" else "OFF") else "UNSUPPORTED", 804, y - 7, 40, color)
                else if (row == 1) textRightCenterY(table, RacingRuntime.TEXT_SIZE_LABELS[rt.textSize], 804, y - 7, 40, color)
            }
            text(small, "JOLPICA CC BY-NC-SA · F1DB / OPEN-METEO CC BY · FONTS OFL", 204, 500, MUTED)
            text(small, "A SELECT   B CLOSE", 204, 574, MUTED)
            return
        }
        text(small, "Race data: Jolpica-F1, downloaded  /  CC BY-NC-SA 4.0", 204, 328, WHITE)
        text(small, "Circuits and records: F1DB  /  CC BY 4.0", 204, 364, WHITE)
        text(small, "Weather: Open-Meteo  /  CC BY 4.0", 204, 400, WHITE)
        text(small, "Font: Barlow Condensed  /  OFL 1.1", 204, 436, WHITE)
        text(small, "A port of RaceSlate  /  GPL-3.0", 204, 472, WHITE)
        text(small, if (rt.firstLaunch) "A  ACCEPT AND CONTINUE" else "A / B  CLOSE", 204, 574, RED)
    }

    private fun profileChart(p: RsProfile?, pointsMode: Boolean) {
        val x = 126; val y = 436; val width = 746; val height = 130; val plotTop = y + 18; val plotBottom = y + height - 18
        if (p == null || p.series.size < 2) return
        var maximum = 1.0; var lastRound = 1
        for (pt in p.series) { val v = if (pointsMode) pt.points else pt.position.toDouble(); if (v > maximum) maximum = v; if (pt.round > lastRound) lastRound = pt.round }
        linePaint.color = rgb(60, 63, 70)
        c.drawRect(x + 0.5f, y + 0.5f, x + width - 0.5f, y + height - 0.5f, linePaint)
        val span = if (lastRound > 1) lastRound - 1 else 1
        val ph = plotBottom - plotTop
        fun py(v: Double) = if (pointsMode) plotBottom - (v / maximum * ph).toInt() else plotTop + ((v - 1.0) / (if (maximum > 1.0) maximum - 1.0 else 1.0) * ph).toInt()
        for (i in 1 until p.series.size) {
            val a = p.series[i - 1]; val b = p.series[i]
            val pv = if (pointsMode) a.points else a.position.toDouble(); val cv = if (pointsMode) b.points else b.position.toDouble()
            val x1 = x + (a.round - 1) * width / span; val x2 = x + (b.round - 1) * width / span
            val y1 = py(pv); val y2 = py(cv)
            linePaint.color = WHITE
            c.drawLine(x1 + 0.5f, y1 + 0.5f, x2 + 0.5f, y2 + 0.5f, linePaint)
            fill(x2 - 2, y2 - 2, 5, 5, WHITE)
            var lx = x2 - 6; var ly = if (i % 2 == 1) y2 - 17 else y2 + 3
            if (lx > x + width - 28) lx = x + width - 28
            if (ly > y + height - 16) ly = y + height - 16
            text(small, if (pointsMode) points(cv) else "${b.position}", lx, ly, WHITE)
        }
        val f = p.series[0]
        val fv = if (pointsMode) f.points else f.position.toDouble()
        val fx = x + (f.round - 1) * width / span; val fy = py(fv)
        fill(fx - 2, fy - 2, 5, 5, WHITE)
        text(small, if (pointsMode) points(fv) else "${f.position}", fx, fy - 17, WHITE)
        text(small, "${if (pointsMode) "POINTS PROGRESSION" else "CHAMPIONSHIP POSITION"}  /  X SWITCH METRIC", x, y - 27, MUTED)
    }

    private fun recentWinners(ref: CircuitRef) {
        ref.recentWinners.split(',').filter { it.isNotEmpty() }.take(4).forEachIndexed { row, item ->
            text(small, item.trimStart(' '), 650, 462 + row * 28, WHITE)
        }
    }

    private fun historyLog(ref: CircuitRef, cursor: Int) {
        val winners = ref.allWinners.split('|').filter { it.isNotEmpty() }.take(96)
        val poles = ref.allPoles.split('|').filter { it.isNotEmpty() }.take(96)
        val pages = maxOf(1, (maxOf(winners.size, poles.size) + 7) / 8)
        val page = (cursor - 1) % pages
        text(small, "VENUE ARCHIVE  /  PAGE ${page + 1} OF $pages  /  UP DOWN", 126, 140, RED)
        text(heading, "WINNERS & POLES", 124, 168, WHITE)
        text(small, "YEAR", 126, 230, MUTED); text(small, "RACE WINNER", 220, 230, MUTED); text(small, "POLE POSITION", 550, 230, MUTED)
        for (row in 0 until 8) {
            val i = page * 8 + row; val y = 266 + row * 42
            val w = winners.getOrNull(i); val p = poles.getOrNull(i)
            var year = "—"; var wn = w; var pn = p
            if (w != null && w.length > 5 && w[4] == ' ') { year = w.substring(0, 4); wn = w.substring(5) }
            if (p != null && p.length > 5 && p[4] == ' ') pn = p.substring(5)
            text(table, year, 126, y, MUTED)
            if (wn != null) text(table, wn, 220, y, WHITE)
            if (pn != null) text(table, pn, 550, y, WHITE)
        }
    }

    private fun detail() {
        fill(86, 108, 852, 574, HEAD)
        val app = rt.app
        if (app.route == Route.CALENDAR && rt.season.events.isNotEmpty()) {
            val idx = minOf(app.cursor, rt.season.events.size - 1)
            val e = rt.season.events[idx]
            var ref: CircuitRef? = null
            if (rt.season.season != rt.latestSeason) RacingDecode.atlasNearest(rt.atlas, rt.season.season, e.round, e.latitude, e.longitude)?.let { ref = rt.reference[it.referenceId] }
            if (ref == null) ref = rt.reference[e.circuitId]
            val r = ref
            if (app.detailMode == DetailMode.HISTORY) {
                if (r != null && app.detailCursor > 0) historyLog(r, app.detailCursor)
                else {
                    text(small, "HISTORY  /  X NEXT VIEW", 126, 140, RED)
                    text(heading, e.circuitName, 124, 168, WHITE)
                    if (r != null) {
                        text(table, String.format(Locale.US, "%.3f KM    %d TURNS    %s", r.lengthKm, r.turns, r.direction), 126, 222, WHITE)
                        text(small, "FIRST RACE ${r.firstYear}    ${r.races} CHAMPIONSHIP EVENTS", 126, 258, MUTED)
                        fill(116, 294, 486, 76, rgb(29, 31, 36)); text(small, "RACE LAP RECORD", 132, 307, MUTED)
                        text(metric, r.lapRecord, 132, 329, WHITE)
                        textRightCenterY(small, "${r.recordDriver}  /  ${r.recordYear}", 584, 326, 32, WHITE)
                        fill(116, 386, 232, 58, rgb(24, 26, 31)); fill(358, 386, 244, 58, rgb(24, 26, 31))
                        text(small, "MOST WINS", 128, 394, MUTED); text(small, r.mostWins, 128, 418, WHITE)
                        text(small, "MOST POLES", 370, 394, MUTED); text(small, r.mostPoles, 370, 418, WHITE)
                        text(small, "RECENT WINNERS", 650, 432, MUTED); recentWinners(r)
                        text(small, "DOWN  FULL VENUE ARCHIVE", 650, 584, RED)
                    }
                    text(small, "WEEKEND SCHEDULE", 126, 458, MUTED)
                    text(small, "SESSION", 126, 482, MUTED); text(small, "DATE / TIME", 286, 482, MUTED); text(small, "STATUS", 492, 482, MUTED)
                    val now = rt.now()
                    e.sessions.forEachIndexed { i, s ->
                        val y = 510 + i * 25
                        val done = s.startsAt <= now
                        val color = if (done) MUTED else WHITE
                        text(small, s.kind.label, 126, y, color)
                        text(small, eventShortTime(e, s.startsAt), 286, y, color)
                        text(small, if (done) "COMPLETE" else "UPCOMING", 492, y, color)
                    }
                    track(e, 650, 158, 240, 240)
                }
            } else {
                val kind = when (app.detailMode) { DetailMode.RACE -> ResultKind.RACE; DetailMode.QUALIFYING -> ResultKind.QUALIFYING; else -> ResultKind.SPRINT }
                val cl = rt.results.find(e.round, kind)
                val cursor = app.detailCursor; val first = if (cursor > 8) cursor - 8 else 0
                val title = when (kind) { ResultKind.RACE -> "RACE CLASSIFICATION"; ResultKind.QUALIFYING -> "QUALIFYING CLASSIFICATION"; else -> "SPRINT CLASSIFICATION" }
                text(small, "RESULTS  /  X NEXT VIEW", 126, 140, RED); text(heading, title, 124, 168, WHITE)
                if (cl == null) text(table, "RESULT UNAVAILABLE", 126, 244, MUTED)
                else {
                    textRightCenterY(small, "POS", 166, 214, 24, MUTED); textCenterY(small, "DRIVER", 198, 214, 24, MUTED)
                    textCenterY(small, "CONSTRUCTOR", 286, 214, 24, MUTED); textRightCenterY(small, "PTS", 670, 214, 24, MUTED)
                    textRightCenterY(small, if (kind == ResultKind.QUALIFYING) "LAP TIME" else "TIME / GAP", 890, 214, 24, MUTED)
                    var row = 0
                    while (row < 10 && first + row < cl.entries.size) {
                        val en = cl.entries[first + row]
                        val y = 248 + row * 38; val top = y - 3; val h = 34
                        val tc = if (first + row == cursor) WHITE else MUTED
                        if (first + row == cursor) fill(116, top, 790, h, SEL)
                        fill(126, top + (h - 18) / 2, 4, 18, teamColor(en.constructorId))
                        textRightCenterY(small, String.format(Locale.US, "%02d", en.position), 166, top, h, tc)
                        textCenterY(small, en.driverCode, 198, top, h, tc)
                        textCenterY(small, en.constructorName, 286, top, h, teamColor(en.constructorId))
                        textRightCenterY(small, points(en.points), 670, top, h, tc)
                        textRightCenterY(small, classificationResult(cl, first + row), 890, top, h, tc)
                        row++
                    }
                }
            }
        } else if (app.route == Route.STANDINGS) {
            val i = app.cursor
            val cons = app.standingsMode == StandingsMode.CONSTRUCTORS
            var profile: RsProfile? = null
            text(small, if (cons) "CONSTRUCTOR PROFILE" else "DRIVER PROFILE", 126, 140, RED)
            if (cons && i < rt.standings.constructors.size) {
                val e = rt.standings.constructors[i]; profile = rt.profiles.find(ProfileType.CONSTRUCTOR, e.id)
                text(display, e.name, 124, 170, WHITE)
                text(heading, String.format(Locale.US, "P%d   %.0f POINTS   %d WINS", e.position, e.points, e.wins), 126, 278, WHITE)
            } else if (!cons && i < rt.standings.drivers.size) {
                val e = rt.standings.drivers[i]; profile = rt.profiles.find(ProfileType.DRIVER, e.id)
                text(display, "${e.givenName} ${e.familyName}", 124, 170, WHITE)
                text(table, "${e.code}  /  ${e.constructorName}", 128, 270, MUTED)
                text(heading, String.format(Locale.US, "P%d   %.0f POINTS   %d WINS", e.position, e.points, e.wins), 126, 320, WHITE)
            }
            if (profile != null) {
                text(small, "${if (profile.seasonOnly) "SEASON" else "CAREER"}  ${profile.starts} STARTS   ${profile.wins} WINS   ${profile.podiums} PODIUMS   ${profile.poles} POLES   ${profile.championships} ${if (profile.seasonOnly) "TITLE" else "TITLES"}", 126, 382, WHITE)
                profileChart(profile, app.detailMode.ordinal % 2 == DetailMode.RACE.ordinal)
                text(small, "SELECT  SET FAVORITE", 680, 626, RED)
            } else text(small, "CAREER PROFILE UNAVAILABLE", 126, 406, MUTED)
        }
        text(small, "B  CLOSE", 126, 650, RED)
    }

    companion object {
        fun rgb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
