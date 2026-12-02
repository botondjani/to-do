package io.github.botondjani.todo.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class Frequency { DAILY, WEEKLY, DAYS }

@Entity(tableName = "habits")
data class Habit(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String = "",
    val categoryId: Long? = null,
    val frequency: Frequency = Frequency.DAILY,
    /** WEEKLY: N× a week. */
    val timesPerWeek: Int = 3,
    /** DAYS: bit (dayOfWeek.value - 1) set for each chosen day, Monday = bit 0. */
    val days: Int = 0,
    /** Completed by the timer too. */
    val timed: Boolean = false,
    val createdAt: Instant = Instant.now(),
)

@Entity(tableName = "habit_logs", indices = [Index("habitId")])
data class HabitLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: Long,
    val date: LocalDate,
    val seconds: Long = 0,
)

/** One timer run for a todo or a habit. [endedAt] null = running (only one at a time). */
@Entity(tableName = "time_sessions", indices = [Index("itemId"), Index("habitId")])
data class TimeSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long? = null,
    val habitId: Long? = null,
    val startedAt: Instant,
    val endedAt: Instant? = null,
)

data class ItemTime(val itemId: Long, val seconds: Long)

fun Habit.onDay(day: DayOfWeek) = days and (1 shl (day.value - 1)) != 0

fun Habit.withDay(day: DayOfWeek, on: Boolean) = copy(days = if (on) days or (1 shl (day.value - 1)) else days and (1 shl (day.value - 1)).inv())

fun Habit.scheduledOn(date: LocalDate) = frequency != Frequency.DAYS || onDay(date.dayOfWeek)

fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

fun Habit.weeklyTarget(): Int = when (frequency) {
    Frequency.DAILY -> 7
    Frequency.WEEKLY -> timesPerWeek
    Frequency.DAYS -> Integer.bitCount(days)
}

/** Completions this week (Monday → [today]); [done] = dates with a log. */
fun Habit.weeklyDone(done: Set<LocalDate>, today: LocalDate): Int {
    val start = weekStart(today)
    return done.count { it in start..today && scheduledOn(it) }
}

/** How many more this week to reach the goal (0 when it's reached). */
fun Habit.remainingThisWeek(done: Set<LocalDate>, today: LocalDate): Int = (weeklyTarget() - weeklyDone(done, today)).coerceAtLeast(0)

/**
 * A weekly goal getting tight: not done today, and only as many days left this week (today included) as still
 * needed, or one more. Then it's worth a nudge in the morning.
 */
fun Habit.needsNudge(done: Set<LocalDate>, today: LocalDate): Boolean {
    if (frequency != Frequency.WEEKLY || today in done) return false
    val left = remainingThisWeek(done, today)
    val daysLeft = 7 - (today.dayOfWeek.value - 1)
    return left > 0 && left >= daysLeft - 1
}

/** Shown on Ma: scheduled today, or a weekly goal not reached yet. */
fun Habit.dueToday(done: Set<LocalDate>, today: LocalDate): Boolean = when (frequency) {
    Frequency.WEEKLY -> weeklyDone(done, today) < timesPerWeek
    else -> scheduledOn(today)
}

/**
 * Consecutive completions: days (DAILY), scheduled days (DAYS) or weeks meeting the goal (WEEKLY).
 * Today (or this week) not done yet doesn't break it.
 */
fun Habit.streak(done: Set<LocalDate>, today: LocalDate): Int {
    if (frequency == Frequency.WEEKLY) {
        var week = weekStart(today)
        val count = { w: LocalDate -> done.count { it >= w && it < w.plusWeeks(1) } }
        if (count(week) < timesPerWeek) week = week.minusWeeks(1)
        var streak = 0
        while (count(week) >= timesPerWeek) {
            streak++
            week = week.minusWeeks(1)
        }
        return streak
    }
    if (frequency == Frequency.DAYS && days == 0) return 0
    fun previous(d: LocalDate): LocalDate {
        var p = d.minusDays(1)
        while (!scheduledOn(p)) p = p.minusDays(1)
        return p
    }
    var day = if (scheduledOn(today)) today else previous(today)
    if (day == today && today !in done) day = previous(today)
    var streak = 0
    while (day in done) {
        streak++
        day = previous(day)
    }
    return streak
}
