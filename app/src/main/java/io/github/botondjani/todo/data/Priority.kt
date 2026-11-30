package io.github.botondjani.todo.data

import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** The user's priority raised as the deadline nears: ≤3 days +1, ≤1 day +2, overdue 5. Max 5. */
fun displayedPriority(item: Item, now: LocalDateTime): Int {
    val date = item.deadlineDate ?: return item.priority
    if (isOverdue(item, now)) return 5
    val days = ChronoUnit.DAYS.between(now.toLocalDate(), date)
    val boost = when {
        days <= 1 -> 2
        days <= 3 -> 1
        else -> 0
    }
    return minOf(item.priority + boost, 5)
}

fun isOverdue(item: Item, now: LocalDateTime): Boolean {
    val date = item.deadlineDate ?: return false
    return date.atTime(item.deadlineTime ?: LocalTime.MAX) < now
}

/** Today screen: due today or overdue, or an appointment today (or a missed one). */
fun isForToday(item: Item, now: LocalDateTime): Boolean {
    val today = now.toLocalDate()
    return item.deadlineDate?.let { it <= today } == true || item.scheduledAt?.let { it.toLocalDate() <= today } == true
}

fun List<Item>.sortedForDisplay(now: LocalDateTime): List<Item> = sortedWith(
    compareByDescending<Item> { displayedPriority(it, now) }
        .thenBy(nullsLast()) { it.deadlineDate }
        .thenBy(nullsLast()) { it.deadlineTime }
        .thenBy { it.createdAt },
)
