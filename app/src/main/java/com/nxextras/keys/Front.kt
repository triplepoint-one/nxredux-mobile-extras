package com.nxextras.keys

/** What's in front: the home screen, a tool (one of ours, or Android's settings), or a game. Any other app counts as a game. */
enum class Front {
    HOME, TOOL, GAME;

    companion object {
        fun of(pkg: String, cls: String, own: String, home: String?): Front = when (pkg) {
            // NX Redux is the home screen and plays games itself, on a screen called GameActivity.
            home -> if (cls.endsWith("GameActivity")) GAME else HOME
            own, "com.android.settings" -> TOOL
            else -> GAME
        }
    }
}
