package io.github.botondjani.todo.capture

import io.github.botondjani.todo.data.itemFromShared
import java.time.LocalDate
import io.github.botondjani.todo.data.Goal
import io.github.botondjani.todo.data.Habit
import io.github.botondjani.todo.data.KnowledgeDoc
import io.github.botondjani.todo.data.Place
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.ai.callGeminiImage
import io.github.botondjani.todo.data.Step
import io.github.botondjani.todo.data.startRepeat
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.botondjani.todo.App
import io.github.botondjani.todo.MainActivity
import io.github.botondjani.todo.R
import io.github.botondjani.todo.ai.VoiceAnswer
import io.github.botondjani.todo.ai.VoiceData
import io.github.botondjani.todo.ai.applyResult
import io.github.botondjani.todo.ai.audioPrompt
import io.github.botondjani.todo.ai.callGeminiAudio
import io.github.botondjani.todo.ai.callGeminiVoiceText
import io.github.botondjani.todo.ai.geminiErrorText
import io.github.botondjani.todo.ai.transcribe
import io.github.botondjani.todo.data.ChecklistItem
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemType
import io.github.botondjani.todo.data.relevantPassages
import io.github.botondjani.todo.notify.Reminders
import io.github.botondjani.todo.notify.withReminder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Voice work that must not die with the capture screen: it runs in the app's scope.
 * If the screen is gone when it finishes, the result comes as a notification (with undo).
 */
object Voice {
    /** The capture screen is showing (it shows the result itself). */
    @Volatile var screenOpen = false

    /** The last result, for the notification's undo. */
    @Volatile private var last: CaptureState.Saved? = null

    /** High importance: the result pops up from the top like a message (the old "voice" channel was too quiet). */
    private const val CHANNEL = "voice_result"
    private const val NOTIFICATION_ID = -3
    const val ACTION_UNDO = "io.github.botondjani.todo.VOICE_UNDO"

    fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.deleteNotificationChannel("voice")
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Hangrögzítés eredménye", NotificationManager.IMPORTANCE_HIGH))
    }

    /** What every request needs to know. */
    private class Request(
        val knowledge: String,
        val names: List<String>,
        val categories: List<Category>,
        val places: List<Place>,
        val docs: List<KnowledgeDoc>,
        val base: VoiceData,
        val now: LocalDateTime,
        val model: String,
    )

    /**
     * Understands a recording with Gemini and saves the result: Saved, Failed, or Asking (it needs one more answer).
     * [history]: the earlier recording and the question, when this one answers it.
     */
    suspend fun understand(app: App, key: String, wav: ByteArray, history: String? = null, kind: String? = null): CaptureState = process(app, kind, wav) { c ->
        // Hungarian names and words the speech model should listen for.
        val vocabulary = c.names + c.categories.map { it.name } + c.places.map { it.name } + c.docs.flatMap { knowledgeNames(it.text) }
        // First the speech model (more accurate), then the general model makes sense of the text.
        // Without the speech model (not available for the key): the general model hears the recording itself.
        val heard = runCatching { transcribe(key, wav, vocabulary) }.getOrNull()
        when {
            heard == null -> callGeminiAudio(key, c.model, wav, audioPrompt(c.categories, c.now, c.knowledge, c.base, history = history, kind = kind))
            heard.isBlank() -> VoiceAnswer("", emptyList(), null)
            // Only the document passages that match what was said go along, never whole documents.
            else -> callGeminiVoiceText(
                key, c.model,
                audioPrompt(c.categories, c.now, c.knowledge, c.base.withPassages(relevantPassages(c.docs, history.orEmpty() + " " + heard)), heard, history, kind = kind),
            )
        }
    }

    /** Text shared from another app (a message, a link, a Maps place): what to do with it. */
    suspend fun understandText(app: App, key: String, text: String): CaptureState = process(app, null) { c ->
        callGeminiVoiceText(key, c.model, audioPrompt(c.categories, c.now, c.knowledge, c.base, heard = text, shared = true))
    }

    /** Without Gemini: a Maps link becomes the location, the rest the title (as in [itemFromShared]). */
    suspend fun saveShared(app: App, text: String): CaptureState.Saved = save(app, listOf(itemFromShared(text).copy(aiPending = true)))

    /** A photo of a note, poster or letter: what's on it becomes todos, deadlines, appointments. */
    suspend fun understandPhoto(app: App, key: String, jpeg: ByteArray, kind: String? = null): CaptureState = process(app, kind) { c ->
        callGeminiImage(key, c.model, jpeg, audioPrompt(c.categories, c.now, c.knowledge, c.base, photo = true, kind = kind))
    }

    /**
     * What the offline rules made of it, saved as what the screen asks for ([kind]): a habit on Szokások,
     * a goal on Célok, a morning item on the Reggeli lista, an idea on Ötletek; otherwise a todo ([armed] adds its reminder).
     */
    suspend fun saveParsed(app: App, parsed: Parsed, kind: String?, armed: (Item) -> Item): CaptureState.Saved {
        val dao = app.db.dao()
        return when {
            kind == "habit" -> {
                val habit = Habit(title = parsed.title, categoryId = parsed.categoryId)
                val id = dao.insert(habit)
                save(app, emptyList(), changes = listOf(Change(habit.title, "Új szokás") { dao.delete(habit.copy(id = id)) }))
            }
            kind == "goal" -> {
                val goal = Goal(title = parsed.title, targetDate = parsed.date)
                val id = dao.insertGoal(goal)
                save(app, emptyList(), changes = listOf(Change(goal.title, "Új cél") { dao.delete(goal.copy(id = id)) }))
            }
            kind == "checklist" || parsed.morningList -> save(
                app, emptyList(),
                listOf(ChecklistItem(title = parsed.title, daily = parsed.morningList, date = if (parsed.morningList) null else parsed.date ?: LocalDate.now().plusDays(1))),
            )
            kind == "idea" -> save(app, listOf(parsed.toItem().copy(type = ItemType.IDEA, deadlineDate = null, deadlineTime = null, scheduledAt = null)))
            else -> save(app, listOf(armed(parsed.toItem())))
        }
    }

    /** [wav]: the recording, kept with the new todos if asked ("ezt mentsd el"). */
    private suspend fun process(app: App, kind: String?, wav: ByteArray? = null, ask: (Request) -> VoiceAnswer): CaptureState {
        val dao = app.db.dao()
        val knowledge = app.settings.knowledge.first()
        val docs = dao.docs().first()
        val c = Request(
            knowledge = knowledge,
            names = knowledgeNames(knowledge),
            categories = dao.categories().first(),
            places = dao.places().first(),
            docs = docs,
            base = VoiceData(
                dao.openTodosNow() + dao.ideas().first(), dao.habits().first(), dao.checklistItems().first(),
                app.settings.current(), docs.map { it.title },
                doneToday = dao.doneSinceNow(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant()),
                steps = dao.steps().first().groupBy { it.itemId },
                checklistTicked = dao.checklistTicks().first().filter { it.date == LocalDate.now() }.map { it.itemId }.toSet(),
            ),
            now = LocalDateTime.now(),
            model = app.settings.geminiModel.first(),
        )
        val answer = runCatching { withContext(Dispatchers.IO) { ask(c) } }.getOrElse { return CaptureState.Failed(geminiErrorText(it)) }
        val names = c.names
        val categories = c.categories
        val now = c.now
        // Not clear which one was meant: ask back, do nothing yet.
        if (answer.question != null) {
            return CaptureState.Asking(answer.question, "Ezt mondtam: \"${answer.transcript}\"\nTe visszakérdeztél: \"${answer.question}\"")
        }

        // A "new" todo that is really an open one being changed becomes an edit (no duplicate).
        val said = asEdits(answer.items, answer.transcript, c.base.items)
        val zone = ZoneId.systemDefault()
        /** A repeating one starts its series (its first occurrence reminds); others get the usual heads-up. */
        fun withReminder(item: Item) = if (item.repeatDays != 0) {
            item.startRepeat(item.repeatDays, item.repeatUntil, item.repeatTime, LocalDateTime.now(), zone)
        } else {
            item.withReminder(null, Instant.now(), zone)
        }
        val newOnes = said.filter { (it.kind == "todo" || it.kind == "idea") && !it.result.title.isNullOrBlank() }
        val audio = wav?.takeIf { answer.keepAudio }?.let { bytes ->
            java.io.File(app.filesDir, "audio/${System.currentTimeMillis()}.wav").apply { parentFile?.mkdirs(); writeBytes(bytes) }.path
        }
        val todos = newOnes.map { ai ->
            val base = applyResult(
                Item(
                    type = if (ai.kind == "idea") ItemType.IDEA else ItemType.TODO,
                    title = tidyTitle(ai.result.title!!, names),
                    rawText = answer.transcript,
                    note = ai.note.orEmpty(),
                    location = ai.location,
                ),
                ai.result, categories,
            )
            if (ai.repeatDays != 0 && base.type == ItemType.TODO) {
                // An asked-for standing task: a series, reminding each day at the asked time.
                withReminder(base.copy(repeatDays = ai.repeatDays, repeatUntil = ai.repeatUntil, repeatTime = ai.remindAt?.toLocalTime() ?: base.scheduledAt?.toLocalTime()))
            } else {
                val item = withReminder(base)
                // An explicitly asked reminder ("reggel szólj") wins over the deadline heads-up.
                ai.remindAt?.atZone(zone)?.toInstant()?.takeIf { it > Instant.now() }?.let { item.copy(remindAt = it) } ?: item
            }
        }.map { it.copy(audioFile = audio) }
        val checks = said.filter { it.kind == "checklist" && !it.result.title.isNullOrBlank() }.map {
            val daily = it.repeatDays != 0 // "minden reggel": every morning (until a day, if said)
            ChecklistItem(
                title = tidyTitle(it.result.title!!, names),
                daily = daily,
                date = if (daily) null else it.result.deadlineDate ?: now.toLocalDate().plusDays(1),
                until = it.repeatUntil.takeIf { daily },
            )
        }
        val changes = applyChanges(app, answer.copy(items = said), c.base, categories, names)
        return when {
            todos.isNotEmpty() || checks.isNotEmpty() || changes.any { it.label != NOT_FOUND } || answer.reply != null ->
                save(app, todos, checks, changes, answer.reply, newOnes.map { it.steps })
            said.any { it.kind in CHANGE_KINDS } -> CaptureState.Failed("Nem találtam meg, melyikről van szó. Mondd a címét is.")
            answer.transcript.isBlank() -> CaptureState.Failed("Nem hallottam semmit. Beszélj közelebb a telefonhoz, vagy nyomd a „Kész”-t, ha végeztél.")
            else -> saveParsed(app, parse(answer.transcript, categories, now, c.places, names), kind) { withReminder(it.copy(rawText = answer.transcript)) }
        }
    }

    /** Saves at once (the quick card can still edit or discard). [items] already carry their reminders. */
    suspend fun save(
        app: App,
        items: List<Item>,
        checklist: List<ChecklistItem> = emptyList(),
        changes: List<Change> = emptyList(),
        reply: String? = null,
        /** Steps for [items], by position. */
        steps: List<List<String>> = emptyList(),
    ): CaptureState.Saved {
        val dao = app.db.dao()
        val saved = items.mapIndexed { i, item ->
            item.copy(id = dao.insert(item)).also { s -> steps.getOrNull(i).orEmpty().forEach { dao.insert(Step(itemId = s.id, title = it)) } }
        }
        val checks = checklist.map { it.copy(id = dao.insertChecklist(it)) }
        return CaptureState.Saved(saved, checks, changes, reply).also { last = it }
    }

    /** Takes back everything a recording did. */
    suspend fun discard(app: App, saved: CaptureState.Saved) {
        saved.items.forEach { app.deleteItem(it) }
        saved.checklist.forEach { app.db.dao().delete(it) }
        saved.changes.forEach { it.undo() }
        if (last === saved) last = null
    }

    /** Runs [work] in the app's scope; tells by notification if the screen was closed meanwhile. */
    fun run(app: App, work: suspend () -> CaptureState, onResult: (CaptureState) -> Unit) = app.scope.launch {
        val result = work()
        if (screenOpen) onResult(result) else notify(app, result)
    }

    private fun notify(app: App, result: CaptureState) {
        if (!Reminders.canNotify(app)) return
        val (title, text) = when (result) {
            is CaptureState.Saved -> summary(result)
            is CaptureState.Failed -> "Nem sikerült feldolgozni" to result.message
            is CaptureState.Asking -> "Visszakérdeztem" to "${result.question} Nyisd meg a hangrögzítést, és mondd újra pontosabban."
            else -> return
        }
        // Straight to what was saved or changed, when it's one todo; otherwise the app.
        val target = (result as? CaptureState.Saved)?.let { s -> (s.items + s.changes.mapNotNull { it.edited }).singleOrNull()?.id }
        val intent = target?.let { Reminders.openItemIntent(app, it) } ?: Intent(app, MainActivity::class.java)
        val open = PendingIntent.getActivity(app, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val builder = Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setContentIntent(open)
        if (result is CaptureState.Saved && (result.items.isNotEmpty() || result.checklist.isNotEmpty() || result.changes.isNotEmpty())) {
            val undo = PendingIntent.getBroadcast(app, 0, Intent(app, VoiceUndoReceiver::class.java).setAction(ACTION_UNDO), PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(Notification.Action.Builder(null, "Visszavonás", undo).build())
        }
        app.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, builder.build())
    }

    /** Title and lines for a result: what was saved or changed, or the answer. */
    fun summary(saved: CaptureState.Saved): Pair<String, String> {
        val lines = saved.items.map { (if (it.type == ItemType.IDEA) "Ötlet: " else "") + it.title } +
            saved.checklist.map { "Reggeli lista: ${it.title}" } +
            saved.changes.map { "${it.label}: ${it.title}" }
        val title = saved.reply ?: if (lines.size == 1) "Mentve" else "Mentve: ${lines.size} dolog"
        return title to lines.joinToString("\n").ifEmpty { saved.reply.orEmpty() }
    }

    fun undoLast(app: App) {
        val saved = last ?: return
        app.scope.launch { discard(app, saved) }
        app.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }
}

/** "Visszavonás" on the result notification. */
class VoiceUndoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Voice.ACTION_UNDO) Voice.undoLast(context.applicationContext as App)
    }
}
