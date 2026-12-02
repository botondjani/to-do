package io.github.botondjani.todo.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.botondjani.todo.ai.DEFAULT_MODEL
import io.github.botondjani.todo.ai.Secret
import androidx.datastore.preferences.preferencesDataStore
import io.github.botondjani.todo.notify.NotifySettings
import io.github.botondjani.todo.notify.QuietHours
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import kotlin.math.roundToLong
import java.time.ZoneOffset

data class AiUsage(val calls: Int, val usd: Double)

private val Context.dataStore by preferencesDataStore("settings")

private object Keys {
    val muteUntil = longPreferencesKey("mute_until") // local wall clock, epoch seconds as if UTC
    val lastMorning = longPreferencesKey("last_morning")
    val calendarId = longPreferencesKey("calendar_id")
    val reviewDay = intPreferencesKey("review_day")
    val reviewTime = intPreferencesKey("review_time")
    val lastReview = longPreferencesKey("last_review")
    val checklistTime = intPreferencesKey("checklist_time")
    val eveningTime = intPreferencesKey("evening_time")
    val eveningOn = booleanPreferencesKey("evening_on")
    val reviewOn = booleanPreferencesKey("review_on")
    val lastEvening = longPreferencesKey("last_evening")
    val knowledge = stringPreferencesKey("knowledge")
    val lockMic = booleanPreferencesKey("lock_mic")
    val speak = booleanPreferencesKey("speak_answers")
    val quickChecked = booleanPreferencesKey("quick_checked")
    val usageMonth = stringPreferencesKey("usage_month")
    val usageCalls = intPreferencesKey("usage_calls")
    val usageMicros = longPreferencesKey("usage_micro_usd")
    val geminiKey = stringPreferencesKey("gemini_key") // encrypted, see Secret
    val geminiModel = stringPreferencesKey("gemini_model")
    fun on(name: String) = booleanPreferencesKey("${name}_on")
    fun start(name: String) = intPreferencesKey("${name}_start") // minute of day
    fun end(name: String) = intPreferencesKey("${name}_end")
}

class SettingsStore(private val context: Context) {
    val notify: Flow<NotifySettings> = context.dataStore.data.map { it.read() }

    suspend fun current(): NotifySettings = notify.first()

    suspend fun update(change: (NotifySettings) -> NotifySettings) {
        context.dataStore.edit { it.write(change(it.read())) }
    }

    /** Calendar for appointments; null = the primary one. */
    val calendar: Flow<Long?> = context.dataStore.data.map { it[Keys.calendarId] }

    suspend fun calendarId(): Long? = calendar.first()

    suspend fun setCalendarId(id: Long) {
        context.dataStore.edit { it[Keys.calendarId] = id }
    }

    /** Free text for Gemini and the parser: names, places, words ("Panni a barátnőm"). */
    val knowledge: Flow<String> = context.dataStore.data.map { it[Keys.knowledge].orEmpty() }

    suspend fun setKnowledge(text: String) {
        context.dataStore.edit { it[Keys.knowledge] = text.trim() }
    }

    /** The open todos from before "Gyors" existed were looked at once. */
    suspend fun quickChecked(): Boolean = context.dataStore.data.first()[Keys.quickChecked] ?: false

    suspend fun setQuickChecked() {
        context.dataStore.edit { it[Keys.quickChecked] = true }
    }

    /** Gemini calls this month and their estimated paid-tier price. */
    val aiUsage: Flow<AiUsage> = context.dataStore.data.map {
        if (it[Keys.usageMonth] == YearMonth.now().toString()) AiUsage(it[Keys.usageCalls] ?: 0, (it[Keys.usageMicros] ?: 0L) / 1e6) else AiUsage(0, 0.0)
    }

    suspend fun addUsage(usd: Double) {
        context.dataStore.edit {
            val month = YearMonth.now().toString()
            if (it[Keys.usageMonth] != month) {
                it[Keys.usageMonth] = month
                it[Keys.usageCalls] = 0
                it[Keys.usageMicros] = 0L
            }
            it[Keys.usageCalls] = (it[Keys.usageCalls] ?: 0) + 1
            it[Keys.usageMicros] = (it[Keys.usageMicros] ?: 0L) + (usd * 1e6).roundToLong()
        }
    }

    /** Answers and questions of the voice assistant read out loud. */
    val speak: Flow<Boolean> = context.dataStore.data.map { it[Keys.speak] ?: true }

    suspend fun setSpeak(on: Boolean) {
        context.dataStore.edit { it[Keys.speak] = on }
    }

