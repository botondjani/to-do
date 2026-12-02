package io.github.botondjani.todo.ui

import androidx.compose.material3.rememberModalBottomSheetState
import io.github.botondjani.todo.data.remainingThisWeek
import io.github.botondjani.todo.data.weekStart
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.botondjani.todo.R
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Frequency
import io.github.botondjani.todo.data.Habit
import io.github.botondjani.todo.data.onDay
import io.github.botondjani.todo.data.streak
import io.github.botondjani.todo.data.weeklyDone
import io.github.botondjani.todo.data.weeklyTarget
import io.github.botondjani.todo.data.withDay
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

private val dayNames = listOf("H", "K", "Sze", "Cs", "P", "Szo", "V")

fun frequencyLabel(habit: Habit): String = when (habit.frequency) {
    Frequency.DAILY -> "Naponta"
    Frequency.WEEKLY -> "Heti ${habit.timesPerWeek}×"
    Frequency.DAYS -> DayOfWeek.entries.filter { habit.onDay(it) }.joinToString(", ") { dayNames[it.value - 1] }
}

fun streakLabel(habit: Habit, streak: Int): String? = if (streak == 0) null else when (habit.frequency) {
    Frequency.DAILY -> "Sorozat: $streak nap"
    Frequency.WEEKLY -> "Sorozat: $streak hét"
    Frequency.DAYS -> "Sorozat: $streak×"
}

@Composable
fun HabitList(
    habits: List<Habit>?,
    done: Map<Long, Set<LocalDate>>,
    categories: List<Category>,
    runningHabitId: Long?,
    onClick: (Habit) -> Unit,
    onToggle: (Habit) -> Unit,
    onTimer: (Habit) -> Unit,
) {
    if (habits == null) return
    if (habits.isEmpty()) {
        EmptyState("Még nincs szokás. Kezdj egy kicsivel.")
        return
    }
    val byId = categories.associateBy { it.id }
    LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 250.dp)) {
        items(habits, key = { it.id }) { habit ->
            HabitRow(habit, byId[habit.categoryId], done[habit.id].orEmpty(), runningHabitId == habit.id, onClick, onToggle, onTimer)
        }
    }
}

