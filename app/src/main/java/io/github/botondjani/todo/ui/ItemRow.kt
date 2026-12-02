package io.github.botondjani.todo.ui

import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.filled.Edit
import io.github.botondjani.todo.data.locationLabel
import io.github.botondjani.todo.data.mapsUri
import androidx.compose.material.icons.filled.Refresh
import io.github.botondjani.todo.data.repeatLabel
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.IconButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.Place
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.botondjani.todo.data.Place
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.wrapContentSize
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemStatus
import io.github.botondjani.todo.data.ItemType
import io.github.botondjani.todo.data.displayedPriority
import io.github.botondjani.todo.data.isOverdue
import java.time.LocalDateTime

/** Saved places by id, for showing an item's place without threading the list everywhere. */
val LocalPlaces = staticCompositionLocalOf<Map<Long, Place>> { emptyMap() }

/** Steps per todo id: (done, all), shown as "2/5" on the row. */
val LocalSteps = staticCompositionLocalOf<Map<Long, Pair<Int, Int>>> { emptyMap() }

@Composable
fun EmptyState(text: String) {
    Text(
        text,
        Modifier.fillMaxSize().padding(20.dp).wrapContentSize(),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** [items] null = still loading. [onDone] null = no checkbox (ideas). */
@Composable
fun ItemList(
    items: List<Item>?,
    categories: List<Category>,
    now: LocalDateTime,
    empty: String,
    onClick: (Item) -> Unit,
    onDone: ((Item) -> Unit)?,
    onDelete: ((Item) -> Unit)? = null,
) {
    if (items == null) return
    if (items.isEmpty()) {
        EmptyState(empty)
        return
    }
    val byId = categories.associateBy { it.id }
    LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 250.dp)) {
        items(items, key = { it.id }) { item ->
            ItemRow(
                item = item,
                category = byId[item.categoryId],
                now = now,
                onClick = { onClick(item) },
                onDone = onDone?.let { done -> { done(item) } },
                modifier = Modifier.animateItem(),
                onDelete = onDelete?.let { delete -> { delete(item) } },
            )
        }
    }
}

@Composable
fun ItemRow(
    item: Item,
    category: Category?,
    now: LocalDateTime,
    onClick: () -> Unit,
    onDone: (() -> Unit)?,
    modifier: Modifier = Modifier,
    hint: String? = null,
    /** Untick a finished item. */
    onReopen: (() -> Unit)? = null,
    /** Swipe left to delete. */
    onDelete: (() -> Unit)? = null,
) {
    if (onDelete != null) {
        SwipeToDelete(onDelete, modifier) { ItemRow(item, category, now, onClick, onDone, Modifier, hint, onReopen) }
        return
    }
    var done by remember(item.id, item.status) { mutableStateOf(item.status == ItemStatus.DONE) }
    val alpha by animateFloatAsState(if (done) 0.65f else 1f, tween(200), label = "done")
    val haptic = LocalHapticFeedback.current
    val tint = if (!done && item.type == ItemType.TODO) priorityTint(displayedPriority(item, now)) else null
    Tile(onClick = onClick, modifier = modifier.alpha(alpha), stripe = category?.let { Color(it.color) }, tint = tint) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                item.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (done) TextDecoration.LineThrough else null,
            )
            ItemMeta(item, category, now)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (onDone != null || done) {
            CheckCircle(
                checked = done,
                onCheckedChange = {
                    if (done && onReopen != null) {
                        onReopen()
                    } else if (!done && onDone != null) {
                        done = true
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onDone()
                    }
                },
            )
        }
    }
}

/** Priority (todos only) · category · deadline, in one small line. */
@Composable
fun ItemMeta(item: Item, category: Category?, now: LocalDateTime) {
    val showsPriority = item.type == ItemType.TODO && displayedPriority(item, now) != 3
    val place = item.placeId?.let { LocalPlaces.current[it] }
    val steps = LocalSteps.current[item.id]
    if (!showsPriority && category == null && item.deadlineDate == null && item.scheduledAt == null && place == null && steps == null &&
        item.location == null && item.note.isBlank() && item.audioFile == null && !item.quick
    ) return
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ProvideTextStyle(MaterialTheme.typography.bodySmall.copy(color = muted)) {
            if (item.type == ItemType.TODO) {
                val shown = displayedPriority(item, now)
                if (shown != 3) PriorityBadge(shown, raised = shown > item.priority) // 3 is the default: no badge
            }
            if (item.quick && item.type == ItemType.TODO) QuickBadge()
            if (category != null) {
                CategoryDot(category)
                Text(category.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // The location opens Maps right from the row.
            item.location?.let { location ->
                Row(
                    Modifier.clickable { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, mapsUri(location))) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Place, contentDescription = null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(locationLabel(location), color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (item.note.isNotBlank()) Icon(Icons.Default.Edit, contentDescription = "Van megjegyzés", Modifier.size(12.dp))
            if (item.audioFile != null) Icon(painterResource(io.github.botondjani.todo.R.drawable.ic_mic), contentDescription = "Van hangjegyzet", Modifier.size(12.dp))
            steps?.let { (done, all) ->
                Icon(Icons.Default.CheckCircle, contentDescription = "Lépések", Modifier.size(12.dp))
                Text("$done/$all")
            }
            if (item.repeatDays != 0) {
                Icon(Icons.Default.Refresh, contentDescription = "Ismétlődik", Modifier.size(12.dp))
                Text(
                    listOfNotNull(
                        repeatLabel(item.repeatDays),
                        item.repeatTime?.let(::timeLabel),
                        item.repeatUntil?.let { "${dateLabel(it, now.toLocalDate()).removeSuffix(".")}-ig" },
                        item.pausedUntil?.takeIf { it >= now.toLocalDate() }?.let { "szünetel ${dateLabel(it, now.toLocalDate()).removeSuffix(".")}-ig" },
                    )
                        .joinToString(" "),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            item.scheduledAt?.let { at ->
                Icon(Icons.Default.DateRange, contentDescription = "Időpont", Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
                Text(deadlineLabel(at.toLocalDate(), at.toLocalTime(), now.toLocalDate()), color = MaterialTheme.colorScheme.onSurface)
            }
            if (place != null) {
                Icon(Icons.Default.Place, contentDescription = "Helyszín", Modifier.size(12.dp))
                Text(place.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            item.deadlineDate?.let { date ->
                Text(
                    deadlineLabel(date, item.deadlineTime, now.toLocalDate()),
                    color = if (isOverdue(item, now)) MaterialTheme.colorScheme.error else muted,
                )
            }
        }
    }
}

/** Swiping a row to the left deletes it (the caller offers undo). */
@Composable
private fun SwipeToDelete(onDelete: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    LaunchedEffect(state.currentValue) {
        if (state.currentValue == SwipeToDismissBoxValue.EndToStart) onDelete()
    }
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 32.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Törlés", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Default.Delete, contentDescription = null, Modifier.padding(start = 8.dp), tint = MaterialTheme.colorScheme.error)
            }
        },
    ) { content() }
}

/** A finished item in one short line: tap to open, tap the tick to reopen. */
@Composable
fun DoneRow(item: Item, onClick: () -> Unit, onReopen: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            item.title,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDecoration = TextDecoration.LineThrough,
        )
        IconButton(onClick = onReopen) {
            Icon(Icons.Default.CheckCircle, contentDescription = "Visszanyitás", Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}
