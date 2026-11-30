package io.github.botondjani.todo.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TimerTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .allowMainThreadQueries().build()
    private val dao = db.dao()
    private val today = LocalDate.of(2026, 11, 30)
    private val t0 = Instant.parse("2026-11-30T10:00:00Z")

    @After fun close() = db.close()

    @Test fun oneTimerAtATimeAndHabitTimerLogsCompletion() = runBlocking {
        val itemId = dao.insert(Item(title = "Riport"))
        dao.upsert(Habit(id = 7, title = "Edzés", timed = true))
        dao.startTimer(itemId, null, t0, today)
        dao.startTimer(null, 7, t0.plusSeconds(600), today) // stops the item timer
        assertEquals(listOf(ItemTime(itemId, 600)), dao.itemTimes().first())
        dao.stopTimer(t0.plusSeconds(600 + 1800), today)
        assertNull(dao.runningSessionNow())
        val log = dao.habitLogs().first().single()
        assertEquals(today, log.date)
        assertEquals(1800, log.seconds)
    }

    @Test fun itemTimeAddsUpSessions() = runBlocking {
        val itemId = dao.insert(Item(title = "Riport"))
        dao.startTimer(itemId, null, t0, today)
        dao.stopTimer(t0.plusSeconds(300), today)
        dao.startTimer(itemId, null, t0.plusSeconds(1000), today)
        dao.stopTimer(t0.plusSeconds(1600), today)
        assertEquals(900L, dao.itemTimes().first().single().seconds)
    }

    @Test fun toggleTicksAndUnticks() = runBlocking {
        dao.upsert(Habit(id = 1, title = "Olvasás"))
        dao.toggleHabit(1, today)
        assertEquals(listOf(today), dao.habitLogs().first().map { it.date })
        dao.toggleHabit(1, today)
        assertEquals(emptyList<HabitLog>(), dao.habitLogs().first())
    }

    @Test fun deletingHabitDropsItsLogs() = runBlocking {
        val habit = Habit(id = 1, title = "Olvasás")
        dao.upsert(habit)
        dao.toggleHabit(1, today)
        dao.delete(habit)
        assertEquals(emptyList<HabitLog>(), dao.habitLogs().first())
    }
}
