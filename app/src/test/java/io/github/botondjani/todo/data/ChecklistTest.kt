package io.github.botondjani.todo.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ChecklistTest {
    private val monday = LocalDate.of(2026, 11, 30)
    private val six = LocalTime.of(6, 0)
    private val keys = ChecklistItem(1, "Kulcs", daily = true)
    private val gym = ChecklistItem(2, "Edzőcucc", date = monday.plusDays(1))
    private val items = listOf(keys, gym)

    @Test fun eveningPreparesTomorrow() = assertEquals(monday.plusDays(1), checklistEditDate(monday.atTime(21, 0), six))

    @Test fun nightPreparesThisMorning() = assertEquals(monday, checklistEditDate(monday.atTime(1, 0), six))

    @Test fun dailyPlusThatDaysItems() {
        assertEquals(listOf(keys), checklistFor(monday, items))
        assertEquals(listOf(keys, gym), checklistFor(monday.plusDays(1), items))
    }

    @Test fun nothingBeforeStart() = assertEquals(emptyList<ChecklistItem>(), checklistOpen(monday.plusDays(1).atTime(5, 59), six, items, emptyList()))

    @Test fun openUntilTicked() {
        val tuesday = monday.plusDays(1)
        assertEquals(listOf(keys, gym), checklistOpen(tuesday.atTime(6, 0), six, items, emptyList()))
        assertEquals(listOf(gym), checklistOpen(tuesday.atTime(9, 0), six, items, listOf(ChecklistTick(1, tuesday))))
        // Yesterday's tick doesn't count today.
        assertEquals(listOf(keys, gym), checklistOpen(tuesday.atTime(9, 0), six, items, listOf(ChecklistTick(1, monday))))
    }

    @Test fun nextStart() {
        assertEquals(monday.atTime(6, 0), nextChecklistAt(monday.atTime(5, 0), six))
        assertEquals(monday.plusDays(1).atTime(6, 0), nextChecklistAt(monday.atTime(6, 0), six))
    }

    @Test fun dailyUntilADay() {
        val advent = ChecklistItem(id = 9, title = "Adventi kalendárium", daily = true, until = LocalDate.of(2026, 12, 24))
        assertEquals(listOf(advent), checklistFor(LocalDate.of(2026, 12, 24), listOf(advent)))
        assertEquals(emptyList<ChecklistItem>(), checklistFor(LocalDate.of(2026, 12, 25), listOf(advent)))
    }
}
