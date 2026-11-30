package io.github.botondjani.todo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemType
import io.github.botondjani.todo.data.Place
import io.github.botondjani.todo.notify.withReminder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemEditor(
    initial: Item,
    categories: List<Category>,
    onSave: (Item) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
    measuredSeconds: Long = 0,
    places: List<Place> = LocalPlaces.current.values.toList(),
    timerRunning: Boolean = false,
    /** Null: no timer (new item, idea, capture). */
    onTimer: (() -> Unit)? = null,
) {
    var item by remember { mutableStateOf(initial) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    val focus = remember { FocusRequester() }
    val today = LocalDate.now()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .imePadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = item.title,
                onValueChange = { item = item.copy(title = it) },
                label = { Text(if (item.type == ItemType.TODO) "Mi a teendő?" else "Mi az ötlet?") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ItemType.entries.forEachIndexed { index, type ->
                    SegmentedButton(
                        selected = item.type == type,
                        onClick = { item = item.copy(type = type) },
                        shape = SegmentedButtonDefaults.itemShape(index, ItemType.entries.size),
                    ) { Text(type.label) }
                }
            }
            Label("Kategória")
            CategoryChips(categories, item.categoryId, "Nincs", { item = item.copy(categoryId = it) })
            if (item.type == ItemType.TODO) {
                Label("Prioritás")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    (1..5).forEach { priority ->
                        SegmentedButton(
                            selected = item.priority == priority,
                            onClick = { item = item.copy(priority = priority) },
                            shape = SegmentedButtonDefaults.itemShape(priority - 1, 5),
                        ) { Text("$priority") }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { picker = Picker.DEADLINE_DATE },
                        label = { Text(item.deadlineDate?.let { "Határidő: ${dateLabel(it, today)}" } ?: "Határidő") },
                    )
                    if (item.deadlineDate != null) {
                        AssistChip(
                            onClick = { picker = Picker.DEADLINE_TIME },
                            label = { Text(item.deadlineTime?.let(::timeLabel) ?: "Óra") },
                        )
                    }
                    AssistChip(
                        onClick = { picker = Picker.APPOINTMENT_DATE },
                        label = {
                            Text(item.scheduledAt?.let { "Időpont: ${deadlineLabel(it.toLocalDate(), it.toLocalTime(), today)}" } ?: "Időpont (naptárba)")
                        },
                        leadingIcon = { Icon(Icons.Default.DateRange, contentDescription = null) },
                    )
                }
                if (places.isNotEmpty()) {
                    Label("Helyszín (szól, ha odaérsz)")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(item.placeId == null, onClick = { item = item.copy(placeId = null) }, label = { Text("Nincs") })
                        places.forEach { place ->
                            FilterChip(item.placeId == place.id, onClick = { item = item.copy(placeId = place.id) }, label = { Text(place.name) })
                        }
                    }
                }
                Label("Becsült idő")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(null to "–", 15 to "15 p", 30 to "30 p", 60 to "1 ó", 120 to "2 ó").forEach { (minutes, label) ->
                        FilterChip(
                            selected = item.durationMinutes == minutes,
                            onClick = { item = item.copy(durationMinutes = minutes) },
                            label = { Text(label) },
                        )
                    }
                }
            }
            if (onTimer != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (measuredSeconds > 0) "Mért idő: ${durationLabel(measuredSeconds)}" else "Még nem mértél rá időt.",
                        Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = onTimer) { Text(if (timerRunning) "Időmérő leállítása" else "Időmérő indítása") }
                }
            }
            OutlinedTextField(
                value = item.note,
                onValueChange = { item = item.copy(note = it) },
                label = { Text("Jegyzet") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Törlés") }
                Button(
                    onClick = {
                        val trimmed = item.copy(title = item.title.trim(), note = item.note.trim())
                        val clean = if (trimmed.type == ItemType.IDEA) {
                            trimmed.copy(deadlineDate = null, deadlineTime = null, scheduledAt = null)
                        } else {
                            trimmed
                        }
                        // New items without a category go to Gemini for sorting (stay in the inbox if unclear).
                        val sorted = if (initial.id == 0L && clean.categoryId == null) clean.copy(aiPending = true) else clean
                        onSave(sorted.withReminder(initial.takeIf { it.id != 0L }, Instant.now(), ZoneId.systemDefault()))
                    },
                    enabled = item.title.isNotBlank(),
                ) { Text("Mentés") }
            }
        }
    }

    LaunchedEffect(Unit) { if (initial.id == 0L) focus.requestFocus() }

    when (val current = picker) {
        Picker.DEADLINE_DATE, Picker.APPOINTMENT_DATE -> {
            val deadline = current == Picker.DEADLINE_DATE
            val initialDate = (if (deadline) item.deadlineDate else item.scheduledAt?.toLocalDate()) ?: today
            val state = rememberDatePickerState(initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            DatePickerDialog(
                onDismissRequest = { picker = null },
                confirmButton = {
                    TextButton(onClick = {
                        val date = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                        if (deadline) {
                            item = item.copy(deadlineDate = date, deadlineTime = date?.let { item.deadlineTime })
                            picker = null
                        } else {
                            item = item.copy(scheduledAt = date?.atTime(item.scheduledAt?.toLocalTime() ?: LocalTime.of(9, 0)))
                            picker = if (date != null) Picker.APPOINTMENT_TIME else null
                        }
                    }) { Text("OK") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        item = if (deadline) item.copy(deadlineDate = null, deadlineTime = null) else item.copy(scheduledAt = null)
                        picker = null
                    }) { Text(if (deadline) "Nincs határidő" else "Nincs időpont") }
                },
            ) { DatePicker(state) }
        }
        Picker.DEADLINE_TIME, Picker.APPOINTMENT_TIME -> {
            val deadline = current == Picker.DEADLINE_TIME
            val initialTime = (if (deadline) item.deadlineTime else item.scheduledAt?.toLocalTime()) ?: LocalTime.of(9, 0)
            val state = rememberTimePickerState(initialTime.hour, initialTime.minute, is24Hour = true)
            AlertDialog(
                onDismissRequest = { picker = null },
                confirmButton = {
                    TextButton(onClick = {
                        val time = LocalTime.of(state.hour, state.minute)
                        item = if (deadline) item.copy(deadlineTime = time) else item.copy(scheduledAt = item.scheduledAt?.toLocalDate()?.atTime(time))
                        picker = null
                    }) { Text("OK") }
                },
                dismissButton = {
                    if (deadline) {
                        TextButton(onClick = {
                            item = item.copy(deadlineTime = null)
                            picker = null
                        }) { Text("Nincs óra") }
                    }
                },
                text = { TimePicker(state) },
            )
        }
        null -> Unit
    }
}

private enum class Picker { DEADLINE_DATE, DEADLINE_TIME, APPOINTMENT_DATE, APPOINTMENT_TIME }

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
