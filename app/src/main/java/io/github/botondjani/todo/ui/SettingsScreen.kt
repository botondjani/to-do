package io.github.botondjani.todo.ui

import io.github.botondjani.todo.data.AiUsage
import java.util.Locale
import kotlin.math.roundToInt
import android.Manifest
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.text.style.TextOverflow
import io.github.botondjani.todo.ai.geminiErrorText
import io.github.botondjani.todo.ai.pdfText
import io.github.botondjani.todo.data.KnowledgeDoc
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.botondjani.todo.App
import io.github.botondjani.todo.notify.Reminders
import io.github.botondjani.todo.data.Backup
import io.github.botondjani.todo.data.Place
import io.github.botondjani.todo.location.Geofences
import androidx.compose.runtime.rememberCoroutineScope
import io.github.botondjani.todo.calendar.CalendarInfo
import io.github.botondjani.todo.calendar.CalendarSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import androidx.compose.runtime.produceState
import io.github.botondjani.todo.notify.NotifySettings
import io.github.botondjani.todo.notify.QuietHours
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val settings by remember { app.settings.notify }.collectAsStateWithLifecycle(null)
    val s = settings ?: return
    fun update(change: (NotifySettings) -> NotifySettings) {
        app.scope.launch { app.settings.update(change) }
    }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StatusSection()

        Section("Némítás")
        val now = LocalDateTime.now()
        val mute = s.muteUntil?.takeIf { it > now }
        Text(
            when (mute) {
                null -> "Szólhat."
                LocalDateTime.MAX -> "Némítva, amíg vissza nem kapcsolod."
                else -> "Némítva ${timeLabel(mute.toLocalTime())}-ig."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val evening = LocalDate.now().atTime(20, 0)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(mute == null, onClick = { update { it.copy(muteUntil = null) } }, label = { Text("Ki") })
            FilterChip(false, onClick = { update { it.copy(muteUntil = now.plusHours(1)) } }, label = { Text("1 órára") })
            FilterChip(
                mute == evening,
                onClick = { update { it.copy(muteUntil = if (now < evening) evening else LocalDate.now().plusDays(1).atStartOfDay()) } },
                label = { Text("Ma estig") },
            )
            FilterChip(mute == LocalDateTime.MAX, onClick = { update { it.copy(muteUntil = LocalDateTime.MAX) } }, label = { Text("Bekapcsolásig") })
        }

        val lockMic by remember { app.settings.lockMic }.collectAsStateWithLifecycle(false)
        SwitchSection("Mikrofon a zárolt képernyőn", lockMic) { on -> app.scope.launch { app.settings.setLockMic(on) } }
        Text(
            "Zároláskor legfelül megjelenik egy csendes értesítés mikrofonnal: egy koppintás és mondhatod. Feloldáskor eltűnik. " +
                "Zárolva bárki felvehet vele teendőt; szerkeszteni csak feloldás után lehet.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SwitchSection("Esti emlékeztető", s.eveningOn) { on -> update { it.copy(eveningOn = on) } }
        if (s.eveningOn) {
            Text("Ekkor szólok, ha még van mára teendőd (a csendes órák sem tiltják, csak a némítás):", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TimeButton(timeLabel(s.eveningTime), s.eveningTime) { time -> update { it.copy(eveningTime = time) } }
        }

        SwitchSection("Heti összegzés", s.reviewOn) { on -> update { it.copy(reviewOn = on) } }
        if (s.reviewOn) {
        Text("Ekkor szólok, hogy nézd át a hetet:", color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("H", "K", "Sze", "Cs", "P", "Szo", "V").forEachIndexed { index, name ->
                val day = java.time.DayOfWeek.of(index + 1)
                FilterChip(s.reviewDay == day, onClick = { update { it.copy(reviewDay = day) } }, label = { Text(name) })
            }
        }
        ReviewTime(s.reviewTime) { time -> update { it.copy(reviewTime = time) } }
        }

        CalendarSection()

        PlacesSection()

        BackupSection()

        GeminiSection()

        KnowledgeSection()

        Section("Csendes órák")
        QuietRow("Éjjel", s.night) { q -> update { it.copy(night = q) } }
        QuietRow("Munkaidő (hétköznap)", s.work) { q -> update { it.copy(work = q) } }
    }
}

@Composable
fun Section(title: String) {
    Text(title, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/** A section title with an on/off switch next to it. */
@Composable
private fun SwitchSection(title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Section(title) }
        Switch(checked = on, onCheckedChange = onChange, modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun QuietRow(label: String, quiet: QuietHours, onChange: (QuietHours) -> Unit) {
    var editing by remember { mutableStateOf<Boolean?>(null) } // true = start, false = end
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { editing = true }) { Text(timeLabel(quiet.start)) }
                Text("–")
                TextButton(onClick = { editing = false }) { Text(timeLabel(quiet.end)) }
            }
        }
        Switch(checked = quiet.on, onCheckedChange = { onChange(quiet.copy(on = it)) })
    }
    editing?.let { start ->
        val initial = if (start) quiet.start else quiet.end
        val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { editing = null },
            confirmButton = {
                TextButton(onClick = {
                    val time = LocalTime.of(state.hour, state.minute)
                    onChange(if (start) quiet.copy(start = time) else quiet.copy(end = time))
                    editing = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Mégse") } },
            text = { TimePicker(state) },
        )
    }
}


@Composable
private fun CalendarSection() {
    val context = LocalContext.current
    val app = context.applicationContext as App
    var granted by remember { mutableStateOf(CalendarSync.granted(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = CalendarSync.granted(context)
        if (granted) app.scope.launch { CalendarSync.sync(context, app.db.dao().openTodosNow()) }
    }
    Section("Naptár")
    if (!granted) {
        Text(
            "Az időpontos teendők a naptáradba kerülnek, és a szabad idődből javaslok a Ma nézetben.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { launcher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) }) {
            Text("Naptár engedélyezése")
        }
        return
    }
    val calendars by produceState(emptyList<CalendarInfo>()) { value = withContext(Dispatchers.IO) { CalendarSync.calendars(context) } }
    val chosen by remember { app.settings.calendar }.collectAsStateWithLifecycle(null)
    val target = calendars.firstOrNull { it.id == chosen } ?: calendars.firstOrNull { it.primary } ?: calendars.firstOrNull()
    Text("Ide kerülnek az időpontok:", color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        calendars.forEach { calendar ->
            FilterChip(
                selected = calendar.id == target?.id,
                onClick = { app.scope.launch { app.settings.setCalendarId(calendar.id) } },
                label = { Text(calendar.name) },
            )
        }
    }
}

@Composable
private fun GeminiSection() {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val key by remember { app.settings.geminiKey }.collectAsStateWithLifecycle(null)
    val model by remember { app.settings.geminiModel }.collectAsStateWithLifecycle("")
    val pending by remember { app.db.dao().aiPendingCount() }.collectAsStateWithLifecycle(0)
    val keyInput = rememberTextFieldState()
    var modelInput by remember(model) { mutableStateOf(model) }
    val speak by remember { app.settings.speak }.collectAsStateWithLifecycle(true)
    val usage by remember { app.settings.aiUsage }.collectAsStateWithLifecycle(AiUsage(0, 0.0))

    Section("Gemini (opcionális)")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Hangos válasz: felolvassa a választ és a visszakérdezést", Modifier.weight(1f))
        Switch(checked = speak, onCheckedChange = { on -> app.scope.launch { app.settings.setSpeak(on) } })
    }
    Text(
        when {
            key == null -> "Nincs kulcs. Minden működik nélküle is, csak a besorolás és a hangos értelmezés egyszerűbb."
            pending > 0 -> "Kulcs megadva. Feldolgozásra vár: $pending (net kell hozzá)."
            else -> "Kulcs megadva. Minden fel van dolgozva."
        },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (key == null) {
        OutlinedSecureTextField(state = keyInput, label = { Text("API-kulcs") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { app.scope.launch { app.settings.setGeminiKey(keyInput.text.toString()) } }, enabled = keyInput.text.isNotBlank()) {
            Text("Kulcs mentése")
        }
    } else {
        TextButton(onClick = { app.scope.launch { app.settings.setGeminiKey(null) } }) { Text("Kulcs törlése") }
    }
    Text("Ebben a hónapban: ${usageText(usage)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = modelInput,
            onValueChange = { modelInput = it },
            label = { Text("Modell (üres = automatikus)") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { app.scope.launch { app.settings.setGeminiModel(modelInput) } }, enabled = modelInput != model) {
            Text("Mentés")
        }
    }
}

/** "42 hívás · kb. 0,15 $ (≈ 53 Ft)"; at about 350 Ft/$, the paid-tier price (a free key costs nothing). */
fun usageText(usage: AiUsage): String {
    val usd = String.format(Locale.ROOT, "%.2f", usage.usd).replace('.', ',')
    return "${usage.calls} hívás · kb. $usd $ (≈ ${(usage.usd * 350).roundToInt()} Ft). Fizetős áron, ingyenes kulccsal 0 Ft."
}

@Composable
private fun ReviewTime(time: LocalTime, onChange: (LocalTime) -> Unit) = TimeButton(timeLabel(time), time, onChange)

/** A text button that opens a 24 h time picker. */
@Composable
fun TimeButton(label: String, time: LocalTime, onChange: (LocalTime) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    TextButton(onClick = { editing = true }) { Text(label) }
    if (editing) {
        val state = rememberTimePickerState(time.hour, time.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { editing = false },
            confirmButton = {
                TextButton(onClick = {
                    onChange(LocalTime.of(state.hour, state.minute))
                    editing = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Mégse") } },
            text = { TimePicker(state) },
        )
    }
}

@Composable
private fun PlacesSection() {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val places by remember { app.db.dao().places() }.collectAsStateWithLifecycle(emptyList())
    var canUse by remember { mutableStateOf(Geofences.canUseLocation(context)) }
    var canWatch by remember { mutableStateOf(Geofences.canWatch(context)) }
    val refresh = {
        canUse = Geofences.canUseLocation(context)
        canWatch = Geofences.canWatch(context)
        if (canWatch) {
            app.scope.launch { Geofences.sync(context, Geofences.watched(app.db.dao().openTodosNow(), app.db.dao().places().first())) }
        }
    }
    val foreground = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }
    val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    var name by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Section("Helyek")
    Text("Érkezéskor szólok a hozzá kötött teendőkről („ha a boltnál vagy”).", color = MaterialTheme.colorScheme.onSurfaceVariant)
    places.forEach { place ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(place.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = { app.scope.launch { app.db.dao().delete(place) } }) { Text("Törlés") }
        }
    }
    if (!canUse) {
        Button(onClick = { foreground.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }) {
            Text("Helyhozzáférés engedélyezése")
        }
        return
    }
    if (!canWatch) {
        Text("Hogy érkezéskor is szóljak, a helyhozzáférést „Mindig” értékre kell állítani.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = { background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }) { Text("Mindig engedélyezés") }
    }
    OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Hely neve (pl. bolt)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = {
            status = "Keresem, hol vagy…"
            scope.launch {
                val location = Geofences.currentLocation(context)
                status = if (location == null) {
                    "Nem találom a helyed. Kint jobb a jel."
                } else {
                    app.db.dao().insert(Place(name = name.trim(), latitude = location.latitude, longitude = location.longitude))
                    name = ""
                    "Mentve."
                }
            }
        },
        enabled = name.isNotBlank(),
    ) { Text("Jelenlegi helyem mentése") }
    status?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun BackupSection() {
    val context = LocalContext.current
    val app = context.applicationContext as App
    var status by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<java.io.File?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        app.scope.launch {
            status = runCatching { context.contentResolver.openOutputStream(uri)!!.use { Backup.export(app, it) } }
                .fold({ "Elmentve." }, { "Nem sikerült menteni." })
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        app.scope.launch {
            val staged = runCatching { Backup.stage(context, context.contentResolver.openInputStream(uri)!!) }.getOrNull()
            if (staged == null) status = "Ez nem a Teendők mentése (vagy újabb verzióból jön)." else pending = staged
        }
    }

    Section("Mentés")
    Text(
        "Minden adat csak ezen a telefonon van. Mentsd el néha fájlba (pl. Drive-ra), hogy telefoncserénél visszatölthesd.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { save.launch("teendok-${LocalDate.now()}.db") }) { Text("Mentés fájlba") }
        TextButton(onClick = { load.launch(arrayOf("*/*")) }) { Text("Visszatöltés") }
    }
    status?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }

    pending?.let { staged ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Visszatöltés") },
            text = { Text("Minden mostani adat lecserélődik a mentésben lévőre, és az app újraindul.") },
            confirmButton = {
                TextButton(onClick = {
                    Backup.replace(app, staged)
                    Backup.restart(context)
                }) { Text("Visszatöltés") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Mégse") } },
        )
    }
}

@Composable
private fun KnowledgeSection() {
    val app = LocalContext.current.applicationContext as App
    val saved by remember { app.settings.knowledge }.collectAsStateWithLifecycle(null)
    val current = saved ?: return
    var text by remember(current) { mutableStateOf(current) }
    Section("Tudás")
    Text(
        "Nevek, helyek, szavak, hogy jól értsen és jól írjon. Pl.: Panni a barátnőm. Bence a kollégám. Az óraterv Panninak kell.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        minLines = 3,
        modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = { app.scope.launch { app.settings.setKnowledge(text) } }, enabled = text.trim() != current) { Text("Mentés") }

    val docs by remember { app.db.dao().docs() }.collectAsStateWithLifecycle(emptyList())
    var status by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        status = "Beolvasom…"
        app.scope.launch { status = runCatching { importDoc(app, uri) }.fold({ null }, { it.message ?: "Nem sikerült beolvasni." }) }
    }
    Text(
        "Dokumentumok: a hangos segítő nem olvassa végig őket, csak a mondottakhoz illő pár bekezdést kapja meg belőlük.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    docs.forEach { doc ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(doc.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${doc.text.length} karakter", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { app.scope.launch { app.db.dao().delete(doc) } }) {
                Icon(Icons.Default.Delete, contentDescription = "${doc.title} törlése")
            }
        }
    }
    OutlinedButton(onClick = { pick.launch(arrayOf("text/*", "application/pdf")) }) { Text("Dokumentum hozzáadása") }
    status?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** Text files as they are; a PDF is read once by Gemini (needs the key). */
private suspend fun importDoc(app: App, uri: Uri) = withContext(Dispatchers.IO) {
    val resolver = app.contentResolver
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "Dokumentum"
    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: throw Exception("Nem tudom megnyitni.")
    val text = if (resolver.getType(uri) == "application/pdf" || name.endsWith(".pdf", ignoreCase = true)) {
        if (bytes.size > 15_000_000) throw Exception("Túl nagy PDF (max. 15 MB).")
        val key = app.settings.geminiKey.first() ?: throw Exception("PDF-hez Gemini-kulcs kell (egyszer olvassa be). Szöveges fájl kulcs nélkül is megy.")
        runCatching { pdfText(key, app.settings.geminiModel.first(), bytes) }.getOrElse { throw Exception(geminiErrorText(it)) }
    } else {
        bytes.decodeToString()
    }
    if (text.isBlank()) throw Exception("Nem találtam benne szöveget.")
    app.db.dao().insert(KnowledgeDoc(title = name.substringBeforeLast('.'), text = text.trim()))
}
