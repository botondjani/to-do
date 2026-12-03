package io.github.botondjani.todo.ui

import io.github.botondjani.todo.data.looksQuick
import io.github.botondjani.todo.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.DisposableEffect
import io.github.botondjani.todo.data.paused
import androidx.compose.material.icons.filled.Place
import io.github.botondjani.todo.data.mapsUri
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.IconButton
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import io.github.botondjani.todo.data.Step
import io.github.botondjani.todo.App
import io.github.botondjani.todo.data.startRepeat
import io.github.botondjani.todo.data.DEFAULT_REPEAT_TIME
import io.github.botondjani.todo.data.WEEKDAYS
import io.github.botondjani.todo.data.EVERY_DAY
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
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
import java.time.LocalDateTime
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
    /** Turn this todo into a habit (null: not offered). */
    onMakeHabit: (() -> Unit)? = null,
    /** Work on it in focus mode (null: not offered). */
    onFocus: (() -> Unit)? = null,
) {
    var item by remember { mutableStateOf(initial) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    val focus = remember { FocusRequester() }
    val today = LocalDate.now()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        // About 60% of the screen; the fields scroll, the buttons stay put.
        val maxHeight = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * 0.55f).toDp() }
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .imePadding()
                .heightIn(max = maxHeight),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
            // Anything else worth keeping with it, right under the title.
            OutlinedTextField(
                value = item.note,
                onValueChange = { item = item.copy(note = it) },
                label = { Text("Megjegyzés") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            item.audioFile?.let { path -> AudioNote(path) { item = item.copy(audioFile = null).also { java.io.File(path).delete() } } }
            // Steps right under the title: they're part of what the todo is.
            if (item.type == ItemType.TODO && initial.id != 0L) StepsSection(initial.id)
            Field("Kategória") { CategoryChips(categories, item.categoryId, "Nincs", { item = item.copy(categoryId = it) }) }
            if (item.type == ItemType.TODO) {
                Field("Prioritás") {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        (1..5).forEach { priority ->
                            SegmentedButton(
                                selected = item.priority == priority,
                                onClick = { item = item.copy(priority = priority) },
                                shape = SegmentedButtonDefaults.itemShape(priority - 1, 5),
                                icon = {},
                            ) { Text("$priority") }
                        }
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
                            Text(item.scheduledAt?.let { "Időpont: ${deadlineLabel(it.toLocalDate(), it.toLocalTime(), today)}" } ?: "Időpont")
                        },
                        leadingIcon = { Icon(Icons.Default.DateRange, contentDescription = null) },
                    )
                    if (item.scheduledAt != null) {
                        FilterChip(selected = item.inCalendar, onClick = { item = item.copy(inCalendar = !item.inCalendar) }, label = { Text("Naptárba") })
                    }
                }
                // An address or a Google Maps link: opens in Maps.
                val context = LocalContext.current
                OutlinedTextField(
                    value = item.location.orEmpty(),
                    onValueChange = { item = item.copy(location = it.ifBlank { null }) },
                    label = { Text("Helyszín (cím vagy Google Maps link)") },
                    singleLine = true,
                    trailingIcon = item.location?.let { location ->
                        {
                            IconButton(onClick = { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, mapsUri(location))) }) {
                                Icon(Icons.Default.Place, contentDescription = "Megnyitás térképen")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (places.isNotEmpty()) {
                    Field("Érkezéskor") {
                        ChipRow {
                            FilterChip(item.placeId == null, onClick = { item = item.copy(placeId = null) }, label = { Text("Nincs") })
                            places.forEach { place ->
                                FilterChip(item.placeId == place.id, onClick = { item = item.copy(placeId = place.id) }, label = { Text(place.name) })
                            }
                        }
                    }
                }
                Field("Ismétlés") {
                    ChipRow {
                        val weekly = 1 shl ((item.deadlineDate ?: today).dayOfWeek.value - 1)
                        listOf(0 to "Nincs", EVERY_DAY to "Naponta", WEEKDAYS to "Hétköznap", weekly to "Hetente").forEach { (days, label) ->
                            FilterChip(
                                selected = item.repeatDays == days || (days == weekly && item.repeatDays != 0 && item.repeatDays !in setOf(EVERY_DAY, WEEKDAYS)),
                                onClick = { item = item.copy(repeatDays = days, repeatTime = if (days == 0) null else item.repeatTime ?: DEFAULT_REPEAT_TIME) },
                                label = { Text(label) },
                            )
                        }
                        if (item.repeatDays != 0) {
                            AssistChip(onClick = { picker = Picker.REPEAT_TIME }, label = { Text("Szól: ${timeLabel(item.repeatTime ?: DEFAULT_REPEAT_TIME)}") })
                            // A holiday: on hold until a day (tap again to resume).
                            AssistChip(
                                onClick = { if (item.pausedUntil != null) item = item.copy(pausedUntil = null) else picker = Picker.PAUSE_UNTIL },
                                label = { Text(item.pausedUntil?.let { "Szünetel ${dateLabel(it, today).removeSuffix(".")}-ig ✕" } ?: "Szünet") },
                            )
                        }
                    }
                }
                Field("Időigény") {
                    ChipRow {
                        // "Gyors": a few minutes, it shows with a green label and in "Gyors teendők".
                        FilterChip(selected = item.quick, onClick = { item = item.copy(quick = !item.quick) }, label = { Text("Gyors") })
                        listOf(null to "–", 15 to "15 p", 30 to "30 p", 60 to "1 ó", 120 to "2 ó").forEach { (minutes, label) ->
                            FilterChip(
                                selected = item.durationMinutes == minutes,
                                onClick = { item = item.copy(durationMinutes = minutes) },
                                label = { Text(label) },
                            )
                        }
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
                    if (onFocus != null) TextButton(onClick = onFocus) { Text("Fókusz") }
                }
            }
        }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                if (onMakeHabit != null) TextButton(onClick = onMakeHabit) { Text("Legyen szokás") }
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Törlés") }
                Button(
                    onClick = {
                        val trimmed = item.copy(title = item.title.trim(), note = item.note.trim())
                        val clean = if (trimmed.type == ItemType.IDEA) {
                            trimmed.copy(deadlineDate = null, deadlineTime = null, scheduledAt = null)
                        } else {
                            trimmed
                        }
                        // New items without a category go to Gemini for sorting (stay in the inbox if unclear);
                        // a new one that sounds like a few minutes gets "Gyors" right away.
                        val labelled = if (initial.id == 0L && !clean.quick) clean.copy(quick = looksQuick(clean.title, clean.durationMinutes)) else clean
                        val sorted = if (initial.id == 0L && labelled.categoryId == null) labelled.copy(aiPending = true) else labelled
                        val zone = ZoneId.systemDefault()
                        val repeatChanged = sorted.repeatDays != initial.repeatDays || sorted.repeatTime != initial.repeatTime
                        onSave(
                            when {
                                // A new or changed series starts again: today's (or the next) occurrence with its reminder.
                                sorted.repeatDays != 0 && repeatChanged -> sorted.startRepeat(sorted.repeatDays, sorted.repeatUntil, sorted.repeatTime, LocalDateTime.now(), zone)
                                    .paused(sorted.pausedUntil, LocalDateTime.now(), zone)
                                sorted.repeatDays != 0 && sorted.pausedUntil != initial.pausedUntil -> sorted.paused(sorted.pausedUntil, LocalDateTime.now(), zone)
                                sorted.repeatDays != 0 -> sorted
                                else -> sorted.copy(repeatUntil = null, pausedUntil = null).withReminder(initial.takeIf { it.id != 0L }, Instant.now(), zone)
                            },
                        )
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
        Picker.PAUSE_UNTIL -> {
            val state = rememberDatePickerState(today.plusDays(7).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            DatePickerDialog(
                onDismissRequest = { picker = null },
                confirmButton = {
                    TextButton(onClick = {
                        item = item.copy(pausedUntil = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() })
                        picker = null
                    }) { Text("Eddig szünetel") }
                },
                dismissButton = { TextButton(onClick = { picker = null }) { Text("Mégse") } },
            ) { DatePicker(state) }
        }
        Picker.REPEAT_TIME -> {
            val initialTime = item.repeatTime ?: DEFAULT_REPEAT_TIME
            val state = rememberTimePickerState(initialTime.hour, initialTime.minute, is24Hour = true)
            AlertDialog(
                onDismissRequest = { picker = null },
                confirmButton = {
                    TextButton(onClick = {
                        item = item.copy(repeatTime = LocalTime.of(state.hour, state.minute))
                        picker = null
                    }) { Text("OK") }
                },
                text = { TimePicker(state) },
            )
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

private enum class Picker { DEADLINE_DATE, DEADLINE_TIME, APPOINTMENT_DATE, APPOINTMENT_TIME, REPEAT_TIME, PAUSE_UNTIL }

/** The voice note kept with the todo ("ezt mentsd el"): play, stop, or throw away. */
@Composable
private fun AudioNote(path: String, onRemove: () -> Unit) {
    var player by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    DisposableEffect(path) { onDispose { player?.release() } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Hangjegyzet", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onClick = {
            val playing = player
            if (playing != null) {
                playing.release()
                player = null
            } else {
                player = runCatching {
                    android.media.MediaPlayer().apply {
                        setDataSource(path)
                        setOnCompletionListener { release(); player = null }
                        prepare()
                        start()
                    }
                }.getOrNull()
            }
        }) {
            if (player != null) {
                Icon(painterResource(R.drawable.ic_stop), contentDescription = "Megállítás")
            } else {
                Icon(Icons.Default.PlayArrow, contentDescription = "Lejátszás")
            }
        }
        IconButton(onClick = onRemove) { Icon(Icons.Default.Close, contentDescription = "Hangjegyzet törlése") }
    }
}

/** Small steps inside a saved todo: ticked, added and removed at once (no "Mentés" needed). */
@Composable
private fun StepsSection(itemId: Long) {
    val app = LocalContext.current.applicationContext as App
    val dao = app.db.dao()
    val steps by remember(itemId) { dao.steps(itemId) }.collectAsStateWithLifecycle(emptyList())
    var new by remember { mutableStateOf("") }
    fun add() {
        val title = new.trim()
        if (title.isNotEmpty()) app.scope.launch { dao.insert(Step(itemId = itemId, title = title)) }
        new = ""
    }
    Column {
        Text("Lépések", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        steps.forEach { step ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                CheckCircle(step.done, { done -> app.scope.launch { dao.upsert(step.copy(done = done)) } })
                Text(
                    step.title,
                    Modifier.weight(1f),
                    textDecoration = if (step.done) TextDecoration.LineThrough else null,
                    color = if (step.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                IconButton(onClick = { app.scope.launch { dao.delete(step) } }) { Icon(Icons.Default.Close, contentDescription = "Lépés törlése: ${step.title}") }
            }
        }
        OutlinedTextField(
            value = new,
            onValueChange = { new = it },
            placeholder = { Text("Új lépés") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
            trailingIcon = { IconButton(onClick = ::add, enabled = new.isNotBlank()) { Icon(Icons.Default.Add, contentDescription = "Lépés hozzáadása") } },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** A label on the left, the choice next to it: one line per field. */
@Composable
private fun Field(label: String, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(76.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}
