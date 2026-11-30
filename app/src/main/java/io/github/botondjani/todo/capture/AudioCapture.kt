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

/** Voice activity thresholds on 100 ms chunks of 16-bit samples. */
private const val LOUD_RMS = 700.0
private const val PAUSE_MS = 1_500
private const val NOTHING_SAID_MS = 7_000
private const val MAX_MS = 30_000

/**
 * Records one utterance for Gemini: stops after a pause following speech, on [stop], or after 30 s.
 * Returns a 16 kHz mono WAV, or null if nothing was said. Needs RECORD_AUDIO.
 */
@SuppressLint("MissingPermission") // checked by the caller
suspend fun recordUtterance(onLevel: (Float) -> Unit, stop: () -> Boolean): ByteArray? = withContext(Dispatchers.IO) {
    val chunk = RATE * CHUNK_MS / 1000
    val minBuffer = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    val recorder = AudioRecord(
        MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        maxOf(minBuffer, chunk * 4),
    )
    val pcm = ByteArrayOutputStream()
    val samples = ShortArray(chunk)
    val bytes = ByteBuffer.allocate(chunk * 2).order(ByteOrder.LITTLE_ENDIAN)
    var heard = false
    var quietMs = 0
    var elapsed = 0
    recorder.startRecording()
    try {
        while (currentCoroutineContext().isActive && !stop() && elapsed < MAX_MS) {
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
            onLevel((rms / (LOUD_RMS * 4)).toFloat().coerceIn(0f, 1f))
            elapsed += CHUNK_MS
            if (rms > LOUD_RMS) {
                heard = true
                quietMs = 0
            } else {
                quietMs += CHUNK_MS
            }
            if (heard && quietMs >= PAUSE_MS) break
            if (!heard && elapsed >= NOTHING_SAID_MS) break
        }
    } finally {
        recorder.stop()
        recorder.release()
    }
    if (heard || stop()) wav(pcm.toByteArray()) else null
}

/** 44-byte RIFF header + PCM. */
fun wav(pcm: ByteArray, rate: Int = RATE): ByteArray = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN).apply {
    put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVE".toByteArray())
    put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
    put("data".toByteArray()); putInt(pcm.size); put(pcm)
}.array()