@Composable
fun HabitRow(
    habit: Habit,
    category: Category?,
    done: Set<LocalDate>,
    running: Boolean,
    onClick: (Habit) -> Unit,
    onToggle: (Habit) -> Unit,
    onTimer: (Habit) -> Unit,
) {
    val today = LocalDate.now()
    Tile(onClick = { onClick(habit) }, stripe = category?.let { androidx.compose.ui.graphics.Color(it.color) }) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(habit.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ProvideTextStyle(MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                    if (category != null) {
                        CategoryDot(category)
                        Text(category.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        listOfNotNull(
                            frequencyLabel(habit),
                            "a héten ${habit.weeklyDone(done, today)}/${habit.weeklyTarget()}",
                            streakLabel(habit, habit.streak(done, today)),
                        ).joinToString(" · "),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            WeekDots(done, today)
        }
        if (habit.timed) {
            IconButton(onClick = { onTimer(habit) }) {
                if (running) {
                    Icon(painterResource(R.drawable.ic_stop), contentDescription = "Időmérő leállítása")
                } else {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Időmérő indítása")
                }
            }
        }
        CheckCircle(checked = today in done, onCheckedChange = { onToggle(habit) })
    }
}

/** This week Monday → Sunday: filled = done, ring = today; the tick on the right is for today. */
@Composable
private fun WeekDots(done: Set<LocalDate>, today: LocalDate) {
    val start = weekStart(today)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 2.dp)) {
        (0L..6L).map { start.plusDays(it) }.forEach { day ->
            Box(
                Modifier
                    .size(10.dp)
                    .background(if (day in done) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    .then(if (day == today) Modifier.border(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape) else Modifier),
            )
        }
    }
}

/**
 * A habit up close: this week's count and what's left, the streak, the last five weeks (a tap ticks or unticks
 * a day, also a missed one), and when it was done.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitDetail(habit: Habit, done: Set<LocalDate>, onToggleDay: (LocalDate) -> Unit, onEdit: () -> Unit, onDismiss: () -> Unit) {
    val today = LocalDate.now()
    val left = habit.remainingThisWeek(done, today)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column {
                Text(habit.title, style = MaterialTheme.typography.titleLarge)
                Text(frequencyLabel(habit), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${habit.weeklyDone(done, today)}/${habit.weeklyTarget()}", style = MaterialTheme.typography.displaySmall)
                Text(
                    if (left == 0) "Megvan a heti cél." else "a héten · még $left kell",
                    Modifier.padding(bottom = 6.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            streakLabel(habit, habit.streak(done, today))?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            Text("Az elmúlt 4 hét (koppints egy napra a pipához)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth()) {
                dayNames.forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall) }
            }
            val firstWeek = weekStart(today).minusWeeks(3)
            (0L..3L).forEach { w ->
                Row(Modifier.fillMaxWidth()) {
                    (0L..6L).map { firstWeek.plusWeeks(w).plusDays(it) }.forEach { day ->
                        val isDone = day in done
                        val future = day > today
                        Box(Modifier.weight(1f).height(38.dp), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .background(if (isDone) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, CircleShape)
                                    .then(if (day == today) Modifier.border(1.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                    .then(if (future) Modifier else Modifier.clickable { onToggleDay(day) })
                                    .semantics { contentDescription = "${day.format(dayFormat)}${if (isDone) ", kész" else ""}" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "${day.dayOfMonth}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when {
                                        isDone -> MaterialTheme.colorScheme.onPrimaryContainer
                                        future -> MaterialTheme.colorScheme.outline
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            }
                        }
                    }
                }
            }
            val recent = done.filter { it <= today }.sortedDescending().take(10)
            if (recent.isNotEmpty()) {
                Text("Mikor csináltad", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                recent.forEach { Text(it.format(dayFormat)) }
            } else {
                Text("Még egyszer sem pipáltad. Ma kezdheted.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onEdit) { Text("Szerkesztés") }
            }
        }
    }
}

private val dayFormat = java.time.format.DateTimeFormatter.ofPattern("MMMM d., EEEE", java.util.Locale.forLanguageTag("hu"))

/** Running timer strip under the top bar. */
@Composable
fun TimerBar(title: String, startedAt: Instant, onStop: () -> Unit) {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(startedAt) {
        while (true) {
            now = Instant.now()
            delay(1000)
        }
    }
    TimerBarContent(title, Duration.between(startedAt, now).seconds.coerceAtLeast(0), onStop)
}

@Composable
fun TimerBarContent(title: String, seconds: Long, onStop: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(clockLabel(seconds), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = onStop) {
            Icon(painterResource(R.drawable.ic_stop), contentDescription = "Időmérő leállítása", tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitEditor(
    initial: Habit,
    categories: List<Category>,
    onSave: (Habit) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var habit by remember { mutableStateOf(initial) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp).imePadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = habit.title,
                onValueChange = { habit = habit.copy(title = it) },
                label = { Text("Mi a szokás?") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Kategória", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CategoryChips(categories, habit.categoryId, "Nincs", { habit = habit.copy(categoryId = it) })
            Text("Milyen gyakran?", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val options = listOf(Frequency.DAILY to "Naponta", Frequency.WEEKLY to "Hetente", Frequency.DAYS to "Napokon")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, (frequency, label) ->
                    SegmentedButton(
                        selected = habit.frequency == frequency,
                        onClick = { habit = habit.copy(frequency = frequency) },
                        shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    ) { Text(label) }
                }
            }
            when (habit.frequency) {
                Frequency.WEEKLY -> SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    (1..6).forEach { n ->
                        SegmentedButton(
                            selected = habit.timesPerWeek == n,
                            onClick = { habit = habit.copy(timesPerWeek = n) },
                            shape = SegmentedButtonDefaults.itemShape(n - 1, 6),
                        ) { Text("$n×") }
                    }
                }
                Frequency.DAYS -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DayOfWeek.entries.forEach { day ->
                        FilterChip(
                            selected = habit.onDay(day),
                            onClick = { habit = habit.withDay(day, !habit.onDay(day)) },
                            label = { Text(dayNames[day.value - 1]) },
                        )
                    }
                }
                Frequency.DAILY -> Unit
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Időméréssel", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = habit.timed, onCheckedChange = { habit = habit.copy(timed = it) })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Törlés") }
                Button(
                    onClick = { onSave(habit.copy(title = habit.title.trim())) },
                    enabled = habit.title.isNotBlank() && (habit.frequency != Frequency.DAYS || habit.days != 0),
                ) { Text("Mentés") }
            }
        }
    }
}
