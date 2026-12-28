package com.nxextras.music.boombrick

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/* The pieces the pages are made of, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/ui/widgets and internal/screens/layout.go. */

const val STATUS = 44f
const val TABS = 72f
const val HINTS = 56f
/** Where a page starts and ends, between the tabs and the hints, and how far from the sides it stays. */
const val TOP = STATUS + TABS
const val BOTTOM = H - HINTS
const val SIDE = 32f
/** Room above a list for the ring around what's chosen. */
const val PAD = 14f

/* ------------------------------------------------------------------------------------------------ top and bottom */

/** The time and what's playing, the connection, the Bluetooth headphones' name and the battery. */
fun Ui.statusBar(song: Boolean = true) {
    val s = status; val y = mid(Types.EVEN, 0f, STATUS)
    val wifi = if (s.online) 24f else 22f
    val name = fit(s.device, Types.META, 220f); val nameW = if (name.isEmpty()) 0f else 50 + width(name, Types.META)
    val level = if (s.battery < 0) "" else "${s.battery}%"; val levelW = width(level, Types.EVEN)
    val right = W - 28 - wifi - nameW - if (level.isEmpty()) 0f else levelW + 70
    var x = 28 + text(s.time, Types.EVEN, 28f, y, Theme.PAPER)
    if (song && s.song.isNotEmpty()) {
        icon("music", 18f, x + 14, 13f, Theme.INK3)
        text(fit(s.song, Types.META, right - 62 - x), Types.META, x + 40, y, Theme.INK3)
    }
    if (s.online) icon("wifi", 24f, right, 10f, Theme.PAPER) else icon("wifioff", 22f, right, 11f, Theme.KEY)
    x = right + wifi + 22
    if (name.isNotEmpty()) { icon("headphones", 22f, x, 11f, Theme.PAPER); text(name, Types.META, x + 28, y, Theme.PAPER); x += nameW }
    if (level.isNotEmpty()) {
        text(level, Types.EVEN, x, y, Theme.PAPER)
        x += levelW + 8
        ring(x, 13f, 34f, 18f, 5f, -2f, 2f, Theme.PAPER)
        if (s.battery > 0) fill(x + 4, 17f, 26f * min(s.battery, 100) / 100, 10f, Theme.PAPER)
        fill(x + 37, 19f, 3f, 6f, Theme.PAPER)
    }
}

private class KeyLook(val high: Float, val pad: Float, val type: Type)
private val ROUND = KeyLook(34f, 0f, Type(Face.FIGTREE_BOLD, 19f))
private val PILL = KeyLook(34f, 10f, Type(Face.FIGTREE_BOLD, 17f))
private val SMALL = KeyLook(30f, 9f, Type(Face.FIGTREE_BOLD, 16f))
const val SIDEWAYS = "◀ ▶"
const val UPDOWN = "▲ ▼"
private val ARROWS = mapOf(SIDEWAYS to listOf("left", "right"), UPDOWN to listOf("up", "down"))
private fun isRound(k: String) = k in "ABXY" && k.length == 1

private fun Ui.keyWidth(k: String, l: KeyLook) = if (isRound(k)) l.high else ceil(if (k in ARROWS) 2 * l.pad + 36 else max(l.high, width(k, l.type) + 2 * l.pad))

/** A button's name: in a circle for A, B, X and Y, otherwise in a pill. Says how wide it is. */
private fun Ui.key(k: String, x: Float, y: Float, l: KeyLook, col: Int): Float {
    val w = keyWidth(k, l)
    ring(x, y, w, l.high, if (isRound(k)) l.high / 2 else 9f, -2f, 2f, col)
    ARROWS[k]?.forEachIndexed { i, a -> icon(a, 16f, x + l.pad + 20 * i, y + (l.high - 16) / 2, Theme.PAPER, 3f) }
        ?: textMid(k, l.type, x + w / 2, mid(l.type, y, l.high), Theme.PAPER)
    return w
}
/** The same as on the hints, for a pill that has a button of its own. */
fun Ui.roundKey(k: String, x: Float, y: Float) = key(k, x, y, ROUND, Theme.paper(.55))

