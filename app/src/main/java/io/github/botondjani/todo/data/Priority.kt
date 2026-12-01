package io.github.botondjani.todo.data

import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * Dynamic priority: the user's priority, raised by deadline pressure (never lowered).
 * The day before the deadline at least 3; on the day 4, from noon (or 3 hours before a set time) 5; overdue 5.
 */
fun displayedPriority(item: Item, now: LocalDateTime): Int = maxOf(item.priority, deadlinePressure(item, now))

private fun deadlinePressure(item: Item, now: LocalDateTime): Int {
    val date = item.deadlineDate ?: return 1
    if (item.repeatDays != 0) return 1 // a routine ("minden reggel") isn't urgent because it's due today
    if (isOverdue(item, now)) return 5
    return when (ChronoUnit.DAYS.between(now.toLocalDate(), date)) {
        0L -> {
            val time = item.deadlineTime
            val close = if (time == null) now.toLocalTime() >= LocalTime.NOON else Duration.between(now, date.atTime(time)).toMinutes() <= 180
            if (close) 5 else 4
        }
        1L -> 3
        else -> 1
    }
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

/** Today's (and overdue) first, whatever tomorrow's priority; then by priority, deadline, age. */
fun List<Item>.sortedForDisplay(now: LocalDateTime): List<Item> = sortedWith(
    compareByDescending<Item> { isForToday(it, now) }
        .thenByDescending { displayedPriority(it, now) }
        .thenBy(nullsLast()) { it.deadlineDate }
        .thenBy(nullsLast()) { it.deadlineTime }
        .thenBy { it.createdAt },
)
