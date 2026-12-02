package io.github.botondjani.todo.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

const val EVERY_DAY = 0b1111111
const val WEEKDAYS = 0b0011111

/** "Minden reggel" without a time. */
val DEFAULT_REPEAT_TIME: LocalTime = LocalTime.of(8, 0)

fun repeatsOn(days: Int, date: LocalDate) = days and (1 shl (date.dayOfWeek.value - 1)) != 0

/** First day of the series from [from] on (inclusive), null if [until] comes first. */
fun firstOccurrence(days: Int, from: LocalDate, until: LocalDate?): LocalDate? =
    generateSequence(from) { it.plusDays(1) }.take(7).firstOrNull { repeatsOn(days, it) }?.takeIf { until == null || it <= until }

/** The first day it may come up again: after a pause, not before. */
private fun Item.resumeFrom(from: LocalDate): LocalDate = pausedUntil?.let { maxOf(from, it.plusDays(1)) } ?: from

/**
 * Puts a repeating todo on hold until [until] (inclusive), or resumes it (null): the open occurrence moves
 * to the first day after the pause.
 */
fun Item.paused(until: LocalDate?, now: LocalDateTime, zone: ZoneId): Item {
    if (repeatDays == 0) return this
    val held = copy(pausedUntil = until)
    val next = firstOccurrence(repeatDays, held.resumeFrom(now.toLocalDate()), repeatUntil) ?: return held
    return held.occurrence(next, now, zone)
}

/** One occurrence of a repeating todo: due that day, reminding at [Item.repeatTime] (if still ahead, or today). */
fun Item.occurrence(date: LocalDate, now: LocalDateTime, zone: ZoneId): Item {
    val at = date.atTime(repeatTime ?: DEFAULT_REPEAT_TIME)
    return copy(
        deadlineDate = date,
        deadlineTime = null,
        remindAt = at.takeIf { it > now || date == now.toLocalDate() }?.atZone(zone)?.toInstant(),
        postponeCount = 0,
    )
}

/** Starts a series: today's occurrence if it repeats today, otherwise the next one. */
fun Item.startRepeat(days: Int, until: LocalDate?, time: LocalTime?, now: LocalDateTime, zone: ZoneId): Item {
    val first = firstOccurrence(days, now.toLocalDate(), until) ?: return this
    return copy(repeatDays = days, repeatUntil = until, repeatTime = time ?: repeatTime ?: DEFAULT_REPEAT_TIME, scheduledAt = null)
        .occurrence(first, now, zone)
}

/** The occurrence after this one, as a new item; null when the series is over. */
fun Item.nextRepeat(now: LocalDateTime, zone: ZoneId): Item? {
    if (repeatDays == 0) return null
    val after = maxOf(deadlineDate ?: now.toLocalDate(), now.toLocalDate()).plusDays(1)
    val next = firstOccurrence(repeatDays, resumeFrom(after), repeatUntil) ?: return null
    return copy(id = 0, status = ItemStatus.OPEN, completedAt = null, createdAt = Instant.now(), calendarEventId = null).occurrence(next, now, zone)
}

/** A missed occurrence (still open, its day gone) moves to today (or the next day it repeats). */
fun Item.rolledForward(now: LocalDateTime, zone: ZoneId): Item? {
    val date = deadlineDate ?: return null
    if (repeatDays == 0 || status != ItemStatus.OPEN || date >= now.toLocalDate()) return null
    val next = firstOccurrence(repeatDays, resumeFrom(now.toLocalDate()), repeatUntil) ?: return null
    return occurrence(next, now, zone)
}

/** Every way of ticking a todo goes through here: a repeating one gets its next occurrence. */
suspend fun AppDao.complete(item: Item, now: LocalDateTime = LocalDateTime.now(), zone: ZoneId = ZoneId.systemDefault()) {
    upsert(item.copy(status = ItemStatus.DONE, completedAt = Instant.now()))
    item.nextRepeat(now, zone)?.let { insert(it) }
}

/** Unticking takes back the occurrence that ticking created. */
suspend fun AppDao.reopen(item: Item, now: LocalDateTime = LocalDateTime.now(), zone: ZoneId = ZoneId.systemDefault()) {
    upsert(item.copy(status = ItemStatus.OPEN, completedAt = null))
    val next = item.nextRepeat(now, zone) ?: return
    openTodosNow().firstOrNull { it.title == item.title && it.repeatDays == item.repeatDays && it.deadlineDate == next.deadlineDate && it.id != item.id }
        ?.let { delete(it) }
}

/** "naponta", "hétköznap", "hétfőn, szerdán". */
fun repeatLabel(days: Int): String = when (days) {
    EVERY_DAY -> "naponta"
    WEEKDAYS -> "hétköznap"
    else -> listOf("hétfőn", "kedden", "szerdán", "csütörtökön", "pénteken", "szombaton", "vasárnap")
        .filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(", ")
}
