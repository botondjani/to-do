package io.github.botondjani.todo.capture

import io.github.botondjani.todo.ai.SettingChange
import io.github.botondjani.todo.notify.NotifySettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime

class VoiceActionsTest {
    private val s = NotifySettings()

    @Test fun turnOffAndOn() {
        val off = applySetting(s, SettingChange("evening", on = false))
        assertFalse(off.eveningOn)
        assertEquals("ki", settingSummary(off, "evening"))
        val later = applySetting(off, SettingChange("evening", time = LocalTime.of(21, 0))) // a new time turns it back on
        assertTrue(later.eveningOn)
        assertEquals(LocalTime.of(21, 0), later.eveningTime)
    }

    @Test fun mute() {
        val until = LocalDateTime.of(2026, 12, 1, 18, 0)
        assertEquals(until, applySetting(s, SettingChange("mute", until = until)).muteUntil)
        assertEquals(LocalDateTime.MAX, applySetting(s, SettingChange("mute")).muteUntil)
        assertNull(applySetting(s.copy(muteUntil = until), SettingChange("mute", on = false)).muteUntil)
    }

    @Test fun reviewDayAndQuietHours() {
        val r = applySetting(s, SettingChange("review", day = 5))
        assertEquals(DayOfWeek.FRIDAY, r.reviewDay)
        assertEquals("péntek 18:00", settingSummary(r, "review"))
        val w = applySetting(s, SettingChange("work", time = LocalTime.of(8, 0), end = LocalTime.of(16, 0)))
        assertTrue(w.work.on)
        assertEquals("8:00–16:00", settingSummary(w, "work"))
    }
}
