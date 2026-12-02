package io.github.botondjani.todo.capture

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Reads answers and questions out in Hungarian. [speak]'s onDone always comes (on the main thread),
 * also when there's no Hungarian voice or the engine stays silent, so listening can follow it.
 */
class Speaker(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var ready: Boolean? = null // null: still starting
    private var queued: Pair<String, () -> Unit>? = null
    private val done = mutableMapOf<String, () -> Unit>()
    private var next = 0

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        main.post {
            ready = status == TextToSpeech.SUCCESS && tts.setLanguage(Locale.forLanguageTag("hu-HU")) >= TextToSpeech.LANG_AVAILABLE
            queued?.let { (text, onDone) -> queued = null; speak(text, onDone) }
        }
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {}
            override fun onDone(utteranceId: String) {
                finish(utteranceId)
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) {
                finish(utteranceId)
            }
        })
    }

    private fun finish(id: String) {
        main.post { done.remove(id)?.invoke() }
    }

    fun speak(text: String, onDone: () -> Unit = {}) {
        when (ready) {
            null -> queued = text to onDone
            false -> onDone()
            true -> {
                val id = "u${next++}"
                done[id] = onDone
                // Never wait forever on a silent engine.
                main.postDelayed({ finish(id) }, 4_000L + text.length * 90L)
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
            }
        }
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
        main.removeCallbacksAndMessages(null)
    }
}
