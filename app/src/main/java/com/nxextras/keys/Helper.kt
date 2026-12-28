package com.nxextras.keys

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.nxextras.core.HelperLock

/** The helper as Android's settings see it: an accessibility service that's on or off. */
object Helper {
    private fun name(ctx: Context) = ComponentName(ctx.packageName, HelperService::class.java.name)
    private fun enabled(ctx: Context): List<String> =
        (Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").split(':').filter { it.isNotBlank() }

    /** Switched on in Android's settings. */
    fun on(ctx: Context): Boolean = enabled(ctx).any { ComponentName.unflattenFromString(it) == name(ctx) }

    /** On and really there. */
    fun running(ctx: Context): Boolean = HelperLock(ctx).running

    /** Whether the page may switch it itself. The install script gives this permission. */
    fun canSwitch(ctx: Context): Boolean = ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun switch(ctx: Context, on: Boolean) {
        val others = enabled(ctx).filterNot { ComponentName.unflattenFromString(it) == name(ctx) }
        val list = if (on) others + name(ctx).flattenToString() else others
        try {
            Settings.Secure.putString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list.joinToString(":"))
            Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, if (list.isEmpty()) 0 else 1)
        } catch (e: SecurityException) { /* the page checks canSwitch first */ }
    }

    /** Android's own page for it, for an install without the script. */
    fun openSettings(ctx: Context) {
        try { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {}
    }
}
