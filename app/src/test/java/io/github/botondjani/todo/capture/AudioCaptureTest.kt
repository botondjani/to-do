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

class SpeechEndTest {
    private fun run(levels: List<Double>): Int {
        val end = SpeechEnd()
        levels.forEachIndexed { i, rms -> if (end.feed(rms)) return i + 1 }
        return -1
    }

    @Test fun stopsAfterAPause() {
        val audio = List(3) { 50.0 } + List(20) { 2000.0 } + List(20) { 60.0 }
        assertEquals(3 + 20 + 12, run(audio)) // 1.2 s of quiet
    }

    @Test fun stopsEvenWhenGainControlLiftsTheBackground() {
        // Quiet room, loud speech, then the phone's gain lifts the background to 600 – far above the first noise floor.
        val audio = List(3) { 40.0 } + List(20) { 3000.0 } + List(40) { 600.0 }
        val stoppedAt = run(audio)
        assertEquals(true, stoppedAt in 24..40)
    }

    @Test fun shortBreathsDoNotStopIt() {
        val audio = List(3) { 50.0 } + List(10) { 2000.0 } + List(6) { 60.0 } + List(10) { 2000.0 } + List(20) { 60.0 }
        assertEquals(3 + 10 + 6 + 10 + 12, run(audio))
    }

    @Test fun givesUpWhenNothingIsSaid() = assertEquals(80, run(List(100) { 50.0 }))
}
