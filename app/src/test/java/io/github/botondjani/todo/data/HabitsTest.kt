package io.github.botondjani.todo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate

class HabitsTest {
    private val monday = LocalDate.of(2026, 11, 30)
    private val wednesday = monday.plusDays(2)
    private fun days(vararg back: Long, from: LocalDate = wednesday) = back.map { from.minusDays(it) }.toSet()

    private val daily = Habit(title = "olvasás", frequency = Frequency.DAILY)
    private val weekly = Habit(title = "edzés", frequency = Frequency.WEEKLY, timesPerWeek = 3)
    private val mwf = Habit(title = "futás", frequency = Frequency.DAYS).withDay(MONDAY, true).withDay(WEDNESDAY, true).withDay(FRIDAY, true)

    @Test fun dailyStreakCountsBackFromToday() = assertEquals(3, daily.streak(days(0, 1, 2, 4), wednesday))

    @Test fun dailyTodayNotDoneYetKeepsStreak() = assertEquals(2, daily.streak(days(1, 2), wednesday))

    @Test fun dailyGapBreaks() = assertEquals(0, daily.streak(days(2, 3), wednesday))

    @Test fun daysStreakSkipsUnscheduledDays() {
        // Wed, Mon, previous Fri, previous Wed done; Tuesday is not scheduled.
        assertEquals(4, mwf.streak(days(0, 2, 5, 7), wednesday))
    }

    @Test fun daysStreakBreaksOnMissedScheduledDay() = assertEquals(0, mwf.streak(days(2, 5), wednesday.plusDays(1)))

    @Test fun daysOnUnscheduledTodayStartsFromLastScheduled() = assertEquals(2, mwf.streak(days(0, 2), wednesday.plusDays(1)))

    @Test fun weeklyStreakInWeeks() {
        val lastWeek = days(7, 8, 9)
        val twoWeeksAgo = days(14, 15, 16)
        assertEquals(2, weekly.streak(lastWeek + twoWeeksAgo + days(0), wednesday)) // this week 1/3 → not counted, not broken
        assertEquals(3, weekly.streak(lastWeek + twoWeeksAgo + days(0, 1, 2), wednesday))
    }

    @Test fun weeklyProgressAndDue() {
        val done = days(0, 1) // Wed, Tue this week
        assertEquals(2, weekly.weeklyDone(done, wednesday))
        assertTrue(weekly.dueToday(done, wednesday))
        assertFalse(weekly.dueToday(done + days(2), wednesday))
    }

    @Test fun daysDueOnlyOnChosenDays() {
        assertTrue(mwf.dueToday(emptySet(), wednesday))
        assertFalse(mwf.dueToday(emptySet(), wednesday.minusDays(1)))
        assertEquals(3, mwf.weeklyTarget())
    }

    /** "Heti 3×": a tick a day; the card says how many this week and how many are left. */
    @Test fun weeklyCountsDailyTicks() {
        val ticked = days(0, 1) // Monday and Tuesday of this week
        assertEquals(2, weekly.weeklyDone(ticked, wednesday))
        assertEquals(1, weekly.remainingThisWeek(ticked, wednesday))
        assertEquals(0, weekly.remainingThisWeek(ticked + days(2), wednesday))
    }

    /** Heti 3×: on Wednesday with nothing done (5 days left) no nudge yet; on Friday with 2 left, yes. */
    @Test fun nudgeWhenTheWeekGetsTight() {
        assertEquals(false, weekly.needsNudge(emptySet(), wednesday))
        val friday = monday.plusDays(4)
        assertEquals(true, weekly.needsNudge(setOf(monday), friday)) // 2 left, 3 days left
        assertEquals(false, weekly.needsNudge(setOf(monday, friday), friday)) // done today
        assertEquals(false, daily.needsNudge(emptySet(), friday))
    }
}
