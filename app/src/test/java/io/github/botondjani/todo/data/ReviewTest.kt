package io.github.botondjani.todo.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReviewTest {
    private val zone = ZoneOffset.UTC
    private val monday = LocalDate.of(2026, 11, 30)
    private fun at(day: Long, hour: Int) = monday.plusDays(day).atTime(hour, 0).toInstant(zone)

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .allowMainThreadQueries().build()

    @After fun close() = db.close()

    @Test fun reviewWeek() {
        assertEquals(monday, reviewWeekStart(monday.plusDays(6), DayOfWeek.SUNDAY)) // on Sunday: this week
        assertEquals(monday.minusWeeks(1), reviewWeekStart(monday.plusDays(1), DayOfWeek.SUNDAY)) // Tuesday: last week
    }

    @Test fun statsOfTheWeek() {
        val items = listOf(
            Item(1, title = "kész a héten", categoryId = 7, status = ItemStatus.DONE, completedAt = at(2, 10)),
            Item(2, title = "kész múlt héten", status = ItemStatus.DONE, completedAt = at(-1, 10)),
            Item(3, title = "nyitott", categoryId = 8),
        )
        val habit = Habit(1, "Edzés", categoryId = 8, frequency = Frequency.WEEKLY, timesPerWeek = 3)
        val logs = listOf(HabitLog(1, 1, monday), HabitLog(2, 1, monday.plusDays(2)), HabitLog(3, 1, monday.minusDays(1)))
        val sessions = listOf(
            TimeSession(1, itemId = 1, startedAt = at(2, 9), endedAt = at(2, 10)), // 1 h on category 7
            TimeSession(2, habitId = 1, startedAt = at(3, 18), endedAt = at(3, 19)), // 1 h on 8
            TimeSession(3, itemId = 3, startedAt = at(4, 8), endedAt = at(4, 10)), // 2 h on 8
            TimeSession(4, itemId = 3, startedAt = at(-2, 8), endedAt = at(-2, 9)), // last week
        )
        val stats = weekStats(monday, items, listOf(habit), logs, sessions, zone)
        assertEquals(listOf(1L), stats.done.map { it.id })
        assertEquals(2, stats.habits.single().done)
        assertEquals(listOf(8L to 10800L, 7L to 3600L), stats.time)
        assertEquals(3, stats.score)
    }

    @Test fun messages() {
        assertEquals("12 pipa a héten. Új rekord!", summaryMessage(12, 10))
        assertEquals("8 pipa a héten. A rekord 10, nincs messze.", summaryMessage(8, 10))
    }

    @Test fun bestWeekGoesToTrophyWall() = runBlocking {
        val dao = db.dao()
        dao.closeReview(WeeklyReview(monday, score = 10), previousBest = null, today = monday)
        dao.closeReview(WeeklyReview(monday.plusWeeks(1), score = 8), previousBest = 10, today = monday)
        dao.closeReview(WeeklyReview(monday.plusWeeks(2), score = 12), previousBest = 10, today = monday)
        assertEquals(listOf("Legjobb hét: 12 pipa", "Legjobb hét: 10 pipa"), dao.achievements().first().map { it.title })
    }
}
