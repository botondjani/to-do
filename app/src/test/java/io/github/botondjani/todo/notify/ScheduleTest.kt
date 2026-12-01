package io.github.botondjani.todo.notify

import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.nextReviewAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class ScheduleTest {
    private val zone = ZoneOffset.UTC
    private val monday = LocalDate.of(2026, 11, 30)
    private fun at(h: Int, m: Int = 0, date: LocalDate = monday) = date.atTime(h, m)
    private val defaults = NotifySettings()

    @Test fun daytimeIsAllowed() = assertEquals(at(12), nextAllowed(at(12), defaults))

    @Test fun nightBeforeMidnightWaitsUntilMorning() = assertEquals(at(7, date = monday.plusDays(1)), nextAllowed(at(23), defaults))

    @Test fun nightAfterMidnightWaitsUntilSeven() = assertEquals(at(7), nextAllowed(at(3), defaults))

    @Test fun workHoursOnlyOnWeekdays() {
        val s = defaults.copy(work = defaults.work.copy(on = true))
        assertEquals(at(17), nextAllowed(at(10), s))
        val saturday = monday.plusDays(5)
        assertEquals(at(10, date = saturday), nextAllowed(at(10, date = saturday), s))
    }


    @Test fun muteEndsBeforeNight() = assertEquals(at(21, 30), nextAllowed(at(15), defaults.copy(muteUntil = at(21, 30))))

    @Test fun muteIntoNightWaitsForMorning() =
        assertEquals(at(7, date = monday.plusDays(1)), nextAllowed(at(15), defaults.copy(muteUntil = at(22, 30))))

    @Test fun mutedUntilTurnedOn() = assertEquals(LocalDateTime.MAX, nextAllowed(at(15), defaults.copy(muteUntil = LocalDateTime.MAX)))

    /** Today's 8:00 summary already handled, review set up: only the item matters. */
    private val handled = defaults.copy(lastMorning = monday, lastReview = monday)

    @Test fun alarmAtReminder() {
        val item = Item(title = "x", remindAt = at(15).toInstant(zone))
        assertEquals(at(15), nextAlarm(listOf(item), handled, at(10), zone))
    }

    @Test fun overdueReminderRingsNow() {
        val item = Item(title = "x", remindAt = at(9).toInstant(zone))
        assertEquals(at(10), nextAlarm(listOf(item), handled, at(10), zone))
    }

    @Test fun morningEveryDayAtEightEvenWithNothingDue() =
        assertEquals(at(8, date = monday.plusDays(1)), nextAlarm(emptyList(), handled, at(10), zone))

    @Test fun morningNotHandledYetBeforeNoonRunsNow() =
        assertEquals(at(10), nextAlarm(emptyList(), handled.copy(lastMorning = monday.minusDays(1)), at(10), zone))

    @Test fun afternoonDoesNotSendTheMorningSummary() =
        assertEquals(at(8, date = monday.plusDays(1)), nextAlarm(emptyList(), handled.copy(lastMorning = monday.minusDays(1)), at(15), zone))

    @Test fun morningItemsAreDueTodayWithoutTime() {
        val items = listOf(
            Item(title = "a", deadlineDate = monday),
            Item(title = "b", deadlineDate = monday, deadlineTime = LocalTime.NOON),
            Item(title = "c", deadlineDate = monday.plusDays(1)),
        )
        assertEquals(listOf("a"), morningItems(items, monday).map { it.title })
    }

    @Test fun weeklyReviewWhenItComesFirst() {
        val sunday = monday.plusDays(6)
        assertEquals(at(18, date = sunday), nextAlarm(emptyList(), handled.copy(lastMorning = sunday), sunday.atTime(12, 30), zone))
    }

    @Test fun reviewReminder() {
        val sunday = monday.minusDays(1)
        val t = LocalTime.of(18, 0)
        // Before the first Sunday after install: the coming one.
        assertEquals(at(18, date = monday.plusDays(6)), nextReviewAt(at(10), java.time.DayOfWeek.SUNDAY, t, monday))
        // Missed yesterday's (phone off): due now (in the past).
        assertEquals(at(18, date = sunday), nextReviewAt(at(10), java.time.DayOfWeek.SUNDAY, t, sunday.minusDays(7)))
        // Sent yesterday: next week.
        assertEquals(at(18, date = monday.plusDays(6)), nextReviewAt(at(10), java.time.DayOfWeek.SUNDAY, t, sunday))
    }

    @Test fun reviewOffNeverRings() {
        val overdue = handled.copy(lastReview = monday.minusDays(30))
        assertEquals(at(10), nextAlarm(emptyList(), overdue, at(10), zone))
        assertEquals(at(8, date = monday.plusDays(1)), nextAlarm(emptyList(), overdue.copy(reviewOn = false), at(10), zone))
    }

    @Test fun reminderDuringNightIsDeferred() {
        val item = Item(title = "x", remindAt = at(23).toInstant(zone))
        assertEquals(at(7, date = monday.plusDays(1)), nextAlarm(listOf(item), handled, at(10), zone))
    }

    @Test fun newTimedItemGetsReminder() {
        val item = Item(title = "x", deadlineDate = monday, deadlineTime = LocalTime.of(17, 0)).withReminder(null, at(10).toInstant(zone), zone)
        assertEquals(at(16).toInstant(zone), item.remindAt) // an hour before it runs out
        val close = Item(title = "y", deadlineDate = monday, deadlineTime = LocalTime.of(10, 30)).withReminder(null, at(10).toInstant(zone), zone)
        assertEquals(at(10, 30).toInstant(zone), close.remindAt) // too late for the heads-up: at the deadline
    }

    @Test fun unchangedDeadlineKeepsPostponedReminder() {
        val old = Item(title = "x", deadlineDate = monday, deadlineTime = LocalTime.of(17, 0), remindAt = at(20).toInstant(zone))
        assertEquals(old.remindAt, old.copy(title = "y").withReminder(old, at(10).toInstant(zone), zone).remindAt)
    }

    @Test fun pastDeadlineGetsNoReminder() {
        val item = Item(title = "x", deadlineDate = monday, deadlineTime = LocalTime.of(9, 0)).withReminder(null, at(10).toInstant(zone), zone)
        assertNull(item.remindAt)
    }

    @Test fun appointmentGetsReminder() {
        val item = Item(title = "x", scheduledAt = at(17)).withReminder(null, at(10).toInstant(zone), zone)
        assertEquals(at(16, 45).toInstant(zone), item.remindAt)
    }

    @Test fun eveningCheck() {
        assertEquals(at(22), nextEveningAt(at(10), handled))
        assertEquals(at(23), nextEveningAt(at(23), handled)) // past 22:00, not done yet: now
        assertEquals(at(22, date = monday.plusDays(1)), nextEveningAt(at(23), handled.copy(lastEvening = monday)))
        val items = listOf(Item(title = "ma", deadlineDate = monday), Item(title = "tegnap", deadlineDate = monday.minusDays(1)), Item(title = "holnap", deadlineDate = monday.plusDays(1)))
        assertEquals(listOf("ma", "tegnap"), eveningItems(items, monday).map { it.title })
    }

    @Test fun postponing() {
        val item = Item(title = "x")
        val later = postpone(item, at(10), zone, tomorrow = false)
        assertEquals(at(11).toInstant(zone), later.remindAt)
        val tomorrow = postpone(later, at(10), zone, tomorrow = true)
        assertEquals(at(9, date = monday.plusDays(1)).toInstant(zone), tomorrow.remindAt)
        assertEquals(2, tomorrow.postponeCount)
        assertTrue(needsDecision(postpone(tomorrow, at(10), zone, false)))
    }
}
