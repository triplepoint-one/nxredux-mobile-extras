package com.nxextras.lights

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nxextras.core.Shared
import com.nxextras.keys.Helper
import kotlin.concurrent.thread

/** Puts your look back after a restart when there's no helper to do it. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED || Helper.on(ctx)) return
        val c = Shared.lights(ctx)
        if (alone(c) == Show.Theirs) return
        val r = goAsync()
        thread {
            val engine = LightsEngine(LedDriver(), Shared.lightsNote(ctx))
            // TrimUI sets its own lights around the same time, so once isn't enough.
            for (wait in listOf(0L, 3000L, 5000L)) { Thread.sleep(wait); engine.show(alone(c), c.look, c.info, force = true) }
            r.finish()
        }
    }
}
