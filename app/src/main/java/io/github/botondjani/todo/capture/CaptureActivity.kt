package io.github.botondjani.todo.capture

import android.content.Intent
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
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

/** Listen (or a photo) → understand → save at once → quick card (tap: edit, swipe: discard). */
open class CaptureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val photo = intent.getBooleanExtra(EXTRA_PHOTO, false)
        val kind = intent.getStringExtra(EXTRA_KIND)
        // "Megosztás" from another app: text (a link too) or a picture.
        val send = intent.takeIf { it.action == Intent.ACTION_SEND }
        val sharedText = send?.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
        @Suppress("DEPRECATION") // the typed overload is API 33+
        val sharedImage = send?.takeIf { it.type?.startsWith("image/") == true }?.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
        setContent { AppTheme { CaptureScreen(onClose = ::finish, photo = photo, kind = kind, sharedText = sharedText, sharedImage = sharedImage) } }
    }

    companion object {
        /** Start with a photo instead of listening. */
        const val EXTRA_PHOTO = "photo"

        /** Started from Szokások / Célok / Reggeli lista / Ötletek: what to make when it isn't clear (habit, goal, checklist, idea). */
        const val EXTRA_KIND = "kind"
    }
}

private class SpeechError(val code: Int) : Exception("speech $code")

@Composable
private fun CaptureScreen(onClose: () -> Unit, photo: Boolean, kind: String?, sharedText: String? = null, sharedImage: android.net.Uri? = null) {
    val shared = sharedText != null || sharedImage != null
    val context = LocalContext.current
    val app = context.applicationContext as App
    val dao = app.db.dao()
    val categories by remember { dao.categories() }.collectAsStateWithLifecycle(emptyList())
    val currentCategories by rememberUpdatedState(categories)
    val places by remember { dao.places() }.collectAsStateWithLifecycle(emptyList())
    val currentPlaces by rememberUpdatedState(places)
    var state by remember {
        mutableStateOf<CaptureState>(
            when {
                shared -> CaptureState.Thinking
                photo -> CaptureState.PickPhoto
                else -> CaptureState.Listening()
            },
        )
    }
    /** Set while answering a question Gemini asked back: goes along with the next recording. */
    var asked by remember { mutableStateOf<CaptureState.Asking?>(null) }
    /** After an answer it keeps listening (a conversation); silence then just closes. */
    var followUp by remember { mutableStateOf(false) }
    val speaker = remember { Speaker(context) }
    DisposableEffect(Unit) { onDispose { speaker.shutdown() } }
    val speakOn by remember { app.settings.speak }.collectAsStateWithLifecycle(true)
    var attempt by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }

    var stopRequested by remember { mutableStateOf(false) }
    /** Off after a tap on the card: noisy place or a long thought, only "Kész" sends. */
    var autoStop by remember { mutableStateOf(true) }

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
    // A photo: from the camera or the gallery, shrunk, then read by Gemini (in the app's scope, like voice).
    val photoFile = remember { java.io.File(context.cacheDir, "photo/photo.jpg").apply { parentFile?.mkdirs() } }
    val photoUri = remember { androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", photoFile) }
    fun readPhoto(uri: android.net.Uri) {
        scope.launch {
            val key = app.settings.geminiKey.first()
            if (key == null || !isOnline(context)) {
                state = CaptureState.Failed("Fotóhoz Gemini-kulcs és net kell (Beállítások).")
                return@launch
            }
            state = CaptureState.Thinking
            val jpeg = withContext(Dispatchers.IO) { shrinkPhoto(context, uri) }
            if (jpeg == null) {
                state = CaptureState.Failed("Nem tudtam megnyitni a képet.")
                return@launch
            }
            Voice.run(app, { Voice.understandPhoto(app, key, jpeg, kind) }) { state = it }
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) readPhoto(photoUri) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::readPhoto) }

    // Gemini asked back: read the question out, then listen for the answer. An answer is read out too.
    LaunchedEffect(state) {
        when (val s = state) {
            is CaptureState.Asking -> {
                asked = s
                if (speakOn) speaker.speak(s.question) { attempt++ } else { kotlinx.coroutines.delay(1_500); attempt++ }
            }
            is CaptureState.Saved -> {
                asked = null
                followUp = false
                // An answer: read it out to the end, then listen for what comes next.
                s.reply?.let { reply ->
                    val listenAgain = {
                        asked = CaptureState.Asking("Kérdezhetsz még, vagy hallgass, és bezárom.", "Erre válaszoltál: \"$reply\"")
                        followUp = true
                        attempt++
                    }
                    if (speakOn) {
                        speaker.speak(reply) { listenAgain() }
                    } else {
                        kotlinx.coroutines.delay(maxOf(4_000L, reply.length * 60L))
                        listenAgain()
                    }
                }
            }
            else -> Unit
        }
    }

    // Shared from another app: understood once; a picture like a photo, text like what was said.
    LaunchedEffect(Unit) {
        if (sharedImage != null) readPhoto(sharedImage)
        val text = sharedText ?: return@LaunchedEffect
        val key = app.settings.geminiKey.first()
        if (key != null && isOnline(context)) {
            Voice.run(app, { Voice.understandText(app, key, text) }) { state = it }
        } else {
            state = Voice.saveShared(app, text)
        }
    }

    LaunchedEffect(attempt) {
        if (shared && asked == null) return@LaunchedEffect
        if (photo && asked == null) {
            state = CaptureState.PickPhoto
            return@LaunchedEffect
        }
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
            autoStop = true
            val question = asked
            state = CaptureState.Listening(question?.question ?: "Hallgatlak…", manualStop = true)
            val recording = recordUtterance(
                onLevel = { level -> (state as? CaptureState.Listening)?.let { state = it.copy(level = level) } },
                stop = { stopRequested },
                auto = { autoStop },
            )
            // Nothing said after an answer: the conversation is over.
            if (followUp && !recording.spoke) {
                onClose()
                return@LaunchedEffect
            }
            if (recording.peakRms < DEAD_MIC_RMS) {
                state = CaptureState.Failed("Nem jön hang a mikrofonból. Lehet, hogy másik app használja (pl. hívás, felvétel). Próbáld újra.")
                return@LaunchedEffect
            }
            state = CaptureState.Thinking
            // In the app's scope: closing this screen doesn't stop it (the result then comes as a notification).
            Voice.run(app, { Voice.understand(app, key, recording.wav, question?.history, kind) }) { state = it }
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
            state = Voice.saveParsed(app, parsed, kind) { withReminder(it.copy(rawText = text, aiPending = true)) }
            return@LaunchedEffect
        }
    }

    val saved = state as? CaptureState.Saved
    LaunchedEffect(saved) {
        // An answer keeps the screen for the conversation; it closes after a silence.
        if (saved != null && saved.reply == null) {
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
        onKeepListening = {
            autoStop = false
            (state as? CaptureState.Listening)?.let { state = it.copy(auto = false) }
        },
        onCamera = { camera.launch(photoUri) },
        onGallery = { gallery.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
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

/** The photo at [uri] as a JPEG of at most ~1600 px: small enough to send, sharp enough to read. */
private fun shrinkPhoto(context: android.content.Context, uri: android.net.Uri): ByteArray? = runCatching {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1600) sample *= 2
    val bitmap = context.contentResolver.openInputStream(uri)?.use {
        android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    java.io.ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
}.getOrNull()
