package io.github.botondjani.todo.ai

import io.github.botondjani.todo.data.AiUsage
import io.github.botondjani.todo.ui.usageText
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UsageTest {
    @Test
    fun tokensPricedByModel() {
        val body = """{"usageMetadata":{"promptTokenCount":4000,"candidatesTokenCount":200,"thoughtsTokenCount":100}}"""
        assertEquals((4000 * 0.30 + 300 * 2.50) / 1e6, callCost("gemini-3.5-flash-lite", body), 1e-12)
        assertEquals((4000 * 0.10 + 300 * 0.40) / 1e6, callCost("gemini-2.5-flash-lite", body), 1e-12)
        assertEquals(callCost("gemini-3.5-flash-lite", body), callCost("valami-uj-modell", body), 1e-12)
        assertEquals(0.0, callCost("gemini-3.5-flash-lite", """{"candidates":[]}"""), 0.0)
    }

    @Test
    fun transcriptionByAudioLength() {
        assertEquals(0.005, transcribeCost(44 + 32_000 * 60), 1e-12) // one minute
        assertEquals(0.0, transcribeCost(10), 0.0)
    }

    @Test
    fun settingsLine() {
        assertEquals("42 hívás · kb. 0,15 $ (≈ 53 Ft). Fizetős áron, ingyenes kulccsal 0 Ft.", usageText(AiUsage(42, 0.15)))
    }
}
