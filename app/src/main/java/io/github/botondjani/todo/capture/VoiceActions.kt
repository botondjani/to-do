package io.github.botondjani.todo.capture

import io.github.botondjani.todo.App
import io.github.botondjani.todo.ai.AiItem
import io.github.botondjani.todo.ai.VoiceData
import io.github.botondjani.todo.ai.applyEdit
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemStatus
import io.github.botondjani.todo.notify.withReminder
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Something voice did to existing data: shown on the quick card, undone when the card is swiped away. */
class Change(val title: String, val label: String, val edited: Item? = null, val undo: suspend () -> Unit)

val CHANGE_KINDS = setOf("edit", "done", "delete", "habit_done", "checklist_delete")

/** Applies what was said about existing data, at once. Ids Gemini made up are skipped. */
suspend fun applyChanges(app: App, said: List<AiItem>, data: VoiceData, categories: List<Category>, names: List<String>): List<Change> {
    val dao = app.db.dao()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    return said.filter { it.kind in CHANGE_KINDS }.distinctBy { it.kind to it.targetId }.mapNotNull { ai ->
        when (ai.kind) {
            "habit_done" -> {
                val habit = data.habits.firstOrNull { it.id == ai.targetId } ?: return@mapNotNull null
                val doneToday = dao.habitLogs().first().any { it.habitId == habit.id && it.date == today }
                if (doneToday) return@mapNotNull Change(habit.title, "Ma már megvolt") {}
                dao.toggleHabit(habit.id, today)
                Change(habit.title, "Szokás kipipálva") { dao.toggleHabit(habit.id, today) }
            }
            "checklist_delete" -> {
                val check = data.checklist.firstOrNull { it.id == ai.targetId } ?: return@mapNotNull null
                dao.delete(check)
                Change(check.title, "Törölve a reggeli listáról") { dao.insert(check) }
            }
            else -> {
                val before = data.items.firstOrNull { it.id == ai.targetId } ?: return@mapNotNull null
                when (ai.kind) {
                    "delete" -> {
                        app.deleteItem(before)
                        Change(before.title, "Törölve") { dao.upsert(before.copy(calendarEventId = null)) }
                    }
                    "done" -> {
                        dao.upsert(before.copy(status = ItemStatus.DONE, completedAt = Instant.now()))
                        Change(before.title, "Kipipálva") { dao.upsert(before) }
                    }
                    else -> {
                        val edited = applyEdit(before, ai.result.copy(title = ai.result.title?.let { tidyTitle(it, names) }), categories)
                            .withReminder(before, Instant.now(), zone)
                        val after = ai.remindAt?.atZone(zone)?.toInstant()?.takeIf { it > Instant.now() }?.let { edited.copy(remindAt = it) } ?: edited
                        dao.upsert(after)
                        Change(after.title, "Módosítva", edited = after) { dao.upsert(before) }
                    }
                }
            }
        }
    }
}
