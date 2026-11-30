package io.github.botondjani.todo.capture

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

fun isOnline(context: Context): Boolean {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

/** Google's recognizer if installed: some phones default to one without Hungarian. */
fun googleRecognizer(context: Context): ComponentName? =
    context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
        .firstOrNull { it.packageName == "com.google.android.googlequicksearchbox" }

/**
 * One Hungarian recognition with Android's recognizer. Offline only when there is no network
 * (forcing it online fails if the Hungarian offline pack isn't downloaded). Destroy the returned recognizer.
 */
fun listen(
    context: Context,
    preferOffline: Boolean,
    /** Names from the knowledge field, to hear them right (Android 13+). */
    bias: List<String> = emptyList(),
    onPartial: (String) -> Unit,
    onLevel: (Float) -> Unit,
    onResult: (String) -> Unit,
    onFailure: (Int) -> Unit,
): SpeechRecognizer {
    val recognizer = googleRecognizer(context)?.let { SpeechRecognizer.createSpeechRecognizer(context, it) }
        ?: SpeechRecognizer.createSpeechRecognizer(context)
    recognizer.setRecognitionListener(object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onError(error: Int) = onFailure(error)
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.firstResult()?.let(onPartial)
        }

        override fun onResults(results: Bundle?) {
            val text = results?.firstResult()
            if (text.isNullOrBlank()) onFailure(SpeechRecognizer.ERROR_NO_MATCH) else onResult(text)
        }
    })
    recognizer.startListening(
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hu-HU")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
            .apply { if (Build.VERSION.SDK_INT >= 33 && bias.isNotEmpty()) putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(bias)) },
    )
    return recognizer
}

private fun Bundle.firstResult(): String? = getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

fun isLanguageError(code: Int) =
    code == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE || code == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED

fun speechErrorMessage(code: Int, online: Boolean): String = when {
    code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Nem hallottam semmit. Próbáld újra."
    code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Nincs mikrofon-engedély."
    code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "A beszédfelismerő foglalt. Próbáld újra."
    !online -> "Net nélkül a magyar offline beszédcsomag kell: Google app → Beállítások → Hang → Offline beszédfelismerés → magyar. Vagy írd be."
    isLanguageError(code) -> "A telefon beszédfelismerője nem tud magyarul. Add meg a Gemini-kulcsot, azzal megy, vagy írd be."
    else -> "A beszédfelismerő hibát adott (kód: $code). Próbáld újra, vagy írd be."
}
