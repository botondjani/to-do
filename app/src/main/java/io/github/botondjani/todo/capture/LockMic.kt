package io.github.botondjani.todo.capture

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import io.github.botondjani.todo.R

/**
 * A mic notification only while the phone is locked: posted when the screen goes off, gone when unlocked.
 * High importance (silent), so it sits at the top of the lock screen: one tap starts recording
 * (CaptureActivity shows over the lock screen; editing still asks to unlock).
 * Screen on/off can only be heard by a running app: if Android stops the app, the mic comes back at its next start.
 */
object LockMic {
    private const val CHANNEL = "lock_mic_top"
    private const val ID = -4
    @Volatile private var enabled = false
    private var listening = false

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                // Up as the screen goes dark (the lock follows); when it lights up again, only if it is really locked
                // (Smart Lock or the lock delay can leave it open, and then no USER_PRESENT comes).
                Intent.ACTION_SCREEN_OFF -> if (enabled) post(context)
                Intent.ACTION_SCREEN_ON -> if (enabled && locked(context)) post(context) else cancel(context)
                Intent.ACTION_USER_PRESENT -> cancel(context)
            }
        }
    }

    fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.deleteNotificationChannel("lock_mic")
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Mikrofon a zárolt képernyőn", NotificationManager.IMPORTANCE_HIGH).apply {
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            },
        )
    }

    /** Follows the setting; listens to the screen only while it's on. */
    fun update(context: Context, on: Boolean) {
        val app = context.applicationContext
        enabled = on
        if (on && !listening) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(app, screen, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            listening = true
        } else if (!on && listening) {
            app.unregisterReceiver(screen)
            listening = false
        }
        if (on && locked(app)) post(app) else cancel(app)
    }

    private fun locked(context: Context) = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun cancel(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID)

    private fun post(context: Context) {
        val capture = PendingIntent.getActivity(
            context, 0, Intent(context, CaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground) // the app's tick, like its other notifications
            .setContentTitle("Mondd be, mit kell tenni")
            .setContentText("Koppints a hangrögzítéshez.")
            .setContentIntent(capture)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setWhen(System.currentTimeMillis()) // newest of its rank: on top
            .build()
        context.getSystemService(NotificationManager::class.java).notify(ID, notification)
    }
}
