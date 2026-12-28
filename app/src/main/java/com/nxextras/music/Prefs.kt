package com.nxextras.music

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf

/** Skin and player settings, kept across launches; reads are Compose state so screens follow changes. */
class MusicPrefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("skins", Context.MODE_PRIVATE)
    private val ints = mutableStateMapOf<String, Int>()
    private val strs = mutableStateMapOf<String, String>()

    fun int(key: String, def: Int): Int = ints.getOrPut(key) { p.getInt(key, def) }
    fun setInt(key: String, v: Int) { ints[key] = v; p.edit().putInt(key, v).apply() }
    fun str(key: String, def: String): String = strs.getOrPut(key) { p.getString(key, def) ?: def }
    fun setStr(key: String, v: String) { strs[key] = v; p.edit().putString(key, v).apply() }

    var skin: String get() = str("skin", SKIN_NX); set(v) = setStr("skin", v)

    companion object {
        const val SKIN_NX = "nx"
        const val SKIN_CLASSIC = "classic"
        const val SKIN_CASSETTE = "cassette"
        const val SKIN_BOOMBRICK = "boombrick"
        /** Volume levelling in the Boombrick style, on unless it's switched off. */
        const val LEVELLING = "boombrick.levelling"
        /** Its colour theme, see Look. */
        const val LOOK = "boombrick.look"
        val STYLES = listOf(
            PlayerStyle(SKIN_NX, "NX", "From NX Redux", "The one with everything in it: your folders, playlists, radio and podcasts."),
            PlayerStyle(SKIN_CLASSIC, "Classic", "From Trimpod Classic", "Big letters, one plain list and a lot of colours. Your thumb will look for the wheel."),
            PlayerStyle(SKIN_CASSETTE, "Cassette", "From SideB", "A tape that turns while it plays, with all your songs on one side. START gets you back to this page."),
            PlayerStyle(SKIN_BOOMBRICK, "Boombrick", "From Boombrick, by ujjwal313", "Big covers, words that light up as they're sung, an equaliser and eight colour themes. Dressed for the evening."),
        )
        fun styleName(id: String) = STYLES.firstOrNull { it.id == id }?.name ?: id
    }
}
