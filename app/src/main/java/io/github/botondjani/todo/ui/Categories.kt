package io.github.botondjani.todo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.botondjani.todo.data.Category

val categoryColors = listOf(
    0xFFE57373, 0xFFFFB74D, 0xFFFFD54F, 0xFF81C784,
    0xFF4DB6AC, 0xFF64B5F6, 0xFF9575CD, 0xFFA1887F,
).map { it.toInt() }

val Category.displayName: String get() = listOf(icon, name).filter { it.isNotBlank() }.joinToString(" ")

@Composable
fun CategoryDot(category: Category, size: Int = 8) {
    Box(Modifier.size(size.dp).background(Color(category.color), CircleShape))
}

/** One chip per category plus a leading "none"/"all" chip (null). */
@Composable
fun CategoryChips(
    categories: List<Category>,
    selected: Long?,
    nullLabel: String,
    onSelect: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text(nullLabel) })
        categories.forEach { category ->
            FilterChip(
                selected = selected == category.id,
                onClick = { onSelect(category.id) },
                label = { Text(category.displayName) },
                leadingIcon = { CategoryDot(category) },
            )
        }
    }
}

@Composable
fun CategoryList(categories: List<Category>, onClick: (Category) -> Unit) {
    if (categories.isEmpty()) {
        EmptyState("Még nincs kategória. Csinálj egyet.")
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 250.dp)) {
        items(categories, key = { it.id }) { category ->
            ListItem(
                onClick = { onClick(category) },
                leadingContent = { CategoryDot(category, size = 16) },
            ) { Text(category.displayName) }
        }
    }
}

@Composable
fun CategoryEditor(
    initial: Category,
    onSave: (Category) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var category by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Új kategória" else "Kategória") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(
                    value = category.name,
                    onValueChange = { category = category.copy(name = it) },
                    label = { Text("Név") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = category.icon,
                    onValueChange = { category = category.copy(icon = it.trim()) },
                    label = { Text("Ikon (emoji)") },
                    singleLine = true,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    categoryColors.forEachIndexed { index, color ->
                        val isSelected = category.color == color
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(color))
                                .border(if (isSelected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                .clickable { category = category.copy(color = color) }
                                .semantics {
                                    contentDescription = "Szín ${index + 1}"
                                    selected = isSelected
                                },
                            contentAlignment = Alignment.Center,
                        ) {}
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(category.copy(name = category.name.trim())) }, enabled = category.name.isNotBlank()) {
                Text("Mentés")
            }
        },
        dismissButton = {
            if (onDelete != null) {
                TextButton(onClick = onDelete) { Text("Törlés") }
            } else {
                TextButton(onClick = onDismiss) { Text("Mégse") }
            }
        },
    )
}
