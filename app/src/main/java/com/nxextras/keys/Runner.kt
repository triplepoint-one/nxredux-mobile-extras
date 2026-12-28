package com.nxextras.keys

import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import com.nxextras.core.Shared
import kotlin.math.pow
import kotlin.math.roundToInt

/** Does what a shortcut asks for. Called on the helper's work thread, never on the one that answers the buttons. */
class Runner(private val service: AccessibilityService, private val night: () -> Unit) {
    private val audio = service.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var toast: Toast? = null

    fun run(job: Job) = when (job) {
        is Job.Open -> open(job)
        is Job.Run -> run(job.what)
    }

    private fun open(j: Job.Open) {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(ComponentName(j.pkg, j.cls))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try { service.startActivity(i) }
        catch (e: ActivityNotFoundException) { say("${j.name} isn't installed any more") }
        catch (e: SecurityException) { say("${j.name} can't be opened from here") }
    }

    private fun run(what: Do) {
        when (what) {
            Do.LIGHTS -> Shared.changeLights(service) { it.copy(dark = !it.dark) }
            Do.NEXT_LOOK -> {
                val look = Shared.changeLights(service) { if (it.mine && !it.dark) it.step(1) else it.copy(mine = true, dark = false) }.look
                Shared.tell(service, Shared.PREVIEW) { putExtra("look", look.encode()); putExtra("ms", Shared.LOOK_MS) }
                say(look.name)
            }
            Do.PLAY -> media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            Do.NEXT_SONG -> media(KeyEvent.KEYCODE_MEDIA_NEXT)
            Do.LAST_SONG -> media(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            Do.MUTE -> volume(AudioManager.ADJUST_TOGGLE_MUTE)
            Do.VOLUME_UP -> volume(AudioManager.ADJUST_RAISE)
            Do.VOLUME_DOWN -> volume(AudioManager.ADJUST_LOWER)
            Do.BRIGHTER -> brightness(10)
            Do.DARKER -> brightness(-10)
            Do.NIGHT -> night()
            Do.SCREENSHOT -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
            Do.LOCK -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
            Do.HOME -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            Do.RECENTS -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
            Do.QUICK_SETTINGS -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            Do.NOTIFICATIONS -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
        }
    }

    private fun media(code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun volume(how: Int) {
        try { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, how, AudioManager.FLAG_SHOW_UI) } catch (e: SecurityException) {}
    }

    private fun brightness(by: Int) {
        if (!canDim(service)) { say("Screen brightness needs a permission, see Shortcuts"); return }
        val cr = service.contentResolver
        val now = brightnessPercent(Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128))
        val new = ((now + by) / 10.0).roundToInt().coerceIn(0, 10) * 10
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, brightnessValue(new))
        say("Brightness $new %")
    }

    fun say(text: String) = main.post {
        toast?.cancel()
        toast = Toast.makeText(service, text, Toast.LENGTH_SHORT).also { it.show() }
    }

    companion object { fun canDim(ctx: Context) = Settings.System.canWrite(ctx) }
}

/** The other way round from [brightnessValue]. */
fun brightnessPercent(value: Int): Int = (((value.coerceIn(1, 255) - 1) / 254.0).pow(1 / 2.2) * 100).roundToInt()
