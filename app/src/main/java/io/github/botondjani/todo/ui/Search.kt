package io.github.botondjani.todo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemStatus
import io.github.botondjani.todo.data.Step
import io.github.botondjani.todo.data.search
import java.time.LocalDateTime

/** Search every todo and idea (open and done) by title, note, location, category or step; no accents needed. */
@Composable
fun SearchScreen(
    items: List<Item>,
    categories: List<Category>,
    steps: Map<Long, List<Step>>,
    now: LocalDateTime,
    onClick: (Item) -> Unit,
    onDone: (Item) -> Unit,
    onReopen: (Item) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val byId = categories.associateBy { it.id }
    // Open ones first, newest first.
    val found = remember(query, items, categories, steps) {
        search(query, items, byId, steps).sortedWith(compareBy<Item> { it.status == ItemStatus.DONE }.thenByDescending { it.createdAt })
    }
    Column {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Mit keresel? (cím, megjegyzés, hely, lépés)") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus),
        )
        if (query.isNotBlank() && found.isEmpty()) {
            Text("Nincs ilyen. Próbáld egy szóval.", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 250.dp)) {
            items(found, key = { it.id }) { item ->
                if (item.status == ItemStatus.DONE) {
                    DoneRow(item, { onClick(item) }, { onReopen(item) })
                } else {
                    ItemRow(item, byId[item.categoryId], now, { onClick(item) }, { onDone(item) }.takeIf { item.type == io.github.botondjani.todo.data.ItemType.TODO })
                }
            }
        }
    }
}
