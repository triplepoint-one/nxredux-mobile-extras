package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.music.Deck
import com.nxextras.music.Repeat

/** What plays, large, with its buttons. After Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/screens/nowplaying. */
class NowPlaying(private val deck: () -> Deck<*>?, private val state: () -> Now, private val lyrics: () -> Unit, held: (Pad) -> Boolean) : Page {
    enum class Spot(val icon: String, val hint: String, val at: Float) {
        SHUFFLE("shuffle", "Shuffle", -170f), PREV("prev", "Previous", -100f), PLAY("play", "Play", 0f), NEXT("next", "Next", 100f),
        REPEAT("repeat", "Repeat", 170f), LYRICS("lyrics", "Lyrics", 0f)
    }

    var focus = Spot.PLAY; private set
    private val lit = Spot.entries.map { Motion(if (it == Spot.PLAY) 1f else 0f) }
    private val scrub = Scrub({ state().song }, { state().ms }, { state().length }, { deck()?.seek(it) }, held)

    private fun move(to: Spot, now: Long): Boolean {
        if (to == focus) return false
        lit[focus.ordinal].to(0f, now, Ms.FOCUS); lit[to.ordinal].to(1f, now, Ms.FOCUS)
        focus = to
        return true
    }

    /** A station has no lyrics: the choice goes back to play. */
    private fun settle(s: Now) { if (s.live && focus == Spot.LYRICS) { lit[focus.ordinal].set(0f); focus = Spot.PLAY; lit[focus.ordinal].set(1f) } }

    override fun onPad(e: PadEvent, now: Long): Boolean {
        val s = state()
        settle(s)
        if (scrub.onPad(e, now)) return true
        if (!e.down) return false
        when (e.pad) {
            Pad.LEFT, Pad.RIGHT -> return focus != Spot.LYRICS && move(Spot.entries[(focus.ordinal + if (e.pad == Pad.RIGHT) 1 else -1).coerceIn(0, Spot.REPEAT.ordinal)], now)
            Pad.DOWN -> return !s.live && move(Spot.LYRICS, now)
            Pad.UP -> return focus == Spot.LYRICS && move(Spot.PLAY, now)
            Pad.A -> if (e.repeat) return false else press()
            Pad.Y -> if (e.repeat || s.live) return false else lyrics()
            Pad.L1 -> deck()?.prev()
            Pad.R1 -> deck()?.next()
            else -> return false
        }
        return true
    }

    private fun press() { when (focus) {
        Spot.SHUFFLE -> deck()?.shuffle(!state().shuffled)
        Spot.PREV -> deck()?.prev()
        Spot.PLAY -> deck()?.toggle()
        Spot.NEXT -> deck()?.next()
        Spot.REPEAT -> deck()?.cycleRepeat()
        Spot.LYRICS -> lyrics()
    } }

    val hints: List<Pair<String, String>> get() {
        val s = state()
        settle(s)
        val l = arrayListOf("A" to if (focus == Spot.PLAY && s.playing) "Pause" else focus.hint, "B" to "Back")
        if (!s.live) l += "Y" to "Lyrics"
        l += "L1/R1" to if (s.live) "Station" else "Track"
        if (!s.live) l += "L2/R2" to "Seek"
        return l
    }

    override fun moving(now: Long) = scrub.active || lit.any { !it.done(now) }
    /** A song's time moves on four times a second. A station's song can change at any moment, and nobody says so. */
    override fun wakeAt(now: Long): Long = state().let { if (it.live) now + 1000 else if (it.playing) now + 250 else NEVER }

    override fun draw(u: Ui) {
        val s = state().let { it.at(scrub.shown(it.ms, u.now)) }
        val hints = hints
        u.ground(Ground.PLAYING)
        u.statusBar(song = false)
        val top = STATUS; val y0 = top + (BOTTOM - top - ART) / 2
        u.shadow(SIDES, y0 + 24, ART, ART, 16f, 60f, 0x80000000.toInt())
        u.art(s.art, SIDES, y0, ART, 16f)

        val x = SIDES + ART + GAP; val w = W - SIDES - x
        val titleH = u.high(TITLE); val artistH = u.high(ARTIST); val albumH = if (s.live) 0f else u.high(ALBUM); val timeH = u.high(TIME)
        val bar = if (s.live) LIVE else KNOB
        val high = 32 + BETWEEN + titleH + artistH + albumH + BETWEEN + bar + 8 + timeH + BETWEEN + BIG + if (s.live) 0f else BETWEEN + PILL
        var y = top + (BOTTOM - top - high) / 2

        val bw = u.badge(if (s.live) "Radio" else "Local", x, y, if (s.live && !u.status.online) .45 else 1.0)
        u.text(s.format, Types.SMALL, x + bw + 12, u.mid(Types.SMALL, y, 32f), Theme.INK3)
        y += 32 + BETWEEN
        u.text(u.fit(s.title, TITLE, w), TITLE, x, y, Theme.PAPER); y += titleH
        u.text(u.fit(s.artist, ARTIST, w), ARTIST, x, y, Theme.PAPER); y += artistH
        if (!s.live) u.text(u.fit(s.album, ALBUM, w), ALBUM, x, y, Theme.INK2)
        y += albumH + BETWEEN
        if (s.live) live(u, s, x, y) else progress(u, s, x, y, w)
        y += bar + 8 + timeH + BETWEEN
        for (b in Spot.entries) if (b != Spot.LYRICS) button(u, s, b, x + w / 2 + b.at, y + BIG / 2)
        if (!s.live) lyricsPill(u, x, y + BIG + BETWEEN)
        u.hints(hints)
    }

