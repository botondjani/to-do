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

/** "12 p", "1 ó 20 p". */
fun durationLabel(seconds: Long): String {
    val minutes = seconds / 60
    return when {
        minutes < 1 -> "<1 p"
        minutes < 60 -> "$minutes p"
        minutes % 60 == 0L -> "${minutes / 60} ó"
        else -> "${minutes / 60} ó ${minutes % 60} p"
    }
}

/** Running timer: "4:05", "1:02:03". */
fun clockLabel(seconds: Long): String {
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
