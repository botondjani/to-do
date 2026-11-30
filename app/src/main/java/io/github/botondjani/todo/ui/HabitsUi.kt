package io.github.botondjani.todo.ui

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
    LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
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
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick(habit) }
            .heightIn(min = 52.dp)
            .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
                            "${habit.weeklyDone(done, today)}/${habit.weeklyTarget()}",
                            streakLabel(habit, habit.streak(done, today)),
                        ).joinToString(" · "),
                    )
                }
            }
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
        Checkbox(checked = today in done, onCheckedChange = { onToggle(habit) })
    }
}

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
