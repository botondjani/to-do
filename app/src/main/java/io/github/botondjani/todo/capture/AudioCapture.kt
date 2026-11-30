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
private const val PAUSE_MS = 1_500
private const val NOTHING_SAID_MS = 8_000
private const val MAX_MS = 30_000

/** Below this peak the microphone gives no real sound at all (muted, taken by another app). */
const val DEAD_MIC_RMS = 40.0

class Recording(val wav: ByteArray, val peakRms: Double)

/** Speech = clearly above the room's noise, measured in the first 300 ms. Mics differ a lot in level. */
fun speechThreshold(noiseRms: Double) = maxOf(noiseRms * 2.5, 120.0)

/**
 * Records one utterance for Gemini: stops after a pause following speech, on [stop], or after 8 s without
 * anything clearly louder than the background (30 s at most). The audio is always returned; Gemini decides
 * whether something was said. Needs RECORD_AUDIO.
 */
@SuppressLint("MissingPermission") // checked by the caller
suspend fun recordUtterance(onLevel: (Float) -> Unit, stop: () -> Boolean): Recording = withContext(Dispatchers.IO) {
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
    var noise = 0.0
    var heard = false
    var quietMs = 0
    var elapsed = 0
    var peak = 0.0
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
            peak = maxOf(peak, rms)
            elapsed += CHUNK_MS
            if (elapsed <= 300) {
                noise += rms / 3
                onLevel(0f)
                continue
            }
            val threshold = speechThreshold(noise)
            onLevel((rms / (threshold * 3)).toFloat().coerceIn(0f, 1f))
            if (rms > threshold) {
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
    Recording(wav(pcm.toByteArray()), peak)
}

/** 44-byte RIFF header + PCM. */
fun wav(pcm: ByteArray, rate: Int = RATE): ByteArray = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN).apply {
    put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVE".toByteArray())
    put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
    put("data".toByteArray()); putInt(pcm.size); put(pcm)
}.array()
