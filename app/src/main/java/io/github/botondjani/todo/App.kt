package io.github.botondjani.todo

import android.app.Application
import androidx.room.Room
import io.github.botondjani.todo.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class App : Application() {
    val db by lazy { Room.databaseBuilder(this, AppDatabase::class.java, "todo.db").build() }

    /** Writes outlive the screen that started them. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}
