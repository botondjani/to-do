package io.github.botondjani.todo.ui

import io.github.botondjani.todo.data.stuckTodos
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.botondjani.todo.App
import io.github.botondjani.todo.ai.weekPrompt
import io.github.botondjani.todo.ai.writeSummary
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemStatus
import io.github.botondjani.todo.data.ItemType
import io.github.botondjani.todo.data.WeekStats
import io.github.botondjani.todo.data.WeeklyReview
import io.github.botondjani.todo.data.reviewWeekStart
import io.github.botondjani.todo.data.summaryMessage
import io.github.botondjani.todo.data.weekStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("MMM d.", Locale.forLanguageTag("hu"))

fun weekLabel(start: LocalDate) = "${start.format(shortDate)} – ${start.plusDays(6).format(shortDate)}"

fun categoryName(id: Long?, categories: List<Category>) = categories.firstOrNull { it.id == id }?.name ?: "Egyéb"

/** Image rows for sharing the review. */
fun reviewShareLines(stats: WeekStats, categories: List<Category>, focus: String): List<ShareLine> =
    stats.done.map { ShareLine(it.title, done = true) } +
        stats.habits.map { ShareLine(it.habit.title, "${it.done}/${it.target}", done = it.done >= it.target) } +
        stats.time.map { (category, seconds) -> ShareLine(categoryName(category, categories), durationLabel(seconds)) } +
        listOfNotNull(focus.takeIf { it.isNotBlank() }?.let { ShareLine("Jövő hét fókusza: $it") })

