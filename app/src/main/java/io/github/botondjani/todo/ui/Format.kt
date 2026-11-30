package io.github.botondjani.todo.ui

import io.github.botondjani.todo.data.ItemType
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val dayFormat = DateTimeFormatter.ofPattern("MMM d.", Locale.forLanguageTag("hu"))
private val timeFormat = DateTimeFormatter.ofPattern("H:mm")

fun dateLabel(date: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(today, date)) {
    0L -> "ma"
    1L -> "holnap"
    -1L -> "tegnap"
    else -> date.format(dayFormat)
}

fun timeLabel(time: LocalTime): String = time.format(timeFormat)

fun deadlineLabel(date: LocalDate, time: LocalTime?, today: LocalDate): String =
    listOfNotNull(dateLabel(date, today), time?.let(::timeLabel)).joinToString(" ")

val ItemType.label: String
    get() = when (this) {
        ItemType.TODO -> "Teendő"
        ItemType.IDEA -> "Ötlet"
    }
