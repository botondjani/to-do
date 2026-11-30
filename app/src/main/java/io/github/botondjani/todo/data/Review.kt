package io.github.botondjani.todo.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** A closed weekly review. [focus]: the next week's top priority, set by the user. */
@Entity(tableName = "weekly_reviews")
data class WeeklyReview(
    @PrimaryKey val weekStart: LocalDate,
    val focus: String = "",
    val score: Int = 0,
    val summary: String? = null,
    val closedAt: Instant = Instant.now(),
)

data class HabitWeek(val habit: Habit, val done: Int, val target: Int)

data class WeekStats(
    val weekStart: LocalDate,
    val done: List<Item>,
    val habits: List<HabitWeek>,
    /** Category id (null = none) → measured seconds, largest first. */
    val time: List<Pair<Long?, Long>>,
) {
    /** "Legjobb hét": finished todos + habit completions. */
    val score: Int get() = done.size + habits.sumOf { it.done }
}

/** The week the review is about: the one of the latest review day (today included). */
fun reviewWeekStart(today: LocalDate, reviewDay: DayOfWeek): LocalDate =
    weekStart(today.with(TemporalAdjusters.previousOrSame(reviewDay)))

fun weekStats(
    weekStart: LocalDate,
    items: List<Item>,
    habits: List<Habit>,
    logs: List<HabitLog>,
    sessions: List<TimeSession>,
    zone: ZoneId,
): WeekStats {
    val from = weekStart.atStartOfDay(zone).toInstant()
    val to = weekStart.plusWeeks(1).atStartOfDay(zone).toInstant()
    val weekEnd = weekStart.plusDays(6)
    val done = items.filter { it.status == ItemStatus.DONE && it.completedAt?.let { at -> at >= from && at < to } == true }
        .sortedBy { it.completedAt }
    val habitWeeks = habits.map { habit ->
        val dates = logs.filter { it.habitId == habit.id && it.date in weekStart..weekEnd }.map { it.date }.toSet()
        HabitWeek(habit, habit.weeklyDone(dates, weekEnd), habit.weeklyTarget())
    }
    val itemCategory = items.associate { it.id to it.categoryId }
    val habitCategory = habits.associate { it.id to it.categoryId }
    val time = sessions.filter { s -> s.endedAt?.let { it >= from && it < to } == true }
        .groupBy { s -> s.itemId?.let(itemCategory::get) ?: s.habitId?.let(habitCategory::get) }
        .mapValues { (_, list) -> list.sumOf { (it.endedAt!!.toEpochMilli() - it.startedAt.toEpochMilli()) / 1000 } }
        .toList()
        .sortedByDescending { it.second }
    return WeekStats(weekStart, done, habitWeeks, time)
}

/** Next time to send the review reminder; a missed one (phone off) is due now. Null before the first one. */
fun nextReviewAt(now: LocalDateTime, day: DayOfWeek, time: LocalTime, lastNotified: LocalDate?): LocalDateTime {
    val latest = now.toLocalDate().with(TemporalAdjusters.previousOrSame(day)).atTime(time)
    val due = if (latest > now) latest.minusWeeks(1) else latest
    val dueDone = lastNotified == null || lastNotified >= due.toLocalDate() // first install: don't fire a past one
    return if (dueDone) (if (latest > now) latest else latest.plusWeeks(1)) else due
}

fun summaryMessage(score: Int, best: Int?): String = when {
    score == 0 -> "Csendes hét volt. Jövő héten egy pipa is számít."
    best == null || score > best -> "$score pipa a héten. Új rekord!"
    score == best -> "$score pipa: beállítottad a rekordot."
    else -> "$score pipa a héten. A rekord $best, nincs messze."
}
