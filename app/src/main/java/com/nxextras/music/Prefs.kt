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
        val SKINS = listOf(SKIN_NX to "NX", SKIN_CLASSIC to "Classic (Trimpod)", SKIN_CASSETTE to "Cassette (SideB)")
        fun skinName(id: String) = SKINS.firstOrNull { it.first == id }?.second ?: id
    }
}
