package com.nxextras.keys

/** Where Android is with the memory card. */
enum class Card { NONE, COMING, READY }

/**
 * After a restart NX Redux often opens before Android has the memory card ready. It looks for its folder once, doesn't
 * find it and shows an empty library. It looks again whenever it comes back to the front, so a screen of ours that
 * stands there until the card is ready is all it takes. These are the rules for it; [HelperService] and [CardScreen]
 * do the rest.
 */
object CardWait {
    const val NX_REDUX = "com.nxredux.mobile"
    /** This long after a restart the helper keeps an eye on the card. */
    const val WATCH_MS = 3 * 60_000L
    /** The longest our screen stays. A card that takes even longer is nudged in when it's there. */
    const val STAY_MS = 20_000L
    /** A wait this short goes by unseen. After that the screen says what it's waiting for. */
    const val QUIET_MS = 1_500L
    /** NX Redux ignores a nudge while it's still loading, so the last one comes a little later. */
    const val NUDGE_MS = 3_000L

    fun cares(sinceBoot: Long, home: String?): Boolean = sinceBoot < WATCH_MS && home == NX_REDUX

    /** From Android's words for every card and stick it knows of. */
    fun card(states: List<String>): Card = when {
        // Until the console is unlocked Android calls every card unmounted, and it checks each one before it's mounted.
        states.any { it == "unmounted" || it == "checking" } -> Card.COMING
        states.any { it == "mounted" || it == "mounted_ro" } -> Card.READY
        else -> Card.NONE
    }

    /** [over]: the wait has ended, by pressing B or because it took too long. */
    fun hold(card: Card, front: Front, over: Boolean): Boolean = card == Card.COMING && front == Front.HOME && !over

    fun speak(waited: Long): Boolean = waited >= QUIET_MS

    fun stay(card: Card, waited: Long): Boolean = card == Card.COMING && waited < STAY_MS

    /** Only over NX Redux itself. When you come back from anywhere else, it looks for the card without being asked. */
    fun nudge(card: Card, front: Front): Boolean = card == Card.READY && front == Front.HOME
}
