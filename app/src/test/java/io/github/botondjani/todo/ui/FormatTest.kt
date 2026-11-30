package io.github.botondjani.todo.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class FormatTest {
    private val today = LocalDate.of(2026, 12, 1)

    @Test fun relativeDays() {
        assertEquals("ma", dateLabel(today, today))
        assertEquals("holnap", dateLabel(today.plusDays(1), today))
        assertEquals("tegnap", dateLabel(today.minusDays(1), today))
    }

    @Test fun otherDaysInHungarian() = assertEquals("dec. 5.", dateLabel(LocalDate.of(2026, 12, 5), today))

    @Test fun withTime() = assertEquals("holnap 17:00", deadlineLabel(today.plusDays(1), LocalTime.of(17, 0), today))
}
