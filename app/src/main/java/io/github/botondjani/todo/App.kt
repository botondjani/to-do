package io.github.botondjani.todo

import io.github.botondjani.todo.ai.onUsage
import io.github.botondjani.todo.data.looksQuick
import android.app.Application
import androidx.room.Room
import io.github.botondjani.todo.ai.AiWorker
import io.github.botondjani.todo.capture.updateWidgets
import io.github.botondjani.todo.calendar.CalendarSync
import io.github.botondjani.todo.data.AppDatabase
import io.github.botondjani.todo.data.DB_NAME
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.location.Geofences
import io.github.botondjani.todo.data.SettingsStore
import io.github.botondjani.todo.notify.ChecklistNotifier
import io.github.botondjani.todo.notify.Reminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class App : Application() {
    val db by lazy { Room.databaseBuilder(this, AppDatabase::class.java, DB_NAME).build() }
    val settings by lazy { SettingsStore(this) }

    /** Writes outlive the screen that started them. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        Reminders.createChannel(this)
        ChecklistNotifier.createChannel(this)
        io.github.botondjani.todo.capture.Voice.createChannel(this)
        io.github.botondjani.todo.capture.LockMic.createChannel(this)
        onUsage = { usd -> scope.launch { settings.addUsage(usd) } }
        // Once: the open todos from before "Gyors" get it too when they sound like a few minutes.
        scope.launch {
            if (!settings.quickChecked()) {
                db.dao().openTodosNow().filter { !it.quick && looksQuick(it.title, it.durationMinutes) }.forEach { db.dao().upsert(it.copy(quick = true)) }
                settings.setQuickChecked()
            }
        }
        // The lock-screen mic follows its setting (also after a reboot: the process starts again).
        scope.launch { settings.lockMic.collect { on -> withContext(Dispatchers.Main) { io.github.botondjani.todo.capture.LockMic.update(this@App, on) } } }
        // Any change to todos or notification settings re-arms the alarm.
        scope.launch {
            combine(db.dao().openTodos(), settings.notify, db.dao().checklistItems()) { _, _, _ -> }.collect { Reminders.schedule(this@App) }
        }
        // The morning checklist in the shade and on the widget follows its items, ticks and start time.
        scope.launch {
            combine(db.dao().checklistItems(), db.dao().checklistTicks(), settings.notify) { _, _, _ -> }.collect {
                ChecklistNotifier.refresh(this@App)
                updateWidgets(this@App)
            }
        }
        // Pending AI work runs once there is a key (WorkManager waits for the network).
        scope.launch {
            combine(db.dao().aiPendingCount(), settings.geminiKey, settings.geminiModel) { count, key, _ -> count > 0 && key != null }
                .collect { if (it) AiWorker.enqueue(this@App) }
        }
        // Arrival reminders follow the todos and the saved places.
        scope.launch {
            combine(db.dao().openTodos(), db.dao().places()) { items, places -> Geofences.watched(items, places) }
                .distinctUntilChanged()
                .collect { Geofences.sync(this@App, it) }
        }
        // Home screen widgets follow todos, habits and categories.
        scope.launch {
            combine(db.dao().openTodos(), db.dao().habitLogs(), db.dao().habits(), db.dao().categories()) { _, _, _, _ -> }
                .collect { updateWidgets(this@App) }
        }
        // Appointments follow the todos into the calendar (also when the calendar choice changes).
        scope.launch {
            combine(db.dao().openTodos(), settings.calendar) { items, _ -> items }.collect { CalendarSync.sync(this@App, it) }
        }
    }

    /** Deleting also removes the todo's calendar event. */
    suspend fun deleteItem(item: Item) {
        db.dao().delete(item)
        item.calendarEventId?.let { CalendarSync.delete(this, it) }
    }
}