fun Ui.tabs(active: String) {
    val y = STATUS + (TABS - SMALL.high) / 2; val grey = Theme.paper(.45)
    var x = SIDE + key("L1", SIDE, y, SMALL, grey) + 26
    val ty = mid(Types.TAB, STATUS, TABS) - 4
    for (t in names) {
        val w = text(t, Types.TAB, x, ty, if (t == active) Theme.PAPER else Theme.INK3)
        if (t == active) fill(x, ty + high(Types.TAB) + 4, w, 3f, accent.color)
        x += w + 30
    }
    key("R1", W - SIDE - keyWidth("R1", SMALL), y, SMALL, grey)
}

/** What the buttons do, along the bottom. */
fun Ui.hints(l: List<Pair<String, String>>) {
    band(BOTTOM, HINTS, Theme.HINTS); band(BOTTOM, 1f, Theme.paper(.14))
    var x = 28f; val ty = mid(Types.META, BOTTOM, HINTS)
    for ((k, what) in l) {
        x += key(k, x, BOTTOM + 11, if (isRound(k)) ROUND else PILL, if (k == "A") Theme.KEY else Theme.paper(.55)) + 10
        x += text(what, Types.META, x, ty, Theme.PAPER) + 30
    }
}
fun Ui.hints(vararg l: Pair<String, String>) = hints(l.asList())

/* ---------------------------------------------------------------------------------------------- what's chosen */

/** The light around a card or a button that's chosen. It is drawn before all cards, so that it lies behind the neighbours too. */
fun Ui.light(x: Float, y: Float, w: Float, h: Float, r: Float, k: Float) { if (k > 0) glow(x, y, w, h, r, 8f, 44f, faded(accent.color, (if (Theme.look.glass) .20 else .38) * k)) }
internal fun Ui.rings(x: Float, y: Float, w: Float, h: Float, r: Float, k: Float) {
    if (k <= 0) return
    if (Theme.look.glass) { ring(x, y, w, h, r, 3f, 2.5f, faded(accent.color, k.toDouble())); return }
    ring(x, y, w, h, r, 0f, 7f, faded(accent.color, k.toDouble())); ring(x, y, w, h, r, 0f, 3f, faded(Theme.GROUND, k.toDouble()))
}

/** A cover with its name below. [badge] says where it comes from; [part] is how much of it has been played. */
class Card(val title: String, val about: String, val art: Art, val badge: String = "", val part: Float = 0f)
fun Ui.cardHigh(size: Float) = size + 14 + high(Types.BODY) + high(Types.META)
fun Ui.cardLight(x: Float, y: Float, size: Float, k: Float) { if (k > 0) scaled(x + size / 2, y, 1 + .06f * k) { light(x, y, size, size, 12f, k) } }

fun Ui.card(c: Card, x: Float, y: Float, size: Float, k: Float, named: Boolean = true) = scaled(x + size / 2, y, 1 + .06f * k) {
    rings(x, y, size, size, 12f, k)
    art(c.art, x, y, size, 12f)
    if (c.badge.isNotEmpty()) {
        badge(c.badge, x + 10, y + 10, ground = ON_COVER)
        clip(x, y + size - 6, size, 6f) { round(x, y, size, size, 12f, Theme.SCRIM) }
        clip(x, y + size - 6, size * c.part, 6f) { round(x, y, size, size, 12f, accent.color) }
    }
    if (named) {
        text(fit(c.title, Types.BODY, size), Types.BODY, x, y + size + 12, Theme.PAPER)
        text(fit(c.about, Types.META, size), Types.META, x, y + size + 14 + high(Types.BODY), Theme.INK3)
    }
}

private val BADGES = mapOf("Local" to "folder", "Radio" to "radio")
/** How dark the ground of that label is on a cover, and how strong its words are. */
internal const val ON_COVER = .7
internal const val ON_LABEL = .86
/** Where something plays from. [ground] is how much it hides of what's below. Says how wide it is. */
fun Ui.badge(s: String, x: Float, y: Float, k: Double = 1.0, ground: Double = .25): Float {
    val w = ceil(48 + width(s, Types.SMALL))
    round(x, y, w, 32f, 16f, faded(Theme.BADGE, ground * k)); ring(x, y, w, 32f, 16f, -1.5f, 1.5f, Theme.paper(.3 * k))
    icon(BADGES.getValue(s), 18f, x + 10, y + 7, Theme.paper(ON_LABEL * k))
    text(s, Types.SMALL, x + 35, mid(Types.SMALL, y, 32f), Theme.paper(ON_LABEL * k))
    return w
}

