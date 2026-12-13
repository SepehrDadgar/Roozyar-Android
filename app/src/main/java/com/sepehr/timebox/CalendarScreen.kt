package com.sepehr.timebox

import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sepehr.timebox.calendar.JalaliDate
import com.sepehr.timebox.calendar.saturdayBasedDayIndex
import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.data.GoogleCalendarEntity
import com.sepehr.timebox.data.GoogleEventEntity
import com.sepehr.timebox.data.PlannedTaskEntity
import com.sepehr.timebox.data.StudySessionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private enum class PlannerCalendarView(val labelRes: Int) {
    MONTH(R.string.cal_view_month), WEEK(R.string.cal_view_week), THREE_DAY(R.string.cal_view_3days), DAY(R.string.cal_view_day), SCHEDULE(R.string.cal_view_schedule)
}

private data class CalendarEntry(
    val title: String,
    val subtitle: String,
    val startMillis: Long,
    val endMillis: Long,
    val color: String,
    val allDay: Boolean = false,
    val source: String,
    val tag: Any? = null
)

@Composable
fun CalendarScreen(
    modifier: Modifier = Modifier,
    selectedDate: LocalDate,
    onDateSelected: (LocalDate) -> Unit,
    sessions: List<StudySessionEntity>,
    tasks: List<PlannedTaskEntity>,
    googleEvents: List<GoogleEventEntity>,
    calendars: List<GoogleCalendarEntity>,
    onCreateTask: (PlannedTaskEntity) -> Unit,
    database: AppDatabase,
    activeTimer: Boolean,
    onStartTask: (PlannedTaskEntity, String) -> Unit
) {
    // 3 days is the default: wide enough to read titles, narrow enough to see what is coming.
    var view by remember { mutableStateOf(PlannerCalendarView.THREE_DAY) }
    val zone = ZoneId.systemDefault()
    val jalali = JalaliDate.from(selectedDate)
    val context = LocalContext.current
    val entries = remember(sessions, tasks, googleEvents, calendars, context) {
        buildList {
            sessions.forEach { session ->
                add(CalendarEntry(
                    title = session.taskTitle.ifBlank { session.subjectName },
                    subtitle = context.getString(R.string.cal_study_subtitle, formatMinutes(session.actualSeconds)),
                    startMillis = session.startEpochMillis,
                    endMillis = session.endEpochMillis,
                    color = session.subjectColor,
                    source = "Study",
                    tag = session
                ))
            }
            tasks.filter { it.startMinute != null }.forEach { task ->
                val day = LocalDate.ofEpochDay(task.dateEpochDay)
                val start = day.atStartOfDay(zone).plusMinutes(task.startMinute!!.toLong()).toInstant().toEpochMilli()
                add(CalendarEntry(
                    title = task.title,
                    subtitle = context.getString(R.string.cal_planned_subtitle, task.category, task.durationMinutes),
                    startMillis = start,
                    endMillis = start + task.durationMinutes * 60_000L,
                    color = categoryColor(task.category),
                    source = "Plan",
                    tag = task
                ))
            }
            val visibleCalendarMap = calendars.filter { it.visible }.associateBy { it.calendarId }
            val phoneCalendarLabel = context.getString(R.string.cal_phone_calendar)
            googleEvents.filter { it.calendarId in visibleCalendarMap }.forEach { event ->
                val calendar = visibleCalendarMap[event.calendarId]
                add(CalendarEntry(
                    title = event.title,
                    subtitle = calendar?.summary ?: phoneCalendarLabel,
                    startMillis = event.startEpochMillis,
                    endMillis = event.endEpochMillis,
                    color = event.color.ifBlank { calendar?.color ?: "#4285F4" },
                    allDay = event.allDay,
                    source = "Google",
                    tag = ReadOnlyEntry(event.title, calendar?.summary ?: phoneCalendarLabel, event.startEpochMillis, event.endEpochMillis, event.allDay, event.eventKey.substringAfter("::", "").substringBefore("@").toLongOrNull())
                ))
            }
        }
    }
    val gridEvents = remember(entries) {
        entries.map { GridEvent(it.title, it.subtitle, it.startMillis, it.endMillis, it.color, it.allDay, tag = it.tag) }
    }
    val hourHeight = rememberHourHeightState()
    val gridScroll = rememberScrollState()
    var newTaskRange by remember { mutableStateOf<Triple<LocalDate, Int, Int>?>(null) }
    val actions = rememberEntryActionState()

    fun shift(direction: Int) {
        onDateSelected(
            when (view) {
                PlannerCalendarView.MONTH -> jalali.plusMonths(direction).toLocalDate()
                PlannerCalendarView.WEEK, PlannerCalendarView.SCHEDULE -> selectedDate.plusWeeks(direction.toLong())
                PlannerCalendarView.THREE_DAY -> selectedDate.plusDays(3L * direction)
                PlannerCalendarView.DAY -> selectedDate.plusDays(direction.toLong())
            }
        )
    }

    // Compact header and tighter spacing: the time grid should get as much of the screen as possible.
    ScreenColumn(modifier, scroll = false, spacing = 10.dp) {
        ScreenHeader(
            title = jalali.monthTitle(),
            subtitle = "${selectedDate.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())} ${selectedDate.year}",
            trailing = {
                TextButton(onClick = { onDateSelected(LocalDate.now()) }) { Text(stringResource(R.string.cal_today)) }
                IconButton(onClick = { shift(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.cal_previous)) }
                IconButton(onClick = { shift(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.cal_next)) }
            }
        )
        SegmentedTabs(
            options = PlannerCalendarView.entries.map { stringResource(it.labelRes) },
            selectedIndex = view.ordinal,
            onSelect = { view = PlannerCalendarView.entries[it] }
        )
        when (view) {
            PlannerCalendarView.MONTH -> {
                val dayEntries = entries.filter {
                    Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate() == selectedDate
                }.sortedBy { it.startMillis }
                // The whole month page scrolls, so the day's list is never squeezed into a sliver.
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RoozyarCard(contentPadding = PaddingValues(10.dp)) {
                        MonthCalendar(selectedDate = selectedDate, entries = entries, onSelect = onDateSelected)
                    }
                    SectionHeader("${JalaliDate.weekdayName(selectedDate.saturdayBasedDayIndex())} · ${jalali.day} ${JalaliDate.monthName(jalali.month)}", trailing = {
                        TextButton(onClick = { view = PlannerCalendarView.DAY }) { Text(stringResource(R.string.cal_open_day_grid)) }
                    })
                    AgendaList(dayEntries) { actions.open(it.tag) }
                }
            }
            PlannerCalendarView.WEEK, PlannerCalendarView.THREE_DAY, PlannerCalendarView.DAY -> {
                val dates = when (view) {
                    PlannerCalendarView.WEEK -> {
                        val first = selectedDate.minusDays(selectedDate.saturdayBasedDayIndex().toLong())
                        (0..6).map { first.plusDays(it.toLong()) }
                    }
                    PlannerCalendarView.THREE_DAY -> (0..2).map { selectedDate.plusDays(it.toLong()) }
                    else -> listOf(selectedDate)
                }
                RoozyarCard(modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp), verticalSpacing = 0.dp) {
                    TimeGrid(
                        modifier = Modifier.weight(1f),
                        dates = dates,
                        events = gridEvents,
                        hourHeight = hourHeight.value,
                        onHourHeightChange = { hourHeight.value = it },
                        scrollState = gridScroll,
                        selfScroll = true,
                        onEventClick = { event -> actions.open(event.tag) },
                        onDateClick = { date ->
                            onDateSelected(date)
                            if (view != PlannerCalendarView.DAY) view = PlannerCalendarView.DAY
                        },
                        onRangeSelected = { date, startMinute, durationMinutes ->
                            newTaskRange = Triple(date, startMinute, durationMinutes)
                        }
                    )
                }
            }
            PlannerCalendarView.SCHEDULE -> {
                val upcoming = entries.filter { Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate() >= selectedDate }
                    .sortedBy { it.startMillis }.take(80)
                if (upcoming.isEmpty()) EmptyHint(stringResource(R.string.cal_nothing_ahead))
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(Space.tight)) {
                    items(upcoming) { entry ->
                        val date = Instant.ofEpochMilli(entry.startMillis).atZone(zone).toLocalDate()
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${JalaliDate.from(date).format()} · ${JalaliDate.weekdayName(date.saturdayBasedDayIndex())}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            AgendaEntry(entry, onClick = { actions.open(entry.tag) })
                        }
                    }
                }
            }
        }
    }

    newTaskRange?.let { range ->
        TaskEditorDialog(
            initial = null,
            initialDateEpochDay = range.first.toEpochDay(),
            initialMinute = range.second,
            initialDurationMinutes = range.third,
            onDismiss = { newTaskRange = null },
            onSave = { task -> onCreateTask(task); newTaskRange = null }
        )
    }

    EntryActionDialogs(actions, database, activeTimer, onStartTask)
}

