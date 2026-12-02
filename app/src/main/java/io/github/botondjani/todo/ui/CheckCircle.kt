package io.github.botondjani.todo.ui

import androidx.compose.material3.FloatingActionButton
import androidx.compose.ui.graphics.painter.Painter

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Round tick: 48 dp touch target, 26 dp circle, orange fill when done. */
@Composable
fun CheckCircle(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val scale by animateFloatAsState(if (checked) 1f else 0.6f, label = "check")
    Box(
        modifier
            .size(48.dp)
            .toggleable(
                value = checked,
                onValueChange = onCheckedChange,
                role = Role.Checkbox,
                interactionSource = null,
                indication = ripple(bounded = false, radius = 20.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(26.dp)
                .background(if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface, CircleShape)
                .border(2.dp, if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(Icons.Default.Check, contentDescription = null, Modifier.size(18.dp).scale(scale), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

/** Background for the displayed priority: P5 clearly orange, P4 a hint of it, the rest neutral. */
@Composable
fun priorityTint(priority: Int): Color? = when {
    priority >= 5 -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f)
    priority == 4 -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.14f)
    else -> null
}

/**
 * A row's tile: groups the title, its details and its tick so it's clear what belongs together.
 * [stripe] (the category colour) is a bar at the start, [tint] (from the priority) colours the whole tile.
 */
@Composable
fun Tile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    stripe: Color? = null,
    tint: Color? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val base = MaterialTheme.colorScheme.surfaceContainerLow
    Surface(
        onClick = onClick,
        // Compact: no border, small gaps; the tint and the stripe carry the meaning.
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
        shape = RoundedCornerShape(10.dp),
        color = tint?.compositeOver(base) ?: base,
    ) {
        Row(
            Modifier
                .drawBehind { if (stripe != null) drawRect(stripe, size = Size(4.dp.toPx(), size.height)) }
                .heightIn(min = 48.dp)
                .padding(start = 14.dp, end = 0.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** Green "Gyors" label: done in a few minutes. */
@Composable
fun QuickBadge() {
    Text(
        "Gyors",
        Modifier
            .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.tertiary,
    )
}

/** Small "P4" badge; orange when the priority is high (4–5). */
@Composable
fun PriorityBadge(shown: Int, raised: Boolean) {
    val high = shown >= 4
    Text(
        "P$shown",
        Modifier
            .background(if (high) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp)
            .semantics { contentDescription = "Prioritás $shown" + if (raised) ", a határidő miatt emelve" else "" },
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = if (high) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The one size for every add / voice button (64 dp, 28 dp icon), so they look the same on each screen. */
@Composable
fun AppFab(onClick: () -> Unit, icon: Painter, contentDescription: String, modifier: Modifier = Modifier) {
    FloatingActionButton(onClick = onClick, modifier = modifier.size(64.dp)) {
        Icon(icon, contentDescription = contentDescription, Modifier.size(28.dp))
    }
}
