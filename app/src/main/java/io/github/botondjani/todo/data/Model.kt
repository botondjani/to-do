package io.github.botondjani.todo.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Assumed length of a todo without an estimate (calendar events). */
const val DEFAULT_MINUTES = 30

enum class ItemType { TODO, IDEA }

enum class ItemStatus { OPEN, DONE }

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: Int,
    val icon: String = "",
)

@Entity(tableName = "items", indices = [Index("categoryId"), Index("goalId")])
data class Item(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: ItemType = ItemType.TODO,
    val title: String = "",
    val note: String = "",
    val categoryId: Long? = null,
    /** 1–5, 5 is the most important. Set by the user; see [displayedPriority]. */
    val priority: Int = 3,
    val deadlineDate: LocalDate? = null,
    val deadlineTime: LocalTime? = null,
    val status: ItemStatus = ItemStatus.OPEN,
    val createdAt: Instant = Instant.now(),
    val completedAt: Instant? = null,
    /** Next reminder; cleared once shown. Set from the deadline time or by postponing. */
    val remindAt: Instant? = null,
    @ColumnInfo(defaultValue = "0") val postponeCount: Int = 0,
    /** Fixed appointment ("holnap 5-kor fogorvos"); goes to the calendar. Deadlines are "-ig". */
    val scheduledAt: LocalDateTime? = null,
    val durationMinutes: Int? = null,
    val calendarEventId: Long? = null,
    /** Waiting for Gemini (structuring and/or categorizing); runs when online with a key. */
    @ColumnInfo(defaultValue = "0") val aiPending: Boolean = false,
    /** What was said, for Gemini to structure. Null for typed items. */
    val rawText: String? = null,
    /** Linked big goal (and optionally one of its milestones). */
    val goalId: Long? = null,
    val milestoneId: Long? = null,
    /** "ha a boltnál vagy": reminds on arrival. */
    val placeId: Long? = null,
    /** Repeats on these weekdays (bit dayOfWeek.value - 1, Monday = bit 0; 127 = every day), 0 = once. See Repeat.kt. */
    @ColumnInfo(defaultValue = "0") val repeatDays: Int = 0,
    /** Last day of the series ("december 24-ig"), null = no end. */
    val repeatUntil: LocalDate? = null,
    /** Each occurrence reminds at this time of its day. */
    val repeatTime: LocalTime? = null,
    /** Where it happens: an address or a Google Maps link; opens in Maps. */
    val location: String? = null,
    /** A repeating todo on hold (holiday): no occurrence until after this day. */
    val pausedUntil: LocalDate? = null,
    /** The voice note it was said in, kept on request ("ezt mentsd el"): a WAV in the app's files. */
    val audioFile: String? = null,
    /** Done in a few minutes ("pénzt kivenni a perselyből"): a green "Gyors" label; set by Gemini or by hand. */
    @ColumnInfo(defaultValue = "0") val quick: Boolean = false,
    /** Its appointment goes into the phone's calendar: only when asked ("tedd a naptárba") or ticked in the editor. */
    @ColumnInfo(defaultValue = "0") val inCalendar: Boolean = false,
)

/** "Másik napra" / „rakd át holnapra”: an appointment keeps its time, a deadline its time of day; undated gets a deadline. */
fun Item.movedTo(day: java.time.LocalDate): Item =
    if (scheduledAt != null) copy(scheduledAt = day.atTime(scheduledAt.toLocalTime())) else copy(deadlineDate = day)

/** A saved place for arrival reminders ("Jelenlegi helyem mentése"). */
@Entity(tableName = "places")
data class Place(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float = 150f,
)
