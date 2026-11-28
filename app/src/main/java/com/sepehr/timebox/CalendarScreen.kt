package com.sepehr.timebox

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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sepehr.timebox.calendar.JalaliDate
import com.sepehr.timebox.calendar.saturdayBasedDayIndex
import com.sepehr.timebox.data.GoogleCalendarEntity
import com.sepehr.timebox.data.GoogleEventEntity
import com.sepehr.timebox.data.PlannedTaskEntity
import com.sepehr.timebox.data.StudySessionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private enum class PlannerCalendarView(val label: String) { MONTH("Month"), WEEK("Week"), DAY("Day"), SCHEDULE("Schedule") }

private data class CalendarEntry(
    val title: String,
    val subtitle: String,
    val startMillis: Long,
    val endMillis: Long,
    val color: String,
    val allDay: Boolean = false,
    val source: String
)

private val calendarHourHeight = 64.dp
private const val calendarStartMinute = 6 * 60
private const val calendarEndMinute = 24 * 60

@Composable
fun CalendarScreen(
    modifier: Modifier = Modifier,
    selectedDate: LocalDate,
    onDateSelected: (LocalDate) -> Unit,
    sessions: List<StudySessionEntity>,
    tasks: List<PlannedTaskEntity>,
    googleEvents: List<GoogleEventEntity>,
    calendars: List<GoogleCalendarEntity>
) {
    // Week is the default because the useful calendar view is the time grid, not the month agenda.
    var view by remember { mutableStateOf(PlannerCalendarView.WEEK) }
    val zone = ZoneId.systemDefault()
    val jalali = JalaliDate.from(selectedDate)
    val entries = remember(sessions, tasks, googleEvents, calendars) {
        buildList {
            sessions.forEach { session ->
                add(CalendarEntry(
                    title = session.taskTitle.ifBlank { session.subjectName },
                    subtitle = "Study · ${formatMinutes(session.actualSeconds)}",
                    startMillis = session.startEpochMillis,
                    endMillis = session.endEpochMillis,
                    color = session.subjectColor,
                    source = "Study"
                ))
            }
            tasks.filter { it.startMinute != null }.forEach { task ->
                val day = LocalDate.ofEpochDay(task.dateEpochDay)
                val start = day.atStartOfDay(zone).plusMinutes(task.startMinute!!.toLong()).toInstant().toEpochMilli()
                add(CalendarEntry(
                    title = task.title,
                    subtitle = "${task.category} · Planned · ${task.durationMinutes} min",
                    startMillis = start,
                    endMillis = start + task.durationMinutes * 60_000L,
                    color = categoryColor(task.category),
                    source = "Plan"
                ))
            }
            val visibleCalendarMap = calendars.filter { it.visible }.associateBy { it.calendarId }
            googleEvents.filter { it.calendarId in visibleCalendarMap }.forEach { event ->
                val calendar = visibleCalendarMap[event.calendarId]
                add(CalendarEntry(
                    title = event.title,
                    subtitle = calendar?.summary ?: "Google Calendar",
                    startMillis = event.startEpochMillis,
                    endMillis = event.endEpochMillis,
                    color = event.color.ifBlank { calendar?.color ?: "#4285F4" },
                    allDay = event.allDay,
                    source = "Google"
                ))
            }
        }
    }

    ScreenColumn(modifier, scroll = false) {
        ScreenHeader(
            title = "Calendar",
            subtitle = "${jalali.monthTitle()}  ·  ${selectedDate.month.name.lowercase().replaceFirstChar(Char::uppercase)} ${selectedDate.year}",
            trailing = {
                TextButton(onClick = { onDateSelected(LocalDate.now()) }) { Text("Today") }
                IconButton(onClick = {
                    val next = when (view) {
                        PlannerCalendarView.MONTH -> jalali.plusMonths(-1).toLocalDate()
                        PlannerCalendarView.WEEK -> selectedDate.minusWeeks(1)
                        PlannerCalendarView.DAY -> selectedDate.minusDays(1)
                        PlannerCalendarView.SCHEDULE -> selectedDate.minusWeeks(1)
                    }
                    onDateSelected(next)
                }) { Icon(Icons.Default.ChevronLeft, "Previous") }
                IconButton(onClick = {
                    val next = when (view) {
                        PlannerCalendarView.MONTH -> jalali.plusMonths(1).toLocalDate()
                        PlannerCalendarView.WEEK -> selectedDate.plusWeeks(1)
                        PlannerCalendarView.DAY -> selectedDate.plusDays(1)
                        PlannerCalendarView.SCHEDULE -> selectedDate.plusWeeks(1)
                    }
                    onDateSelected(next)
                }) { Icon(Icons.Default.ChevronRight, "Next") }
            }
        )
        SegmentedTabs(
            options = PlannerCalendarView.entries.map { it.label },
            selectedIndex = view.ordinal,
            onSelect = { view = PlannerCalendarView.entries[it] }
        )
        when (view) {
            PlannerCalendarView.MONTH -> {
                DaymarkCard(contentPadding = PaddingValues(10.dp)) {
                    MonthCalendar(selectedDate = selectedDate, entries = entries, onSelect = onDateSelected)
                }
                val dayEntries = entries.filter {
                    Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate() == selectedDate
                }.sortedBy { it.startMillis }
                SectionHeader("${jalali.day} ${JalaliDate.monthName(jalali.month)}", trailing = {
                    TextButton(onClick = { view = PlannerCalendarView.DAY }) { Text("Open day grid") }
                })
                AgendaList(dayEntries, selectedDate)
            }
            PlannerCalendarView.WEEK -> DaymarkCard(modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp), verticalSpacing = 0.dp) {
                HourGridCalendar(
                    modifier = Modifier.weight(1f),
                    selectedDate = selectedDate,
                    isDayView = false,
                    entries = entries,
                    onDateSelected = onDateSelected
                )
            }
            PlannerCalendarView.DAY -> DaymarkCard(modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp), verticalSpacing = 0.dp) {
                HourGridCalendar(
                    modifier = Modifier.weight(1f),
                    selectedDate = selectedDate,
                    isDayView = true,
                    entries = entries,
                    onDateSelected = onDateSelected
                )
            }
            PlannerCalendarView.SCHEDULE -> {
                val upcoming = entries.filter { Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate() >= selectedDate }
                    .sortedBy { it.startMillis }.take(80)
                if (upcoming.isEmpty()) EmptyHint("Nothing scheduled ahead.")
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(Space.tight)) {
                    items(upcoming) { entry ->
                        val date = Instant.ofEpochMilli(entry.startMillis).atZone(zone).toLocalDate()
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${JalaliDate.from(date).format()} · ${date.dayOfWeek.name.lowercase().replaceFirstChar(Char::uppercase)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            AgendaEntry(entry)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HourGridCalendar(
    modifier: Modifier,
    selectedDate: LocalDate,
    isDayView: Boolean,
    entries: List<CalendarEntry>,
    onDateSelected: (LocalDate) -> Unit
) {
    val zone = ZoneId.systemDefault()
    val firstDate = if (isDayView) selectedDate else selectedDate.minusDays(selectedDate.saturdayBasedDayIndex().toLong())
    val dates = if (isDayView) listOf(firstDate) else (0..6).map { firstDate.plusDays(it.toLong()) }
    val headerHorizontalScroll = rememberScrollState()
    val gridHorizontalScroll = rememberScrollState()
    val verticalScroll = rememberScrollState()
    val density = LocalDensity.current
    val currentHour = if (selectedDate == LocalDate.now()) java.time.LocalTime.now().hour else 6
    val initialVerticalOffset = with(density) {
        (calendarHourHeight * (currentHour - 1 - 6).coerceAtLeast(0).toFloat()).roundToPx()
    }
    LaunchedEffect(verticalScroll.maxValue, selectedDate, isDayView) {
        verticalScroll.scrollTo(if (selectedDate == LocalDate.now()) initialVerticalOffset.coerceAtMost(verticalScroll.maxValue) else 0)
    }
    LaunchedEffect(headerHorizontalScroll.value) {
        if (gridHorizontalScroll.value != headerHorizontalScroll.value) gridHorizontalScroll.scrollTo(headerHorizontalScroll.value)
    }
    LaunchedEffect(gridHorizontalScroll.value) {
        if (headerHorizontalScroll.value != gridHorizontalScroll.value) headerHorizontalScroll.scrollTo(gridHorizontalScroll.value)
    }
    val dayWidth = if (isDayView) 292.dp else 124.dp
    val allDayEntries = entries.filter { it.allDay }

    Column(modifier.fillMaxWidth()) {
        // Fixed time gutter + horizontally scrolling day headers, synchronized with the grid below.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(50.dp))
            Row(Modifier.horizontalScroll(headerHorizontalScroll)) {
                dates.forEach { date ->
                    val dateAllDayItems = allDayEntries.filter { entryTouchesDate(it, date, zone) }
                    Column(
                        Modifier.width(dayWidth).clickable { onDateSelected(date) }.padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            if (isDayView) date.dayOfWeek.name.lowercase().replaceFirstChar(Char::uppercase)
                            else JalaliDate.weekdayName(dates.indexOf(date)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val isToday = date == LocalDate.now()
                        Box(
                            Modifier.size(30.dp).background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${JalaliDate.from(date).day}",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM")), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        dateAllDayItems.take(2).forEach { entry ->
                            Surface(color = parseHexColor(entry.color).copy(alpha = .2f), shape = RoundedCornerShape(5.dp)) {
                                Text(entry.title, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp), maxLines = 1, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp)
                            }
                        }
                    }
                }
            }
        }

        Hairline()
        Row(Modifier.fillMaxWidth().weight(1f).verticalScroll(verticalScroll)) {
            Column(Modifier.width(50.dp)) {
                for (hour in 6 until 24) {
                    Box(Modifier.height(calendarHourHeight).fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
                        Text("%02d:00".format(hour), modifier = Modifier.padding(end = 6.dp).offset(y = (-7).dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(Modifier.horizontalScroll(gridHorizontalScroll)) {
                Row {
                    dates.forEach { date ->
                        val dayEntries = entries.filter { !it.allDay && entryTouchesDate(it, date, zone) }
                        val gridLineColor = MaterialTheme.colorScheme.outlineVariant
                        Box(
                            Modifier.width(dayWidth).height(calendarHourHeight * 18f).background(MaterialTheme.colorScheme.surface)
                        ) {
                            Canvas(Modifier.fillMaxSize()) {
                                val hourPx = calendarHourHeight.toPx()
                                val halfHourPx = hourPx / 2f
                                for (hour in 0..18) {
                                    val y = hour * hourPx
                                    drawLine(
                                        color = gridLineColor.copy(alpha = .75f),
                                        start = androidx.compose.ui.geometry.Offset(0f, y),
                                        end = androidx.compose.ui.geometry.Offset(size.width, y),
                                        strokeWidth = 1.dp.toPx()
                                    )
                                    if (hour < 18) {
                                        drawLine(
                                            color = gridLineColor.copy(alpha = .35f),
                                            start = androidx.compose.ui.geometry.Offset(0f, y + halfHourPx),
                                            end = androidx.compose.ui.geometry.Offset(size.width, y + halfHourPx),
                                            strokeWidth = .6.dp.toPx()
                                        )
                                    }
                                }
                                drawLine(
                                    color = gridLineColor.copy(alpha = .5f),
                                    start = androidx.compose.ui.geometry.Offset(size.width - 1.dp.toPx(), 0f),
                                    end = androidx.compose.ui.geometry.Offset(size.width - 1.dp.toPx(), size.height),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                            dayEntries.forEach { entry ->
                                val (startMinute, endMinute) = visibleMinutesForDate(entry, date, zone)
                                if (endMinute > startMinute) {
                                    val top = ((startMinute - calendarStartMinute) / 60f * 64f).coerceAtLeast(0f)
                                    val height = (((endMinute - startMinute) / 60f) * 64f).coerceAtLeast(23f)
                                    val eventColor = parseHexColor(entry.color)
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().offset(y = top.dp).height(height.dp).padding(horizontal = 2.dp, vertical = 1.dp),
                                        shape = RoundedCornerShape(6.dp),
                                        color = eventColor.copy(alpha = .2f),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, eventColor.copy(alpha = .55f))
                                    ) {
                                        Row(Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Box(Modifier.width(3.dp).fillMaxHeight().background(eventColor, RoundedCornerShape(3.dp)))
                                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                Text(entry.title, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = if (height < 38f) 1 else 2)
                                                if (height >= 38f) Text(entry.subtitle, style = MaterialTheme.typography.labelSmall, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp)
                                            }
                                        }
                                    }
                                }
                            }
                            val nowMinute = java.time.LocalTime.now().let { it.hour * 60 + it.minute }
                            if (date == LocalDate.now() && nowMinute in calendarStartMinute..calendarEndMinute) {
                                val nowY = ((nowMinute - calendarStartMinute) / 60f * 64f).coerceAtLeast(0f)
                                Box(Modifier.fillMaxWidth().offset(y = nowY.dp).height(2.dp).background(MaterialTheme.colorScheme.error))
                                Box(Modifier.offset(y = (nowY - 3f).dp).size(7.dp).background(MaterialTheme.colorScheme.error, CircleShape))
                            }
                        }
                    }
                }
            }
        }
        Text("Scroll vertically through the day · swipe horizontally to see the rest of the week", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

private fun entryTouchesDate(entry: CalendarEntry, date: LocalDate, zone: ZoneId): Boolean {
    val start = Instant.ofEpochMilli(entry.startMillis).atZone(zone).toLocalDate()
    val end = Instant.ofEpochMilli(entry.endMillis).atZone(zone).toLocalDate()
    return !start.isAfter(date) && !end.isBefore(date) && entry.endMillis > date.atStartOfDay(zone).toInstant().toEpochMilli()
}

private fun visibleMinutesForDate(entry: CalendarEntry, date: LocalDate, zone: ZoneId): Pair<Int, Int> {
    val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val nextDayStart = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val clippedStart = maxOf(entry.startMillis, dayStart)
    val clippedEnd = minOf(entry.endMillis, nextDayStart)
    val startLocal = Instant.ofEpochMilli(clippedStart).atZone(zone)
    val endLocal = Instant.ofEpochMilli(clippedEnd).atZone(zone)
    val startMinute = startLocal.hour * 60 + startLocal.minute
    val endMinute = if (endLocal.toLocalDate().isAfter(date)) 24 * 60 else endLocal.hour * 60 + endLocal.minute
    return maxOf(startMinute, calendarStartMinute) to minOf(endMinute, calendarEndMinute)
}

@Composable
private fun MonthCalendar(selectedDate: LocalDate, entries: List<CalendarEntry>, onSelect: (LocalDate) -> Unit) {
    val j = JalaliDate.from(selectedDate)
    val first = JalaliDate(j.year, j.month, 1).toLocalDate()
    val offset = first.saturdayBasedDayIndex()
    val dayCount = j.monthLength()
    val cells = (0 until 42).map { index ->
        val day = index - offset + 1
        if (day in 1..dayCount) JalaliDate(j.year, j.month, day).toLocalDate() else null
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth()) {
            (0..6).forEach { index ->
                Text(JalaliDate.weekdayName(index), modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        for (week in 0 until 6) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (column in 0 until 7) {
                    val date = cells[week * 7 + column]
                    val dayEvents = if (date == null) emptyList() else entries.filter { Instant.ofEpochMilli(it.startMillis).atZone(ZoneId.systemDefault()).toLocalDate() == date }
                    val isSelected = date == selectedDate
                    val isToday = date == LocalDate.now()
                    Column(
                        Modifier.weight(1f).height(58.dp)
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
private fun AgendaList(entries: List<CalendarEntry>, date: LocalDate) {
    if (entries.isEmpty()) {
        DaymarkCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("No events or time blocks", style = MaterialTheme.typography.titleSmall)
                Text("Your planned tasks and completed study sessions will appear here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(Space.tight)) {
            items(entries) { AgendaEntry(it) }
        }
    }
}

@Composable
private fun AgendaEntry(entry: CalendarEntry) {
    val zone = ZoneId.systemDefault()
    val start = Instant.ofEpochMilli(entry.startMillis).atZone(zone)
    val end = Instant.ofEpochMilli(entry.endMillis).atZone(zone)
    AccentCard(accent = parseHexColor(entry.color)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.title, style = MaterialTheme.typography.titleSmall)
            Text(entry.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(if (entry.allDay) "All day" else "${"%02d:%02d".format(start.hour, start.minute)}\n${"%02d:%02d".format(end.hour, end.minute)}", modifier = Modifier.padding(end = 8.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
    }
}

internal fun categoryColor(category: String): String = when (category.lowercase()) {
    "study", "university", "research" -> "#0F9D8A"
    "work", "job" -> "#8E63C7"
    "exercise", "health" -> "#D56B65"
    "personal", "errands" -> "#D58B37"
    else -> "#5277D8"
}
