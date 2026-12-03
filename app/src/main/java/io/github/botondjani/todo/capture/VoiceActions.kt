package io.github.botondjani.todo.capture

import io.github.botondjani.todo.data.ChecklistTick
import io.github.botondjani.todo.ui.dateLabel
import io.github.botondjani.todo.data.paused
import io.github.botondjani.todo.data.Goal
import io.github.botondjani.todo.data.Step
import io.github.botondjani.todo.data.ItemType
import io.github.botondjani.todo.data.startRepeat
import io.github.botondjani.todo.data.reopen
import io.github.botondjani.todo.data.complete
import io.github.botondjani.todo.App
import io.github.botondjani.todo.ai.AiItem
import io.github.botondjani.todo.ai.SettingChange
import io.github.botondjani.todo.ai.VoiceAnswer
import io.github.botondjani.todo.ai.VoiceData
import io.github.botondjani.todo.ai.applyEdit
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Frequency
import io.github.botondjani.todo.data.Habit
import io.github.botondjani.todo.data.stems
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemStatus
import io.github.botondjani.todo.notify.NotifySettings
import io.github.botondjani.todo.notify.QuietHours
import io.github.botondjani.todo.notify.withReminder
import io.github.botondjani.todo.ui.timeLabel
import java.time.DayOfWeek
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Something voice did to existing data: shown on the quick card, undone when the card is swiped away. */
class Change(val title: String, val label: String, val edited: Item? = null, val undo: suspend () -> Unit)

/** Label of a [Change] that found nothing: shown next to what did happen, so a missed tick is not silent. */
const val NOT_FOUND = "Nem találtam"

/** What itemChanges handles; steps and pauses have their own. */
private val ITEM_KINDS = setOf("edit", "done", "delete", "habit_done", "checklist_delete", "checklist_done")
val CHANGE_KINDS = ITEM_KINDS + setOf("step_done", "pause", "resume")

/** Applies what was said about existing data, settings and "Tudás", at once. Ids Gemini made up are skipped. */
suspend fun applyChanges(app: App, answer: VoiceAnswer, data: VoiceData, categories: List<Category>, names: List<String>): List<Change> =
    itemChanges(app, answer.items, data, categories, names) + habitChanges(app, answer.items, data, categories, names) + goalChanges(app, answer.items, names) +
        stepChanges(app, answer.items, data) + pauseChanges(app, answer.items, data) +
        settingChanges(app, answer.settings) + knowledgeChanges(app, answer.items)

/** By id, checked against the title Gemini read off the list; by title alone when the id is missing or points elsewhere. */
fun <T> resolveTarget(ai: AiItem, candidates: List<T>, id: (T) -> Long, title: (T) -> String): T? {
    val byId = candidates.firstOrNull { id(it) == ai.targetId }
    val wanted = ai.targetTitle?.let(::stems).orEmpty()
    if (wanted.isEmpty()) return byId
    fun score(t: T) = (stems(title(t)) intersect wanted).size.toDouble() / wanted.size
    if (byId != null && score(byId) > 0) return byId
    return candidates.maxByOrNull(::score)?.takeIf { score(it) >= 0.5 } ?: byId
}

/** "A tejet megvettem": that step of its todo is ticked. */
private suspend fun stepChanges(app: App, said: List<AiItem>, data: VoiceData): List<Change> {
    val dao = app.db.dao()
    return said.filter { it.kind == "step_done" }.mapNotNull { ai ->
        val wanted = stems(ai.result.title ?: return@mapNotNull null)
        val todo = data.items.firstOrNull { it.id == ai.targetId }
        // In the named todo, or in any todo whose step matches best.
        val candidates = (todo?.let { data.steps[it.id] } ?: data.steps.values.flatten()).filter { !it.done }
        val step = candidates.maxByOrNull { (stems(it.title) intersect wanted).size }?.takeIf { (stems(it.title) intersect wanted).isNotEmpty() }
            ?: return@mapNotNull null
        dao.upsert(step.copy(done = true))
        val owner = data.items.firstOrNull { it.id == step.itemId }?.title.orEmpty()
        Change(step.title, "Lépés kész · $owner") { dao.upsert(step) }
    }
}