const val ROW = 80f
/** A line in a list: a number or a cover, two lines of words, and a time. [trail] keeps room at the right for something else. */
class Row(val title: String, val about: String = "", val art: Art? = null, val number: String = "", val time: String = "", val round: Boolean = false, val trail: Float = 0f)
fun Ui.rowLight(x: Float, y: Float, w: Float, h: Float, k: Float) { if (k > 0) glow(x, y, w, h, 14f, 2f, 30f, faded(accent.color, (if (Theme.look.glass) .14 else .30) * k)) }
fun Ui.rowRing(x: Float, y: Float, w: Float, h: Float, k: Float) {
    if (k <= 0) return
    if (Theme.look.glass) { pane(x, y, w, h, 14f, k); return }
    round(x, y, w, h, 14f, faded(accent.color, .14 * k)); ring(x, y, w, h, 14f, 0f, 4f, faded(accent.color, k.toDouble()))
}

/** The pane of glass behind what's chosen. */
fun Ui.pane(x: Float, y: Float, w: Float, h: Float, r: Float, k: Float) {
    if (Theme.look.light) { glass(x, y, w, h, r, k); ring(x, y, w, h, r, -2f, 2f, faded(accent.color, .85 * k)) } else { glass(x, y, w, h, r, k, accent.color); ring(x, y, w, h, r, -1.6f, 1.6f, faded(accent.color, .45 * k)) }
}

fun Ui.row(r: Row, x: Float, y: Float, w: Float, h: Float, k: Float, playing: Boolean = false, grip: Boolean = false) {
    rowRing(x, y, w, h, k)
    var l = x + 16; var right = x + w - 16 - if (r.trail > 0) r.trail + 18 else 0f
    if (grip) icon("grip", 24f, l + 12, y + (h - 24) / 2, Theme.INK3)
    else if (r.number.isNotEmpty()) textRight(r.number, Types.EVEN, l + 36, mid(Types.EVEN, y, h), Theme.INK3)
    if (grip || r.number.isNotEmpty()) l += 54
    r.art?.let { art(it, l, y + (h - 58) / 2, 58f, if (r.round) 29f else 8f); l += 76 }
    if (r.time.isNotEmpty()) { textRight(r.time, Types.EVEN, right, mid(Types.EVEN, y, h), Theme.INK2); right -= 78 }
    val high = high(Types.BODY)
    val ty = if (r.about.isEmpty()) mid(Types.BODY, y, h) else y + (h - high - high(Types.META)) / 2
    val col = if (playing) accent.color else Theme.PAPER
    val tw = text(fit(r.title, Types.BODY, right - l - if (playing) 28 else 0), Types.BODY, l, ty, col)
    if (playing) icon("music", 20f, l + tw + 8, ty + (high - 20) / 2, col)
    if (r.about.isNotEmpty()) text(fit(r.about, Types.META, right - l), Types.META, l, ty + high, Theme.INK3)
}

const val PILL_HIGH = 58f
private val PILL_TEXT = Type(Face.FIGTREE, 24f)
fun Ui.pillWide(icon: String, label: String) = if (label.isEmpty()) PILL_HIGH else ceil(44 + width(label, PILL_TEXT) + if (icon.isEmpty()) 0 else 34)
fun Ui.pillLight(icon: String, label: String, x: Float, y: Float, k: Float) {
    if (k > 0) pillWide(icon, label).let { w -> scaled(x + w / 2, y, 1 + .05f * k) { light(x, y, w, PILL_HIGH, PILL_HIGH / 2, k) } }
}
/** A button with an icon, a label or both. Says how wide it is. */
fun Ui.pill(icon: String, label: String, x: Float, y: Float, k: Float): Float {
    val w = pillWide(icon, label); val h = PILL_HIGH
    scaled(x + w / 2, y, 1 + .05f * k) {
        rings(x, y, w, h, h / 2, k)
        ring(x, y, w, h, h / 2, -1.5f, 1.5f, Theme.paper(.30 * (1 - k))); if (k > 0) ring(x, y, w, h, h / 2, -2f, 2f, faded(accent.color, k.toDouble()))
        var l = if (label.isEmpty()) x + (w - 24) / 2 else x + 22
        if (icon.isNotEmpty()) { icon(icon, 24f, l, y + (h - 24) / 2, Theme.PAPER, full = icon == "play"); l += 34 }
        text(label, PILL_TEXT, l, mid(PILL_TEXT, y, h), Theme.PAPER)
    }
    return w
}

