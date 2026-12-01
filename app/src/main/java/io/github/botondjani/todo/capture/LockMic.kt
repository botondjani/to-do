package io.github.botondjani.todo.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import io.github.botondjani.todo.R

/**
 * A quiet notification that stays up with a mic, also on the lock screen: one tap starts recording
 * (CaptureActivity shows over the lock screen; editing still asks to unlock).
 */
object LockMic {
    private const val CHANNEL = "lock_mic"
    private const val ID = -4

    fun update(context: Context, on: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!on) {
            manager.cancel(ID)
            return
        }
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Mikrofon a zárolt képernyőn", NotificationManager.IMPORTANCE_LOW).apply {
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setShowBadge(false)
            },
        )
        val capture = PendingIntent.getActivity(
            context, 0, Intent(context, CaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Mondd be, mit kell tenni")
            .setContentText("Koppints a hangrögzítéshez.")
            .setContentIntent(capture)
            .addAction(Notification.Action.Builder(null, "Hangrögzítés", capture).setAuthenticationRequired(false).build())
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
        manager.notify(ID, notification)
    }
}
