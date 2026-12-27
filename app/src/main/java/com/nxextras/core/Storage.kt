package com.nxextras.core

import android.content.Context
import android.os.Environment
import java.io.File

/**
 * Where files go that the paks keep at the SD card's root (the scrobble log, downloaded podcasts). With all-files
 * access (the install script grants it) that is the SD card's root, as on the Brick; without it, NX Extras' own folder
 * on the same card. On a device with no SD card (the emulator) the internal storage stands in for it.
 */
object Storage {
    fun sdRoot(ctx: Context): File {
        val dirs = ctx.getExternalFilesDirs(null).filterNotNull()
        val sd = dirs.firstOrNull { Environment.isExternalStorageRemovable(it) } ?: dirs.firstOrNull() ?: ctx.filesDir
        if (!Environment.isExternalStorageManager()) return sd
        val p = sd.absolutePath
        val i = p.indexOf("/Android/data/")
        return if (i > 0) File(p.substring(0, i)) else sd
    }
}
