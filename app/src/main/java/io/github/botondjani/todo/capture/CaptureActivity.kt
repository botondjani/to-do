package io.github.botondjani.todo.capture

import io.github.botondjani.todo.data.startRepeat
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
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

    DisposableEffect(Unit) {
        Voice.screenOpen = true
        onDispose { Voice.screenOpen = false }
    }

    /** A repeating one starts its series (its first occurrence reminds); others get the usual heads-up. */
    fun withReminder(item: Item) = if (item.repeatDays != 0) {
        item.startRepeat(item.repeatDays, item.repeatUntil, item.repeatTime, LocalDateTime.now(), ZoneId.systemDefault())
    } else {
        item.withReminder(null, Instant.now(), ZoneId.systemDefault())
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
            state = CaptureState.Thinking
            // In the app's scope: closing this screen doesn't stop it (the result then comes as a notification).
            Voice.run(app, { Voice.understand(app, key, recording.wav) }) { state = it }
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
            val parsed = parse(text, currentCategories, LocalDateTime.now(), currentPlaces, names)
            state = if (parsed.morningList) {
                Voice.save(app, emptyList(), listOf(io.github.botondjani.todo.data.ChecklistItem(title = parsed.title, daily = true)))
            } else {
                Voice.save(app, listOf(withReminder(parsed.toItem().copy(rawText = text, aiPending = true))))
            }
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
        onEdit = {
            (saved?.items?.firstOrNull() ?: saved?.changes?.firstNotNullOfOrNull { it.edited })?.let { item ->
                // Over the lock screen: editing (which shows categories, places…) only after unlocking.
                val activity = context as? android.app.Activity
                val keyguard = context.getSystemService(android.app.KeyguardManager::class.java)
                if (activity != null && keyguard.isKeyguardLocked) {
                    keyguard.requestDismissKeyguard(activity, object : android.app.KeyguardManager.KeyguardDismissCallback() {
                        override fun onDismissSucceeded() {
                            state = CaptureState.Editing(item)
                        }
                    })
                } else {
                    state = CaptureState.Editing(item)
                }
            }
        },
        onDiscard = {
            saved?.let { s -> app.scope.launch { Voice.discard(app, s) } }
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