private fun entryTouchesDate(entry: CalendarEntry, date: LocalDate, zone: ZoneId): Boolean {
    val start = Instant.ofEpochMilli(entry.startMillis).atZone(zone).toLocalDate()
    val end = Instant.ofEpochMilli(entry.endMillis).atZone(zone).toLocalDate()
    return !start.isAfter(date) && !end.isBefore(date) && entry.endMillis > date.atStartOfDay(zone).toInstant().toEpochMilli()
}

@Composable
private fun MonthCalendar(selectedDate: LocalDate, entries: List<CalendarEntry>, onSelect: (LocalDate) -> Unit) {
    val j = JalaliDate.from(selectedDate)
    val first = JalaliDate(j.year, j.month, 1).toLocalDate()
    val offset = first.saturdayBasedDayIndex()
    val dayCount = j.monthLength()
    val weekCount = (offset + dayCount + 6) / 7
    val cells = (0 until weekCount * 7).map { index ->
        val day = index - offset + 1
        if (day in 1..dayCount) JalaliDate(j.year, j.month, day).toLocalDate() else null
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth()) {
            (0..6).forEach { index ->
                Text(JalaliDate.weekdayShort(index), modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        for (week in 0 until weekCount) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (column in 0 until 7) {
                    val date = cells[week * 7 + column]
                    val dayEvents = if (date == null) emptyList() else entries.filter { Instant.ofEpochMilli(it.startMillis).atZone(ZoneId.systemDefault()).toLocalDate() == date }
                    val isSelected = date == selectedDate
                    val isToday = date == LocalDate.now()
                    Column(
                        Modifier.weight(1f).height(52.dp)
                            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, MaterialTheme.shapes.small)
                            .then(if (isToday && !isSelected) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small) else Modifier)
                            .clip(MaterialTheme.shapes.small)
                            .clickable(enabled = date != null) { date?.let(onSelect) }
                            .padding(top = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (date != null) {
                            val number = JalaliDate.from(date).day
                            Text(number.toString(), style = MaterialTheme.typography.bodyMedium, fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal, color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
                            Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelSmall, color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .7f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .7f), fontSize = 9.sp)
                            if (dayEvents.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 4.dp)) {
                                    dayEvents.take(3).forEach { Box(Modifier.size(5.dp).background(parseHexColor(it.color), CircleShape)) }
                                }
                                if (dayEvents.size > 3) Text("+${dayEvents.size - 3}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgendaList(entries: List<CalendarEntry>, onOpen: (CalendarEntry) -> Unit) {
    if (entries.isEmpty()) {
        RoozyarCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.cal_no_events_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.cal_no_events_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(Space.tight)) {
            entries.forEach { entry -> AgendaEntry(entry, onClick = { onOpen(entry) }) }
        }
    }
}

@Composable
private fun AgendaEntry(entry: CalendarEntry, onClick: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val start = Instant.ofEpochMilli(entry.startMillis).atZone(zone)
    val end = Instant.ofEpochMilli(entry.endMillis).atZone(zone)
    AccentCard(accent = parseHexColor(entry.color), onClick = onClick) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.title, style = MaterialTheme.typography.titleSmall)
            Text(entry.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(if (entry.allDay) stringResource(R.string.cal_all_day) else "${"%02d:%02d".format(start.hour, start.minute)}\n${"%02d:%02d".format(end.hour, end.minute)}", modifier = Modifier.padding(end = 8.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
    }
}

internal fun categoryColor(category: String): String = when (category.lowercase()) {
    "study", "university", "research" -> "#0F9D8A"
    "work", "job" -> "#8E63C7"
    "exercise", "health" -> "#D56B65"
    "personal", "errands" -> "#D58B37"
    else -> "#5277D8"
}
