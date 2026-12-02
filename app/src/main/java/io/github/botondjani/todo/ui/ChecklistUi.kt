package io.github.botondjani.todo.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.botondjani.todo.App
import io.github.botondjani.todo.data.ChecklistItem
import io.github.botondjani.todo.data.ChecklistTick
import io.github.botondjani.todo.data.checklistEditDate
import io.github.botondjani.todo.data.checklistFor
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayName = DateTimeFormatter.ofPattern("EEEE", Locale.forLanguageTag("hu"))

/** Top of Ma in the morning: pulses until everything is ticked. */
@Composable
fun ChecklistCard(items: List<Pair<ChecklistItem, Boolean>>, onToggle: (ChecklistItem, Boolean) -> Unit) {
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "pulse",
    )
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        color = lerp(colors.surfaceContainerLow, colors.secondaryContainer, pulse),
        border = BorderStroke(2.dp, lerp(colors.outlineVariant, colors.primaryContainer, pulse)),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 2.dp, top = 12.dp, bottom = 4.dp)) {
            Text("Ne hagyd otthon!", style = MaterialTheme.typography.titleLarge)
            // Ticked ones stay (crossed out) until the whole list is done; a tap unticks.
            items.forEach { (item, done) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.title,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                        textDecoration = if (done) TextDecoration.LineThrough else null,
                    )
                    CheckCircle(checked = done, onCheckedChange = { onToggle(item, done) })
                }
            }
        }
    }
}

/** Set up tomorrow morning's list in the evening; tick this morning's. */
@Composable
fun ChecklistScreen(now: LocalDateTime, onMessage: (String) -> Unit) {
    val app = LocalContext.current.applicationContext as App
    val dao = app.db.dao()
    val items by remember { dao.checklistItems() }.collectAsStateWithLifecycle(null)
    val ticks by remember { dao.checklistTicks() }.collectAsStateWithLifecycle(emptyList())
    val settings by remember { app.settings.notify }.collectAsStateWithLifecycle(null)
    val all = items ?: return
    val s = settings ?: return
    val today = now.toLocalDate()
    val morningStarted = now.toLocalTime() >= s.checklistTime
    val todayList = checklistFor(today, all)
    val editDate = checklistEditDate(now, s.checklistTime)
    var title by remember { mutableStateOf("") }
    var daily by remember { mutableStateOf(false) }

    LazyColumn(contentPadding = PaddingValues(bottom = 250.dp)) {
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    "Reggel ${timeLabel(s.checklistTime)}-tól szólok, és ott maradok az értesítések között, amíg ki nem pipálod. Ha üres a lista, nem szólok.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TimeButton("Kezdés: ${timeLabel(s.checklistTime)}", s.checklistTime) { time ->
                    app.scope.launch { app.settings.update { it.copy(checklistTime = time) } }
                }
            }
        }
        if (morningStarted && todayList.isNotEmpty()) {
            item { Header("Ma reggel") }
            items(todayList, key = { "t${it.id}" }) { item ->
                val tick = ChecklistTick(item.id, today)
                val done = tick in ticks
                Tile(onClick = { app.scope.launch { if (done) dao.untick(tick) else dao.tick(tick) } }) {
                    Text(item.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    CheckCircle(checked = done, onCheckedChange = { app.scope.launch { if (done) dao.untick(tick) else dao.tick(tick) } })
                }
            }
        }
        item { Header(if (editDate == today) "Ma reggelre" else "Holnap reggelre (${editDate.format(dayName)})") }
        val upcoming = checklistFor(editDate, all)
        if (upcoming.isEmpty()) {
            item { Text("Még üres. Mit nem hagyhatsz otthon?", Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(upcoming, key = { "u${it.id}" }) { item ->
            Tile(onClick = {}) {
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (item.daily) "Minden nap" + item.until?.let { " · ${dateLabel(it, today).removeSuffix(".")}-ig" }.orEmpty() else "Csak ${editDate.format(dayName)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { app.scope.launch { dao.delete(item) } }) { Icon(Icons.Default.Close, contentDescription = "Törlés: ${item.title}") }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Pl. kulcs, edzőcucc") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!daily, onClick = { daily = false }, label = { Text("Csak ${if (editDate == today) "ma" else "holnap"}") })
                    FilterChip(daily, onClick = { daily = true }, label = { Text("Minden nap") })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(onClick = {
                        val item = ChecklistItem(title = title.trim(), daily = daily, date = editDate.takeIf { !daily })
                        app.scope.launch { dao.insert(item) }
                        title = ""
                        onMessage("Felírtam.")
                    }, enabled = title.isNotBlank()) { Text("Hozzáadás") }
                }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(text, Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleLarge)
}

/** On Ma in the evening: tomorrow morning's list, so you can still add to it. */
@Composable
fun TomorrowChecklist(items: List<ChecklistItem>, today: Boolean, onOpen: () -> Unit) {
    Tile(onClick = onOpen, stripe = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(if (today) "Reggel ne felejtsd" else "Holnap reggel ne felejtsd", style = MaterialTheme.typography.titleMedium)
            Text(items.joinToString(", ") { it.title }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onOpen) { Text("Lista") }
    }
}

/** "+" on the Reggeli lista: one item for the morning being prepared, or every morning. */
@Composable
fun ChecklistAddDialog(date: LocalDate, today: LocalDate, onAdd: (ChecklistItem) -> Unit, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var daily by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ne hagyd otthon") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Pl. kulcs, edzőcucc") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!daily, onClick = { daily = false }, label = { Text("Csak ${if (date == today) "ma" else "holnap"}") })
                    FilterChip(daily, onClick = { daily = true }, label = { Text("Minden nap") })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onAdd(ChecklistItem(title = title.trim(), daily = daily, date = date.takeIf { !daily }))
                onDismiss()
            }, enabled = title.isNotBlank()) { Text("Hozzáadás") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Mégse") } },
    )
}
