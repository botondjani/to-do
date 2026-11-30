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
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.ui.AppTheme
import io.github.botondjani.todo.ui.ItemEditor
import io.github.botondjani.todo.ui.LocalPlaces
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.launch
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

    suspend fun save(item: Item) {
        val ready = item.withReminder(null, Instant.now(), ZoneId.systemDefault())
        state = CaptureState.Saved(ready.copy(id = dao.insert(ready)))
    }

    // Online with a Gemini key: Gemini hears the recording (works without Android's Hungarian support).
    // Otherwise Android's recognizer + the offline rules; Gemini tidies up later if it can.
    LaunchedEffect(attempt) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return@LaunchedEffect
        }
        val online = isOnline(context)
        val key = app.settings.geminiKey.first()
        if (key != null && online) {
            stopRequested = false
            state = CaptureState.Listening("Hallgatlak…", manualStop = true)
            val wav = recordUtterance(
                onLevel = { level -> (state as? CaptureState.Listening)?.let { state = it.copy(level = level) } },
                stop = { stopRequested },
            ) ?: run {
                state = CaptureState.Failed("Nem hallottam semmit. Próbáld újra.")
                return@LaunchedEffect
            }
            state = CaptureState.Thinking
            val categories = dao.categories().first()
            val answer = runCatching {
                withContext(Dispatchers.IO) { callGeminiAudio(key, app.settings.geminiModel.first(), wav, audioPrompt(categories, LocalDateTime.now())) }
            }.getOrElse {
                state = CaptureState.Failed(geminiErrorText(it))
                return@LaunchedEffect
            }
            val (transcript, result) = answer
            val ruled = parse(transcript, categories, LocalDateTime.now(), currentPlaces).toItem().copy(rawText = transcript)
            val item = applyResult(ruled, result, categories)
            save(item.copy(title = result.title ?: ruled.title))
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
            save(parse(text, currentCategories, LocalDateTime.now(), currentPlaces).toItem().copy(rawText = text, aiPending = true))
            return@LaunchedEffect
        }
    }

    val saved = state as? CaptureState.Saved
    LaunchedEffect(saved) {
        if (saved != null) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(3000, easing = LinearEasing))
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
        onEdit = { saved?.let { state = CaptureState.Editing(it.item) } },
        onDiscard = {
            saved?.let { app.scope.launch { app.deleteItem(it.item) } }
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
