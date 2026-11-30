package io.github.botondjani.todo.data

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

@Dao
interface AppDao {
    @Query("SELECT * FROM items WHERE type = 'TODO' AND status = 'OPEN'")
    fun openTodos(): Flow<List<Item>>

    @Query("SELECT * FROM items WHERE type = 'TODO' AND status = 'OPEN'")
    suspend fun openTodosNow(): List<Item>

    @Query("SELECT * FROM items WHERE aiPending = 1")
    suspend fun aiPendingItems(): List<Item>

    @Query("SELECT COUNT(*) FROM items WHERE aiPending = 1")
    fun aiPendingCount(): Flow<Int>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun item(id: Long): Item?

    @Query("SELECT * FROM items WHERE type = 'IDEA' AND status = 'OPEN' ORDER BY createdAt DESC")
    fun ideas(): Flow<List<Item>>

    @Upsert
    suspend fun upsert(item: Item)

    @Insert
    suspend fun insert(item: Item): Long

    @Query("UPDATE items SET calendarEventId = :eventId WHERE id = :id")
    suspend fun setCalendarEventId(id: Long, eventId: Long?)

    @Delete
    suspend fun delete(item: Item)

    @Query("SELECT * FROM categories ORDER BY name COLLATE NOCASE")
    fun categories(): Flow<List<Category>>

    @Upsert
    suspend fun upsert(category: Category)

    /** Items of a deleted category go back to the inbox. */
    @Transaction
    suspend fun delete(category: Category) {
        clearCategory(category.id)
        deleteCategory(category)
    }

    @Query("UPDATE items SET categoryId = NULL WHERE categoryId = :categoryId")
    suspend fun clearCategory(categoryId: Long)

    @Delete
    suspend fun deleteCategory(category: Category)

    // Habits

    @Query("SELECT * FROM habits ORDER BY createdAt")
    fun habits(): Flow<List<Habit>>

    @Query("SELECT * FROM habit_logs")
    fun habitLogs(): Flow<List<HabitLog>>

    @Upsert
    suspend fun upsert(habit: Habit)

    @Transaction
    suspend fun delete(habit: Habit) {
        deleteLogs(habit.id)
        deleteSessions(habit.id)
        deleteHabit(habit)
    }

    @Delete
    suspend fun deleteHabit(habit: Habit)

    @Query("DELETE FROM habit_logs WHERE habitId = :habitId")
    suspend fun deleteLogs(habitId: Long)

    @Query("DELETE FROM time_sessions WHERE habitId = :habitId")
    suspend fun deleteSessions(habitId: Long)

    @Insert
    suspend fun insert(log: HabitLog)

    @Query("DELETE FROM habit_logs WHERE habitId = :habitId AND date = :date")
    suspend fun deleteLogs(habitId: Long, date: LocalDate): Int

    /** Pipálás: done today ↔ not done. */
    @Transaction
    suspend fun toggleHabit(habitId: Long, date: LocalDate) {
        if (deleteLogs(habitId, date) == 0) insert(HabitLog(habitId = habitId, date = date))
    }

    // Timer

    @Query("SELECT * FROM time_sessions WHERE endedAt IS NULL LIMIT 1")
    fun runningSession(): Flow<TimeSession?>

    @Query("SELECT * FROM time_sessions WHERE endedAt IS NULL LIMIT 1")
    suspend fun runningSessionNow(): TimeSession?

    @Insert
    suspend fun insert(session: TimeSession)

    @Upsert
    suspend fun upsert(session: TimeSession)

    @Query("SELECT itemId, SUM(endedAt - startedAt) / 1000 AS seconds FROM time_sessions WHERE itemId IS NOT NULL AND endedAt IS NOT NULL GROUP BY itemId")
    fun itemTimes(): Flow<List<ItemTime>>

    /** One timer at a time: starting stops the running one. */
    @Transaction
    suspend fun startTimer(itemId: Long?, habitId: Long?, now: Instant, today: LocalDate) {
        stopTimer(now, today)
        insert(TimeSession(itemId = itemId, habitId = habitId, startedAt = now))
    }

    /** A stopped habit timer counts as done today, with the measured time. */
    @Transaction
    suspend fun stopTimer(now: Instant, today: LocalDate) {
        val session = runningSessionNow() ?: return
        upsert(session.copy(endedAt = now))
        session.habitId?.let { insert(HabitLog(habitId = it, date = today, seconds = (now.toEpochMilli() - session.startedAt.toEpochMilli()) / 1000)) }
    }
}

class Converters {
    @TypeConverter fun fromDate(value: LocalDate?): Long? = value?.toEpochDay()
    @TypeConverter fun toDate(value: Long?): LocalDate? = value?.let(LocalDate::ofEpochDay)
    @TypeConverter fun fromTime(value: LocalTime?): Int? = value?.toSecondOfDay()
    @TypeConverter fun toTime(value: Int?): LocalTime? = value?.let { LocalTime.ofSecondOfDay(it.toLong()) }
    @TypeConverter fun fromDateTime(value: LocalDateTime?): Long? = value?.toEpochSecond(ZoneOffset.UTC)
    @TypeConverter fun toDateTime(value: Long?): LocalDateTime? = value?.let { LocalDateTime.ofEpochSecond(it, 0, ZoneOffset.UTC) }
    @TypeConverter fun fromInstant(value: Instant?): Long? = value?.toEpochMilli()
    @TypeConverter fun toInstant(value: Long?): Instant? = value?.let(Instant::ofEpochMilli)
}

@Database(
    entities = [Category::class, Item::class, Habit::class, HabitLog::class, TimeSession::class],
    version = 5,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5)],
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao
}
