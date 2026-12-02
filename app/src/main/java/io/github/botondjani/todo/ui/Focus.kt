package io.github.botondjani.todo.ui

import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.botondjani.todo.App
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.Step
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/**
 * One todo on the whole screen: its time running, its steps to tick, "Ne zavarj" on while it's open
 * (if allowed), the screen kept on. "Kész" ticks it; leaving stops the clock.
 */
@Composable
fun FocusScreen(item: Item, startedAt: Instant?, onDone: () -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val steps by remember(item.id) { app.db.dao().steps(item.id) }.collectAsStateWithLifecycle(emptyList())
    val notifications = context.getSystemService(NotificationManager::class.java)
    var quietAllowed by remember { mutableStateOf(notifications.isNotificationPolicyAccessGranted) }
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Instant.now()
            quietAllowed = notifications.isNotificationPolicyAccessGranted
            delay(1_000)
        }
    }
    // "Ne zavarj" for the time of focus, then back to what it was.
    DisposableEffect(quietAllowed) {
        val before = notifications.currentInterruptionFilter
        if (quietAllowed) notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        onDispose { if (quietAllowed) notifications.setInterruptionFilter(before) }
    }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    Dialog(onDismissRequest = onExit, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Fókusz", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(item.title, style = MaterialTheme.typography.displaySmall)
                val seconds = startedAt?.let { Duration.between(it, now).seconds } ?: 0
                Text("%d:%02d".format(seconds / 60, seconds % 60), style = MaterialTheme.typography.displayMedium)
                if (item.note.isNotBlank()) Text(item.note, color = MaterialTheme.colorScheme.onSurfaceVariant)
                steps.forEach { step -> StepLine(step) { app.scope.launch { app.db.dao().upsert(step.copy(done = !step.done)) } } }
                if (!quietAllowed) {
                    TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }) {
                        Text("„Ne zavarj” engedélyezése a fókuszhoz")
                    }
                } else {
                    Text("Ne zavarj: bekapcsolva, amíg itt vagy.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.padding(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                    TextButton(onClick = onExit) { Text("Kilépés") }
                    Button(onClick = onDone) { Text("Kész") }
                }
            }
        }
    }
}

@Composable
private fun StepLine(step: Step, onToggle: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CheckCircle(step.done, { onToggle() })
        Text(
            step.title,
            style = MaterialTheme.typography.titleMedium,
            textDecoration = if (step.done) TextDecoration.LineThrough else null,
            color = if (step.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}
