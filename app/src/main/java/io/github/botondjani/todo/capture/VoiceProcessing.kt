package io.github.botondjani.todo.capture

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

    /** Understands [wav] with Gemini and saves the result; Saved or Failed. */
    suspend fun understand(app: App, key: String, wav: ByteArray): CaptureState {
        val dao = app.db.dao()
        val knowledge = app.settings.knowledge.first()
        val names = knowledgeNames(knowledge)
        val categories = dao.categories().first()
        val places = dao.places().first()
        val docs = dao.docs().first()
        val base = VoiceData(
            dao.openTodosNow() + dao.ideas().first(), dao.habits().first(), dao.checklistItems().first(),
            app.settings.current(), docs.map { it.title },
        )
        val now = LocalDateTime.now()
        val model = app.settings.geminiModel.first()
        // Hungarian names and words the speech model should listen for.
        val vocabulary = names + categories.map { it.name } + places.map { it.name } + docs.flatMap { knowledgeNames(it.text) }
        val answer = runCatching {
            withContext(Dispatchers.IO) {
                // First the speech model (more accurate), then the general model makes sense of the text.
                // Without the speech model (not available for the key): the general model hears the recording itself.
                val heard = runCatching { transcribe(key, wav, vocabulary) }.getOrNull()
                when {
                    heard == null -> callGeminiAudio(key, model, wav, audioPrompt(categories, now, knowledge, base))
                    heard.isBlank() -> VoiceAnswer("", emptyList(), null)
                    // Only the document passages that match what was said go along, never whole documents.
                    else -> callGeminiVoiceText(key, model, audioPrompt(categories, now, knowledge, base.withPassages(relevantPassages(docs, heard)), heard))
                }
            }
        }.getOrElse { return CaptureState.Failed(geminiErrorText(it)) }

        // A "new" todo that is really an open one being changed becomes an edit (no duplicate).
        val said = asEdits(answer.items, answer.transcript, base.items)
        val zone = ZoneId.systemDefault()
        /** A repeating one starts its series (its first occurrence reminds); others get the usual heads-up. */
        fun withReminder(item: Item) = if (item.repeatDays != 0) {
            item.startRepeat(item.repeatDays, item.repeatUntil, item.repeatTime, LocalDateTime.now(), zone)
        } else {
            item.withReminder(null, Instant.now(), zone)
        }
        val todos = said.filter { (it.kind == "todo" || it.kind == "idea") && !it.result.title.isNullOrBlank() }.map { ai ->
            val base = applyResult(Item(type = if (ai.kind == "idea") ItemType.IDEA else ItemType.TODO, title = tidyTitle(ai.result.title!!, names), rawText = answer.transcript), ai.result, categories)
            if (ai.repeatDays != 0 && base.type == ItemType.TODO) {
                // "Minden reggel emlékeztess…": a series, reminding each day at the asked time.
                withReminder(base.copy(repeatDays = ai.repeatDays, repeatUntil = ai.repeatUntil, repeatTime = ai.remindAt?.toLocalTime() ?: base.scheduledAt?.toLocalTime()))
            } else {
                val item = withReminder(base)
                // An explicitly asked reminder ("reggel szólj") wins over the deadline heads-up.
                ai.remindAt?.atZone(zone)?.toInstant()?.takeIf { it > Instant.now() }?.let { item.copy(remindAt = it) } ?: item
            }
        }
        val checks = said.filter { it.kind == "checklist" && !it.result.title.isNullOrBlank() }.map {
            val daily = it.repeatDays != 0 // "minden reggel": every morning (until a day, if said)
            ChecklistItem(
                title = tidyTitle(it.result.title!!, names),
                daily = daily,
                date = if (daily) null else it.result.deadlineDate ?: now.toLocalDate().plusDays(1),
                until = it.repeatUntil.takeIf { daily },
            )
        }
        val changes = applyChanges(app, answer.copy(items = said), base, categories, names)
        return when {
            todos.isNotEmpty() || checks.isNotEmpty() || changes.isNotEmpty() || answer.reply != null -> save(app, todos, checks, changes, answer.reply)
            said.any { it.kind in CHANGE_KINDS } -> CaptureState.Failed("Nem találtam meg, melyikről van szó. Mondd a címét is.")
            answer.transcript.isBlank() -> CaptureState.Failed("Nem hallottam semmit. Beszélj közelebb a telefonhoz, vagy nyomd a „Kész”-t, ha végeztél.")
            else -> parse(answer.transcript, categories, now, places, names).let { parsed ->
                if (parsed.morningList) {
                    save(app, emptyList(), listOf(ChecklistItem(title = parsed.title, daily = true)))
                } else {
                    save(app, listOf(withReminder(parsed.toItem().copy(rawText = answer.transcript))))
                }
            }
        }
    }

    /** Saves at once (the quick card can still edit or discard). [items] already carry their reminders. */
    suspend fun save(app: App, items: List<Item>, checklist: List<ChecklistItem> = emptyList(), changes: List<Change> = emptyList(), reply: String? = null): CaptureState.Saved {
        val dao = app.db.dao()
        val saved = items.map { it.copy(id = dao.insert(it)) }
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
