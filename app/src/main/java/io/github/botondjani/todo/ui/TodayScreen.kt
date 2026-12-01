package io.github.botondjani.todo.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.botondjani.todo.App
import io.github.botondjani.todo.calendar.CalendarSync
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.DEFAULT_MINUTES
import io.github.botondjani.todo.data.ChecklistItem
import io.github.botondjani.todo.data.Habit
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.dueToday
import java.time.LocalDate
import io.github.botondjani.todo.data.Suggestion
import io.github.botondjani.todo.data.suggest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.LocalTime

private const val EMPTY = "Ma nincs teendő. Élvezd."

/** Today's and overdue todos, then up to 3 suggestions that fit today's free calendar time. No notification. */
@Composable
fun TodayScreen(
    today: List<Item>?,
    all: List<Item>,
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
    /** Morning "ne hagyd otthon" items still to tick. */
    checklist: List<ChecklistItem>,
    onChecklistTick: (ChecklistItem) -> Unit,
    /** After the evening time: what tomorrow morning's checklist will hold. */
    tomorrowChecklist: List<ChecklistItem>,
    onOpenChecklist: () -> Unit,
    /** Written down today without date or category: would otherwise only be in the inbox. */
    unsorted: List<Item>,
    /** Next week's focus from the last weekly review. */
    focus: String,
    habits: List<Habit>,
    habitDone: Map<Long, Set<LocalDate>>,
    runningHabitId: Long?,
    onHabitClick: (Habit) -> Unit,
    onHabitToggle: (Habit) -> Unit,
    onHabitTimer: (Habit) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val settings by remember { app.settings.notify }.collectAsStateWithLifecycle(null)
    val suggestions by produceState(emptyList<Suggestion>(), all, settings) {
        val s = settings ?: return@produceState
        value = withContext(Dispatchers.IO) {
            val at = LocalDateTime.now()
            val dayEnd = at.toLocalDate().atTime(s.night.takeIf { it.on }?.start ?: LocalTime.of(22, 0))
            if (dayEnd <= at) emptyList() else suggest(all, CalendarSync.busyToday(context, at.toLocalDate()), at, dayEnd)
        }
    }
    if (today == null) return
    // When tomorrow's list is shown, its items aren't suggested again.
    val suggested = if (today.isEmpty()) suggestions.filter { s -> tomorrow.none { it.id == s.item.id } } else suggestions
    val date = now.toLocalDate()
    val todayHabits = habits.filter { val done = habitDone[it.id].orEmpty(); it.dueToday(done, date) || date in done }
    if (today.isEmpty() && suggested.isEmpty() && todayHabits.isEmpty() && focus.isBlank() && checklist.isEmpty() && doneToday.isEmpty() && tomorrowChecklist.isEmpty() && unsorted.isEmpty() && tomorrow.isEmpty() && others.isEmpty()) {
        EmptyState(EMPTY)
        return
    }
    val byId = categories.associateBy { it.id }
    LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 190.dp)) {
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
        if (today.isEmpty()) {
            item { Text(EMPTY, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (tomorrow.isNotEmpty()) {
                item(key = "tomorrowTodos") { SectionTitle("Holnap") }
                items(tomorrow, key = { "t${it.id}" }) { item ->
                    ItemRow(item, byId[item.categoryId], now, { onClick(item) }, { onDone(item) }, Modifier.animateItem(), onDelete = { onDelete(item) })
                }
            }
        }
        items(today, key = { it.id }) { item ->
            ItemRow(item, byId[item.categoryId], now, { onClick(item) }, { onDone(item) }, Modifier.animateItem(), onDelete = { onDelete(item) })
        }
        // Tomorrow comes after today, always.
        if (tomorrowChecklist.isNotEmpty()) {
            item(key = "tomorrow") { TomorrowChecklist(tomorrowChecklist, onOpenChecklist) }
        }
        if (unsorted.isNotEmpty()) {
            item(key = "unsorted") { SectionTitle("Ma felírt, még besorolatlan") }
            items(unsorted, key = { "n${it.id}" }) { item ->
                ItemRow(item, null, now, { onClick(item) }, { onDone(item) }, Modifier.animateItem(), hint = "Koppints a besoroláshoz", onDelete = { onDelete(item) })
            }
        }
        if (todayHabits.isNotEmpty()) {
            item(key = "habits") { SectionTitle("Szokások") }
            items(todayHabits, key = { "h${it.id}" }) { habit ->
                HabitRow(
                    habit, byId[habit.categoryId], habitDone[habit.id].orEmpty(), runningHabitId == habit.id,
                    onHabitClick, onHabitToggle, onHabitTimer,
                )
            }
        }
        if (suggested.isNotEmpty()) {
            item(key = "suggestions") { SectionTitle("Ma jól megcsinálható") }
            items(suggested, key = { "s${it.item.id}" }) { s ->
                ItemRow(
                    s.item, byId[s.item.categoryId], now, { onClick(s.item) }, { onDone(s.item) }, Modifier.animateItem(),
                    hint = "${timeLabel(s.from.toLocalTime())}–${timeLabel(s.to.toLocalTime())} szabad · ≈${s.item.durationMinutes ?: DEFAULT_MINUTES} p",
                )
            }
        }
        val shown = suggested.map { it.item.id }.toSet() + if (today.isEmpty()) tomorrow.map { it.id } else emptyList()
        val rest = others.filter { it.id !in shown }
        if (rest.isNotEmpty()) {
            item(key = "others") { SectionTitle("Többi teendő (${rest.size})") }
            items(rest, key = { "o${it.id}" }) { item ->
                ItemRow(item, byId[item.categoryId], now, { onClick(item) }, { onDone(item) }, Modifier.animateItem(), onDelete = { onDelete(item) })
            }
        }
        if (doneToday.isNotEmpty()) {
            item(key = "done") { SectionTitle("Ma kész (${doneToday.size})") }
            items(doneToday, key = { "d${it.id}" }) { item ->
                DoneRow(item, { onClick(item) }, { onReopen(item) }, Modifier.animateItem())
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        Modifier.padding(start = 20.dp, top = 20.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleLarge,
    )
}
