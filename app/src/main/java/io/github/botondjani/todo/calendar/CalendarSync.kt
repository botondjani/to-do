package io.github.botondjani.todo.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import io.github.botondjani.todo.App
import io.github.botondjani.todo.data.DEFAULT_MINUTES
import io.github.botondjani.todo.data.Item
import java.time.LocalDateTime
import java.time.ZoneId

data class CalendarInfo(val id: Long, val name: String, val primary: Boolean)

/**
 * Appointments → the phone's calendar via CalendarContract: written locally, the Google account syncs it when online.
 * One direction only (app → calendar). Events carry no alarm; the app reminds.
 */
object CalendarSync {
    fun granted(context: Context) = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        .all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun calendars(context: Context): List<CalendarInfo> {
        if (!granted(context)) return emptyList()
        val projection = arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.IS_PRIMARY)
        val selection = "${Calendars.CALENDAR_ACCESS_LEVEL} >= ${Calendars.CAL_ACCESS_CONTRIBUTOR} AND ${Calendars.VISIBLE} = 1"
        return context.contentResolver.query(Calendars.CONTENT_URI, projection, selection, null, null)?.use { c ->
            generateSequence { if (c.moveToNext()) CalendarInfo(c.getLong(0), c.getString(1).orEmpty(), c.getInt(2) == 1) else null }.toList()
        }.orEmpty()
    }

    /** Chosen calendar, else the primary one. */
    suspend fun targetCalendar(context: Context): Long? {
        val app = context.applicationContext as App
        val all = calendars(context)
        val chosen = app.settings.calendarId()
        return all.firstOrNull { it.id == chosen }?.id ?: all.firstOrNull { it.primary }?.id ?: all.firstOrNull()?.id
    }

    /** Makes the calendar match the open todos: events only for appointments asked into it, the rest dropped. */
    suspend fun sync(context: Context, items: List<Item>) {
        if (!granted(context)) return
        val app = context.applicationContext as App
        val calendarId = targetCalendar(context) ?: return
        for (item in items) {
            val eventId = item.calendarEventId
            val start = item.scheduledAt?.takeIf { item.inCalendar }
            when {
                start != null -> {
                    val values = eventValues(item, start, calendarId)
                    val updated = eventId != null &&
                        context.contentResolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), values, null, null) > 0
                    if (!updated) {
                        val uri = context.contentResolver.insert(Events.CONTENT_URI, values) ?: continue
                        app.db.dao().setCalendarEventId(item.id, ContentUris.parseId(uri))
                    }
                }
                eventId != null -> {
                    delete(context, eventId)
                    app.db.dao().setCalendarEventId(item.id, null)
                }
            }
        }
    }

    /** For deleted todos. */
    fun delete(context: Context, eventId: Long) {
        if (!granted(context)) return
        context.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), null, null)
    }

    private fun eventValues(item: Item, start: LocalDateTime, calendarId: Long): ContentValues {
        val zone = ZoneId.systemDefault()
        val end = start.plusMinutes((item.durationMinutes ?: DEFAULT_MINUTES).toLong())
        return ContentValues().apply {
            put(Events.CALENDAR_ID, calendarId)
            put(Events.TITLE, item.title)
            put(Events.DESCRIPTION, item.note)
            put(Events.DTSTART, start.atZone(zone).toInstant().toEpochMilli())
            put(Events.DTEND, end.atZone(zone).toInstant().toEpochMilli())
            put(Events.EVENT_TIMEZONE, zone.id)
            put(Events.HAS_ALARM, 0)
        }
    }
}
