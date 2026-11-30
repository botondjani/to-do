package io.github.botondjani.todo.capture

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** One Hungarian recognition, offline when the language pack is on the phone. Destroy the returned recognizer. */
fun listen(
    context: Context,
    onPartial: (String) -> Unit,
    onLevel: (Float) -> Unit,
    onResult: (String) -> Unit,
    onFailure: (Int) -> Unit,
): SpeechRecognizer {
    val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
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
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true),
    )
    return recognizer
}

private fun Bundle.firstResult(): String? = getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

fun speechErrorMessage(code: Int): String = when (code) {
    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Nem hallottam semmit. Próbáld újra."
    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER,
    SpeechRecognizer.ERROR_SERVER_DISCONNECTED, SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
    -> "Net nélkül a magyar offline beszédcsomag kell. Töltsd le a telefon beszédfelismerési beállításaiban."
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Nincs mikrofon-engedély."
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "A beszédfelismerő foglalt. Próbáld újra."
    else -> "Hiba a beszédfelismerésben ($code)."
}
