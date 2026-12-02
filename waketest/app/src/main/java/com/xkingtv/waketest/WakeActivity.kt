package com.xkingtv.waketest

import android.app.Activity
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.View
import android.view.WindowManager
import android.widget.TextView

/**
 * Replicates the XKing TV NI keep-screen-on mechanism in isolation:
 * FLAG_KEEP_SCREEN_ON + SCREEN_BRIGHT wake lock + active MediaSession in
 * PLAYING state (updated periodically like a real player).
 */
class WakeActivity : Activity() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var session: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())
    private var position = 0L
    private lateinit var status: TextView

    private val tick = object : Runnable {
        override fun run() {
            position += 5000
            session?.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY_PAUSE)
                    .setState(PlaybackState.STATE_PLAYING, position, 1.0f, System.currentTimeMillis())
                    .build()
            )
            status.post {
                status.text = "holding @ ${android.os.SystemClock.currentThreadTimeMillis()}\n" +
                    "pos=$position\n${java.text.SimpleDateFormat("HH:mm:ss").format(java.util.Date())}"
            }
            handler.postDelayed(this, 5000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status = TextView(this).apply {
            text = "starting…"
            textSize = 28f
            setTextColor(0xFF00FF00.toInt())
            setBackgroundColor(0xFF000000.toInt())
            gravity = android.view.Gravity.CENTER
        }
        setContentView(status)
        val decor = window.decorView
        decor.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    override fun onResume() {
        super.onResume()
        val pm = getSystemService(PowerManager::class.java)
        runCatching {
            wakeLock?.takeIf { it.isHeld }?.release()
            wakeLock = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ON_AFTER_RELEASE,
                "XKingTVNI:waketest"
            ).apply { acquire(4 * 60 * 60 * 1000L) }
        }
        runCatching {
            session?.release()
            val s = MediaSession(this, "XKingTVNIWakeTest")
            s.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY_PAUSE)
                    .setState(PlaybackState.STATE_PLAYING, 0, 1.0f, System.currentTimeMillis())
                    .build()
            )
            s.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "XKingTVNI wake test")
                    .build()
            )
            s.isActive = true
            session = s
        }
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        runCatching {
            session?.release()
            wakeLock?.takeIf { it.isHeld }?.release()
        }
        session = null
        wakeLock = null
        super.onPause()
    }
}
