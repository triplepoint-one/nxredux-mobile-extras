package com.nxextras.keys

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.storage.StorageManager
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.TextView
import com.nxextras.core.Pad

/** Stands in front of NX Redux until the memory card is ready, see [CardWait]. See-through, unless it takes a while. */
class CardScreen : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val since = SystemClock.uptimeMillis()
    private var spoken = false
    private val look = object : Runnable {
        override fun run() {
            val waited = SystemClock.uptimeMillis() - since
            val card = card(this@CardScreen)
            if (!CardWait.stay(card, waited)) { over = card == Card.COMING; finish(); return }
            if (!spoken && CardWait.speak(waited)) speak()
            main.postDelayed(this, 100)
        }
    }

    private fun speak() {
        spoken = true
        setContentView(TextView(this).apply {
            text = "Waiting for the memory card…\nB goes on without it"
            typeface = Typeface.createFromAsset(assets, "fonts/MiSans-Semibold.ttf"); textSize = 16f; gravity = Gravity.CENTER
            setTextColor(0xFFB4B4B8.toInt()); setBackgroundColor(Color.BLACK); setLineSpacing(0f, 1.3f)
        })
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        window.insetsController?.let { it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; it.hide(WindowInsets.Type.systemBars()) }
    }

    override fun onResume() { super.onResume(); look.run() }
    override fun onPause() { main.removeCallbacks(look); super.onPause() }

    // A press now would only land in a library that's about to change.
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (spoken && e.action == KeyEvent.ACTION_UP && Pad.from(e.keyCode) == Pad.B) { over = true; finish() }
        return true
    }
    override fun dispatchTouchEvent(e: MotionEvent) = true
    override fun dispatchGenericMotionEvent(e: MotionEvent) = true

    companion object {
        /** See [CardWait.hold]. The helper runs in the same process. */
        var over = false
            private set

        fun card(ctx: Context): Card = CardWait.card(ctx.getSystemService(StorageManager::class.java).storageVolumes.filter { it.isRemovable }.map { it.state })

        fun show(ctx: Context) {
            val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            ctx.startActivity(Intent(ctx, CardScreen::class.java).addFlags(flags))
        }
    }
}
