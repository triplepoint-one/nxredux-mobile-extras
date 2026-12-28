package com.nxextras.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Process
import androidx.core.content.ContextCompat
import com.nxextras.keys.KeysConfig
import com.nxextras.lights.Levels
import com.nxextras.lights.LightsConfig
import com.nxextras.lights.LightsEngine
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException

/**
 * What the pages and the helper have in common. They run in different processes, so they share small text files, and a
 * broadcast that never leaves the app says "look again".
 */
object Shared {
    /** Settings changed: read the files again. */
    const val CHANGED = "com.nxextras.CHANGED"
    /** To the helper: the Shortcuts page is open, so only say what you understood. Good for [LEASE_MS]. */
    const val WATCH = "com.nxextras.WATCH"
    /** From the helper: this was pressed. */
    const val SEEN = "com.nxextras.SEEN"
    /** To the helper: the Lights page shows this look for now. Good for [LEASE_MS]. */
    const val PREVIEW = "com.nxextras.PREVIEW"
    /** A page repeats its wish while it's open, so one that crashes doesn't leave the helper waiting. */
    const val LEASE_MS = 3000L
    /** How long a look is shown after flipping to it, before the battery or the music may have the lights again. */
    const val LOOK_MS = 5000L

    private const val LIGHTS = "lights.txt"
    private const val KEYS = "keys.txt"

    fun lights(ctx: Context): LightsConfig = LightsConfig.decode(read(ctx, LIGHTS) ?: "")
    fun keys(ctx: Context): KeysConfig = KeysConfig.decode(read(ctx, KEYS) ?: "")

    /** Reads, changes and saves in one go, because the helper changes things too (lights off, next look). */
    fun changeLights(ctx: Context, change: (LightsConfig) -> LightsConfig): LightsConfig {
        val old = lights(ctx); val new = change(old)
        if (new != old) { write(ctx, LIGHTS, new.encode()); tell(ctx, CHANGED) }
        return new
    }

    fun changeKeys(ctx: Context, change: (KeysConfig) -> KeysConfig): KeysConfig {
        val old = keys(ctx); val new = change(old)
        if (new != old) { write(ctx, KEYS, new.encode()); tell(ctx, CHANGED) }
        return new
    }

    fun read(ctx: Context, name: String): String? = try { File(ctx.filesDir, name).readText() } catch (e: IOException) { null }

    /** Whole or not at all, so a crash halfway leaves the old file. */
    fun write(ctx: Context, name: String, text: String?) {
        val f = File(ctx.filesDir, name)
        if (text == null) { f.delete(); return }
        val new = File(ctx.filesDir, "$name.${Process.myPid()}")
        try { new.writeText(text); new.renameTo(f) } catch (e: IOException) { new.delete() }
    }

    /** TrimUI's lights as they were, kept until they're put back. */
    fun lightsNote(ctx: Context) = object : LightsEngine.Note {
        override fun read() = read(ctx, "lights-before.txt")
        override fun write(text: String?) = write(ctx, "lights-before.txt", text)
    }

    /** The few bytes through which Music tells the helper how loud the bass is. */
    fun levels(ctx: Context): Levels? = try {
        RandomAccessFile(File(ctx.filesDir, "level"), "rw").use { f ->
            if (f.length() < Levels.SIZE) f.setLength(Levels.SIZE.toLong())
            Levels(f.channel.map(FileChannel.MapMode.READ_WRITE, 0, Levels.SIZE.toLong()))
        }
    } catch (e: IOException) { null }

    fun tell(ctx: Context, action: String, fill: Intent.() -> Unit = {}) {
        ctx.sendBroadcast(Intent(action).setPackage(ctx.packageName)
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND or Intent.FLAG_RECEIVER_REGISTERED_ONLY).apply(fill))
    }

    fun listen(ctx: Context, vararg actions: String, on: (Intent) -> Unit): BroadcastReceiver {
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = on(i) }
        ContextCompat.registerReceiver(ctx, r, IntentFilter().apply { actions.forEach(::addAction) }, ContextCompat.RECEIVER_NOT_EXPORTED)
        return r
    }
}

/** Shows whether the helper is running: it holds a lock on a file, and Android lets go of that by itself if the helper dies. */
class HelperLock(ctx: Context) {
    private val file = File(ctx.filesDir, "helper.lock")
    private var held: RandomAccessFile? = null

    /** For the helper. */
    fun hold() {
        if (held != null) return
        val f = try { RandomAccessFile(file, "rw") } catch (e: IOException) { return }
        // A page may be looking at this very moment, so try more than once.
        repeat(20) {
            if (try { f.channel.tryLock() != null } catch (e: Exception) { false }) { held = f; return }
            Thread.sleep(2)
        }
        f.close()
    }

    fun free() { try { held?.close() } catch (e: IOException) {}; held = null }

    /** For the pages. */
    val running: Boolean get() = try {
        RandomAccessFile(file, "rw").use { f -> val l = f.channel.tryLock(); l?.release(); l == null }
    } catch (e: OverlappingFileLockException) { true } catch (e: IOException) { false }
}
