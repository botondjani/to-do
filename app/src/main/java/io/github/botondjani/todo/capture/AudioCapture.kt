package io.github.botondjani.todo.capture

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

private const val RATE = 16_000
private const val CHUNK_MS = 100
private const val PAUSE_MS = 1_200
/** In a noisy place (bus, street) pauses and quiet words blur into the noise: wait longer. */
private const val NOISY_PAUSE_MS = 2_200
private const val NOISY_AMBIENT = 400.0
private const val NOTHING_SAID_MS = 8_000
private const val MAX_MS = 60_000

/** Below this peak the microphone gives no real sound at all (muted, taken by another app). */
const val DEAD_MIC_RMS = 40.0

/** [spoke]: speech was heard at all (not just the room). */
class Recording(val wav: ByteArray, val peakRms: Double, val spoke: Boolean = true)

/**
 * Speech = clearly above the room's noise (2.5×). In loud noise a voice can't be that far above it,
 * so the factor goes down to 1.5× (from 200 to 1000). Mics differ a lot in level.
 */
fun speechThreshold(noiseRms: Double): Double {
    val factor = 2.5 - ((noiseRms - 200) / 800).coerceIn(0.0, 1.0)
    return maxOf(noiseRms * factor, 120.0)
}

/**
 * End-of-speech detection on 100 ms loudness values. The phone's gain control raises the background
 * after you stop talking, so "quiet" is judged against both the (slowly tracked) noise floor and your
 * own speaking level: well below how loud you were counts as a pause.
 */
class SpeechEnd {
    private var noise = -1.0
    private var speech = 0.0
    var heard = false
        private set
    private var quietMs = 0
    var elapsed = 0
        private set
    /** The background in the first moments, before any speech: decides how long a pause may be. */
    private var ambient = 0.0

    /** Feed one chunk; true = stop now (pause after speech, nothing said for 8 s, or 60 s). */
    fun feed(rms: Double): Boolean {
        elapsed += CHUNK_MS
        if (noise < 0) noise = rms
        if (elapsed <= 300) {
            noise = (noise + rms) / 2
            ambient = noise
            return false
        }
        val loud = rms > speechThreshold(noise) && (!heard || rms > speech * 0.35)
        if (loud) {
            heard = true
            quietMs = 0
            speech = if (speech == 0.0) rms else speech * 0.8 + rms * 0.2
        } else {
            quietMs += CHUNK_MS
            // Follow the background: down at once, up slowly and only in a real pause (so quieter words
            // between louder ones don't become "noise" and lift the bar above the voice).
            noise = when {
                rms < noise -> rms
                quietMs > 500 -> noise + (rms - noise) * 0.05
                else -> noise
            }
        }
        val pause = if (ambient >= NOISY_AMBIENT) NOISY_PAUSE_MS else PAUSE_MS
        return (heard && quietMs >= pause) || (!heard && elapsed >= NOTHING_SAID_MS) || elapsed >= MAX_MS
    }

    /** 0..1 for the listening animation. */
    fun level(rms: Double): Float = (rms / (speechThreshold(maxOf(noise, 0.0)) * 3)).toFloat().coerceIn(0f, 1f)
}

/**
 * Records one utterance for Gemini and stops by itself when you stop talking (see [SpeechEnd]) or on [stop].
 * The audio is always returned; Gemini decides whether something was said. Needs RECORD_AUDIO.
 */
@SuppressLint("MissingPermission") // checked by the caller
suspend fun recordUtterance(onLevel: (Float) -> Unit, stop: () -> Boolean, auto: () -> Boolean = { true }): Recording = withContext(Dispatchers.IO) {
    val chunk = RATE * CHUNK_MS / 1000
    val minBuffer = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    // MIC (with the phone's gain control) is much louder than VOICE_RECOGNITION on many phones.
    val recorder = AudioRecord(
        MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        maxOf(minBuffer, chunk * 4),
    )
    val pcm = ByteArrayOutputStream()
    val samples = ShortArray(chunk)
    val bytes = ByteBuffer.allocate(chunk * 2).order(ByteOrder.LITTLE_ENDIAN)
    val end = SpeechEnd()
    var peak = 0.0
    recorder.startRecording()
    try {
        while (currentCoroutineContext().isActive && !stop()) {
            val n = recorder.read(samples, 0, chunk)
            if (n <= 0) continue
            bytes.clear()
            var sum = 0.0
            for (i in 0 until n) {
                bytes.putShort(samples[i])
                sum += samples[i].toDouble() * samples[i]
            }
            pcm.write(bytes.array(), 0, n * 2)
            val rms = sqrt(sum / n)
            peak = maxOf(peak, rms)
            val done = end.feed(rms)
            onLevel(end.level(rms))
            // [auto] off (tapped "keep listening"): only the button or the 60 s limit ends it.
            if (done && (auto() || end.elapsed >= MAX_MS)) break
        }
    } finally {
        recorder.stop()
        recorder.release()
    }
    Recording(wav(pcm.toByteArray()), peak, end.heard)
}

/** 44-byte RIFF header + PCM. */
fun wav(pcm: ByteArray, rate: Int = RATE): ByteArray = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN).apply {
    put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVE".toByteArray())
    put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
    put("data".toByteArray()); putInt(pcm.size); put(pcm)
}.array()
