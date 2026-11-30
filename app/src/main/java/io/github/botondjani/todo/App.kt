package io.github.botondjani.todo

import android.app.Application
import androidx.room.Room
import io.github.botondjani.todo.data.AppDatabase
import io.github.botondjani.todo.data.SettingsStore
import io.github.botondjani.todo.notify.Reminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class App : Application() {
    val db by lazy { Room.databaseBuilder(this, AppDatabase::class.java, "todo.db").build() }
    val settings by lazy { SettingsStore(this) }

    /** Writes outlive the screen that started them. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        Reminders.createChannel(this)
        // Any change to todos or notification settings re-arms the alarm.
        scope.launch {
            combine(db.dao().openTodos(), settings.notify) { _, _ -> }.collect { Reminders.schedule(this@App) }
        }
    }
}
