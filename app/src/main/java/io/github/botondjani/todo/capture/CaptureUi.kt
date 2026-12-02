package io.github.botondjani.todo.capture

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.botondjani.todo.R
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.ChecklistItem
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemType
import io.github.botondjani.todo.ui.ItemMeta
import io.github.botondjani.todo.ui.dateLabel
import java.time.LocalDate
import java.time.LocalDateTime

sealed interface CaptureState {
    /** [manualStop]: Gemini mode, the user can say "kész" with a button. */
    /** [auto]: sends by itself at a pause; off after a tap ("hosszan mondom"), then only "Kész" sends. */
    data class Listening(val partial: String = "", val level: Float = 0f, val manualStop: Boolean = false, val auto: Boolean = true) : CaptureState
    data object Thinking : CaptureState
    data class Failed(val message: String) : CaptureState
    /** [changes]: what voice did to existing data; [reply]: the answer to a question. */
    data class Saved(
        val items: List<Item>,
        val checklist: List<ChecklistItem> = emptyList(),
        val changes: List<Change> = emptyList(),
        val reply: String? = null,
    ) : CaptureState
    data class Editing(val item: Item) : CaptureState
    /** Gemini asked back; [history] goes with the answer. */
    data class Asking(val question: String, val history: String) : CaptureState
    /** Photo mode: camera or gallery. */
    data object PickPhoto : CaptureState
}

/** Bottom card over a dimmed screen. Tapping the dim area closes. */
@Composable
fun CaptureCard(
    state: CaptureState,
    categories: List<Category>,
    progress: () -> Float,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onType: () -> Unit,
    onEdit: () -> Unit,
    onDiscard: () -> Unit,
    onFinish: () -> Unit = {},
    onCamera: () -> Unit = {},
    onGallery: () -> Unit = {},
    onKeepListening: () -> Unit = {},
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f))
            .clickable(interactionSource = null, indication = null, onClick = onClose),
    ) {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(12.dp),
        ) {
            when (state) {
                is CaptureState.Listening -> Panel(onClick = { if (state.manualStop) onKeepListening() }) { Listening(state, onClose, onFinish) }
                CaptureState.Thinking -> Panel {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        CircularProgressIndicator(Modifier.size(28.dp))
                        Text("Értelmezem…", style = MaterialTheme.typography.titleMedium)
                    }
                }
                is CaptureState.Failed -> Panel { Failed(state.message, onRetry, onType) }
                is CaptureState.Saved -> SavedCard(state, categories, progress, onEdit, onDiscard)
                is CaptureState.Editing -> Unit
                // Asked back: the question is read out, then it listens for the answer.
                is CaptureState.Asking -> Panel {
                    Text(state.question, style = MaterialTheme.typography.titleMedium)
                    Text("Mindjárt hallgatlak…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End)) { Text("Mégse") }
                }
                CaptureState.PickPhoto -> Panel {
                    Text("Fotóból teendő", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Cetli, plakát, levél, képernyőkép: kiolvasom a teendőket, határidőket, időpontokat.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onGallery) { Text("Kép választása") }
                        Button(onClick = onCamera) { Text("Fotó készítése") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Panel(onClick: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
private fun ColumnScope.Listening(state: CaptureState.Listening, onCancel: () -> Unit, onFinish: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            Modifier
                .size(56.dp)
                .scale(1f + state.level * 0.25f)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_mic), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(state.partial.ifBlank { "Figyelek…" }, style = MaterialTheme.typography.titleMedium)
            Text(
                when {
                    !state.manualStop -> "Mondd, mit kell csinálni."
                    state.auto -> "Szünetnél magától küldöm. Hosszan mondod? Koppints ide."
                    else -> "Végig hallgatlak: nyomd a Kész-t, ha végeztél."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onCancel) { Text("Mégse") }
        if (state.manualStop) Button(onClick = onFinish) { Text("Kész") }
    }
}

@Composable
private fun ColumnScope.Failed(message: String, onRetry: () -> Unit, onType: () -> Unit) {
    Text(message, style = MaterialTheme.typography.bodyLarge)
    Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onType) { Text("Inkább beírom") }
        Button(onClick = onRetry) { Text("Újra") }
    }
}

@Composable
private fun SavedCard(saved: CaptureState.Saved, categories: List<Category>, progress: () -> Float, onEdit: () -> Unit, onDiscard: () -> Unit) {
    val swipe = rememberSwipeToDismissBoxState()
    LaunchedEffect(swipe.currentValue) {
        if (swipe.currentValue != SwipeToDismissBoxValue.Settled) onDiscard()
    }
    SwipeToDismissBox(state = swipe, backgroundContent = {}) {
        Panel(onClick = onEdit) {
            val count = saved.items.size + saved.checklist.size + saved.changes.size
            saved.reply?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
            if (count > 0) Text(
                when {
                    count > 1 && saved.changes.isNotEmpty() -> "Elintéztem: $count dolog"
                    count > 1 -> "Mentve: $count dolog"
                    saved.changes.isNotEmpty() -> saved.changes.single().label
                    saved.items.singleOrNull()?.type == ItemType.IDEA -> "Ötlet mentve"
                    else -> "Mentve"
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            saved.items.forEach { item ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.title, style = MaterialTheme.typography.titleMedium)
                    ItemMeta(item, categories.firstOrNull { it.id == item.categoryId }, LocalDateTime.now())
                }
            }
            saved.changes.forEach { change ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(change.title, style = MaterialTheme.typography.titleMedium)
                    if (count > 1) Text(change.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    change.edited?.let { ItemMeta(it, categories.firstOrNull { c -> c.id == it.categoryId }, LocalDateTime.now()) }
                }
            }
            saved.checklist.forEach { check ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(check.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Reggeli lista · ${check.date?.let { dateLabel(it, LocalDate.now()) } ?: "minden nap"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            LinearProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth())
            if (count > 0) Text(
                if (saved.changes.isEmpty()) "Koppints a szerkesztéshez, húzd el az elvetéshez." else "Húzd el a visszavonáshoz.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
