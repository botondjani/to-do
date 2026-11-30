package io.github.botondjani.todo.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class SuggestTest {
    private val today = LocalDate.of(2026, 11, 30)
    private fun at(h: Int, m: Int = 0) = today.atTime(h, m)
    private val now = at(13)
    private val end = at(22)

    @Test fun gapsAroundMeetings() = assertEquals(
        listOf(at(13)..at(14), at(15)..at(16), at(17)..at(22)),
        freeGaps(listOf(at(14)..at(15), at(16)..at(17), at(9)..at(10)), now, end),
    )

    @Test fun overlappingBusyMerges() =
        assertEquals(listOf(at(13)..at(14), at(16)..at(22)), freeGaps(listOf(at(14)..at(15), at(14, 30)..at(16)), now, end))

    @Test fun highestPriorityFirstMaxThree() {
        val items = (1..5).map { Item(id = it.toLong(), title = "t$it", priority = it) }
        assertEquals(listOf(5L, 4L, 3L), suggest(items, emptyList(), now, end).map { it.item.id })
    }

    @Test fun skipsWhatDoesNotFit() {
        val long = Item(id = 1, title = "long", priority = 5, durationMinutes = 120)
        val short = Item(id = 2, title = "short", priority = 1, durationMinutes = 30)
        val busy = listOf(at(14)..at(22)) // only 1 hour free
        assertEquals(listOf(2L), suggest(listOf(long, short), busy, now, end).map { it.item.id })
    }

    @Test fun picksDoNotShareTheSameTime() {
        val a = Item(id = 1, title = "a", priority = 5, durationMinutes = 45)
        val b = Item(id = 2, title = "b", priority = 4, durationMinutes = 30)
        val busy = listOf(at(14)..at(22)) // 13:00–14:00 free
        assertEquals(listOf(1L), suggest(listOf(a, b), busy, now, end).map { it.item.id })
    }

    @Test fun excludesTodayAndAppointments() {
        val dueToday = Item(id = 1, title = "today", deadlineDate = today)
        val appointment = Item(id = 2, title = "appt", scheduledAt = at(18))
        val free = Item(id = 3, title = "free")
        assertEquals(listOf(3L), suggest(listOf(dueToday, appointment, free), emptyList(), now, end).map { it.item.id })
    }
}
