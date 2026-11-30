package io.github.botondjani.todo.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioCaptureTest {
    @Test fun thresholdFollowsTheRoom() {
        assertEquals(120.0, speechThreshold(10.0), 0.0) // quiet room / quiet mic: low floor
        assertEquals(500.0, speechThreshold(200.0), 0.0) // noisy: 2.5× the noise
    }

    @Test fun wavHeader() {
        val wav = wav(ByteArray(320))
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals(44 + 320, wav.size)
    }
}