/* ---------------------------------------------------------------------------------------------------- filters */

const val FILTERS = 56f
private val FILTER = Type(Face.OUTFIT_BOLD, 28f)
private val COUNT = Type(Face.FIGTREE, 20f, even = true)
private fun Ui.filterWide(name: String, n: String) = 32 + width(name, FILTER) + if (n.isEmpty()) 0f else 8 + width(n, COUNT)
/** What a list can be narrowed down to, with how many there are of each. When the numbers don't fit, only the chosen one has its own. */
fun Ui.filters(names: List<String>, counts: List<String>, active: Int, x: Float, y: Float) {
    val room = W - 2 * SIDE - 28 - keyWidth("L2", SMALL) - keyWidth("R2", SMALL)
    val all = names.indices.sumOf { filterWide(names[it], counts[it]).toDouble() + 8 } <= room
    val ky = y + (FILTERS - SMALL.high) / 2; var l = x + key("L2", x, ky, SMALL, Theme.paper(.45)) + 18
    for ((i, name) in names.withIndex()) {
        val n = if (all || i == active) counts[i] else ""; val w = filterWide(name, n); val ty = mid(FILTER, y + 6, 44f)
        if (i == active) if (Theme.look.glass) glass(l, y + 6, w, 44f, 22f, 1f) else round(l, y + 6, w, 44f, 22f, accent.tint)
        val tw = text(name, FILTER, l + 16, ty, if (i == active) Theme.PAPER else Theme.INK2)
        text(n, COUNT, l + 24 + tw, ty + base(FILTER) - base(COUNT), Theme.INK3)
        l += w + 8
    }
    key("R2", l + 10, ky, SMALL, Theme.paper(.45))
}

/* ------------------------------------------------------------------------------------ headings, messages, dialogs */

/** A heading with a few words about it at the right. */
fun Ui.heading(title: String, about: String, y: Float) {
    text(fit(title, Types.HEADING, W - 2 * SIDE - width(about, Types.META) - 24), Types.HEADING, SIDE, y, Theme.PAPER)
    textRight(about, Types.META, W - SIDE, y + base(Types.HEADING) - base(Types.META), Theme.INK3)
}

private fun Ui.lines(l: List<String>, t: Type, mid: Float, y: Float, col: Int): Float { l.forEachIndexed { i, s -> textMid(s, t, mid, y + i * high(t), col) }; return y + l.size * high(t) }
/** Words in the middle of a space. */
fun Ui.message(s: String, x: Float, y: Float, w: Float, h: Float, t: Type = Types.BODY, col: Int = Theme.INK2) { val l = wrap(s, t, w); lines(l, t, x + w / 2, y + (h - l.size * high(t)) / 2, col) }

private val STATE = Type(Face.OUTFIT_BOLD, 48f)
/** A page with nothing in it, and why. */
fun Ui.empty(title: String, body: String, detail: String) {
    val l = wrap(body, Types.BODY, 600f)
    var y = TOP + (BOTTOM - TOP - 121 - high(STATE) - l.size * high(Types.BODY) - high(Types.META)) / 2
    icon("music", 69f, (W - 69) / 2, y, Theme.INK4, 1.5f)
    y += 93; textMid(title, STATE, W / 2, y, Theme.PAPER)
    y = lines(l, Types.BODY, W / 2, y + high(STATE) + 12, Theme.INK2)
    textMid(detail, Types.META, W / 2, y + 16, Theme.INK3)
}

