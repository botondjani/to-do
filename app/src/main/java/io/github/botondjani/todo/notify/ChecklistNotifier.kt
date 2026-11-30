package io.github.botondjani.todo.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.botondjani.todo.App
import io.github.botondjani.todo.MainActivity
import io.github.botondjani.todo.R
import io.github.botondjani.todo.data.ChecklistTick
import io.github.botondjani.todo.data.checklistOpen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

private const val CHANNEL = "checklist"
private const val GROUP = "checklist"
private const val SUMMARY_ID = -999
private const val EXTRA_CHECK = "checklistItemId"

/**
 * Morning checklist: from the start time every unticked item is an ongoing notification with "Megvan",
 * until ticked. Ignores quiet hours and mute on purpose; silent, but blinks where the phone has a light.
 */
object ChecklistNotifier {
    private fun id(itemId: Long) = -1000 - itemId.toInt()

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, "Reggeli lista", NotificationManager.IMPORTANCE_DEFAULT).apply {
            setSound(null, null) // don't wake you at 6
            enableVibration(false)
            enableLights(true)
            lightColor = 0xFFFF5B2E.toInt()
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** Makes the shade match the list: post what's open, remove what's ticked. */
    suspend fun refresh(context: Context) {
        val app = context.applicationContext as App
        val dao = app.db.dao()
        val now = LocalDateTime.now()
        dao.pruneChecklist(now.toLocalDate())
        val open = checklistOpen(now, app.settings.current().checklistTime, dao.checklistItems().first(), dao.checklistTicks().first())
        val manager = context.getSystemService(NotificationManager::class.java)
        val keep = open.map { id(it.id) }.toSet() + if (open.size > 1) setOf(SUMMARY_ID) else emptySet()
        manager.activeNotifications.filter { (it.id <= -1000 || it.id == SUMMARY_ID) && it.id !in keep }.forEach { manager.cancel(it.id) }
        if (!Reminders.canNotify(context)) return
        val openApp = PendingIntent.getActivity(
            context, SUMMARY_ID, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        open.forEach { item ->
            val tick = PendingIntent.getBroadcast(
                context, id(item.id),
                Intent(context, ChecklistReceiver::class.java).putExtra(EXTRA_CHECK, item.id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(item.title)
                .setContentText("Ne hagyd otthon!")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setGroup(GROUP)
                .setContentIntent(openApp)
                .addAction(Notification.Action.Builder(null, "Megvan", tick).build())
                .build()
            manager.notify(id(item.id), notification)
        }
        if (open.size > 1) {
            val style = Notification.InboxStyle().also { s -> open.forEach { s.addLine(it.title) } }
            val summary = Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Ne hagyd otthon: ${open.size}")
                .setStyle(style)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setGroup(GROUP)
                .setGroupSummary(true)
                .setContentIntent(openApp)
                .build()
            manager.notify(SUMMARY_ID, summary)
        }
    }
}

/** "Megvan" on a checklist notification. */
class ChecklistReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val itemId = intent.getLongExtra(EXTRA_CHECK, 0L).takeIf { it > 0 } ?: return
        val app = context.applicationContext as App
        val pending = goAsync()
        app.scope.launch {
            try {
                app.db.dao().tick(ChecklistTick(itemId, LocalDate.now()))
                ChecklistNotifier.refresh(context)
            } finally {
                pending.finish()
            }
        }
    }
}