/** The guided weekly review: what got done, habits, time, emptying the inbox, next week's focus, close. */
@Composable
fun ReviewScreen(
    categories: List<Category>,
    now: LocalDateTime,
    onEditItem: (Item) -> Unit,
    onDoneItem: (Item) -> Unit,
    onShare: (title: String, subtitle: String, lines: List<ShareLine>) -> Unit,
    onMessage: (String) -> Unit,
    onDeleteItem: (Item) -> Unit = {},
) {
    val app = LocalContext.current.applicationContext as App
    val dao = app.db.dao()
    val items by remember { dao.allItems() }.collectAsStateWithLifecycle(null)
    val habits by remember { dao.habits() }.collectAsStateWithLifecycle(emptyList())
    val logs by remember { dao.habitLogs() }.collectAsStateWithLifecycle(emptyList())
    val sessions by remember { dao.sessions() }.collectAsStateWithLifecycle(emptyList())
    val reviews by remember { dao.reviews() }.collectAsStateWithLifecycle(emptyList())
    val settings by remember { app.settings.notify }.collectAsStateWithLifecycle(null)
    val key by remember { app.settings.geminiKey }.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()

    val all = items ?: return
    val s = settings ?: return
    val weekStart = reviewWeekStart(now.toLocalDate(), s.reviewDay)
    val stats = weekStats(weekStart, all, habits, logs, sessions, ZoneId.systemDefault())
    val existing = reviews.firstOrNull { it.weekStart == weekStart }
    val best = reviews.filter { it.weekStart != weekStart }.maxOfOrNull { it.score }
    var focus by remember(existing) { mutableStateOf(existing?.focus.orEmpty()) }
    var summary by remember(existing) { mutableStateOf(existing?.summary) }
    var writing by remember { mutableStateOf(false) }
    val inbox = all.filter { it.type == ItemType.TODO && it.status == ItemStatus.OPEN && it.categoryId == null }

    LazyColumn(contentPadding = PaddingValues(bottom = 250.dp)) {
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(weekLabel(weekStart), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${stats.score}", style = MaterialTheme.typography.displayMedium.copy(fontSize = 56.sp), color = MaterialTheme.colorScheme.primary)
                    Text(" pipa", Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.titleLarge)
                }
                Text(summaryMessage(stats.score, best), style = MaterialTheme.typography.bodyLarge)
                if (best != null) Text("Legjobb heted: $best pipa", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item { Step(1, "Elvégezve (${stats.done.size})") }
        if (stats.done.isEmpty()) item { Note("Ezen a héten még nincs kész teendő.") }
        items(stats.done, key = { "d${it.id}" }) { ItemRow(it, categories.firstOrNull { c -> c.id == it.categoryId }, now, { onEditItem(it) }, null) }

        item { Step(2, "Szokások") }
        if (stats.habits.isEmpty()) item { Note("Nincs még szokásod.") }
        items(stats.habits, key = { "h${it.habit.id}" }) { h ->
            Bar(h.habit.title, "${h.done}/${h.target}", h.done.toFloat() / h.target.coerceAtLeast(1))
        }

        item { Step(3, "Mért idő kategóriánként") }
        if (stats.time.isEmpty()) item { Note("Ezen a héten nem mértél időt.") }
        val maxTime = stats.time.maxOfOrNull { it.second } ?: 1
        items(stats.time, key = { "t${it.first}" }) { (category, seconds) ->
            Bar(categoryName(category, categories), durationLabel(seconds), seconds.toFloat() / maxTime)
        }

        item { Step(4, "Beérkezett kiürítése (${inbox.size})") }
        if (inbox.isEmpty()) item { Note("Üres. Így szép.") }
        items(inbox, key = { "i${it.id}" }) { ItemRow(it, null, now, { onEditItem(it) }, { onDoneItem(it) }, hint = "Koppints a besoroláshoz") }

        // Stuck: decide now — a day, smaller steps, or gone.
        val stuck = stuckTodos(all, now)
        item { Step(5, "Elakadt teendők (${stuck.size})") }
        if (stuck.isEmpty()) item { Note("Semmi nem ragadt be.") }
        items(stuck, key = { "s${it.id}" }) { item ->
            Column {
                ItemRow(item, categories.firstOrNull { c -> c.id == item.categoryId }, now, { onEditItem(item) }, { onDoneItem(item) }, hint = "Egy hete itt van. Mi legyen vele?")
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { app.scope.launch { dao.upsert(item.copy(deadlineDate = now.toLocalDate().plusDays(1), postponeCount = 0)) } }) { Text("Holnapra") }
                    TextButton(onClick = { onEditItem(item) }) { Text("Kisebbre bontom") }
                    TextButton(onClick = { onDeleteItem(item) }) { Text("Töröld") }
                }
            }
        }

        item { Step(6, "Jövő hét fókusza") }
        item {
            OutlinedTextField(
                value = focus,
                onValueChange = { focus = it },
                placeholder = { Text("Mi a legfontosabb jövő héten?") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            )
        }

        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                summary?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                if (key != null && summary == null) {
                    TextButton(onClick = {
                        scope.launch {
                            writing = true
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    writeSummary(
                                        key!!, app.settings.geminiModel.first(),
                                        weekPrompt(
                                            stats.score,
                                            stats.done.map { it.title },
                                            stats.habits.map { "${it.habit.title} ${it.done}/${it.target}" },
                                            stats.time.map { "${categoryName(it.first, categories)} ${durationLabel(it.second)}" },
                                        ),
                                    )
                                }
                            }.onSuccess { summary = it }.onFailure { onMessage("Most nem sikerült. Van net?") }
                            writing = false
                        }
                    }, enabled = !writing) { Text(if (writing) "Írom…" else "Összefoglaló írása (Gemini)") }
                    if (writing) CircularProgressIndicator()
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val review = WeeklyReview(weekStart, focus.trim(), stats.score, summary)
                        // Re-saving a closed week never adds a second trophy.
                        val record = existing == null && stats.score > 0 && (best == null || stats.score > best)
                        app.scope.launch { dao.closeReview(review, if (record) best else Int.MAX_VALUE, LocalDate.now()) }
                        onMessage(if (record) "Lezárva. Új rekord a Trófeafalon!" else "Elmentve. Jó hetet!")
                    }) { Text(if (existing == null) "Hét lezárása" else "Mentés") }
                    OutlinedButton(onClick = { onShare("Heti összegzés", weekLabel(weekStart), reviewShareLines(stats, categories, focus)) }) {
                        Text("Megosztás")
                    }
                }
            }
        }
    }
}

@Composable
private fun Step(number: Int, title: String) {
    Text("$number. $title", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 6.dp), style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun Note(text: String) {
    Text(text, Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Bar(label: String, value: String, fraction: Float) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
    }
}
