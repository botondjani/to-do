package io.github.botondjani.todo.data

import androidx.test.core.app.ApplicationProvider
import io.github.botondjani.todo.App
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepeatTest {
    private val zone = ZoneId.of("Europe/Budapest")
    private val now = LocalDateTime.of(2026, 12, 1, 9, 30) // Tuesday
    private val advent = Item(title = "Adventi kalendárium").startRepeat(EVERY_DAY, LocalDate.of(2026, 12, 24), LocalTime.of(7, 0), now, zone)

    @Test fun startsToday() {
        assertEquals(LocalDate.of(2026, 12, 1), advent.deadlineDate)
        // Today's time has passed: it still reminds (at once), it's today's.
        assertEquals(now.toLocalDate().atTime(7, 0).atZone(zone).toInstant(), advent.remindAt)
    }

    @Test fun nextComesTomorrowAndStopsAtTheEnd() {
        val next = advent.nextRepeat(now, zone)!!
        assertEquals(LocalDate.of(2026, 12, 2), next.deadlineDate)
        assertEquals(LocalDate.of(2026, 12, 2).atTime(7, 0).atZone(zone).toInstant(), next.remindAt)
        assertEquals(0L, next.id)
        assertNull(advent.copy(deadlineDate = LocalDate.of(2026, 12, 24)).nextRepeat(LocalDateTime.of(2026, 12, 24, 8, 0), zone))
    }

    @Test fun weeklyOnItsDay() {
        val monday = 1 shl 0
        assertEquals(LocalDate.of(2026, 12, 7), Item(title = "x").startRepeat(monday, null, null, now, zone).deadlineDate)
    }

    @Test fun missedDayMovesToToday() {
        val missed = advent.copy(deadlineDate = LocalDate.of(2026, 11, 29), remindAt = null)
        val rolled = missed.rolledForward(now, zone)!!
        assertEquals(LocalDate.of(2026, 12, 1), rolled.deadlineDate)
        assertNull(advent.rolledForward(now, zone)) // today's stays
    }

    /** On holiday until Dec 10: the open one moves to Dec 11, and so would the next. */
    @Test fun pausedUntilADay() {
        val held = advent.paused(LocalDate.of(2026, 12, 10), now, zone)
        assertEquals(LocalDate.of(2026, 12, 11), held.deadlineDate)
        assertEquals(LocalDate.of(2026, 12, 11), advent.copy(pausedUntil = LocalDate.of(2026, 12, 10)).nextRepeat(now, zone)!!.deadlineDate)
        assertEquals(LocalDate.of(2026, 12, 1), held.paused(null, now, zone).deadlineDate) // resumed: today again
    }

    @Test fun routineIsNotUrgent() = assertEquals(3, displayedPriority(advent, now.withHour(18)))

    @Test fun tickingMakesTheNextUntickingTakesItBack() = runBlocking {
        val dao = ApplicationProvider.getApplicationContext<App>().db.dao()
        val today = LocalDateTime.now()
        val item = Item(title = "Adventi kalendárium").startRepeat(EVERY_DAY, null, LocalTime.of(7, 0), today, ZoneId.systemDefault())
        val saved = item.copy(id = dao.insert(item))
        dao.complete(saved)
        assertEquals(listOf(today.toLocalDate().plusDays(1)), dao.openTodosNow().map { it.deadlineDate })
        dao.reopen(saved)
        assertEquals(listOf(today.toLocalDate()), dao.openTodosNow().map { it.deadlineDate })
    }
}
