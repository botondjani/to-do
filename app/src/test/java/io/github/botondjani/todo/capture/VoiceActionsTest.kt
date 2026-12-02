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

    private val items = listOf(
        io.github.botondjani.todo.data.Item(id = 1, title = "Fogorvos"),
        io.github.botondjani.todo.data.Item(id = 2, title = "Óraterv kinyomtatása Panninak"),
    )
    private fun ai(kind: String, id: Long? = null, title: String? = null, habit: io.github.botondjani.todo.ai.HabitSpec? = null) =
        io.github.botondjani.todo.ai.AiItem(kind, io.github.botondjani.todo.ai.AiResult(null, null, null, null, null, null), null, id, title, habit)

    @Test fun targetByIdOrByTitle() {
        assertEquals(1L, resolveTarget(ai("delete", 1, "Fogorvos"), items, { it.id }, { it.title })?.id)
        assertEquals(2L, resolveTarget(ai("delete", 99, "óraterv kinyomtatása"), items, { it.id }, { it.title })?.id) // made-up id
        assertEquals(2L, resolveTarget(ai("delete", 1, "Óraterv Panninak"), items, { it.id }, { it.title })?.id) // id points elsewhere
        assertNull(resolveTarget(ai("delete", null, "Bevásárlás"), items, { it.id }, { it.title }))
    }

    @Test fun habitFrequency() {
        val weekly = habitFrom(ai("habit", habit = io.github.botondjani.todo.ai.HabitSpec("weekly", 3, emptyList())), "Futás", null)
        assertEquals(io.github.botondjani.todo.data.Frequency.WEEKLY, weekly.frequency)
        assertEquals(3, weekly.timesPerWeek)
        val days = habitFrom(ai("habit", habit = io.github.botondjani.todo.ai.HabitSpec("days", null, listOf(1, 3))), "Úszás", null)
        assertEquals(0b101, days.days)
        assertEquals(io.github.botondjani.todo.data.Frequency.DAILY, habitFrom(ai("habit"), "Olvasás", null).frequency)
    }

    private fun todo(title: String) = io.github.botondjani.todo.ai.AiItem("todo", io.github.botondjani.todo.ai.AiResult(title, null, null, null, null, null), null)

    /** "Change it" said as if it were new: becomes an edit of the open one, not a second copy. */
    @Test fun changeIsNotADuplicate() {
        val moved = asEdits(listOf(todo("Fogorvos")), "a fogorvost tedd át holnapra", items).single()
        assertEquals("edit", moved.kind)
        assertEquals(1L, moved.targetId)
        assertNull(moved.result.title) // not renamed
        // Same title even without a "change" word: still the open one.
        assertEquals("edit", asEdits(listOf(todo("Óraterv kinyomtatása Panninak")), "óraterv kinyomtatása panninak holnapig", items).single().kind)
        // Something new stays new.
        assertEquals("todo", asEdits(listOf(todo("Bevásárlás")), "holnap bevásárlás", items).single().kind)
        assertEquals("todo", asEdits(listOf(todo("Óraterv leadása")), "holnap le kell adni az óratervet", items).single().kind)
    }

    /** Two things at once: one ticked, one new. The new one is not taken for an edit of the ticked one. */
    @Test fun doneAndNewInOneRecording() {
        val said = listOf(ai("done", 2, "Óraterv kinyomtatása Panninak"), todo("Óraterv leadása Panninak"))
        val out = asEdits(said, "az óratervet kinyomtattam, pipáld ki, és legyen egy új teendő: óraterv leadása panninak", items)
        assertEquals(listOf("done", "todo"), out.map { it.kind })
        assertEquals("Óraterv leadása Panninak", out[1].result.title)
    }
}