/** Repeating todos on hold for a holiday, or back on. */
private suspend fun pauseChanges(app: App, said: List<AiItem>, data: VoiceData): List<Change> {
    val dao = app.db.dao()
    val now = LocalDateTime.now()
    val zone = ZoneId.systemDefault()
    return said.filter { it.kind == "pause" || it.kind == "resume" }.flatMap { ai ->
        val until = if (ai.kind == "pause") ai.result.deadlineDate ?: return@flatMap emptyList() else null
        val repeating = data.items.filter { it.repeatDays != 0 }
        val targets = if (ai.targetId == null && ai.targetTitle == null) repeating else listOfNotNull(resolveTarget(ai, repeating, { it.id }, { it.title }))
        targets.map { before ->
            dao.upsert(before.paused(until, now, zone))
            Change(before.title, if (until != null) "Szünetel ${dateLabel(until, now.toLocalDate()).removeSuffix(".")}-ig" else "Folytatódik") { dao.upsert(before) }
        }
    }
}

/** A big goal ("cél: félmaraton tavaszig"). */
private suspend fun goalChanges(app: App, said: List<AiItem>, names: List<String>): List<Change> {
    val dao = app.db.dao()
    return said.filter { it.kind == "goal" }.mapNotNull { ai ->
        val title = ai.result.title?.let { tidyTitle(it, names) } ?: return@mapNotNull null
        val goal = Goal(title = title, targetDate = ai.result.deadlineDate)
        val id = dao.insertGoal(goal)
        Change(title, "Új cél") { dao.delete(goal.copy(id = id)) }
    }
}

/** A new habit, or a todo turned into one (the todo goes; undo brings it back). */
private suspend fun habitChanges(app: App, said: List<AiItem>, data: VoiceData, categories: List<Category>, names: List<String>): List<Change> {
    val dao = app.db.dao()
    return said.filter { it.kind == "habit" }.mapNotNull { ai ->
        val from = if (ai.targetId != null || ai.targetTitle != null) resolveTarget(ai, data.items, { it.id }, { it.title }) else null
        val title = ai.result.title?.let { tidyTitle(it, names) } ?: from?.title ?: return@mapNotNull null
        val habit = habitFrom(ai, title, categories.firstOrNull { it.name.equals(ai.result.category, ignoreCase = true) }?.id ?: from?.categoryId)
        val id = dao.insert(habit)
        from?.let { app.deleteItem(it) }
        Change(title, if (from != null) "Szokás lett belőle" else "Új szokás") {
            dao.delete(habit.copy(id = id))
            from?.let { dao.upsert(it.copy(calendarEventId = null)) }
        }
    }
}

fun habitFrom(ai: AiItem, title: String, categoryId: Long?): Habit {
    val spec = ai.habit
    val days = spec?.days.orEmpty().fold(0) { bits, day -> bits or (1 shl (day - 1)) }
    return Habit(
        title = title,
        categoryId = categoryId,
        frequency = when {
            spec?.frequency == "weekly" -> Frequency.WEEKLY
            spec?.frequency == "days" && days != 0 -> Frequency.DAYS
            else -> Frequency.DAILY
        },
        timesPerWeek = spec?.timesPerWeek?.coerceIn(1, 7) ?: 3,
        days = days,
    )
}

private suspend fun knowledgeChanges(app: App, said: List<AiItem>): List<Change> {
    val facts = said.filter { it.kind == "knowledge" }.mapNotNull { it.result.title?.trim()?.takeIf(String::isNotEmpty) }
    if (facts.isEmpty()) return emptyList()
    val before = app.settings.knowledge.first()
    app.settings.setKnowledge((listOf(before.trimEnd()) + facts).joinToString("\n").trim())
    return facts.map { Change(it, "Tudásba mentve") { app.settings.setKnowledge(before) } }
}

private suspend fun settingChanges(app: App, said: List<SettingChange>): List<Change> {
    if (said.isEmpty()) return emptyList()
    val before = app.settings.current()
    val after = said.fold(before, ::applySetting)
    // Keep the bookkeeping dates as they are now, in both directions.
    app.settings.update { after.copy(lastMorning = it.lastMorning, lastReview = it.lastReview, lastEvening = it.lastEvening) }
    return said.map { it.name }.distinct().map { name ->
        Change("${SETTING_TITLES.getValue(name)}: ${settingSummary(after, name)}", "Beállítás módosítva") {
            app.settings.update { before.copy(lastMorning = it.lastMorning, lastReview = it.lastReview, lastEvening = it.lastEvening) }
        }
    }
}

