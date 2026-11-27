package com.sepehr.timebox.calendar

import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.data.GoogleCalendarEntity
import com.sepehr.timebox.data.GoogleEventEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object GoogleCalendarApi {
    const val SCOPE = "https://www.googleapis.com/auth/calendar.readonly"

    suspend fun fetchAccountEmail(accessToken: String): String = withContext(Dispatchers.IO) {
        val user = getJson("https://www.googleapis.com/oauth2/v3/userinfo", accessToken)
        user.optString("email").takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Google did not provide an account email")
    }

    suspend fun sync(
        database: AppDatabase,
        accessToken: String,
        accountEmail: String,
        from: Instant = LocalDate.now().minusDays(45).atStartOfDay(ZoneId.systemDefault()).toInstant(),
        until: Instant = LocalDate.now().plusDays(240).atStartOfDay(ZoneId.systemDefault()).toInstant()
    ): Int = withContext(Dispatchers.IO) {
        val calendarDao = database.googleCalendarDao()
        val existing = calendarDao.allCalendarsNow().associateBy { it.calendarId }
        val calendarJson = getJson("https://www.googleapis.com/calendar/v3/users/me/calendarList?maxResults=250", accessToken)
        val items = calendarJson.optJSONArray("items")
        val calendars = buildList {
            if (items != null) for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val id = item.optString("id")
                if (id.isBlank()) continue
                val old = existing[id]
                add(
                    GoogleCalendarEntity(
                        calendarId = id,
                        summary = item.optString("summary", id),
                        color = item.optString("backgroundColor", "#4285F4"),
                        visible = old?.visible ?: true,
                        accountEmail = accountEmail
                    )
                )
            }
        }
        val calendarIds = calendars.map { it.calendarId }
        if (calendarIds.isEmpty()) {
            calendarDao.clearEvents()
            calendarDao.clearCalendars()
            return@withContext 0
        }
        calendarDao.deleteCalendarsExcept(calendarIds)
        calendarDao.deleteEventsExcept(calendarIds)
        calendarDao.saveCalendars(calendars)

        val eventColorMap = runCatching {
            getJson("https://www.googleapis.com/calendar/v3/colors", accessToken).optJSONObject("event")
        }.getOrNull()
        var eventCount = 0
        val fromEncoded = java.net.URLEncoder.encode(from.toString(), Charsets.UTF_8.name())
        val untilEncoded = java.net.URLEncoder.encode(until.toString(), Charsets.UTF_8.name())
        for (calendar in calendars) {
            val encodedId = java.net.URLEncoder.encode(calendar.calendarId, Charsets.UTF_8.name())
            val baseUrl = "https://www.googleapis.com/calendar/v3/calendars/$encodedId/events" +
                "?singleEvents=true&orderBy=startTime&maxResults=2500" +
                "&timeMin=$fromEncoded&timeMax=$untilEncoded"
            val allItems = mutableListOf<JSONObject>()
            var pageToken: String? = null
            do {
                val pageUrl = if (pageToken == null) baseUrl else baseUrl +
                    "&pageToken=${java.net.URLEncoder.encode(pageToken, Charsets.UTF_8.name())}"
                val eventJson = getJson(pageUrl, accessToken)
                val eventItems = eventJson.optJSONArray("items")
                if (eventItems != null) for (i in 0 until eventItems.length()) {
                    eventItems.optJSONObject(i)?.let(allItems::add)
                }
                pageToken = eventJson.optString("nextPageToken").takeIf { it.isNotBlank() }
            } while (pageToken != null)

            val parsed = buildList {
                for (item in allItems) {
                    val id = item.optString("id")
                    if (id.isBlank() || item.optString("status") == "cancelled") continue
                    val start = parseCalendarTime(item.optJSONObject("start"), ZoneId.systemDefault()) ?: continue
                    val end = parseCalendarTime(item.optJSONObject("end"), ZoneId.systemDefault()) ?: start
                    val colorId = item.optString("colorId")
                    val eventColor = eventColorMap?.optJSONObject(colorId)?.optString("background")
                        ?.takeIf { it.startsWith("#") } ?: calendar.color
                    add(
                        GoogleEventEntity(
                            eventKey = "${calendar.calendarId}::$id",
                            calendarId = calendar.calendarId,
                            title = item.optString("summary", "Untitled event"),
                            startEpochMillis = start.toEpochMilli(),
                            endEpochMillis = end.toEpochMilli(),
                            allDay = item.optJSONObject("start")?.has("date") == true,
                            color = eventColor,
                            location = item.optString("location", "")
                        )
                    )
                }
            }
            // Keep the previous cached range until Google's complete response has parsed successfully.
            calendarDao.deleteEventsInRange(calendar.calendarId, from.toEpochMilli(), until.toEpochMilli())
            calendarDao.saveEvents(parsed)
            eventCount += parsed.size
        }
        eventCount
    }

    private fun parseCalendarTime(value: JSONObject?, zone: ZoneId): Instant? {
        if (value == null) return null
        val dateTime = value.optString("dateTime")
        if (dateTime.isNotBlank()) {
            return runCatching { OffsetDateTime.parse(dateTime).toInstant() }
                .recoverCatching { Instant.parse(dateTime) }.getOrNull()
        }
        val date = value.optString("date")
        if (date.isNotBlank()) {
            return runCatching { LocalDate.parse(date, DateTimeFormatter.ISO_LOCAL_DATE).atStartOfDay(zone).toInstant() }.getOrNull()
        }
        return null
    }

    private fun getJson(url: String, token: String): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) throw IllegalStateException("Google Calendar returned HTTP $code: $body")
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }
}
