package io.github.botondjani.todo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class NowTest {
    private val now = LocalDateTime.of(2026, 12, 2, 15, 0)
    private val today = now.toLocalDate()

    @Test fun todaysMostImportantThatFits() {
        val items = listOf(
            Item(id = 1, title = "Pitch deck", priority = 5, deadlineDate = today.plusDays(5)),
            Item(id = 2, title = "Számla", priority = 3, deadlineDate = today), // today wins over a later P5
            Item(id = 3, title = "Fogorvos", scheduledAt = now.plusMinutes(40)), // an appointment isn't offered
        )
        assertEquals(2L, whatNow(items, now)?.item?.id)
    }

    @Test fun skipsWhatDoesNotFitBeforeTheNextAppointment() {
        val items = listOf(
            Item(id = 1, title = "Takarítás", deadlineDate = today, durationMinutes = 120),
            Item(id = 2, title = "Emailek", deadlineDate = today, durationMinutes = 15),
            Item(id = 3, title = "Fogorvos", scheduledAt = now.plusMinutes(40)),
        )
        assertEquals(2L, whatNow(items, now)?.item?.id)
        assertEquals(1L, whatNow(items, now, skip = setOf(2))?.item?.id) // nothing else fits: the next one anyway
        assertNull(whatNow(items.filter { it.id == 3L }, now))
    }
}