private val SETTING_TITLES = mapOf(
    "mute" to "Némítás", "night" to "Éjszakai csend", "work" to "Munkaidő csend",
    "evening" to "Esti emlékeztető", "review" to "Heti összegzés", "checklist" to "Reggeli lista",
)

/** Only what was said changes; a new time turns the thing on unless "on" says otherwise. */
fun applySetting(s: NotifySettings, c: SettingChange): NotifySettings {
    fun QuietHours.changed() = copy(on = c.on ?: (c.time != null || c.end != null || on), start = c.time ?: start, end = c.end ?: end)
    return when (c.name) {
        "mute" -> s.copy(muteUntil = if (c.on == false) null else c.until ?: LocalDateTime.MAX)
        "night" -> s.copy(night = s.night.changed())
        "work" -> s.copy(work = s.work.changed())
        "evening" -> s.copy(eveningOn = c.on ?: (c.time != null || s.eveningOn), eveningTime = c.time ?: s.eveningTime)
        "review" -> s.copy(
            reviewOn = c.on ?: (c.time != null || c.day != null || s.reviewOn),
            reviewDay = c.day?.let(DayOfWeek::of) ?: s.reviewDay,
            reviewTime = c.time ?: s.reviewTime,
        )
        "checklist" -> s.copy(checklistTime = c.time ?: s.checklistTime)
        else -> s
    }
}

fun settingSummary(s: NotifySettings, name: String): String {
    fun quiet(q: QuietHours) = if (q.on) "${timeLabel(q.start)}–${timeLabel(q.end)}" else "ki"
    return when (name) {
        "mute" -> when (val until = s.muteUntil) {
            null -> "ki"
            LocalDateTime.MAX -> "bekapcsolásig"
            else -> "${timeLabel(until.toLocalTime())}-ig"
        }
        "night" -> quiet(s.night)
        "work" -> quiet(s.work)
        "evening" -> if (s.eveningOn) timeLabel(s.eveningTime) else "ki"
        "review" -> if (s.reviewOn) "${DAY_NAMES[s.reviewDay.value - 1]} ${timeLabel(s.reviewTime)}" else "ki"
        else -> "${timeLabel(s.checklistTime)}-tól"
    }
}

private val DAY_NAMES = listOf("hétfő", "kedd", "szerda", "csütörtök", "péntek", "szombat", "vasárnap")

private suspend fun itemChanges(app: App, said: List<AiItem>, data: VoiceData, categories: List<Category>, names: List<String>): List<Change> = said.filter { it.kind in ITEM_KINDS }.distinctBy { it.kind to (it.targetId ?: it.targetTitle) }.map { ai ->
        itemChange(app, ai, data, categories, names) ?: Change(ai.targetTitle ?: ai.result.title ?: "?", NOT_FOUND) {}
    }

