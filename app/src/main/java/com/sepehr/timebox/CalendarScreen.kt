package com.sepehr.timebox

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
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
    var view by remember { mutableStateOf(PlannerCalendarView.MONTH) }
    val zone = ZoneId.systemDefault()
    val jalali = JalaliDate.from(selectedDate)
    val entries = buildList {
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

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Calendar", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(jalali.monthTitle(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Gregorian · ${selectedDate.month.name.lowercase().replaceFirstChar(Char::uppercase)} ${selectedDate.year}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            PlannerCalendarView.entries.forEach { item ->
                FilterChip(
                    selected = view == item,
                    onClick = { view = item },
                    label = { Text(item.label) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (view == PlannerCalendarView.MONTH) {
            MonthCalendar(
                selectedDate = selectedDate,
                entries = entries,
                onSelect = onDateSelected
            )
            Divider()
            val dayEntries = entries.filter { Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate() == selectedDate }.sortedBy { it.startMillis }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${jalali.day} ${JalaliDate.monthName(jalali.month)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = { view = PlannerCalendarView.DAY }) { Text("Day view") }
            }
            AgendaList(dayEntries, selectedDate)
        } else if (view == PlannerCalendarView.WEEK) {
            WeekStrip(selectedDate, onDateSelected)
            val start = selectedDate.minusDays(selectedDate.saturdayBasedDayIndex().toLong())
            val end = start.plusDays(7)
            WeekAgenda(
                entries.filter { val date = Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate(); !date.isBefore(start) && date.isBefore(end) }.sortedBy { it.startMillis },
                start
            )
        } else if (view == PlannerCalendarView.DAY) {
            WeekStrip(selectedDate, onDateSelected)
            AgendaList(entries.filter { Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate() == selectedDate }.sortedBy { it.startMillis }, selectedDate)
        } else {
            val upcoming = entries.filter { Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate() >= selectedDate }
                .sortedBy { it.startMillis }.take(80)
            if (upcoming.isEmpty()) Text("Nothing scheduled ahead.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(upcoming) { entry ->
                    val date = Instant.ofEpochMilli(entry.startMillis).atZone(zone).toLocalDate()
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${JalaliDate.from(date).format()} · ${date.dayOfWeek.name.lowercase().replaceFirstChar(Char::uppercase)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AgendaEntry(entry)
                    }
                }
            }
        }
    }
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
                Text(JalaliDate.weekdayName(index), modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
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
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                RoundedCornerShape(10.dp)
                            )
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
private fun WeekStrip(selectedDate: LocalDate, onSelect: (LocalDate) -> Unit) {
    val start = selectedDate.minusDays(selectedDate.saturdayBasedDayIndex().toLong())
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        (0..6).forEach { index ->
            val date = start.plusDays(index.toLong())
            val selected = date == selectedDate
            Surface(
                modifier = Modifier.width(48.dp).clickable { onSelect(date) },
                shape = RoundedCornerShape(16.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f)
            ) {
                Column(Modifier.padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(JalaliDate.weekdayName(index), style = MaterialTheme.typography.labelSmall, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(JalaliDate.from(date).day.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
                    Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelSmall, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .7f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .75f), fontSize = 9.sp)
                }
            }
        }
    }
}

@Composable
private fun WeekAgenda(entries: List<CalendarEntry>, weekStart: LocalDate) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        (0L..6L).forEach { offset ->
            val date = weekStart.plusDays(offset)
            val dayEntries = entries.filter { Instant.ofEpochMilli(it.startMillis).atZone(ZoneId.systemDefault()).toLocalDate() == date }
            item(key = "day-${date.toEpochDay()}") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(JalaliDate.from(date).format(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(7.dp))
                        Text("${date.dayOfWeek.name.lowercase().replaceFirstChar(Char::uppercase)} · ${date.dayOfMonth} ${date.month.name.lowercase().replaceFirstChar(Char::uppercase)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (dayEntries.isEmpty()) {
                        Text("No events", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
                    } else {
                        dayEntries.forEach { AgendaEntry(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgendaList(entries: List<CalendarEntry>, date: LocalDate) {
    if (entries.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("No events or time blocks", fontWeight = FontWeight.Medium)
            Text("Your planned tasks and completed study sessions will appear here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(entries) { AgendaEntry(it) }
        }
    }
}

@Composable
private fun AgendaEntry(entry: CalendarEntry) {
    val zone = ZoneId.systemDefault()
    val start = Instant.ofEpochMilli(entry.startMillis).atZone(zone)
    val end = Instant.ofEpochMilli(entry.endMillis).atZone(zone)
    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.fillMaxWidth().padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(5.dp).height(46.dp).background(parseHexColor(entry.color), RoundedCornerShape(5.dp)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(entry.title, fontWeight = FontWeight.SemiBold)
                Text(entry.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(if (entry.allDay) "All day" else "${"%02d:%02d".format(start.hour, start.minute)}\n${"%02d:%02d".format(end.hour, end.minute)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

private fun categoryColor(category: String): String = when (category.lowercase()) {
    "study", "university", "research" -> "#0F9D8A"
    "work", "job" -> "#8E63C7"
    "exercise", "health" -> "#D56B65"
    "personal", "errands" -> "#D58B37"
    else -> "#5277D8"
}
