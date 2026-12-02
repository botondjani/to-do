package io.github.botondjani.todo.notify

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.botondjani.todo.App
import io.github.botondjani.todo.MainActivity
import io.github.botondjani.todo.R
import io.github.botondjani.todo.data.Habit
import io.github.botondjani.todo.data.needsNudge
import io.github.botondjani.todo.data.remainingThisWeek
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Morning nudge for weekly habits running out of week ("Edzés: még 2 kell, 3 nap van hátra"), with "Megvan". */
object HabitNudge {
    private const val EXTRA_HABIT = "habitId"

    private fun id(habit: Habit) = -1000 - habit.id.toInt()

    suspend fun post(context: Context) {
        if (!Reminders.canNotify(context)) return
        val dao = (context.applicationContext as App).db.dao()
        val today = LocalDate.now()
        val logs = dao.habitLogs().first()
        dao.habits().first().forEach { habit ->
            val done = logs.filter { it.habitId == habit.id }.map { it.date }.toSet()
            if (!habit.needsNudge(done, today)) return@forEach
            val left = habit.remainingThisWeek(done, today)
            val daysLeft = 7 - (today.dayOfWeek.value - 1)
            val text = if (left >= daysLeft) "Még $left kell a héten: mostantól minden nap." else "Még $left kell a héten, $daysLeft nap van hátra. Ma érdemes."
            val tick = PendingIntent.getBroadcast(
                context, id(habit), Intent(context, HabitDoneReceiver::class.java).putExtra(EXTRA_HABIT, habit.id), PendingIntent.FLAG_IMMUTABLE,
            )
            val open = PendingIntent.getActivity(context, id(habit), Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val notification = Notification.Builder(context, REMINDER_CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(habit.title)
                .setContentText(text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .addAction(Notification.Action.Builder(null, "Megvan", tick).build())
                .build()
            context.getSystemService(NotificationManager::class.java).notify(id(habit), notification)
        }
    }

    /** "Megvan": ticks today (if not yet) and takes the nudge away. */
    fun done(context: Context, habitId: Long) {
        val app = context.applicationContext as App
        app.scope.launch {
            val dao = app.db.dao()
            val today = LocalDate.now()
            if (dao.habitLogs().first().none { it.habitId == habitId && it.date == today }) dao.toggleHabit(habitId, today)
            context.getSystemService(NotificationManager::class.java).cancel(-1000 - habitId.toInt())
        }
    }

    fun habitId(intent: Intent) = intent.getLongExtra(EXTRA_HABIT, 0L).takeIf { it > 0 }
}

class HabitDoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        HabitNudge.habitId(intent)?.let { HabitNudge.done(context, it) }
    }
}
