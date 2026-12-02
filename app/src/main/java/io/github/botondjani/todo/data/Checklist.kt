package io.github.botondjani.todo.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** "Ne hagyd otthon": [daily] items every morning (until [until], if set), others only on [date]'s morning. */
@Entity(tableName = "checklist_items")
data class ChecklistItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val daily: Boolean = false,
    val date: LocalDate? = null,
    /** Last morning of a daily item ("december 24-ig"). */
    val until: LocalDate? = null,
)

@Entity(tableName = "checklist_ticks", primaryKeys = ["itemId", "date"])
data class ChecklistTick(val itemId: Long, val date: LocalDate)

fun checklistFor(date: LocalDate, items: List<ChecklistItem>) =
    items.filter { (it.daily && (it.until == null || date <= it.until)) || it.date == date }

/** The morning being prepared: today's before the start time (at night), else tomorrow's. */
fun checklistEditDate(now: LocalDateTime, start: LocalTime): LocalDate =
    if (now.toLocalTime() < start) now.toLocalDate() else now.toLocalDate().plusDays(1)

/** What still has to be ticked this morning; nothing before the start time. */
fun checklistOpen(now: LocalDateTime, start: LocalTime, items: List<ChecklistItem>, ticks: List<ChecklistTick>): List<ChecklistItem> {
    if (now.toLocalTime() < start) return emptyList()
    val today = now.toLocalDate()
    val done = ticks.filter { it.date == today }.map { it.itemId }.toSet()
    return checklistFor(today, items).filter { it.id !in done }
}

/**
 * This morning's whole list with what's ticked, for the screen and the widget: ticked items stay (crossed),
 * and the list goes only once everything is ticked. Empty before the start time.
 */
fun checklistMorning(now: LocalDateTime, start: LocalTime, items: List<ChecklistItem>, ticks: List<ChecklistTick>): List<Pair<ChecklistItem, Boolean>> {
    if (now.toLocalTime() < start) return emptyList()
    val today = now.toLocalDate()
    val done = ticks.filter { it.date == today }.map { it.itemId }.toSet()
    val list = checklistFor(today, items).map { it to (it.id in done) }
    return list.takeIf { l -> l.any { !it.second } }.orEmpty()
}

/**
 * The next morning's list for the Ma screen: as soon as something just for that morning is on it (put there during
 * the day), and in the evening (from [evening]) anyway; empty otherwise, so the daily items don't sit there all day.
 */
fun upcomingChecklist(now: LocalDateTime, start: LocalTime, evening: LocalTime, items: List<ChecklistItem>): List<ChecklistItem> {
    val list = checklistFor(checklistEditDate(now, start), items)
    return list.takeIf { now.toLocalTime() >= evening || list.any { !it.daily } }.orEmpty()
}

fun nextChecklistAt(now: LocalDateTime, start: LocalTime): LocalDateTime =
    now.toLocalDate().atTime(start).let { if (it > now) it else it.plusDays(1) }
