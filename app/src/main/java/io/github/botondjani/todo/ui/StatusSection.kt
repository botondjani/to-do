package io.github.botondjani.todo.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.botondjani.todo.App
import io.github.botondjani.todo.ai.testKey
import io.github.botondjani.todo.calendar.CalendarInfo
import io.github.botondjani.todo.calendar.CalendarSync
import io.github.botondjani.todo.capture.googleRecognizer
import io.github.botondjani.todo.location.Geofences
import io.github.botondjani.todo.notify.Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Check(val label: String, val ok: Boolean, val detail: String, val action: Pair<String, () -> Unit>? = null)

/** Everything the app depends on, at a glance, each with a way to fix it. Re-checked when you come back from system settings. */
@Composable
fun StatusSection() {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose {}
    }
    val refresh: (Any) -> Unit = { tick++ }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), refresh)
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), refresh)
    val calendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        tick++
        if (CalendarSync.granted(context)) app.scope.launch { CalendarSync.sync(context, app.db.dao().openTodosNow()) }
    }
    val location = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions(), refresh)
    val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        tick++
        if (Geofences.canWatch(context)) {
            app.scope.launch { Geofences.sync(context, Geofences.watched(app.db.dao().openTodosNow(), app.db.dao().places().first())) }
        }
    }
    val key by remember { app.settings.geminiKey }.collectAsStateWithLifecycle(null)
    var keyResult by remember { mutableStateOf<String?>(null) }
    var keyOk by remember { mutableStateOf<Boolean?>(null) }
    val calendars by produceState(emptyList<CalendarInfo>(), tick) { value = withContext(Dispatchers.IO) { CalendarSync.calendars(context) } }

    fun openSettings(action: String, uri: Boolean = false) {
        val intent = Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        if (uri) intent.data = Uri.parse("package:${context.packageName}")
        context.startActivity(intent)
    }
    fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    tick // re-read everything below after a permission change or coming back
    val calendarGranted = CalendarSync.granted(context)
    val checks = listOf(
        Check(
            "Értesítések", Reminders.canNotify(context),
            if (Reminders.canNotify(context)) "Be vannak kapcsolva." else "Ki vannak kapcsolva, nem tudok szólni.",
            "Bekapcsolás" to {
                if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                else openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            },
        ),
        context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms().let { exact ->
            Check(
                "Pontos időzítés", exact,
                if (exact) "Az emlékeztetők percre pontosak." else "Az emlékeztetők pár percet késhetnek.",
                "Engedélyezés" to { openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, uri = true) },
            )
        },
        Check(
            "Mikrofon", granted(Manifest.permission.RECORD_AUDIO),
            if (granted(Manifest.permission.RECORD_AUDIO)) "Engedélyezve." else "Nincs engedély, nem tudsz hanggal rögzíteni.",
            "Engedélyezés" to { microphone.launch(Manifest.permission.RECORD_AUDIO) },
        ),
        Check(
            "Beszédfelismerő", SpeechRecognizer.isRecognitionAvailable(context),
            when {
                !SpeechRecognizer.isRecognitionAvailable(context) -> "Nincs a telefonon. Gemini-kulccsal így is megy a hang."
                googleRecognizer(context) != null -> "Google. Net nélkül a magyar offline csomag kell (Google app → Hang)."
                else -> "A telefon sajátja; ha nem tud magyarul, a Gemini-kulcs segít."
            },
        ),
        Check(
            "Naptár", calendarGranted && calendars.isNotEmpty(),
            when {
                !calendarGranted -> "Nincs engedély: az időpontok nem kerülnek a naptárba."
                calendars.isEmpty() -> "Van engedély, de nem találtam írható naptárt."
                else -> "Olvasás és írás rendben, ${calendars.size} naptár."
            },
            "Engedélyezés" to { calendar.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) },
        ),
        Check(
            "Hely (érkezéskor)", Geofences.canWatch(context),
            when {
                Geofences.canWatch(context) -> "„Mindig” engedélyezve."
                Geofences.canUseLocation(context) -> "Csak használat közben: érkezéskor nem tudok szólni."
                else -> "Nincs engedély."
            },
            "Engedélyezés" to {
                if (Geofences.canUseLocation(context)) background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                else location.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            },
        ),
        Check(
            "Gemini", key != null && keyOk != false,
            keyResult ?: if (key == null) "Nincs kulcs (nem kötelező)." else "Kulcs megadva, még nem próbáltad ki.",
            key?.let { k ->
                "Kipróbálás" to {
                    keyResult = "Próbálom…"
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { testKey(k, app.settings.geminiModel.first()) }
                        keyOk = result.isSuccess
                        keyResult = result.fold({ "Működik ($it)." }, { it.message })
                    }
                }
            },
        ),
    )

    Section("Állapot")
    checks.forEach { check ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                if (check.ok) Icons.Default.Check else Icons.Default.Close,
                contentDescription = if (check.ok) "Rendben" else "Nincs rendben",
                Modifier.size(20.dp),
                tint = if (check.ok) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
            )
            Column(Modifier.weight(1f)) {
                Text(check.label, style = MaterialTheme.typography.bodyLarge)
                Text(check.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Gemini can always be re-tested; others only offer a fix when something is off.
            check.action?.takeIf { !check.ok || check.label == "Gemini" }?.let { (label, onClick) ->
                TextButton(onClick = onClick) { Text(label) }
            }
        }
    }
}
