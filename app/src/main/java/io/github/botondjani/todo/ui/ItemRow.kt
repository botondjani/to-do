package io.github.botondjani.todo.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItem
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
import io.github.botondjani.todo.data.ItemType
import io.github.botondjani.todo.data.displayedPriority
import io.github.botondjani.todo.data.isOverdue
import java.time.LocalDateTime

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
) {
    if (items == null) return
    if (items.isEmpty()) {
        EmptyState(empty)
        return
    }
    val byId = categories.associateBy { it.id }
    LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
        items(items, key = { it.id }) { item ->
            ItemRow(
                item = item,
                category = byId[item.categoryId],
                now = now,
                onClick = { onClick(item) },
                onDone = onDone?.let { done -> { done(item) } },
                modifier = Modifier.animateItem(),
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
) {
    var done by remember(item.id) { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (done) 0.4f else 1f, tween(200), label = "done")
    val haptic = LocalHapticFeedback.current
    val hasMeta = category != null || item.deadlineDate != null
    ListItem(
        onClick = onClick,
        modifier = modifier.alpha(alpha),
        leadingContent = onDone?.let { complete ->
            {
                Checkbox(
                    checked = done,
                    onCheckedChange = {
                        if (!done) {
                            done = true
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            complete()
                        }
                    },
                )
            }
        },
        supportingContent = if (hasMeta) {
            { Meta(item, category, now) }
        } else {
            null
        },
        trailingContent = if (item.type == ItemType.TODO) {
            { PriorityLabel(item, now) }
        } else {
            null
        },
    ) {
        Text(item.title, textDecoration = if (done) TextDecoration.LineThrough else null)
    }
}

@Composable
private fun Meta(item: Item, category: Category?, now: LocalDateTime) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (category != null) {
            CategoryDot(category)
            Text(category.displayName)
        }
        item.deadlineDate?.let { date ->
            Text(
                deadlineLabel(date, item.deadlineTime, now.toLocalDate()),
                color = if (isOverdue(item, now)) MaterialTheme.colorScheme.error else Color.Unspecified,
            )
        }
    }
}

@Composable
private fun PriorityLabel(item: Item, now: LocalDateTime) {
    val shown = displayedPriority(item, now)
    Text(
        "P$shown",
        Modifier.semantics { contentDescription = "Prioritás $shown" },
        style = MaterialTheme.typography.labelLarge,
        color = if (shown > item.priority) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
