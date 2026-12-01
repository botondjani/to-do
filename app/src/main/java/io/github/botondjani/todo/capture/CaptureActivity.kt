package io.github.botondjani.todo.capture

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.botondjani.todo.App
import io.github.botondjani.todo.data.ChecklistItem
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemType
import io.github.botondjani.todo.data.relevantPassages
import io.github.botondjani.todo.ui.AppTheme
import io.github.botondjani.todo.ui.ItemEditor
import io.github.botondjani.todo.ui.LocalPlaces
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.launch
import io.github.botondjani.todo.ai.VoiceAnswer
import io.github.botondjani.todo.ai.VoiceData
import io.github.botondjani.todo.ai.callGeminiVoiceText
import io.github.botondjani.todo.ai.transcribe
import io.github.botondjani.todo.ai.applyResult
import io.github.botondjani.todo.ai.audioPrompt
import io.github.botondjani.todo.ai.callGeminiAudio
import io.github.botondjani.todo.ai.geminiErrorText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import io.github.botondjani.todo.notify.withReminder
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Listen → parse → save at once → 3 s quick card (tap: edit, swipe: discard). */
class CaptureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { CaptureScreen(onClose = ::finish) } }
    }
}

private class SpeechError(val code: Int) : Exception("speech $code")

@Composable
private fun CaptureScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val dao = app.db.dao()
    val categories by remember { dao.categories() }.collectAsStateWithLifecycle(emptyList())
    val currentCategories by rememberUpdatedState(categories)
    val places by remember { dao.places() }.collectAsStateWithLifecycle(emptyList())
    val currentPlaces by rememberUpdatedState(places)
    var state by remember { mutableStateOf<CaptureState>(CaptureState.Listening()) }
    var attempt by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }

    var stopRequested by remember { mutableStateOf(false) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) attempt++ else state = CaptureState.Failed("Mikrofon-engedély nélkül nem megy.")
    }

    /** Saves at once (the quick card can still edit or discard). [items] already carry their reminders. */
    suspend fun save(items: List<Item>, checklist: List<ChecklistItem> = emptyList(), changes: List<Change> = emptyList(), reply: String? = null) {
        val saved = items.map { it.copy(id = dao.insert(it)) }
        val checks = checklist.map { it.copy(id = dao.insertChecklist(it)) }
        state = CaptureState.Saved(saved, checks, changes, reply)
    }

    fun withReminder(item: Item) = item.withReminder(null, Instant.now(), ZoneId.systemDefault())

    // Online with a Gemini key: Gemini hears the recording (works without Android's Hungarian support).
    // Otherwise Android's recognizer + the offline rules; Gemini tidies up later if it can.
    LaunchedEffect(attempt) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return@LaunchedEffect
        }
        val online = isOnline(context)
        val key = app.settings.geminiKey.first()
        val knowledge = app.settings.knowledge.first()
        val names = knowledgeNames(knowledge)
        if (key != null && online) {
            stopRequested = false
            state = CaptureState.Listening("Hallgatlak…", manualStop = true)
            val recording = recordUtterance(
                onLevel = { level -> (state as? CaptureState.Listening)?.let { state = it.copy(level = level) } },
                stop = { stopRequested },
            )
            if (recording.peakRms < DEAD_MIC_RMS) {
                state = CaptureState.Failed("Nem jön hang a mikrofonból. Lehet, hogy másik app használja (pl. hívás, felvétel). Próbáld újra.")
                return@LaunchedEffect
            }
            val wav = recording.wav
            state = CaptureState.Thinking
            val categories = dao.categories().first()
            val docs = dao.docs().first()
            val base = VoiceData(
                dao.openTodosNow() + dao.ideas().first(), dao.habits().first(), dao.checklistItems().first(),
                app.settings.current(), docs.map { it.title },
            )
            val now = LocalDateTime.now()
            val model = app.settings.geminiModel.first()
            // Hungarian names and words the speech model should listen for.
            val vocabulary = names + categories.map { it.name } + currentPlaces.map { it.name } + docs.flatMap { knowledgeNames(it.text) }
            val answer = runCatching {
                withContext(Dispatchers.IO) {
                    // First the speech model (more accurate), then the general model makes sense of the text.
                    // Without the speech model (not available for the key): the general model hears the recording itself.
                    val heard = runCatching { transcribe(key, wav, vocabulary) }.getOrNull()
                    when {
                        heard == null -> callGeminiAudio(key, model, wav, audioPrompt(categories, now, knowledge, base))
                        heard.isBlank() -> VoiceAnswer("", emptyList(), null)
                        // Only the document passages that match what was said go along, never whole documents.
                        else -> callGeminiVoiceText(key, model, audioPrompt(categories, now, knowledge, base.withPassages(relevantPassages(docs, heard)), heard))
                    }
                }
            }.getOrElse {
                state = CaptureState.Failed(geminiErrorText(it))
                return@LaunchedEffect
            }
            val said = answer.items
            val zone = ZoneId.systemDefault()
            val todos = said.filter { (it.kind == "todo" || it.kind == "idea") && !it.result.title.isNullOrBlank() }.map { ai ->
                val base = Item(type = if (ai.kind == "idea") ItemType.IDEA else ItemType.TODO, title = tidyTitle(ai.result.title!!, names), rawText = answer.transcript)
                val item = withReminder(applyResult(base, ai.result, categories))
                // An explicitly asked reminder ("reggel szólj") wins over the deadline heads-up.
                ai.remindAt?.atZone(zone)?.toInstant()?.takeIf { it > Instant.now() }?.let { item.copy(remindAt = it) } ?: item
            }
            val checks = said.filter { it.kind == "checklist" && !it.result.title.isNullOrBlank() }.map {
                ChecklistItem(title = tidyTitle(it.result.title!!, names), date = it.result.deadlineDate ?: now.toLocalDate().plusDays(1))
            }
            val changes = applyChanges(app, answer, base, categories, names)
            when {
                todos.isNotEmpty() || checks.isNotEmpty() || changes.isNotEmpty() || answer.reply != null -> save(todos, checks, changes, answer.reply)
                said.any { it.kind in CHANGE_KINDS } -> state = CaptureState.Failed("Nem találtam meg, melyikről van szó. Mondd a címét is.")
                answer.transcript.isBlank() ->
                    state = CaptureState.Failed("Nem hallottam semmit. Beszélj közelebb a telefonhoz, vagy nyomd a „Kész”-t, ha végeztél.")
                else -> save(listOf(withReminder(parse(answer.transcript, categories, now, currentPlaces, names).toItem().copy(rawText = answer.transcript))))
            }
            return@LaunchedEffect
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            state = CaptureState.Failed("Nincs beszédfelismerő ezen a telefonon. Gemini-kulccsal megy, vagy írd be.")
            return@LaunchedEffect
        }
        var preferOffline = !online
        while (true) {
            state = CaptureState.Listening()
            val outcome = CompletableDeferred<Result<String>>()
            val recognizer = listen(
                context,
                preferOffline = preferOffline,
                bias = names,
                onPartial = { state = CaptureState.Listening(it, (state as? CaptureState.Listening)?.level ?: 0f) },
                onLevel = { level -> (state as? CaptureState.Listening)?.let { state = it.copy(level = level) } },
                onResult = { outcome.complete(Result.success(it)) },
                onFailure = { outcome.complete(Result.failure(SpeechError(it))) },
            )
            val result = try {
                outcome.await()
            } finally {
                recognizer.destroy()
            }
            val text = result.getOrElse { error ->
                val code = (error as SpeechError).code
                // Offline Hungarian missing but we're online: try again online.
                if (preferOffline && online && isLanguageError(code)) {
                    preferOffline = false
                    continue
                }
                state = CaptureState.Failed(speechErrorMessage(code, online))
                return@LaunchedEffect
            }
            save(listOf(withReminder(parse(text, currentCategories, LocalDateTime.now(), currentPlaces, names).toItem().copy(rawText = text, aiPending = true))))
            return@LaunchedEffect
        }
    }

    val saved = state as? CaptureState.Saved
    LaunchedEffect(saved) {
        if (saved != null) {
            progress.snapTo(0f)
            // Longer when there's more to read: an answer, or several things.
            val lines = saved.items.size + saved.checklist.size + saved.changes.size
            val millis = if (saved.reply != null) 9000 else 3000 + 1000 * (lines - 1).coerceIn(0, 3)
            progress.animateTo(1f, tween(millis, easing = LinearEasing))
            onClose()
        }
    }

    CompositionLocalProvider(LocalPlaces provides places.associateBy { it.id }) {
    CaptureCard(
        state = state,
        categories = categories,
        progress = { progress.value },
        onClose = onClose,
        onRetry = { attempt++ },
        onType = { state = CaptureState.Editing(Item()) },
        onFinish = { stopRequested = true },
        onEdit = { (saved?.items?.firstOrNull() ?: saved?.changes?.firstNotNullOfOrNull { it.edited })?.let { state = CaptureState.Editing(it) } },
        onDiscard = {
            saved?.let { s ->
                app.scope.launch {
                    s.items.forEach { app.deleteItem(it) }
                    s.checklist.forEach { dao.delete(it) }
                    s.changes.forEach { it.undo() }
                }
            }
            onClose()
        },
    )
    }

    (state as? CaptureState.Editing)?.let { editing ->
        ItemEditor(
            initial = editing.item,
            categories = categories,
            places = places,
            onSave = {
                app.scope.launch { dao.upsert(it) }
                onClose()
            },
            onDelete = if (editing.item.id != 0L) {
                {
                    app.scope.launch { app.deleteItem(editing.item) }
                    onClose()
                }
            } else {
                null
            },
            onDismiss = onClose,
        )
    }
}
