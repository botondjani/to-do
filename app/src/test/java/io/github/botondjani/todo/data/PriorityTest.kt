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

    @Test fun farDeadlineKeepsPriority() = assertEquals(2, displayedPriority(item(2, today.plusDays(4)), now))

    @Test fun threeDaysAddsOne() = assertEquals(3, displayedPriority(item(2, today.plusDays(3)), now))

    @Test fun twoDaysAddsOne() = assertEquals(3, displayedPriority(item(2, today.plusDays(2)), now))

    @Test fun tomorrowAddsTwo() = assertEquals(4, displayedPriority(item(2, today.plusDays(1)), now))

    @Test fun todayAddsTwo() = assertEquals(4, displayedPriority(item(2, today), now))

    @Test fun capsAtFive() = assertEquals(5, displayedPriority(item(4, today), now))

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
        val b = item(3, today).copy(title = "b") // shown 5, has deadline
        val c = item(4, today.plusDays(10)).copy(title = "c")
        assertEquals(listOf("b", "a", "c"), listOf(a, c, b).sortedForDisplay(now).map { it.title })
    }
}
