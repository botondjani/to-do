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

    /** Finished since [since] (today's "Ma kész"), newest first. */
    @Query("SELECT * FROM items WHERE status = 'DONE' AND completedAt >= :since ORDER BY completedAt DESC")
    fun doneSince(since: Instant): Flow<List<Item>>

    @Query("SELECT * FROM items WHERE status = 'DONE' AND completedAt >= :since ORDER BY completedAt DESC")
    suspend fun doneSinceNow(since: Instant): List<Item>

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
        clearHabitCategory(category.id)
        deleteCategory(category)
    }

    @Query("UPDATE habits SET categoryId = NULL WHERE categoryId = :categoryId")
    suspend fun clearHabitCategory(categoryId: Long)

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

    @Insert
    suspend fun insert(habit: Habit): Long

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

    // Goals

    @Query("SELECT * FROM goals WHERE completedAt IS NULL ORDER BY targetDate IS NULL, targetDate, createdAt")
    fun openGoals(): Flow<List<Goal>>

    @Query("SELECT * FROM milestones ORDER BY targetDate IS NULL, targetDate, id")
    fun milestones(): Flow<List<Milestone>>

    @Query("SELECT * FROM items WHERE goalId IS NOT NULL")
    fun goalItems(): Flow<List<Item>>

    @Query("SELECT * FROM achievements ORDER BY date DESC, id DESC")
    fun achievements(): Flow<List<Achievement>>

    @Upsert
    suspend fun upsert(goal: Goal)

    @Insert
    suspend fun insertGoal(goal: Goal): Long

    @Upsert
    suspend fun upsert(milestone: Milestone)

    @Insert
    suspend fun insert(achievement: Achievement)

    /** Done: onto the trophy wall. */
    @Transaction
    suspend fun completeGoal(goal: Goal, now: Instant, today: LocalDate) {
        upsert(goal.copy(completedAt = now))
        insert(Achievement(type = AchievementType.GOAL, date = today, title = goal.title, goalId = goal.id))
    }

    /** Its milestones go; its todos stay, unlinked. */
    @Transaction
    suspend fun delete(goal: Goal) {
        unlinkGoal(goal.id)
        deleteMilestones(goal.id)
        deleteGoal(goal)
    }

    @Delete
    suspend fun deleteGoal(goal: Goal)

    @Query("UPDATE items SET goalId = NULL, milestoneId = NULL WHERE goalId = :goalId")
    suspend fun unlinkGoal(goalId: Long)

    @Query("DELETE FROM milestones WHERE goalId = :goalId")
    suspend fun deleteMilestones(goalId: Long)

    @Transaction
    suspend fun delete(milestone: Milestone) {
        unlinkMilestone(milestone.id)
        deleteMilestone(milestone)
    }

    @Delete
    suspend fun deleteMilestone(milestone: Milestone)

    @Query("UPDATE items SET milestoneId = NULL WHERE milestoneId = :milestoneId")
    suspend fun unlinkMilestone(milestoneId: Long)

    // Places

    @Query("SELECT * FROM places ORDER BY name COLLATE NOCASE")
    fun places(): Flow<List<Place>>

    @Insert
    suspend fun insert(place: Place): Long

    @Transaction
    suspend fun delete(place: Place) {
        unlinkPlace(place.id)
        deletePlace(place)
    }

    @Delete
    suspend fun deletePlace(place: Place)

    @Query("UPDATE items SET placeId = NULL WHERE placeId = :placeId")
    suspend fun unlinkPlace(placeId: Long)

    @Query("SELECT * FROM items WHERE placeId = :placeId AND status = 'OPEN' AND type = 'TODO'")
    suspend fun openTodosAt(placeId: Long): List<Item>

    // Steps inside a todo

    @Query("SELECT * FROM steps ORDER BY id")
    fun steps(): Flow<List<Step>>

    @Query("SELECT * FROM steps WHERE itemId = :itemId ORDER BY id")
    fun steps(itemId: Long): Flow<List<Step>>

    @Upsert
    suspend fun upsert(step: Step)

    @Insert
    suspend fun insert(step: Step): Long

    @Delete
    suspend fun delete(step: Step)

    // Documents in "Tudás"

    @Query("SELECT * FROM knowledge_docs ORDER BY id")
    fun docs(): Flow<List<KnowledgeDoc>>

    @Insert
    suspend fun insert(doc: KnowledgeDoc): Long

    @Delete
    suspend fun delete(doc: KnowledgeDoc)

    // Morning checklist

    @Query("SELECT * FROM checklist_items ORDER BY daily DESC, id")
    fun checklistItems(): Flow<List<ChecklistItem>>

    @Query("SELECT * FROM checklist_ticks")
    fun checklistTicks(): Flow<List<ChecklistTick>>

    @Insert
    suspend fun insert(item: ChecklistItem)

    @Insert
    suspend fun insertChecklist(item: ChecklistItem): Long

    @Transaction
    suspend fun delete(item: ChecklistItem) {
        deleteChecklistTicks(item.id)
        deleteChecklistItem(item)
    }

    @Delete
    suspend fun deleteChecklistItem(item: ChecklistItem)

    @Query("DELETE FROM checklist_ticks WHERE itemId = :itemId")
    suspend fun deleteChecklistTicks(itemId: Long)

    @Upsert
    suspend fun tick(tick: ChecklistTick)

    @Delete
    suspend fun untick(tick: ChecklistTick)

    /** Past one-off items and old ticks are no longer needed. */
    @Transaction
    suspend fun pruneChecklist(today: LocalDate) {
        prunePastItems(today)
        pruneTicks(today)
    }

    @Query("DELETE FROM checklist_items WHERE (daily = 0 AND date < :today) OR (daily = 1 AND until < :today)")
    suspend fun prunePastItems(today: LocalDate)

    @Query("DELETE FROM checklist_ticks WHERE date < :today")
    suspend fun pruneTicks(today: LocalDate)

    // Weekly review

    @Query("SELECT * FROM items")
    fun allItems(): Flow<List<Item>>

    @Query("SELECT * FROM time_sessions")
    fun sessions(): Flow<List<TimeSession>>

    @Query("SELECT * FROM weekly_reviews ORDER BY weekStart DESC")
    fun reviews(): Flow<List<WeeklyReview>>

    @Upsert
    suspend fun upsert(review: WeeklyReview)

    /** Closing the review; a best-ever score goes onto the trophy wall. */
    @Transaction
    suspend fun closeReview(review: WeeklyReview, previousBest: Int?, today: LocalDate) {
        upsert(review)
        if (review.score > 0 && (previousBest == null || review.score > previousBest)) {
            insert(Achievement(type = AchievementType.RECORD, date = today, title = "Legjobb hét: ${review.score} pipa"))
        }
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

const val DB_VERSION = 18

@Database(
    entities = [
        Category::class, Item::class, Habit::class, HabitLog::class, TimeSession::class,
        Goal::class, Milestone::class, Achievement::class, WeeklyReview::class, Place::class, ChecklistItem::class, ChecklistTick::class,
        KnowledgeDoc::class, Step::class,
    ],
    version = DB_VERSION,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7), AutoMigration(from = 7, to = 8), AutoMigration(from = 8, to = 9), AutoMigration(from = 9, to = 10), AutoMigration(from = 10, to = 11), AutoMigration(from = 11, to = 12), AutoMigration(from = 12, to = 13), AutoMigration(from = 13, to = 14), AutoMigration(from = 14, to = 15), AutoMigration(from = 15, to = 16), AutoMigration(from = 16, to = 17), AutoMigration(from = 17, to = 18)],
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao
}
