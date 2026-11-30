package io.github.botondjani.todo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.botondjani.todo.data.Achievement
import io.github.botondjani.todo.data.AchievementType
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Goal
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemStatus
import io.github.botondjani.todo.data.Milestone
import io.github.botondjani.todo.data.goalProgress
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val fullDate = DateTimeFormatter.ofPattern("yyyy. MMM d.", Locale.forLanguageTag("hu"))

@Composable
fun GoalList(
    goals: List<Goal>?,
    milestones: List<Milestone>,
    items: List<Item>,
    onOpen: (Goal) -> Unit,
    onNew: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        when {
            goals == null -> Unit
            goals.isEmpty() -> EmptyState("Még nincs nagy cél. Mi lenne az első?")
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                items(goals, key = { it.id }) { goal ->
                    val ms = milestones.filter { it.goalId == goal.id }
                    val its = items.filter { it.goalId == goal.id }
                    val progress = goalProgress(ms, its)
                    Column(
                        Modifier.fillMaxWidth().clickable { onOpen(goal) }.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(goal.title, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            listOfNotNull(
                                goal.targetDate?.format(fullDate),
                                "${ms.count { it.completedAt != null }}/${ms.size} mérföldkő",
                                "${(progress * 100).toInt()}%",
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth())
                    }
                }
            }
        }
        FloatingActionButton(onClick = onNew, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            Icon(Icons.Default.Add, contentDescription = "Új cél")
        }
    }
}

/** One goal: milestones with their todos, other todos, step suggestions, done button. */
@Composable
fun GoalDetail(
    goal: Goal,
    milestones: List<Milestone>,
    items: List<Item>,
    categories: List<Category>,
    now: LocalDateTime,
    steps: List<String>,
    stepsLoading: Boolean,
    onEditGoal: () -> Unit,
    onNewMilestone: () -> Unit,
    onEditMilestone: (Milestone) -> Unit,
    onToggleMilestone: (Milestone) -> Unit,
    onNewItem: (Milestone?) -> Unit,
    onEditItem: (Item) -> Unit,
    onDoneItem: (Item) -> Unit,
    onSuggest: () -> Unit,
    onAcceptStep: (String) -> Unit,
    onDismissStep: (String) -> Unit,
    onComplete: () -> Unit,
) {
    val byId = categories.associateBy { it.id }
    val progress = goalProgress(milestones, items)
    @Composable
    fun itemRows(list: List<Item>) = list.forEach { item ->
        ItemRow(
            item, byId[item.categoryId], now, { onEditItem(item) },
            onDone = if (item.status == ItemStatus.OPEN) ({ onDoneItem(item) }) else null,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        listOfNotNull(goal.targetDate?.let { "Céldátum: ${it.format(fullDate)}" }, "${(progress * 100).toInt()}% kész").joinToString(" · "),
                        Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = onEditGoal) { Text("Szerkesztés") }
                }
                LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth())
            }
        }
        milestones.forEach { milestone ->
            item(key = "m${milestone.id}") {
                val done = milestone.completedAt != null
                Row(
                    Modifier.fillMaxWidth().clickable { onEditMilestone(milestone) }.heightIn(min = 52.dp).padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            milestone.title,
                            style = MaterialTheme.typography.titleMedium,
                            textDecoration = if (done) TextDecoration.LineThrough else null,
                        )
                        milestone.targetDate?.let {
                            Text(it.format(fullDate), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Checkbox(checked = done, onCheckedChange = { onToggleMilestone(milestone) })
                }
            }
            item(key = "mi${milestone.id}") {
                Column {
                    itemRows(items.filter { it.milestoneId == milestone.id })
                    TextButton(onClick = { onNewItem(milestone) }, Modifier.padding(start = 28.dp)) { Text("+ Teendő") }
                }
            }
        }
        item(key = "other") {
            val other = items.filter { it.milestoneId == null }
            Column {
                if (milestones.isNotEmpty() && other.isNotEmpty()) {
                    Text("Egyéb teendők", Modifier.padding(start = 20.dp, top = 12.dp), style = MaterialTheme.typography.titleSmall)
                }
                itemRows(other)
                FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onNewMilestone) { Text("+ Mérföldkő") }
                    TextButton(onClick = { onNewItem(null) }) { Text("+ Teendő") }
                    TextButton(onClick = onSuggest, enabled = !stepsLoading) { Text("Javasolj lépéseket") }
                }
            }
        }
        if (stepsLoading) {
            item(key = "loading") {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("Gondolkodom…", Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(steps, key = { "s$it" }) { step ->
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(step, Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                IconButton(onClick = { onAcceptStep(step) }) { Icon(Icons.Default.Add, contentDescription = "Hozzáadás mérföldkőként") }
                IconButton(onClick = { onDismissStep(step) }) { Icon(Icons.Default.Close, contentDescription = "Elvetés") }
            }
        }
        item(key = "complete") {
            OutlinedButton(onClick = onComplete, modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                Text("Cél teljesítve")
            }
        }
    }
}

@Composable
fun TrophyWall(achievements: List<Achievement>?) {
    if (achievements == null) return
    if (achievements.isEmpty()) {
        EmptyState("Még üres. Ide kerülnek a teljesített nagy célok és a rekordjaid.")
        return
    }
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        items(achievements, key = { it.id }) { a ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(a.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${if (a.type == AchievementType.GOAL) "Nagy cél" else "Rekord"} · ${a.date.format(fullDate)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Title + optional date, for goals and milestones. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TitleDateEditor(
    label: String,
    initialTitle: String,
    initialDate: LocalDate?,
    onSave: (String, LocalDate?) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(initialTitle) }
    var date by remember { mutableStateOf(initialDate) }
    var picking by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(label) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            AssistChip(
                onClick = { picking = true },
                label = { Text(date?.let { "Céldátum: ${it.format(fullDate)}" } ?: "Céldátum") },
                leadingIcon = { Icon(Icons.Default.DateRange, contentDescription = null) },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Törlés") }
                Button(onClick = { onSave(title.trim(), date) }, enabled = title.isNotBlank()) { Text("Mentés") }
            }
        }
    }
    if (picking) {
        val state = rememberDatePickerState((date ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    date = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = {
                    date = null
                    picking = false
                }) { Text("Nincs céldátum") }
            },
        ) { DatePicker(state) }
    }
}
