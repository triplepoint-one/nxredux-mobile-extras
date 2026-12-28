package com.nxextras.music.boombrick

import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.music.Equaliser
import com.nxextras.music.Output
import kotlin.math.max
import kotlin.math.min

/* The equaliser's page, after Boombrick 0.7.1 by ujjwal313 (GPL-3.0): internal/screens/equaliser/equaliser.go. */

/** The curve of the output that's in use, band by band. What's changed is heard at once, and kept. */
class EqPage(private val c: Controls) : Page {
    private val spot = Spot(Equaliser.BANDS.size)
    private var out = c.outlet
    private val now get() = c.curve(c.outlet.kind)
    /** The preset of the output that's in use. */
    val preset: String get() = now.preset
    val gains: List<String> get() = now.curve.map { if (it > 0) "+$it" else if (it < 0) "−${-it}" else "0" }

    override fun opened() { spot.set(0); out = c.outlet }

    /** Says so when the sound comes out somewhere else than before, because that has its own curve. */
    fun look() { val o = c.outlet; if (o == out) return; out = o; c.say("Now editing " + o.name) }

    override fun onPad(e: PadEvent, now: Long): Boolean {
        if (!e.down) return false
        look()
        when (e.pad) {
            Pad.LEFT -> return spot.to(spot.at - 1, now)
            Pad.RIGHT -> return spot.to(spot.at + 1, now)
            Pad.UP, Pad.DOWN -> c.curve(out.kind, this.now.withBand(spot.at, if (e.pad == Pad.UP) 1 else -1) ?: return false)
            Pad.L2, Pad.R2 -> { if (e.repeat) return false; c.curve(out.kind, this.now.step(if (e.pad == Pad.R2) 1 else -1)) }
            else -> return false
        }
        return true
    }
    override fun moving(now: Long) = spot.moving(now)

    override fun draw(u: Ui) {
        look()
        u.ground(Ground.FLAT); u.statusBar()
        var y = STATUS + 12; val th = u.high(Types.TITLE)
        u.text("Equaliser", Types.TITLE, SIDES, y, Theme.PAPER)
        val name = u.fit(out.name, Types.META, 300f); var x = W - SIDES - u.width(name, Types.META)
        u.text(name, Types.META, x, u.mid(Types.META, y, th), Theme.INK2); u.icon(ICONS.getValue(out.kind), 26f, x - 36, y + (th - 26) / 2, Theme.INK2)

        // The preset, between the signs for L2 and R2.
        y += th + 12
        x = SIDES + u.text("Preset", Types.META, SIDES, u.mid(Types.META, y, 40f), Theme.INK3) + 16
        u.icon("left", 20f, x, y + 10, Theme.INK3); x += 30
        x += u.text(preset, Types.BODY, x, u.mid(Types.BODY, y, 40f), Theme.KEY) + 10
        u.icon("right", 20f, x, y + 10, Theme.INK3)

        // Every band: how much, the slider, and which one it is.
        y += 56
        val gh = u.high(Types.EVEN); val bh = u.high(BAND); val top = y + 10 + gh + ROOM; val high = min(280f, BOTTOM - 8 - bh - ROOM - top)
        val zero = top + high / 2; val col = (W - 2 * SIDES) / Equaliser.BANDS.size; val curve = now.curve; val gains = gains
        u.fill(SIDES + 8, zero, W - 2 * SIDES - 16, 1f, Theme.paper(.14))
        for (i in curve.indices) {
            val cx = SIDES + i * col + col / 2; val on = i == spot.at; val knob = zero - curve[i] * high / 2 / Equaliser.MAX
            u.chosenSetting(cx - col / 2 + 4, y, col - 8, top + high + ROOM + bh + 8 - y, spot.k(i, u.now))
            u.textMid(gains[i], Types.EVEN, cx, y + 10, if (on) Theme.KEY else Theme.INK2)
            u.round(cx - 3, top, 6f, high, 3f, Theme.paper(.20))
            u.fill(cx - 3, min(knob, zero), 6f, max(knob, zero) - min(knob, zero), if (on) Theme.KEY else Theme.paper(.45))
            u.round(cx - 14, knob - 14, 28f, 28f, 14f, if (on) Theme.KEY else Theme.PAPER)
            u.textMid(BANDS[i], BAND, cx, top + high + ROOM, Theme.INK3)
        }
        u.hints(SIDEWAYS to "Band", UPDOWN to "Gain", "L2/R2" to "Preset", "B" to "Back")
    }

    private companion object {
        const val SIDES = 40f
        /** A knob at the end of its way reaches past it by half its size. */
        const val ROOM = 18f
        val BAND = Type(Face.FIGTREE, 20f, even = true)
        val BANDS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
        val ICONS = mapOf(Output.SPEAKER to "speaker", Output.HEADPHONES to "headphones", Output.BLUETOOTH to "bluetooth")
    }
}