    private fun progress(u: Ui, s: Now, x: Float, y: Float, w: Float) {
        val k = if (s.length > 0) (s.ms.toFloat() / s.length).coerceIn(0f, 1f) else 0f; val t = y + (KNOB - 6) / 2
        u.round(x, t, w, 6f, 3f, Theme.paper(.18))
        if (k > 0) u.clip(x, t, w * k, 6f) { u.round(x, t, w, 6f, 3f, u.accent.color) }
        u.loose { u.round(x + w * k - KNOB / 2, y, KNOB, KNOB, KNOB / 2, Theme.PAPER) }
        u.text(clock(s.ms), TIME, x, y + KNOB + 8, Theme.INK2)
        u.textRight(clock(s.length), TIME, x + w, y + KNOB + 8, Theme.INK2)
    }

    /** In place of the time. Below it, whether the stream is on its way. */
    private fun live(u: Ui, s: Now, x: Float, y: Float) {
        val col = if (s.playing) u.accent.color else Theme.INK3
        u.ring(x, y, 40 + u.width("Live", Types.META), LIVE, LIVE / 2, -1.5f, 1.5f, col)
        u.round(x + 12, y + (LIVE - 8) / 2, 8f, 8f, 4f, col)
        u.text("Live", Types.META, x + 28, u.mid(Types.META, y, LIVE), col)
        u.text(if (s.opening) "Connecting…" else if (s.stalled) "Reconnecting…" else "", TIME, x, y + LIVE + 8, Theme.INK2)
    }

    private fun button(u: Ui, s: Now, b: Spot, mx: Float, my: Float) {
        val d = if (b == Spot.PLAY) BIG else 64f; val k = lit[b.ordinal].at(u.now); val l = mx - d / 2; val t = my - d / 2
        u.scaled(mx, t, 1 + .06f * k) {
            u.light(l, t, d, d, d / 2, k); u.rings(l, t, d, d, d / 2, k)
            when (b) {
                Spot.PLAY -> {
                    u.ring(l, t, d, d, d / 2, -2f, 2f, u.accent.color)
                    u.icon(if (s.playing) "pause" else "play", 44f, mx - 22, my - 22, Theme.PAPER, full = true)
                }
                Spot.PREV, Spot.NEXT -> u.icon(b.icon, 44f, mx - 22, my - 22, Theme.PAPER, full = true)
                else -> {
                    val on = if (b == Spot.SHUFFLE) s.shuffled else s.repeat != Repeat.OFF
                    val col = if (on) u.accent.color else Theme.INK3
                    u.icon(b.icon, 34f, mx - 17, my - 17, col)
                    if (on) u.round(mx - 3, my + 23, 6f, 6f, 3f, col)
                    if (b == Spot.REPEAT && s.repeat == Repeat.ONE) u.text("1", ONE, mx + 12, my - 26, col)
                }
            }
        }
    }

    private fun lyricsPill(u: Ui, x: Float, y: Float) {
        val w = 12 + 34 + 10 + 24 + 8 + u.width("Lyrics", Types.META) + 18; val k = lit[Spot.LYRICS.ordinal].at(u.now)
        u.scaled(x + w / 2, y, 1 + .06f * k) {
            u.light(x, y, w, PILL, PILL / 2, k); u.rings(x, y, w, PILL, PILL / 2, k)
            u.ring(x, y, w, PILL, PILL / 2, -1.5f, 1.5f, Theme.paper(.30))
            u.roundKey("Y", x + 12, y + (PILL - 34) / 2)
            u.icon("lyrics", 24f, x + 56, y + (PILL - 24) / 2, Theme.PAPER)
            u.text("Lyrics", Types.META, x + 88, u.mid(Types.META, y, PILL), Theme.PAPER)
        }
    }

    private companion object {
        const val SIDES = 44f; const val ART = 300f; const val GAP = 44f; const val BETWEEN = 26f
        const val BIG = 108f; const val KNOB = 18f; const val LIVE = 30f; const val PILL = 48f
        val TITLE = Type(Face.OUTFIT_BOLD, 52f); val ARTIST = Type(Face.FIGTREE, 30f); val ALBUM = Type(Face.FIGTREE_ITALIC, 24f)
        val TIME = Types.EVEN; val ONE = Type(Face.FIGTREE_BOLD, 15f)
    }
}
