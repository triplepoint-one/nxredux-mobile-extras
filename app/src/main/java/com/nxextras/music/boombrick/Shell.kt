package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import kotlin.math.min

/* Tabs, pages and the pages over them, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/app/shell.go, internal/screens/nav.go. */

/** One screen. */
interface Page {
    fun draw(u: Ui)
    /** True when the picture has changed. */
    fun onPad(e: PadEvent, now: Long): Boolean
    /** B was pressed. True when the page needed it, as the queue does to put a song back. Otherwise B leaves the page. */
    fun back(): Boolean = false
    /** Whether the page takes a button that would otherwise open something. */
    fun claims(p: Pad): Boolean = false
    /** It was opened with its button. */
    fun opened() {}
    /** Whether the next picture looks different without anybody pressing anything. */
    fun moving(now: Long): Boolean = false
    /** When it has to be drawn again although nothing moves. */
    fun wakeAt(now: Long): Long = NEVER
}

/** A dialog over everything. It takes every button while it's open. */
interface Sheet : Page {
    val isOpen: Boolean
    fun open(now: Long)
    /** Open, or still fading out. */
    fun visible(now: Long): Boolean
}

const val NEVER = Long.MAX_VALUE

/**
 * Every tab keeps the pages opened in it. L1 and R1 go round the tabs. Some pages lie over the tabs and have a button that
 * opens and closes them. B goes back by one. MENU opens [menu], when it's let go and no other button came in between.
 */
class Shell(roots: List<Page>) {
    private class Over(val button: Pad?, val page: Page, val can: () -> Boolean)

    var menu: Sheet? = null
    private val stacks = roots.map { arrayListOf(it) }
    private val overs = ArrayList<Over>()
    var tab = 0; private set
    private val page = Motion(1f)           // the top page coming in (0 to 1) or going out (1 to 0)
    private var leaving: Page? = null
    private var open: Page? = null
    private var showing: Page? = null       // the open page over the tabs, or the one that's fading out
    private val over = Motion()
    /** The pages below the open one, that B goes back to. */
    private val under = ArrayList<Page>()
    private var menuDown = false
    var toast = ""; private set
    private var toastAt = 0L

    /** The tabs there are, in their order. Null is all of them. When the one in front goes away, the first takes its place. */
    var shown: List<Int>? = null
        set(v) { field = v; if (tab !in tabs) { tab = tabs[0]; settle() } }
    val tabs: List<Int> get() = shown ?: stacks.indices.toList()

    /** The page that gets the buttons. */
    val active: Page get() = open ?: stacks[tab].last()
    /** The page over the tabs, if one is open. */
    val overlay: Page? get() = open

    /** Adds a page over the tabs that [button] opens, as long as [can] says so. */
    fun over(button: Pad?, page: Page, can: () -> Boolean = { true }) { overs += Over(button, page, can) }

    fun push(p: Page, now: Long) { stacks[tab] += p; leaving = null; page.set(0f); page.to(1f, now, Ms.PAGE) }

    fun pop(now: Long) {
        if (stacks[tab].size < 2) return
        leaving = stacks[tab].removeAt(stacks[tab].lastIndex)
        page.to(0f, now, Ms.PAGE)
    }

    /** Goes to a tab and closes what lies over it. */
    fun tab(i: Int, now: Long) { if (i !in tabs) return; under.clear(); close(now); tab = i; settle() }

    fun show(p: Page, now: Long) { under.clear(); front(p, now) }

    /** Shows a page over whatever is there. When it's closed, that comes back as it was. */
    fun lay(p: Page, now: Long) {
        if (p in under) while (under.removeAt(under.lastIndex) !== p) { /* those above it go */ } else open?.let { if (it !== p) under += it }
        front(p, now)
    }

    private fun front(p: Page, now: Long) {
        // In place of another one it's there at once, so that the tab doesn't flash up in between.
        if (showing == null) over.set(0f)
        open = p; showing = p
        p.opened()
        over.to(1f, now, Ms.PAGE)
    }

    fun close(now: Long) {
        if (open == null) return
        if (under.isNotEmpty()) { open = under.removeAt(under.lastIndex); showing = open; return }
        open = null; over.to(0f, now, Ms.PAGE)
    }

    private fun settle() { leaving = null; page.set(1f) }

    fun onPad(e: PadEvent, now: Long): Boolean {
        menu?.let { if (it.isOpen) return it.onPad(e, now) }
        if (!e.down) {
            if (e.pad == Pad.MENU && menuDown) {
                menuDown = false
                menu?.let { it.open(now); return true }
            }
            return active.onPad(e, now)
        }
        if (e.repeat) return active.onPad(e, now)
        menuDown = false
        if (active.claims(e.pad)) return active.onPad(e, now)
        if (e.pad == Pad.MENU && menu != null) { menuDown = true; return false }
        overs.firstOrNull { it.button == e.pad }?.let {
            if (open === it.page) close(now) else if (it.can()) show(it.page, now)
            return true
        }
        val o = open
        when {
            e.pad == Pad.B && o != null -> { if (!o.back()) close(now); return true }
            e.pad == Pad.B && stacks[tab].size > 1 -> { if (!active.back()) pop(now); return true }
            (e.pad == Pad.L1 || e.pad == Pad.R1) && o == null -> {
                val t = tabs
                if (t.size < 2) return false
                tab = t[(t.indexOf(tab) + (if (e.pad == Pad.R1) 1 else -1) + t.size) % t.size]
                settle()
                return true
            }
        }
        return active.onPad(e, now)
    }

    /** Shows a few words for a moment. One that's fully there already is only replaced. */
    fun toast(s: String, now: Long) { toastAt = if (toastAlpha(now) >= 1) now - FADE else now; toast = s }

    fun toastAlpha(now: Long): Float {
        val d = now - toastAt
        return if (toast.isEmpty() || d !in 0 until STAY) 0f else min(min(d, STAY - d), FADE).toFloat() / FADE
    }

    fun moving(now: Long): Boolean {
        val d = now - toastAt
        return !page.done(now) || !over.done(now) || toast.isNotEmpty() && (d in 0 until FADE || d in STAY - FADE until STAY) ||
            menu?.let { it.visible(now) && it.moving(now) } == true || active.moving(now)
    }

    /** When it has to be drawn again although nothing moves now. */
    fun wakeAt(now: Long): Long {
        val fade = toastAt + STAY - FADE
        return minOf(if (toast.isNotEmpty() && now < fade) fade else NEVER, active.wakeAt(now), menu?.takeIf { it.isOpen }?.wakeAt(now) ?: NEVER)
    }

    fun draw(u: Ui) {
        val now = u.now
        val k = over.at(now)
        val s = showing
        if (s == null || k < 1) drawTab(u)
        if (s != null && k > 0) slide(u, s, k)
        if (s != null && open == null && over.done(now)) showing = null
        menu?.let { if (it.visible(now)) it.draw(u) }
        toastAlpha(now).let { if (it > 0) u.toast(toast, it) }
    }

    private fun drawTab(u: Ui) {
        if (leaving != null && page.done(u.now)) settle()
        val st = stacks[tab]; val k = page.at(u.now); val gone = leaving
        when {
            gone != null -> { st.last().draw(u); slide(u, gone, k) }
            k < 1 && st.size > 1 -> { st[st.size - 2].draw(u); slide(u, st.last(), k) }
            else -> st.last().draw(u)
        }
    }

    private fun slide(u: Ui, p: Page, k: Float) = u.layer(k, 40 * (1 - k)) { p.draw(u) }

    private companion object { const val STAY = 2500L; const val FADE = 150L }
}
