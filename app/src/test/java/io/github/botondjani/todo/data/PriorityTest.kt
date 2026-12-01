package io.github.botondjani.todo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class PriorityTest {
    private val now = LocalDateTime.of(2026, 12, 1, 12, 0)
    private val today = now.toLocalDate()

    private fun item(priority: Int = 3, date: LocalDate? = null, time: LocalTime? = null) =
        Item(title = "x", priority = priority, deadlineDate = date, deadlineTime = time)

    @Test fun noDeadlineKeepsPriority() = assertEquals(2, displayedPriority(item(2), now))

    @Test fun farDeadlineKeepsPriority() = assertEquals(2, displayedPriority(item(2, today.plusDays(2)), now))

    /** "Legkésőbb holnap": today 3, tomorrow morning 4, tomorrow afternoon 5. */
    @Test fun byTomorrow() {
        val item = item(1, today.plusDays(1))
        assertEquals(3, displayedPriority(item, now))
        assertEquals(4, displayedPriority(item, today.plusDays(1).atTime(9, 0)))
        assertEquals(5, displayedPriority(item, today.plusDays(1).atTime(13, 0)))
    }

    @Test fun setTimeTurnsFiveThreeHoursBefore() {
        val item = item(1, today, LocalTime.of(17, 0))
        assertEquals(4, displayedPriority(item, today.atTime(13, 0)))
        assertEquals(5, displayedPriority(item, today.atTime(14, 0)))
    }

    @Test fun neverLowersWhatYouSet() = assertEquals(5, displayedPriority(item(5, today.plusDays(1)), now))

    @Test fun overdueDateIsFive() = assertEquals(5, displayedPriority(item(1, today.minusDays(1)), now))

    @Test fun passedTimeTodayIsOverdue() {
        val item = item(1, today, LocalTime.of(11, 0))
        assertTrue(isOverdue(item, now))
        assertEquals(5, displayedPriority(item, now))
    }

    @Test fun todayWithoutTimeIsNotOverdue() = assertFalse(isOverdue(item(1, today), now))

    @Test fun todayListHasTodayAndOverdueOnly() {
        assertTrue(isForToday(item(date = today), now))
        assertTrue(isForToday(item(date = today.minusDays(3)), now))
        assertFalse(isForToday(item(date = today.plusDays(1)), now))
        assertFalse(isForToday(item(), now))
    }

    @Test fun sortsByDisplayedPriorityThenDeadline() {
        val a = item(5).copy(title = "a")
        val b = item(3, today).copy(title = "b") // shown 5 (today, from noon), has deadline
        val c = item(4, today.plusDays(10)).copy(title = "c")
        assertEquals(listOf("b", "a", "c"), listOf(a, c, b).sortedForDisplay(now).map { it.title })
    }

    @Test fun todayAlwaysAboveTomorrow() {
        val todayLow = item(1, today).copy(title = "ma")
        val tomorrowHigh = item(5, today.plusDays(1)).copy(title = "holnap")
        assertEquals(listOf("ma", "holnap"), listOf(tomorrowHigh, todayLow).sortedForDisplay(now.withHour(9)).map { it.title })
    }
}
