package com.nxextras.music

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.nxextras.core.ToolActivity
import com.nxextras.music.boombrick.BoombrickSkin
import com.nxextras.music.cassette.CassetteSkin
import com.nxextras.music.classic.ClassicSkin
import com.nxextras.music.nx.NxSkin

/**
 * NX Extras > Music: one engine, several player skins. Each skin keeps its original's screens, buttons and features;
 * switching skin (Settings > Player style, a page over whatever skin is on) keeps the song playing.
 */
class MusicActivity : ToolActivity() {
    private lateinit var music: Music
    private lateinit var prefs: MusicPrefs
    private lateinit var playlists: Playlists
    private var granted by mutableStateOf(false)
    /** The page with the player styles is open, on top of the one in use. */
    private var picking by mutableStateOf(false)
    /** A style was just taken: it opens on the song instead of on its first page. */
    private var taken = false

    override fun onCreate(savedInstanceState: Bundle?) {
        music = Music(this)
        prefs = MusicPrefs(this)
        playlists = Playlists(this)
        super.onCreate(savedInstanceState)
        val perms = buildList {
            add(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        granted = ContextCompat.checkSelfPermission(this, perms[0]) == PackageManager.PERMISSION_GRANTED
        if (!granted) requestPermissions(perms.toTypedArray(), 1) else music.scan()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        if (granted) music.scan()
    }

    override fun onStart() { super.onStart(); music.connect() }
    override fun onStop() { music.release(); super.onStop() }

    /** Leaving the player ends the app, as the pak exits on the Brick; the service keeps any background playback
     *  going, and the next launch starts at the main menu (with its Now Playing row), not where it was left. */
    private fun leave() = finish()

    @Composable
    override fun Content() {
        val pick = { picking = true }
        when (prefs.skin) {
            MusicPrefs.SKIN_CLASSIC -> ClassicSkin(music, prefs, playlists, exit = ::leave, pick = pick, onSong = taken)
            MusicPrefs.SKIN_CASSETTE -> CassetteSkin(music, prefs, exit = ::leave, pick = pick)
            MusicPrefs.SKIN_BOOMBRICK -> BoombrickSkin(music, prefs, exit = ::leave, pick = pick, onSong = taken)
            else -> NxSkin(music, prefs, playlists, exit = ::leave, pick = pick, onSong = taken)
        }
        if (picking) StylePage(MusicPrefs.STYLES, prefs.skin, take = { taken = true; prefs.skin = it }, close = { picking = false })
    }
}
