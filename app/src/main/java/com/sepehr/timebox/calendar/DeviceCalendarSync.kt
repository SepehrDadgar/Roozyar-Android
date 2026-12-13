package com.sepehr.timebox.calendar

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.sepehr.timebox.R
import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.data.GoogleCalendarEntity
import com.sepehr.timebox.data.GoogleEventEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Reads the calendars that are already set up on the phone (Google, Outlook, Samsung, ...) through
 * Android's Calendar Provider and caches them in the local database.
 *
 * Why this instead of signing in to Google: there is no OAuth client, no Google Cloud project, no app
 * verification, and it works for every account the phone already syncs. It is read-only; Roozyar never
 * changes anything in your calendars. The cache tables are still named google_* for database compatibility.
 */
object DeviceCalendarSync {
    private const val ID_PREFIX = "device:"
    private const val DEFAULT_COLOR = "#4285F4"

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Returns the number of events cached. Throws if calendar access has not been granted. */
    suspend fun sync(
        context: Context,
        database: AppDatabase,
        from: Instant = LocalDate.now().minusDays(60).atStartOfDay(ZoneId.systemDefault()).toInstant(),
        until: Instant = LocalDate.now().plusDays(365).atStartOfDay(ZoneId.systemDefault()).toInstant()
    ): Int = withContext(Dispatchers.IO) {
        check(hasPermission(context)) { context.getString(R.string.core_err_calendar_access_denied) }
        val resolver = context.contentResolver
        val dao = database.googleCalendarDao()
        val existing = dao.allCalendarsNow().associateBy { it.calendarId }

        val calendars = readCalendars(resolver, existing, context.getString(R.string.core_calendar_default_name))
        if (calendars.isEmpty()) {
            dao.clearEvents()
            dao.clearCalendars()
            return@withContext 0
        }
        val calendarIds = calendars.map { it.calendarId }
        dao.deleteCalendarsExcept(calendarIds)
        dao.deleteEventsExcept(calendarIds)
        dao.saveCalendars(calendars)

        val events = readEvents(resolver, calendars, from.toEpochMilli(), until.toEpochMilli(), context.getString(R.string.core_event_untitled))
        val byCalendar = events.groupBy { it.calendarId }
        for (calendar in calendars) {
            dao.deleteEventsInRange(calendar.calendarId, from.toEpochMilli(), until.toEpochMilli())
            dao.saveEvents(byCalendar[calendar.calendarId].orEmpty())
        }
        events.size
    }

    /** Only calendars that are switched on in the phone's own Calendar app; the provider does not expand events for hidden ones. */
    private fun readCalendars(resolver: ContentResolver, existing: Map<String, GoogleCalendarEntity>, defaultName: String): List<GoogleCalendarEntity> {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR
        )
        val result = ArrayList<GoogleCalendarEntity>()
        resolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            "${CalendarContract.Calendars.VISIBLE} = 1",
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = ID_PREFIX + cursor.getLong(0)
                result.add(
                    GoogleCalendarEntity(
                        calendarId = id,
                        summary = cursor.getString(1)?.takeIf { it.isNotBlank() } ?: defaultName,
                        color = hexColor(cursor.getInt(3)),
                        visible = existing[id]?.visible ?: true,
                        accountEmail = cursor.getString(2).orEmpty()
                    )
                )
            }
        }
        return result
    }

    private fun readEvents(
        resolver: ContentResolver,
        calendars: List<GoogleCalendarEntity>,
        fromMillis: Long,
        untilMillis: Long,
        untitledTitle: String
    ): List<GoogleEventEntity> {
        val calendarsById = calendars.associateBy { it.calendarId }

        // Event id -> (calendar, own color, location). Read from the Events table, whose columns are always available.
        class EventInfo(val calendarId: String, val color: Int, val location: String)
        val infoByEventId = HashMap<Long, EventInfo>()
        resolver.query(
            CalendarContract.Events.CONTENT_URI,
            arrayOf(
                CalendarContract.Events._ID,
                CalendarContract.Events.CALENDAR_ID,
                CalendarContract.Events.EVENT_COLOR,
                CalendarContract.Events.EVENT_LOCATION
            ),
            null,
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                infoByEventId[cursor.getLong(0)] = EventInfo(
                    calendarId = ID_PREFIX + cursor.getLong(1),
                    color = if (cursor.isNull(2)) 0 else cursor.getInt(2),
                    location = cursor.getString(3).orEmpty()
                )
            }
        }

        // Instances = the expanded occurrences (recurring events become one row per occurrence).
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uri, fromMillis)
        ContentUris.appendId(uri, untilMillis)
        val zone = ZoneId.systemDefault()
        val result = ArrayList<GoogleEventEntity>()
        resolver.query(
            uri.build(),
            arrayOf(
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.ALL_DAY
            ),
            null,
            null,
            "${CalendarContract.Instances.BEGIN} ASC"
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val eventId = cursor.getLong(0)
                val info = infoByEventId[eventId] ?: continue
                val calendar = calendarsById[info.calendarId] ?: continue
                var begin = cursor.getLong(1)
                var end = cursor.getLong(2)
                val allDay = cursor.getInt(4) == 1
                if (allDay) {
                    // All-day instances are stored as UTC midnights; show them on the same calendar days locally.
                    begin = Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
                    end = Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
                }
                result.add(
                    GoogleEventEntity(
                        eventKey = "${calendar.calendarId}::$eventId@$begin",
                        calendarId = calendar.calendarId,
                        title = cursor.getString(3)?.takeIf { it.isNotBlank() } ?: untitledTitle,
                        startEpochMillis = begin,
                        endEpochMillis = end,
                        allDay = allDay,
                        color = if (info.color != 0) hexColor(info.color) else calendar.color,
                        location = info.location
                    )
                )
            }
        }
        return result
    }

    private fun hexColor(argb: Int): String =
        if (argb == 0) DEFAULT_COLOR else String.format("#%06X", argb and 0xFFFFFF)
}
