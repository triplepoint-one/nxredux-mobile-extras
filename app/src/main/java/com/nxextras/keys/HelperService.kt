package com.nxextras.keys

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.view.InputDevice
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.nxextras.core.HelperLock
import com.nxextras.core.Shared
import com.nxextras.lights.LightsKeeper
import com.nxextras.lights.Look

/**
 * The helper behind Lights and Shortcuts. Android shows every button to an accessibility service before the app in
 * front gets it, and that's the only way to a shortcut that works inside a game. It runs in a process of its own and
 * its main thread does nothing but answer the buttons; lights and jobs have their own threads.
 */
class HelperService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var lock: HelperLock
    private lateinit var lights: LightsKeeper
    private lateinit var work: Work
    private var keys = KeysConfig()
    private var watchUntil = 0L
    private var front = Front.HOME
    private val outside get() = front == Front.GAME
    private val receivers = ArrayList<BroadcastReceiver>()
    private val presses = Presses { g -> watching || !leaving && g in keys.jobs }
    /** The buttons aren't wanted any more, but one is still held. Until it's let go they all pass by untouched. */
    private var leaving = false
    private val watching get() = SystemClock.uptimeMillis() < watchUntil
    private var up = false

    override fun onServiceConnected() {
        if (up) return
        up = true
        lock = HelperLock(this).apply { hold() }
        lights = LightsKeeper(this)
        keys = Shared.keys(this)
        work = Work(keys.night)
        receivers += Shared.listen(this, Shared.CHANGED, Shared.WATCH, Shared.PREVIEW) { i ->
            when (i.action) {
                Shared.CHANGED -> { keys = Shared.keys(this); filter(); lights.reload(); work.settings(keys.night) }
                Shared.WATCH -> { watchUntil = if (i.getBooleanExtra("on", false)) SystemClock.uptimeMillis() + Shared.LEASE_MS else 0; filter() }
                Shared.PREVIEW -> lights.preview(i.getStringExtra("look")?.let { Look.decode(it) }, i.getLongExtra("ms", 0))
            }
        }
        val battery = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = battery(i) }
        registerReceiver(battery, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { battery(it) }
        receivers += battery
        val screen = object : BroadcastReceiver() {
            // The console may fall asleep right after this, so Android waits until the lights are done.
            override fun onReceive(c: Context, i: Intent) { val r = goAsync(); val on = i.action == Intent.ACTION_SCREEN_ON; work.screen(on); lights.screen(on) { r.finish() } }
        }
        registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) })
        receivers += screen
        val awake = getSystemService(PowerManager::class.java).isInteractive
        lights.screen(awake); work.screen(awake)
        lights.reload(force = true)
        // After a restart TrimUI sets its own lights at some point, so ours are written again a few times.
        if (SystemClock.elapsedRealtime() < 3 * 60_000) for (s in listOf(5L, 15L, 30L, 60L)) main.postDelayed({ if (up) lights.reload(force = true) }, s * 1000)
        waitForCard()
        filter()
    }

    private var waiting = false
    private val cards = object : StorageManager.StorageVolumeCallback() { override fun onStateChanged(v: StorageVolume) = nudgeSoon() }
    private val nudge = Runnable { if (CardWait.nudge(CardScreen.card(this), front)) CardScreen.show(this) }
    private val waited = Runnable { stopWaiting(); filter() }

    /** After a restart NX Redux may be quicker than the memory card, see [CardWait]. */
    private fun waitForCard() {
        val sinceBoot = SystemClock.elapsedRealtime()
        if (!CardWait.cares(sinceBoot, home())) return
        waiting = true
        getSystemService(StorageManager::class.java).registerStorageVolumeCallback(mainExecutor, cards)
        main.postDelayed(waited, CardWait.WATCH_MS - sinceBoot)
        hold()
        nudgeSoon()
    }

    private fun hold() { if (waiting && CardWait.hold(CardScreen.card(this), front, CardScreen.over)) CardScreen.show(this) }

    private fun nudgeSoon() { main.removeCallbacks(nudge); main.postDelayed(nudge, CardWait.NUDGE_MS) }

    private fun stopWaiting() {
        if (!waiting) return
        waiting = false
        getSystemService(StorageManager::class.java).unregisterStorageVolumeCallback(cards)
    }

    private fun battery(i: Intent) {
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val percent = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / scale
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        // On the cable but not charging: the console has decided that it's enough.
        val full = percent >= 100 || status == BatteryManager.BATTERY_STATUS_FULL || status == BatteryManager.BATTERY_STATUS_NOT_CHARGING
        lights.battery(plugged, plugged && full, percent)
    }

    override fun onKeyEvent(e: KeyEvent): Boolean {
        if (e.action != KeyEvent.ACTION_DOWN && e.action != KeyEvent.ACTION_UP) return false
        // A keyboard has an F1 of its own, and whoever plugs one in wants that one.
        if (e.device?.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC) return false
        val a = presses.key(e.keyCode, e.scanCode, e.action == KeyEvent.ACTION_DOWN, e.repeatCount > 0, e.eventTime)
        a.fire?.let(::fire)
        due()
        if (leaving && !presses.held) { main.removeCallbacks(filterAgain); main.postDelayed(filterAgain, 100) }
        return a.taken
    }

    private val tick = Runnable { presses.tick(SystemClock.uptimeMillis())?.let(::fire); due() }
    private fun due() { main.removeCallbacks(tick); presses.next()?.let { main.postAtTime(tick, it) } }

    private fun fire(g: Gesture) {
        if (watching) Shared.tell(this, Shared.SEEN) { putExtra("key", g.key.name); putExtra("way", g.way.name) }
        else keys.jobs[g]?.let { work.run(it) }
    }

    /** Asks Android for buttons only while there's something to do with them. Without that, games never notice the helper. */
    private fun filter() {
        val want = watching || keys.jobs.isNotEmpty() && (keys.inGames || !outside)
        val info = serviceInfo ?: return
        val now = info.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS != 0
        val listen = listen(want, now, presses.held)
        leaving = listen && !want
        val flags = if (listen) AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS else 0
        // Which app is in front only matters when shortcuts stay out of games, and for the memory card after a restart.
        val events = if (!waiting && (keys.inGames || keys.jobs.isEmpty())) 0 else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (info.flags != flags || info.eventTypes != events) { info.flags = flags; info.eventTypes = events; serviceInfo = info; presses.reset() }
        main.removeCallbacks(filterAgain)
        if (watching) main.postAtTime(filterAgain, watchUntil + 20)
    }
    private val filterAgain = Runnable { filter() }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString() ?: return
        val now = front(pkg, e.className?.toString() ?: return) ?: return
        val was = outside
        front = now
        if (was != outside) filter()
        // The helper often starts first, and then NX Redux opens on top of the screen that should cover it.
        hold()
    }

    private val known = HashMap<String, Front?>()
    /** Null for panels, pop-ups and the see-through screen that waits for the card. */
    private fun front(pkg: String, cls: String): Front? = known.getOrPut("$pkg/$cls") {
        if (cls == CardScreen::class.java.name) return@getOrPut null
        try { packageManager.getActivityInfo(ComponentName(pkg, cls), 0) } catch (e: PackageManager.NameNotFoundException) { return@getOrPut null }
        Front.of(pkg, cls, packageName, home())
    }

    private fun home(): String? = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean { down(); return super.onUnbind(intent) }
    override fun onDestroy() { down(); super.onDestroy() }

    private fun down() {
        if (!up) return
        up = false
        stopWaiting()
        receivers.forEach { try { unregisterReceiver(it) } catch (e: IllegalArgumentException) {} }
        receivers.clear()
        main.removeCallbacksAndMessages(null)
        work.stop(); lights.stop(); lock.free()
    }

    /** Jobs and night mode, on a thread of their own. */
    private inner class Work(private var config: NightConfig) {
        private val thread = HandlerThread("work").apply { start() }
        private val h = Handler(thread.looper)
        private val fn = FnSwitch()
        private val night = NightMode(NightConsole(this@HelperService) { lights.night(it) })
        private val runner = Runner(this@HelperService) { night.set(!night.on, config); if (!config.any) say("Night mode isn't set up yet, see Shortcuts, Fn") }
        private var awake = true
        private var was: Boolean? = null

        fun run(j: Job) { h.post { runner.run(j) } }
        fun screen(on: Boolean) { h.post { awake = on; poll.run() } }
        fun settings(n: NightConfig) {
            h.post {
                val changed = n != config
                config = n
                poll.run()
                // Fn may have been on all along with nothing to do until now.
                if (changed && (night.on || was == true)) night.set(true, n)
            }
        }
        fun stop() { h.post { h.removeCallbacksAndMessages(null); night.set(false, config); thread.quitSafely() } }
        private fun say(text: String) { runner.say(text) }

        /** Looks at Fn once a second, and only while the screen is on and Fn has something to do. */
        private val poll: Runnable = object : Runnable {
            override fun run() {
                h.removeCallbacks(this)
                val on = fn.read()
                if (was == null) { night.recover(on == true); was = false }
                if (on != null && on != was) { was = on; night.set(on, config) }
                if (awake && on != null && config.any) h.postDelayed(this, 1000)
            }
        }
    }
}