    /** Mic notification on the lock screen. */
    val lockMic: Flow<Boolean> = context.dataStore.data.map { it[Keys.lockMic] ?: false }

    suspend fun setLockMic(on: Boolean) {
        context.dataStore.edit { it[Keys.lockMic] = on }
    }

    /** Gemini API key (decrypted), null if not set. */
    val geminiKey: Flow<String?> = context.dataStore.data.map { prefs -> prefs[Keys.geminiKey]?.let(Secret::decrypt) }

    suspend fun setGeminiKey(key: String?) {
        context.dataStore.edit { if (key.isNullOrBlank()) it.remove(Keys.geminiKey) else it[Keys.geminiKey] = Secret.encrypt(key.trim()) }
    }

    /** Blank = automatic. The old "-latest" alias no longer exists, so it counts as automatic too. */
    val geminiModel: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.geminiModel]?.takeIf { it != "gemini-flash-lite-latest" } ?: DEFAULT_MODEL
    }

    suspend fun setGeminiModel(model: String) {
        context.dataStore.edit { if (model.isBlank()) it.remove(Keys.geminiModel) else it[Keys.geminiModel] = model.trim() }
    }
}

private fun Preferences.read(): NotifySettings {
    val d = NotifySettings()
    fun quiet(name: String, default: QuietHours) = QuietHours(
        on = this[Keys.on(name)] ?: default.on,
        start = this[Keys.start(name)]?.let { LocalTime.ofSecondOfDay(it * 60L) } ?: default.start,
        end = this[Keys.end(name)]?.let { LocalTime.ofSecondOfDay(it * 60L) } ?: default.end,
        weekdaysOnly = default.weekdaysOnly,
    )
    return NotifySettings(
        muteUntil = this[Keys.muteUntil]?.let {
            if (it == Long.MAX_VALUE) LocalDateTime.MAX else LocalDateTime.ofEpochSecond(it, 0, ZoneOffset.UTC)
        },
        night = quiet("night", d.night),
        work = quiet("work", d.work),
        lastMorning = this[Keys.lastMorning]?.let(LocalDate::ofEpochDay),
        reviewOn = this[Keys.reviewOn] ?: d.reviewOn,
        reviewDay = this[Keys.reviewDay]?.let(DayOfWeek::of) ?: d.reviewDay,
        reviewTime = this[Keys.reviewTime]?.let { LocalTime.ofSecondOfDay(it * 60L) } ?: d.reviewTime,
        lastReview = this[Keys.lastReview]?.let(LocalDate::ofEpochDay),
        checklistTime = this[Keys.checklistTime]?.let { LocalTime.ofSecondOfDay(it * 60L) } ?: d.checklistTime,
        eveningOn = this[Keys.eveningOn] ?: d.eveningOn,
        eveningTime = this[Keys.eveningTime]?.let { LocalTime.ofSecondOfDay(it * 60L) } ?: d.eveningTime,
        lastEvening = this[Keys.lastEvening]?.let(LocalDate::ofEpochDay),
    )
}

private fun MutablePreferences.write(s: NotifySettings) {
    when (val mute = s.muteUntil) {
        null -> remove(Keys.muteUntil)
        LocalDateTime.MAX -> this[Keys.muteUntil] = Long.MAX_VALUE
        else -> this[Keys.muteUntil] = mute.toEpochSecond(ZoneOffset.UTC)
    }
    for ((name, q) in listOf("night" to s.night, "work" to s.work)) {
        this[Keys.on(name)] = q.on
        this[Keys.start(name)] = q.start.toSecondOfDay() / 60
        this[Keys.end(name)] = q.end.toSecondOfDay() / 60
    }
    s.lastMorning?.let { this[Keys.lastMorning] = it.toEpochDay() } ?: remove(Keys.lastMorning)
    this[Keys.reviewOn] = s.reviewOn
    this[Keys.reviewDay] = s.reviewDay.value
    this[Keys.reviewTime] = s.reviewTime.toSecondOfDay() / 60
    s.lastReview?.let { this[Keys.lastReview] = it.toEpochDay() } ?: remove(Keys.lastReview)
    this[Keys.checklistTime] = s.checklistTime.toSecondOfDay() / 60
    this[Keys.eveningOn] = s.eveningOn
    this[Keys.eveningTime] = s.eveningTime.toSecondOfDay() / 60
    s.lastEvening?.let { this[Keys.lastEvening] = it.toEpochDay() } ?: remove(Keys.lastEvening)
}
