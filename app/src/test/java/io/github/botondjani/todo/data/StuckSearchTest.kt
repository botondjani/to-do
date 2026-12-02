package io.github.botondjani.todo.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class StuckSearchTest {
    private val now = LocalDateTime.of(2026, 12, 2, 12, 0)
    private val weekAgo = now.minusDays(8).toInstant(ZoneOffset.UTC)

    /** Over a week old and postponed three times, undated, or long overdue: stuck. Fresh, planned or routine: not. */
    @Test fun stuck() {
        val items = listOf(
            Item(id = 1, title = "Garázs", createdAt = weekAgo, postponeCount = 3, deadlineDate = now.toLocalDate()),
            Item(id = 2, title = "Festés", createdAt = weekAgo),
            Item(id = 3, title = "Számla", createdAt = weekAgo, deadlineDate = now.toLocalDate().minusDays(4)),
            Item(id = 4, title = "Új", createdAt = now.minusDays(2).toInstant(ZoneOffset.UTC)),
            Item(id = 5, title = "Holnapi", createdAt = weekAgo, deadlineDate = now.toLocalDate().plusDays(1)),
            Item(id = 6, title = "Advent", createdAt = weekAgo, repeatDays = EVERY_DAY),
        )
        assertEquals(listOf(1L, 2L, 3L), stuckTodos(items, now, ZoneOffset.UTC).map { it.id })
    }

    @Test fun searchWithoutAccentsInNotesAndSteps() {
        val items = listOf(
            Item(id = 1, title = "Óraterv Panninak", note = "a Petőfi suliba"),
            Item(id = 2, title = "Bevásárlás"),
            Item(id = 3, title = "Fogorvos", location = "Bécsi út 12"),
        )
        val steps = mapOf(2L to listOf(Step(1, 2, "Tej")))
        assertEquals(listOf(1L), search("orater petofi", items, emptyMap(), steps).map { it.id })
        assertEquals(listOf(2L), search("tej", items, emptyMap(), steps).map { it.id })
        assertEquals(listOf(3L), search("becsi", items, emptyMap(), steps).map { it.id })
        assertEquals(emptyList<Long>(), search("  ", items, emptyMap(), steps).map { it.id })
    }
}
