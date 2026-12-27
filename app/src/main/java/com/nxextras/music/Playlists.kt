package com.nxextras.music

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject

/** Saved playlists (name -> track ids), shared by every skin. */
class Playlists(ctx: Context) {
    data class Pl(val name: String, val ids: List<Long>)
    private val p = ctx.getSharedPreferences("playlists", Context.MODE_PRIVATE)
    val all = mutableStateListOf<Pl>()

    init {
        val o = JSONObject(p.getString("all", "{}") ?: "{}")
        o.optJSONArray("order")?.let { order ->
            for (i in 0 until order.length()) {
                val n = order.getString(i)
                val a = o.optJSONArray(n) ?: JSONArray()
                all += Pl(n, (0 until a.length()).map { a.getLong(it) })
            }
        }
    }

    private fun save() {
        val o = JSONObject()
        o.put("order", JSONArray(all.map { it.name }))
        all.forEach { o.put(it.name, JSONArray(it.ids)) }
        p.edit().putString("all", o.toString()).apply()
    }

    fun create(): Pl {
        var n = all.size + 1
        while (all.any { it.name == "Playlist $n" }) n++
        return Pl("Playlist $n", emptyList()).also { all += it; save() }
    }
    /** A named playlist; null when one of that name exists. */
    fun create(name: String): Pl? {
        if (all.any { it.name.equals(name, true) }) return null
        return Pl(name, emptyList()).also { all += it; save() }
    }
    fun rename(old: String, new: String): Boolean {
        val i = all.indexOfFirst { it.name == old }
        if (i < 0 || all.any { it.name.equals(new, true) && it.name != old }) return false
        all[i] = all[i].copy(name = new); save(); return true
    }
    fun add(name: String, ids: List<Long>) { val i = all.indexOfFirst { it.name == name }; if (i >= 0) { all[i] = all[i].copy(ids = all[i].ids + ids); save() } }
    fun remove(name: String, index: Int) { val i = all.indexOfFirst { it.name == name }; if (i >= 0) { all[i] = all[i].copy(ids = all[i].ids.filterIndexed { k, _ -> k != index }); save() } }
    fun delete(name: String) { all.removeAll { it.name == name }; save() }
    fun tracks(pl: Pl, lib: Library?): List<Track> = pl.ids.mapNotNull { lib?.byId?.get(it) }
}
