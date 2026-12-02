package io.github.botondjani.todo.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AssistChip
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.ChecklistItem
import io.github.botondjani.todo.data.Habit
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.dueToday
import java.time.LocalDate
import java.time.LocalDateTime

private const val EMPTY = "Ma nincs teendő. Élvezd."

/** Today's and overdue todos first, then the rest; finished ones at the bottom. */
@Composable
fun TodayScreen(
    today: List<Item>?,
    categories: List<Category>,
    now: LocalDateTime,
    onClick: (Item) -> Unit,
    onDone: (Item) -> Unit,
    /** Finished today, shown at the bottom so the day's work stays visible. */
    doneToday: List<Item>,
    onReopen: (Item) -> Unit,
    /** Swipe to delete (with undo). */
    onDelete: (Item) -> Unit,
    /** Shown when nothing is left for today: what tomorrow holds, most urgent first. */
    tomorrow: List<Item>,
    /** Every other open todo, so nothing written down is out of sight. */
    others: List<Item>,
    /** "Mit csináljak most?": one todo for right now. */
    onWhatNow: () -> Unit = {},
    /** Open quick todos, and the list of them. */
    quickCount: Int = 0,
    onQuick: () -> Unit = {},
    /** Morning "ne hagyd otthon" items still to tick. */
    checklist: List<Pair<ChecklistItem, Boolean>>,
    /** (item, was it ticked): ticks or unticks. */
    onChecklistTick: (ChecklistItem, Boolean) -> Unit,
    /** The next morning's list (see upcomingChecklist). */
    tomorrowChecklist: List<ChecklistItem>,
    /** After midnight, before the list's start time: the "next morning" is this one. */
    tomorrowIsToday: Boolean = false,
    onOpenChecklist: () -> Unit,
    /** Next week's focus from the last weekly review. */
    focus: String,
    habits: List<Habit>,
    habitDone: Map<Long, Set<LocalDate>>,
    runningHabitId: Long?,
    onHabitClick: (Habit) -> Unit,
    onHabitToggle: (Habit) -> Unit,
    onHabitTimer: (Habit) -> Unit,
) {
    if (today == null) return
    val date = now.toLocalDate()
    val todayHabits = habits.filter { val done = habitDone[it.id].orEmpty(); it.dueToday(done, date) || date in done }
    if (today.isEmpty() && todayHabits.isEmpty() && focus.isBlank() && checklist.isEmpty() && doneToday.isEmpty() && tomorrowChecklist.isEmpty() && tomorrow.isEmpty() && others.isEmpty()) {
        EmptyState(EMPTY)
        return
    }
    val byId = categories.associateBy { it.id }
    var othersOpen by rememberSaveable { mutableStateOf(false) }
    var doneOpen by rememberSaveable { mutableStateOf(false) }
    val shown = if (today.isEmpty()) tomorrow.map { it.id }.toSet() else emptySet()
    val rest = others.filter { it.id !in shown }
    // Only what is really for today: undated new ones are with the rest (and in Beérkezett if uncategorized).
    val todayAll = today
    LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 250.dp)) {
        if (checklist.isNotEmpty()) {
            item(key = "checklist") { ChecklistCard(checklist, onChecklistTick) }
        }
        if (focus.isNotBlank()) {
            item(key = "focus") {
                Text(
                    "A hét fókusza: $focus",
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        // One glance: how much of today is done.
        if (todayAll.isNotEmpty() || doneToday.isNotEmpty()) {
            item(key = "progress") { DayProgress(open = todayAll.size, done = doneToday.size) }
        }
        // Two shortcuts: one thing for right now, or the quick ones for a spare few minutes.
        item(key = "shortcuts") {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = onWhatNow, label = { Text("Mit csináljak most?") })
                if (quickCount > 0) {
                    AssistChip(
                        onClick = onQuick,
                        label = { Text("Gyors teendők · $quickCount") },
                        leadingIcon = { Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.tertiary, CircleShape)) },
                    )
                }
            }
        }
        if (todayAll.isEmpty()) {
            if (doneToday.isEmpty()) item { Text(EMPTY, Modifier.padding(horizontal = 20.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (tomorrow.isNotEmpty()) {
                item(key = "tomorrowTodos") { SectionHeader("Holnap", tomorrow.size) }
                items(tomorrow, key = { "t${it.id}" }) { item ->
                    ItemRow(item, byId[item.categoryId], now, { onClick(item) }, { onDone(item) }, Modifier.animateItem(), onDelete = { onDelete(item) })
                }
            }
        }
        items(today, key = { it.id }) { item ->
            ItemRow(item, byId[item.categoryId], now, { onClick(item) }, { onDone(item) }, Modifier.animateItem(), onDelete = { onDelete(item) })
        }
        if (todayHabits.isNotEmpty()) {
            item(key = "habits") { SectionHeader("Szokások", todayHabits.size) }
            items(todayHabits, key = { "h${it.id}" }) { habit ->
                HabitRow(
                    habit, byId[habit.categoryId], habitDone[habit.id].orEmpty(), runningHabitId == habit.id,
                    onHabitClick, onHabitToggle, onHabitTimer,
                )
            }
        }
        // Tomorrow comes after today, always.
        if (tomorrowChecklist.isNotEmpty()) {
            item(key = "tomorrow") { TomorrowChecklist(tomorrowChecklist, tomorrowIsToday, onOpenChecklist) }
        }
        if (rest.isNotEmpty()) {
            item(key = "others") { SectionHeader("Többi teendő", rest.size, othersOpen) { othersOpen = !othersOpen } }
            if (othersOpen) {
                items(rest, key = { "o${it.id}" }) { item ->
                    ItemRow(item, byId[item.categoryId], now, { onClick(item) }, { onDone(item) }, Modifier.animateItem(), onDelete = { onDelete(item) })
                }
            }
        }
        if (doneToday.isNotEmpty()) {
            item(key = "done") { SectionHeader("Ma kész", doneToday.size, doneOpen) { doneOpen = !doneOpen } }
            if (doneOpen) {
                items(doneToday, key = { "d${it.id}" }) { item ->
                    DoneRow(item, { onClick(item) }, { onReopen(item) }, Modifier.animateItem())
                }
            }
        }
    }
}

/** "3 maradt · 2 kész" with a thin bar. */
@Composable
private fun DayProgress(open: Int, done: Int) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            if (open == 0) "Mára minden kész." else listOfNotNull("$open maradt", "$done kész".takeIf { done > 0 }).joinToString(" · "),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(progress = { done.toFloat() / (open + done) }, Modifier.fillMaxWidth(), drawStopIndicator = {})
    }
}

/** A small section header with its count; tappable to fold when [expanded] is given. */
@Composable
private fun SectionHeader(text: String, count: Int, expanded: Boolean? = null, onToggle: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onToggle != null) Modifier.clickable(onClick = onToggle) else Modifier)
            .padding(start = 20.dp, end = 16.dp, top = 18.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$text · $count", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (expanded != null) {
            Icon(
                if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = if (expanded) "Összecsukás" else "Kinyitás",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
