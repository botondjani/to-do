package io.github.botondjani.todo.notify

import io.github.botondjani.todo.data.stuckTodos
import io.github.botondjani.todo.data.complete
import io.github.botondjani.todo.data.rolledForward
import android.app.AlarmManager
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
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemStatus
import io.github.botondjani.todo.data.nextChecklistAt
import io.github.botondjani.todo.data.nextReviewAt
import java.time.LocalDate
import io.github.botondjani.todo.ui.deadlineLabel
import io.github.botondjani.todo.ui.timeLabel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

internal const val REMINDER_CHANNEL = "reminders"
private const val CHANNEL = REMINDER_CHANNEL
private const val MORNING_GROUP = "morning"
private const val EXTRA_ITEM = "itemId"
private const val EXTRA_REVIEW = "review"
private const val REVIEW_ID = -1
private const val EVENING_ID = -2

/** One exact alarm at a time: the next reminder or morning summary. Recomputed whenever data or settings change. */
object Reminders {
    // Serialized so a run with stale data can't finish last and cancel a needed alarm.
    private val lock = Mutex()

    suspend fun schedule(context: Context) = lock.withLock {
        val app = context.applicationContext as App
        // Baseline for the weekly review: never fire one that passed before install.
        if (app.settings.current().lastReview == null) app.settings.update { it.copy(lastReview = LocalDate.now()) }
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now()
        val settings = app.settings.current()
        // A repeating todo left undone moves to today, with today's reminder; a wake-up just after midnight does it in time.
        val open = app.db.dao().openTodosNow()
        open.forEach { item -> item.rolledForward(now, zone)?.let { app.db.dao().upsert(it) } }
        val rollAt = now.toLocalDate().plusDays(1).atTime(0, 1).takeIf { open.any { it.repeatDays != 0 } }
        // The checklist ignores quiet hours, so it isn't shifted by them.
        val checklistAt = if (app.db.dao().checklistItems().first().isNotEmpty()) nextChecklistAt(now, settings.checklistTime) else null
        // The evening check is asked for at a set time (22:00 by default), so quiet hours don't move it either.
        val next = listOfNotNull(nextAlarm(app.db.dao().openTodosNow(), settings, now, zone), checklistAt, nextEveningAt(now, settings).takeIf { settings.eveningOn }, rollAt).minOrNull()
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(
            context, 0, Intent(context, AlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (next == null) {
            alarms.cancel(pending)
        } else {
            val at = next.atZone(zone).toInstant().toEpochMilli()
            // Exact alarms can be switched off by the user (Android 12); then a few minutes late beats not at all.
            if (alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        }
    }

    /** Alarm rang: show what is due (unless quiet now), then arm the next alarm. */
    suspend fun fire(context: Context) {
        val app = context.applicationContext as App
        val dao = app.db.dao()
        val settings = app.settings.current()
        val now = LocalDateTime.now()
        if (nextAllowed(now, settings) == now) {
            val items = dao.openTodosNow()
            val categories = dao.categories().first().associateBy { it.id }
            items.filter { it.remindAt?.let { at -> at <= Instant.now() } == true }.forEach {
                post(context, it, categories[it.categoryId], group = null)
                // The heads-up was the first; the moment itself still rings.
                dao.upsert(it.copy(remindAt = reminderTimes(it, ZoneId.systemDefault()).firstOrNull { t -> t > Instant.now() }))
            }
            val today = now.toLocalDate()
            if (now.toLocalTime() >= MORNING && (settings.lastMorning == null || settings.lastMorning < today)) {
                // Late (phone off, long quiet time): skip today's summary rather than ping in the afternoon.
                val morning = if (now.toLocalTime() < MORNING_END) morningItems(items, today) else emptyList()
                morning.forEach { post(context, it, categories[it.categoryId], MORNING_GROUP) }
                if (morning.size > 1) postMorningSummary(context, morning)
                // Weekly habits running out of week: a nudge with "Megvan".
                if (now.toLocalTime() < MORNING_END) HabitNudge.post(context)
                app.settings.update { it.copy(lastMorning = today) }
            }
            val review = nextReviewAt(now, settings.reviewDay, settings.reviewTime, settings.lastReview)
            if (settings.reviewOn && review <= now) {
                postReview(context, stuckTodos(items, now).size)
                app.settings.update { it.copy(lastReview = review.toLocalDate()) }
            }
        }
        val today = now.toLocalDate()
        if (now.toLocalTime() >= settings.eveningTime && (settings.lastEvening == null || settings.lastEvening < today)) {
            val muted = settings.muteUntil?.let { now < it } == true
            val due = eveningItems(dao.openTodosNow(), today)
            if (settings.eveningOn && !muted && due.isNotEmpty()) postEvening(context, due)
            app.settings.update { it.copy(lastEvening = today) }
        }
        ChecklistNotifier.refresh(context)
        schedule(context)
    }

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Emlékeztetők", NotificationManager.IMPORTANCE_HIGH),
        )
    }

    /** Works on every API level (POST_NOTIFICATIONS only exists from Android 13). */
    fun canNotify(context: Context) = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    fun post(context: Context, item: Item, category: Category?, group: String?) {
        if (!canNotify(context)) return
        val decide = needsDecision(item)
        val deadline = item.deadlineDate?.let { d -> item.deadlineTime?.let { d.atTime(it) } }
        val soon = deadline != null && deadline > LocalDateTime.now().plusMinutes(2) && deadline <= LocalDateTime.now().plusMinutes(61)
        val due = deadline != null && !soon && deadline > LocalDateTime.now().minusMinutes(5) && deadline <= LocalDateTime.now().plusMinutes(2)
        val appointmentNow = item.scheduledAt?.let { it > LocalDateTime.now().minusMinutes(5) && it <= LocalDateTime.now().plusMinutes(2) } == true
        val appointmentSoon = item.scheduledAt?.let { it > LocalDateTime.now().plusMinutes(2) && it <= LocalDateTime.now().plusMinutes(61) } == true
        val text = when {
            decide -> "Már ${item.postponeCount}× halasztottad. Mi legyen vele?"
            appointmentNow -> "Most: ${timeLabel(item.scheduledAt.toLocalTime())}"
            appointmentSoon -> "Hamarosan: ${timeLabel(item.scheduledAt.toLocalTime())}"
            due -> "Most: ${timeLabel(deadline.toLocalTime())}"
            soon -> "Hamarosan lejár: ${timeLabel(deadline.toLocalTime())}"
            else -> listOfNotNull(
                item.scheduledAt?.let { deadlineLabel(it.toLocalDate(), it.toLocalTime(), LocalDateTime.now().toLocalDate()) },
                item.deadlineDate?.let { "határidő: " + deadlineLabel(it, item.deadlineTime, LocalDateTime.now().toLocalDate()) },
                category?.name,
            ).joinToString(" · ")
        }
        val actions = if (decide) {
            listOf(Action.SPLIT to "Bontsd kisebbre", Action.LATER_RESET to "Későbbre", Action.DELETE to "Töröld")
        } else {
            listOf(Action.DONE to "Kész", Action.LATER to "Később", Action.TOMORROW to "Holnap")
        }
        val builder = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(item.title)
            .setContentText(text)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openItem(context, item.id))
        group?.let(builder::setGroup)
        actions.forEach { (action, label) ->
            val intent = if (action == Action.SPLIT) openItem(context, item.id) else actionIntent(context, item.id, action)
            builder.addAction(Notification.Action.Builder(null, label, intent).build())
        }
        context.getSystemService(NotificationManager::class.java).notify(item.id.toInt(), builder.build())
    }

