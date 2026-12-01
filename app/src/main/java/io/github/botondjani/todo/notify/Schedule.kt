package io.github.botondjani.todo.notify

import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.nextReviewAt
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

val MORNING: LocalTime = LocalTime.of(8, 0)

/** After this the day's summary is skipped instead of sent late. */
val MORNING_END: LocalTime = LocalTime.NOON

data class QuietHours(val on: Boolean, val start: LocalTime, val end: LocalTime, val weekdaysOnly: Boolean = false) {
    /** End of this quiet period if [t] is inside it, else null. Handles ranges over midnight. */
    fun endIfInside(t: LocalDateTime): LocalDateTime? {
        if (!on || start == end) return null
        if (weekdaysOnly && t.dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) return null
        val time = t.toLocalTime()
        return if (start < end) {
            if (time >= start && time < end) t.toLocalDate().atTime(end) else null
        } else {
            when {
                time >= start -> t.toLocalDate().plusDays(1).atTime(end)
                time < end -> t.toLocalDate().atTime(end)
                else -> null
            }
        }
    }
}

data class NotifySettings(
    /** [LocalDateTime.MAX] = until turned back on. */
    val muteUntil: LocalDateTime? = null,
    val night: QuietHours = QuietHours(true, LocalTime.of(22, 0), LocalTime.of(7, 0)),
    val work: QuietHours = QuietHours(false, LocalTime.of(9, 0), LocalTime.of(17, 0), weekdaysOnly = true),
    val lastMorning: LocalDate? = null,
    /** Weekly review reminder (default Sunday 18:00). */
    val reviewOn: Boolean = true,
    val reviewDay: DayOfWeek = DayOfWeek.SUNDAY,
    val reviewTime: LocalTime = LocalTime.of(18, 0),
    val lastReview: LocalDate? = null,
    /** Morning checklist shows from this time until ticked. */
    val checklistTime: LocalTime = LocalTime.of(6, 0),
    /** "Még ma": what's due today and still open, once in the evening. */
    val eveningOn: Boolean = true,
    val eveningTime: LocalTime = LocalTime.of(22, 0),
    val lastEvening: LocalDate? = null,
)

/** First moment at or after [at] when notifications may sound. [LocalDateTime.MAX] if muted until turned on. */
fun nextAllowed(at: LocalDateTime, s: NotifySettings): LocalDateTime {
    var t = at
    repeat(5) {
        val mute = s.muteUntil?.takeIf { t < it }
        val end = mute ?: listOf(s.night, s.work).firstNotNullOfOrNull { it.endIfInside(t) } ?: return t
        if (end == LocalDateTime.MAX) return end
        t = end
    }
    return t
}

/** Todos for the 8:00 summary of [date]: due that day, no time, no own reminder. */
fun morningItems(items: List<Item>, date: LocalDate): List<Item> =
    items.filter { it.deadlineDate == date && it.deadlineTime == null && it.remindAt == null }

/** When the single alarm should ring next; null only when muted until turned back on. */
fun nextAlarm(items: List<Item>, s: NotifySettings, now: LocalDateTime, zone: ZoneId): LocalDateTime? {
    val today = now.toLocalDate()
    val todayDone = s.lastMorning != null && s.lastMorning >= today
    // Every day at 8:00, even with nothing due: marks the day so items added later don't ping at once.
    val morning = if (!todayDone && now.toLocalTime() < MORNING_END) today.atTime(MORNING) else today.plusDays(1).atTime(MORNING)
    val candidates = items.mapNotNull { it.remindAt?.atZone(zone)?.toLocalDateTime() } +
        listOfNotNull(morning, nextReviewAt(now, s.reviewDay, s.reviewTime, s.lastReview).takeIf { s.reviewOn })
    val first = candidates.minOrNull() ?: return null
    return nextAllowed(maxOf(first, now), s).takeIf { it != LocalDateTime.MAX }
}

/** Heads-up times, earliest first: 15 min before an appointment, 1 hour before a deadline with a time (and the moment itself). */
fun reminderTimes(item: Item, zone: ZoneId): List<Instant> = buildList {
    item.scheduledAt?.let { add(it.minusMinutes(15)); add(it) }
    item.deadlineDate?.let { date -> item.deadlineTime?.let { time -> date.atTime(time).let { add(it.minusHours(1)); add(it) } } }
}.map { it.atZone(zone).toInstant() }.sorted()

/** Today's evening check: open todos due today (or overdue). */
fun eveningItems(items: List<Item>, today: LocalDate): List<Item> = items.filter { it.deadlineDate?.let { d -> d <= today } == true }

/** Tonight's check unless done already (then tomorrow's); past the time and not done yet: now. Not shifted by quiet hours. */
fun nextEveningAt(now: LocalDateTime, s: NotifySettings): LocalDateTime {
    val tonight = now.toLocalDate().atTime(s.eveningTime)
    val done = s.lastEvening != null && s.lastEvening >= now.toLocalDate()
    return if (done) tonight.plusDays(1) else maxOf(tonight, now)
}

/** Re-arms the reminder when the time changed (or the item is new); past times get none. */
fun Item.withReminder(previous: Item?, now: Instant, zone: ZoneId): Item {
    val same = previous != null && previous.deadlineDate == deadlineDate && previous.deadlineTime == deadlineTime &&
        previous.scheduledAt == scheduledAt
    if (same) return this
    return copy(remindAt = reminderTimes(this, zone).firstOrNull { it > now })
}

/** "Később" = +1 hour, "Holnap" = tomorrow 9:00. */
fun postpone(item: Item, now: LocalDateTime, zone: ZoneId, tomorrow: Boolean): Item {
    val at = if (tomorrow) now.toLocalDate().plusDays(1).atTime(9, 0) else now.plusHours(1)
    return item.copy(remindAt = at.atZone(zone).toInstant(), postponeCount = item.postponeCount + 1)
}

/** After the 3rd postpone the next reminder asks what to do with the item. */
fun needsDecision(item: Item) = item.postponeCount >= 3