private suspend fun itemChange(app: App, ai: AiItem, data: VoiceData, categories: List<Category>, names: List<String>): Change? {
    val dao = app.db.dao()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    return run {
        when (ai.kind) {
            "habit_done" -> {
                val habit = resolveTarget(ai, data.habits, { it.id }, { it.title }) ?: return@run null
                val doneToday = dao.habitLogs().first().any { it.habitId == habit.id && it.date == today }
                if (doneToday) return@run Change(habit.title, "Ma már megvolt") {}
                dao.toggleHabit(habit.id, today)
                Change(habit.title, "Szokás kipipálva") { dao.toggleHabit(habit.id, today) }
            }
            "checklist_done" -> {
                val check = resolveTarget(ai, data.checklist, { it.id }, { it.title }) ?: return@run null
                val tick = ChecklistTick(check.id, today)
                if (check.id in data.checklistTicked) return@run Change(check.title, "Már megvolt") {}
                dao.tick(tick)
                Change(check.title, "Megvan (reggeli lista)") { dao.untick(tick) }
            }
            "checklist_delete" -> {
                val check = resolveTarget(ai, data.checklist, { it.id }, { it.title }) ?: return@run null
                dao.delete(check)
                Change(check.title, "Törölve a reggeli listáról") { dao.insert(check) }
            }
            else -> {
                val before = resolveTarget(ai, data.items, { it.id }, { it.title }) ?: return@run null
                when (ai.kind) {
                    "delete" -> {
                        app.deleteItem(before)
                        Change(before.title, "Törölve") { dao.upsert(before.copy(calendarEventId = null)) }
                    }
                    "done" -> {
                        dao.complete(before)
                        Change(before.title, "Kipipálva") { dao.reopen(before) }
                    }
                    else -> {
                        val applied = applyEdit(before, ai.result.copy(title = ai.result.title?.let { tidyTitle(it, names) }), categories).let { e ->
                            // A note is added to what's there; a location replaces it.
                            e.copy(
                                note = ai.note?.let { listOf(e.note, it).filter(String::isNotBlank).joinToString("\n") } ?: e.note,
                                location = ai.location ?: e.location,
                            )
                        }
                        val edited = if (ai.repeatDays != 0) {
                            applied.startRepeat(ai.repeatDays, ai.repeatUntil, ai.remindAt?.toLocalTime(), LocalDateTime.now(), zone)
                        } else {
                            applied.withReminder(before, Instant.now(), zone)
                        }
                        val after = ai.remindAt?.atZone(zone)?.toInstant()?.takeIf { it > Instant.now() }?.let { edited.copy(remindAt = it) } ?: edited
                        dao.upsert(after)
                        // "A bevásárláshoz írd fel a tojást": steps added to it.
                        val added = ai.steps.map { Step(id = dao.insert(Step(itemId = after.id, title = it)), itemId = after.id, title = it) }
                        // Said, found, but nothing to change: shown, not passed off as done.
                        val label = when {
                            added.isNotEmpty() -> "Lépés hozzáadva: ${added.joinToString(", ") { it.title }}"
                            applied == before && ai.remindAt == null && ai.repeatDays == 0 -> "Nem változott"
                            else -> "Módosítva"
                        }
                        Change(after.title, label, edited = after) {
                            added.forEach { dao.delete(it) }
                            dao.upsert(before)
                        }
                    }
                }
            }
        }
    }
}

/** Words that mean "change it", not "write down a new one". */
private val editVerbs = listOf(
    "tedd", "rakd", "helyezd", "vidd", "módosít", "változtas", "állítsd", "nevezd", "sorold", "told", "halaszd",
    "legyen", "kerüljön", "csináld", "adj",
)

/**
 * Gemini sometimes answers "todo" when an open one was meant ("a fogorvost tedd át holnapra"): such a todo becomes
 * an edit of the open one, always when the titles are the same, on a looser match when the recording sounds like a change.
 */
fun asEdits(said: List<AiItem>, transcript: String, items: List<Item>): List<AiItem> {
    val changing = transcript.lowercase().split(Regex("\\s+")).any { w -> editVerbs.any { w.startsWith(it) } }
    // "X megvan, és kell egy új Y": what the same recording already ticks, deletes or edits is not the new one.
    val taken = said.filter { it.kind in setOf("edit", "done", "delete") }.mapNotNull { resolveTarget(it, items, { i -> i.id }, { i -> i.title })?.id }.toSet()
    return said.map { ai ->
        val title = ai.result.title
        if (ai.kind != "todo" || ai.repeatDays != 0 || title == null) return@map ai
        val wanted = stems(title)
        if (wanted.isEmpty()) return@map ai
        val best = items.filter { it.type == ItemType.TODO && it.id !in taken }.maxByOrNull { (stems(it.title) intersect wanted).size } ?: return@map ai
        val have = stems(best.title)
        val overlap = (have intersect wanted).size.toDouble()
        val same = overlap == maxOf(have.size, wanted.size).toDouble()
        val close = overlap / wanted.size >= 0.5
        if (same || (changing && close)) {
            ai.copy(kind = "edit", targetId = best.id, targetTitle = best.title, result = ai.result.copy(title = null))
        } else {
            ai
        }
    }
}
