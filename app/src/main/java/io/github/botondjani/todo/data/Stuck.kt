package io.github.botondjani.todo.data

import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Stuck todos for the weekly review: open for over a week, and postponed three times, or with no day at all,
 * or overdue by three days or more. Repeating ones are routine, never stuck.
 */
fun stuckTodos(items: List<Item>, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): List<Item> = items.filter { item ->
    item.type == ItemType.TODO && item.status == ItemStatus.OPEN && item.repeatDays == 0 &&
        Duration.between(item.createdAt, now.atZone(zone).toInstant()).toDays() >= 7 &&
        (
            item.postponeCount >= 3 ||
                (item.deadlineDate == null && item.scheduledAt == null) ||
                (item.deadlineDate?.let { it <= now.toLocalDate().minusDays(3) } == true)
            )
}
