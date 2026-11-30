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
import io.github.botondjani.todo.data.Item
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
    if (today.isEmpty() && suggestions.isEmpty()) {
        EmptyState(EMPTY)
        return
    }
    val byId = categories.associateBy { it.id }
    LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
        if (today.isEmpty()) {
            item { Text(EMPTY, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(today, key = { it.id }) { item ->
            ItemRow(item, byId[item.categoryId], now, { onClick(item) }, { onDone(item) }, Modifier.animateItem())
        }
        if (suggestions.isNotEmpty()) {
            item(key = "suggestions") {
                Text(
                    "Ma jól megcsinálható",
                    Modifier.padding(start = 20.dp, top = 20.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            items(suggestions, key = { "s${it.item.id}" }) { s ->
                ItemRow(
                    s.item, byId[s.item.categoryId], now, { onClick(s.item) }, { onDone(s.item) }, Modifier.animateItem(),
                    hint = "${timeLabel(s.from.toLocalTime())}–${timeLabel(s.to.toLocalTime())} szabad · ≈${s.item.durationMinutes ?: DEFAULT_MINUTES} p",
                )
            }
        }
    }
}