/** The page needs the internet and there is none. Always in the same colour, whatever plays. */
fun Ui.offline(body: String, x: Float, y: Float, w: Float, h: Float) {
    val l = wrap(body, Types.BODY, min(700f, w)); val mid = x + w / 2
    val t = y + (h - 132 - high(STATE) - l.size * high(Types.BODY)) / 2
    round(mid - 48, t, 96f, 96f, 48f, Theme.KEY); icon("wifioff", 46f, mid - 23, t + 25, Theme.GROUND, 2.5f)
    textMid("You’re offline", STATE, mid, t + 120, Theme.PAPER)
    lines(l, Types.BODY, mid, t + 132 + high(STATE), Theme.INK2)
}

private val TOAST = Type(Face.FIGTREE, 24f)
/** A few words that go away by themselves. */
fun Ui.toast(s: String, k: Float) {
    val t = fit(s, TOAST, W - 108); val w = width(t, TOAST) + 44; val h = high(TOAST) + 28; val x = (W - w) / 2; val y = BOTTOM - 16 - h
    round(x, y, w, h, 14f, faded(Theme.RAISED, k.toDouble())); text(t, TOAST, x + 22, y + 14, faded(Theme.PAPER, k.toDouble()))
}

/** A panel over everything. It grows a little as it comes in ([shown] from 0 to 1). [what] gets its left edge, its top and its width. */
inline fun Ui.panel(high: Float, shown: Float, what: (x: Float, y: Float, w: Float) -> Unit) {
    val h = ceil(high); val x = (W - 660) / 2; val y = (H - h) / 2
    layer(shown, 0f) {
        band(-H, 3 * H, Theme.SCRIM)
        scaled(W / 2, H / 2, .96f + .04f * shown) {
            round(x, y, 660f, h, 20f, Theme.RAISED); if (Theme.look.glass) glass(x, y, 660f, h, 20f, .7f) else ring(x, y, 660f, h, 20f, -1f, 1f, Theme.paper(.14))
            what(x, y, 660f)
        }
    }
}

/** A line in the settings or the menu: an icon, what it is, what it's set to, and an arrow where it leads to a page. */
class Setting(val icon: String, val label: String, val value: String = "", val about: String = "", val active: Boolean = false, val leads: Boolean = false)
private val LABEL = Types.BODY
fun Ui.chosenSetting(x: Float, y: Float, w: Float, h: Float, k: Float) {
    if (k <= 0) return
    if (Theme.look.glass) { pane(x, y, w, h, 14f, k); return }
    round(x, y, w, h, 14f, faded(Theme.KEY, .08 * k)); ring(x, y, w, h, 14f, -1.5f, 1.5f, faded(Theme.KEY, .45 * k))
}
fun Ui.setting(s: Setting, x: Float, y: Float, w: Float, h: Float, k: Float, last: Boolean) {
    chosenSetting(x, y, w, h, k)
    if (!last) fill(x + 16, y + h - 1, w - 32, 1f, Theme.paper(.14))
    icon(s.icon, 26f, x + 20, y + (h - 26) / 2, Theme.INK2)
    var right = x + w - 20
    if (s.leads) { icon("right", 22f, right - 22, y + (h - 22) / 2, Theme.INK3); right -= 34 }
    textRight(s.value, Types.EVEN, right, mid(Types.EVEN, y, h), if (s.active) Theme.KEY else Theme.INK2)
    val room = right - width(s.value, Types.EVEN) - 88 - x
    val ty = if (s.about.isEmpty()) mid(LABEL, y, h) else y + (h - high(LABEL) - high(Types.META)) / 2
    text(fit(s.label, LABEL, room), LABEL, x + 64, ty, Theme.PAPER)
    if (s.about.isNotEmpty()) text(fit(s.about, Types.META, room), Types.META, x + 64, ty + high(LABEL), Theme.INK3)
}
/** One of several choices: a ring, with a dot in the one that's on. */
fun Ui.choice(x: Float, y: Float, size: Float, col: Int, on: Boolean) {
    ring(x, y, size, size, size / 2, -2f, 2f, col)
    if (on) round(x + size / 4, y + size / 4, size / 2, size / 2, size / 4, col)
}
