package com.nxextras.reader

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.Settings
import android.system.Os
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.nxextras.core.Pad
import org.libsdl.app.SDLActivity
import org.libsdl.app.SDLControllerManager
import java.io.File

/**
 * Reader: SDLReader (Helaas/SDLReader-brick v2.5.3, bf4f0f7, AGPL-3.0) itself, built for Android with the same
 * MuPDF and switches as the Brick build, so its file browser, reading views, menus and settings are the pak's own.
 * This activity does what the pak's launch.sh does (paths, first-run manual, -b) and turns NX Extras' Pad keys into
 * the Brick's controller (see cpp/reader/android_main.cpp), so B fits width, A zooms out, X zooms in, Y rotates,
 * L1/R1 turn pages, L2/R2 jump 10, L1+R1 opens the reading style menu, START/SELECT mirror and MENU quits.
 * It runs in its own process (":reader"), as the pak runs as its own program.
 */
class ReaderActivity : SDLActivity() {
    companion object {
        /** kind 0 button (raw index, 0/1), 1 axis (index, value), 2 hat (bits). */
        @JvmStatic external fun nativePad(kind: Int, index: Int, value: Int)

        // The Brick's raw controller layout (TrimUI Player1)
        private const val B_B = 0; private const val B_A = 1; private const val B_Y = 2; private const val B_X = 3
        private const val B_L1 = 4; private const val B_R1 = 5; private const val B_SELECT = 6; private const val B_START = 7
        private const val B_MENU = 8
        private const val AX_LT = 2; private const val AX_RT = 5
        private const val HAT_UP = 1; private const val HAT_RIGHT = 2; private const val HAT_DOWN = 4; private const val HAT_LEFT = 8
    }

    private var ready = false
    private var hatKeys = 0
    private var hatMotion = 0

    override fun getLibraries() = arrayOf("SDL2", "SDL2_ttf", "main")

    override fun onCreate(savedInstanceState: Bundle?) {
        val dir = unpack()
        val home = File(super.getFilesDir(), "reader-home").apply { mkdirs() }
        Os.setenv("NXX_READER_DIR", dir.absolutePath, true)
        Os.setenv("HOME", home.absolutePath, true)
        Os.setenv("SDL_READER_STATE_DIR", home.absolutePath, true)
        Os.setenv("SDL_READER_DEFAULT_DIR", libraryRoot(), true)
        Os.setenv("PLATFORM", "tg5040", true)
        if (File(home, "trace").exists()) Os.setenv("NXX_READER_TRACE", "1", true)
        SDLControllerManager.nxOnlyVirtualPads = true   // the Brick pad below is the reader's only controller
        super.onCreate(savedInstanceState)
        if (!Environment.isExternalStorageManager()) {
            // The browser walks the SD card like the Brick's; Android needs "All files access" for that. The install
            // script grants it; otherwise ask once here, then open Reader again.
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            finish()
            return
        }
        ready = true
        hideBars()
    }

    // On the Brick each launch is a fresh process; the reader has its own (":reader"), so end it with the activity
    // and the next launch starts clean, with no SDL or MuPDF state left over from the last session.
    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) android.os.Process.killProcess(android.os.Process.myPid())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    /** Full screen like every NX Extras tool (SDL leaves a resizable window's bars alone). */
    private fun hideBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    /** The SD card's root, as /mnt/SDCARD is on the Brick; internal storage when there is no card. */
    private fun libraryRoot(): String {
        val sm = getSystemService(StorageManager::class.java)
        val card = sm.storageVolumes.firstOrNull { it.isRemovable && it.state == Environment.MEDIA_MOUNTED }?.directory
        return (card ?: Environment.getExternalStorageDirectory()).absolutePath
    }

    /** fonts/ and res/ beside the "binary", as in the pak; refreshed when the app is updated. */
    // SDL opens relative paths (TTF_OpenFont("fonts/Roboto-Regular.ttf")) against getFilesDir(),
    // not the working directory as on the Brick, so this process reports the pak folder as its files dir.
    override fun getFilesDir(): File = File(super.getFilesDir(), "reader")

    private fun unpack(): File {
        val dir = filesDir
        val stamp = File(dir, ".stamp")
        val want = packageManager.getPackageInfo(packageName, 0).lastUpdateTime.toString()
        if (stamp.takeIf { it.exists() }?.readText() == want) return dir
        dir.deleteRecursively()
        fun copy(path: String) {
            val kids = assets.list(path) ?: emptyArray()
            if (kids.isEmpty()) {
                val out = File(dir, path.removePrefix("reader/"))
                out.parentFile?.mkdirs()
                assets.open(path).use { i -> out.outputStream().use { o -> i.copyTo(o) } }
            } else kids.forEach { copy("$path/$it") }
        }
        copy("reader")
        stamp.writeText(want)
        return dir
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val pad = Pad.from(event.keyCode) ?: return super.dispatchKeyEvent(event)
        if (!ready) return true
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return true
        if (event.repeatCount > 0) return true   // the pad holds a button down; SDLReader times holds itself
        val down = event.action == KeyEvent.ACTION_DOWN
        val v = if (down) 1 else 0
        when (pad) {
            Pad.A -> nativePad(0, B_A, v)
            Pad.B -> nativePad(0, B_B, v)
            Pad.X -> nativePad(0, B_X, v)
            Pad.Y -> nativePad(0, B_Y, v)
            Pad.L1 -> nativePad(0, B_L1, v)
            Pad.R1 -> nativePad(0, B_R1, v)
            Pad.SELECT -> nativePad(0, B_SELECT, v)
            Pad.START -> nativePad(0, B_START, v)
            Pad.MENU -> nativePad(0, B_MENU, v)
            Pad.L2 -> nativePad(1, AX_LT, if (down) 32767 else -32768)
            Pad.R2 -> nativePad(1, AX_RT, if (down) 32767 else -32768)
            Pad.UP, Pad.DOWN, Pad.LEFT, Pad.RIGHT -> {
                val bit = when (pad) { Pad.UP -> HAT_UP; Pad.DOWN -> HAT_DOWN; Pad.LEFT -> HAT_LEFT; else -> HAT_RIGHT }
                hatKeys = if (down) hatKeys or bit else hatKeys and bit.inv()
                nativePad(2, 0, hatKeys or hatMotion)
            }
        }
        return true
    }

    /** Sticks, analog triggers and hat D-pads of the built-in controller go to the same pad. */
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val joy = event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.isFromSource(InputDevice.SOURCE_GAMEPAD)
        if (!joy || event.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(event)
        if (!ready) return true
        fun ax(a: Int) = (event.getAxisValue(a).coerceIn(-1f, 1f) * 32767f).toInt()
        fun trig(vararg a: Int) = (a.maxOf { event.getAxisValue(it) }.coerceIn(0f, 1f) * 65535f - 32768f).toInt()
        nativePad(1, 0, ax(MotionEvent.AXIS_X))
        nativePad(1, 1, ax(MotionEvent.AXIS_Y))
        nativePad(1, 3, ax(MotionEvent.AXIS_Z))
        nativePad(1, 4, ax(MotionEvent.AXIS_RZ))
        nativePad(1, AX_LT, trig(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE))
        nativePad(1, AX_RT, trig(MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS))
        val hx = event.getAxisValue(MotionEvent.AXIS_HAT_X); val hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        hatMotion = (if (hx < -0.5f) HAT_LEFT else if (hx > 0.5f) HAT_RIGHT else 0) or
            (if (hy < -0.5f) HAT_UP else if (hy > 0.5f) HAT_DOWN else 0)
        nativePad(2, 0, hatKeys or hatMotion)
        return true
    }
}
