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

@Database(entities = [Category::class, Item::class], version = 3, autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)])
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao
}
