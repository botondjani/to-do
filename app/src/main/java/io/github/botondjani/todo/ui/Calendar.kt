package io.github.botondjani.todo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Item
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The day a todo belongs to on the calendar: its appointment's, else its deadline's. */
fun Item.calendarDay(): LocalDate? = scheduledAt?.toLocalDate() ?: deadlineDate

/**
 * Month view: dots on the days with todos (filled: deadline, ring: appointment), the chosen day's todos below.
 * "Másik napra" on a todo, then a tap on a day moves it there.
 */
@Composable
fun CalendarScreen(
    todos: List<Item>,
    categories: List<Category>,
    now: LocalDateTime,
    onClick: (Item) -> Unit,
    onDone: (Item) -> Unit,
    onMove: (Item, LocalDate) -> Unit,
) {
    val today = now.toLocalDate()
    var month by rememberSaveable { mutableStateOf(YearMonth.from(today)) }
    var selected by rememberSaveable { mutableStateOf(today) }
    var moving by remember { mutableStateOf<Item?>(null) }
    val byDay = remember(todos) { todos.filter { it.calendarDay() != null }.groupBy { it.calendarDay()!! } }
    val byId = categories.associateBy { it.id }
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Előző hónap") }
            Text(month.format(monthFormat), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Következő hónap") }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            listOf("H", "K", "Sze", "Cs", "P", "Szo", "V").forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val first = month.atDay(1)
        val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
        val weeks = ((first.dayOfWeek.value - 1) + month.lengthOfMonth() + 6) / 7
        (0 until weeks).forEach { w ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                (0 until 7).forEach { d ->
                    val day = start.plusDays((w * 7 + d).toLong())
                    val items = byDay[day].orEmpty()
                    DayCell(
                        day = day,
                        inMonth = day.month == month.month,
                        isToday = day == today,
                        isSelected = day == selected,
                        deadlines = items.count { it.scheduledAt == null },
                        appointments = items.count { it.scheduledAt != null },
                        modifier = Modifier.weight(1f),
                    ) {
                        val item = moving
                        if (item != null) {
                            onMove(item, day)
                            moving = null
                        }
                        selected = day
                    }
                }
            }
        }
        moving?.let { item ->
            Surface(Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Koppints a napra, ahova a(z) „${item.title}” kerüljön.", Modifier.weight(1f), color = MaterialTheme.colorScheme.onPrimaryContainer)
                    TextButton(onClick = { moving = null }) { Text("Mégse") }
                }
            }
        }
        val dayItems = byDay[selected].orEmpty().sortedBy { it.scheduledAt?.toLocalTime() ?: it.deadlineTime }
        Text(
            selected.format(dayFormat) + if (dayItems.isEmpty()) " · nincs semmi" else " · ${dayItems.size}",
            Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(contentPadding = PaddingValues(bottom = 250.dp)) {
            items(dayItems, key = { it.id }) { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { ItemRow(item, byId[item.categoryId], now, { onClick(item) }, { onDone(item) }) }
                    IconButton(onClick = { moving = item }) { Icon(Icons.Default.DateRange, contentDescription = "Másik napra: ${item.title}") }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: LocalDate,
    inMonth: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    deadlines: Int,
    appointments: Int,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.height(48.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(
            Modifier
                .size(30.dp)
                .background(if (isSelected) colors.primaryContainer else Color.Transparent, CircleShape)
                .then(if (isToday && !isSelected) Modifier.border(1.5.dp, colors.onSurface, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${day.dayOfMonth}",
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    isSelected -> colors.onPrimaryContainer
                    inMonth -> colors.onSurface
                    else -> colors.outline
                },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(6.dp)) {
            repeat(minOf(deadlines, 3)) { Box(Modifier.size(5.dp).background(colors.primary, CircleShape)) }
            repeat(minOf(appointments, 3)) { Box(Modifier.size(5.dp).border(1.dp, colors.primary, CircleShape)) }
        }
    }
}

private val monthFormat = DateTimeFormatter.ofPattern("yyyy. MMMM", Locale.forLanguageTag("hu"))
private val dayFormat = DateTimeFormatter.ofPattern("MMMM d., EEEE", Locale.forLanguageTag("hu"))