    private fun postMorningSummary(context: Context, items: List<Item>) {
        val style = Notification.InboxStyle().also { s -> items.forEach { s.addLine(it.title) } }
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Ma esedékes: ${items.size}")
            .setStyle(style)
            .setGroup(MORNING_GROUP)
            .setGroupSummary(true)
            .setAutoCancel(true)
            .setContentIntent(openItem(context, 0))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(0, notification)
    }

    private fun postEvening(context: Context, items: List<Item>) {
        if (!canNotify(context)) return
        val style = Notification.InboxStyle().also { s -> items.forEach { s.addLine(it.title) } }
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Még ma: ${items.size} teendő")
            .setContentText(items.joinToString(", ") { it.title })
            .setStyle(style)
            .setAutoCancel(true)
            .setContentIntent(openItem(context, 0))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(EVENING_ID, notification)
    }

    private fun postReview(context: Context, stuck: Int) {
        if (!canNotify(context)) return
        val open = PendingIntent.getActivity(
            context, REVIEW_ID,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_REVIEW, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Heti összegzés")
            .setContentText("Öt perc, és tiszta a jövő hét." + if (stuck > 0) " $stuck elakadt teendő vár döntésre." else "")
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(REVIEW_ID, notification)
    }

    fun isReview(intent: Intent?) = intent?.getBooleanExtra(EXTRA_REVIEW, false) == true

    fun openItemIntent(context: Context, itemId: Long): Intent =
        Intent(context, MainActivity::class.java).putExtra(EXTRA_ITEM, itemId).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)

    private fun openItem(context: Context, itemId: Long): PendingIntent = PendingIntent.getActivity(
        context, itemId.toInt(), openItemIntent(context, itemId), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun actionIntent(context: Context, itemId: Long, action: Action): PendingIntent = PendingIntent.getBroadcast(
        context, itemId.toInt() * 8 + action.ordinal,
        Intent(context, ActionReceiver::class.java).setAction(action.name).putExtra(EXTRA_ITEM, itemId),
        PendingIntent.FLAG_IMMUTABLE,
    )

    fun itemIdFrom(intent: Intent?): Long? = intent?.getLongExtra(EXTRA_ITEM, 0L)?.takeIf { it > 0 }
}

enum class Action { DONE, LATER, TOMORROW, SPLIT, LATER_RESET, DELETE }

/** Runs [block] off the main thread and keeps the receiver alive until it finishes. */
private fun BroadcastReceiver.async(context: Context, block: suspend (App) -> Unit) {
    val app = context.applicationContext as App
    val pending = goAsync()
    app.scope.launch {
        try {
            block(app)
        } finally {
            pending.finish()
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async(context) { Reminders.fire(context) }
}

/** Boot / app update clear alarms. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        async(context) { Reminders.schedule(context) }
    }
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async(context) { app ->
        val id = Reminders.itemIdFrom(intent) ?: return@async
        val dao = app.db.dao()
        val item = dao.item(id) ?: return@async
        val now = LocalDateTime.now()
        val zone = ZoneId.systemDefault()
        when (Action.valueOf(intent.action ?: return@async)) {
            Action.DONE -> dao.complete(item)
            Action.LATER -> dao.upsert(postpone(item, now, zone, tomorrow = false))
            Action.TOMORROW -> dao.upsert(postpone(item, now, zone, tomorrow = true))
            Action.LATER_RESET -> dao.upsert(postpone(item, now, zone, tomorrow = true).copy(postponeCount = 0))
            Action.DELETE -> app.deleteItem(item)
            Action.SPLIT -> Unit
        }
        context.getSystemService(NotificationManager::class.java).cancel(id.toInt())
    }
}
