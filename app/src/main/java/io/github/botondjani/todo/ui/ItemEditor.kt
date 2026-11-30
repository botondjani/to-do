package io.github.botondjani.todo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
) {
    var item by remember { mutableStateOf(initial) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { pickDate = true },
                        label = { Text(item.deadlineDate?.let { "Határidő: ${dateLabel(it, today)}" } ?: "Határidő") },
                        leadingIcon = { Icon(Icons.Default.DateRange, contentDescription = null) },
                    )
                    if (item.deadlineDate != null) {
                        AssistChip(
                            onClick = { pickTime = true },
                            label = { Text(item.deadlineTime?.let(::timeLabel) ?: "Óra") },
                        )
                    }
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
                        val clean = if (trimmed.type == ItemType.IDEA) trimmed.copy(deadlineDate = null, deadlineTime = null) else trimmed
                        onSave(clean.withReminder(initial.takeIf { it.id != 0L }, Instant.now(), ZoneId.systemDefault()))
                    },
                    enabled = item.title.isNotBlank(),
                ) { Text("Mentés") }
            }
        }
    }

    LaunchedEffect(Unit) { if (initial.id == 0L) focus.requestFocus() }

    if (pickDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (item.deadlineDate ?: today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    val date = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    item = item.copy(deadlineDate = date, deadlineTime = date?.let { item.deadlineTime })
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = {
                    item = item.copy(deadlineDate = null, deadlineTime = null)
                    pickDate = false
                }) { Text("Nincs határidő") }
            },
        ) { DatePicker(state) }
    }

    if (pickTime) {
        val initialTime = item.deadlineTime ?: LocalTime.of(9, 0)
        val state = rememberTimePickerState(initialTime.hour, initialTime.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            confirmButton = {
                TextButton(onClick = {
                    item = item.copy(deadlineTime = LocalTime.of(state.hour, state.minute))
                    pickTime = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = {
                    item = item.copy(deadlineTime = null)
                    pickTime = false
                }) { Text("Nincs óra") }
            },
            text = { TimePicker(state) },
        )
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
