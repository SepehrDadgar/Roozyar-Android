package com.sepehr.timebox

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sepehr.timebox.data.StudySessionEntity
import com.sepehr.timebox.calendar.JalaliDate
import com.sepehr.timebox.data.SubjectEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.ZoneId

@Composable
fun InsightsScreen(
    modifier: Modifier = Modifier,
    sessions: List<StudySessionEntity>,
    subjects: List<SubjectEntity>,
    onAddManualSession: (StudySessionEntity) -> Unit,
    onUpdateSession: (StudySessionEntity) -> Unit,
    onDeleteSession: (Long) -> Unit
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val currentWeekStart = today.minusDays((today.dayOfWeek.value + 1L) % 7L)
    val thisWeek = sessions.filter {
        val date = Instant.ofEpochMilli(it.startEpochMillis).atZone(zone).toLocalDate()
        !date.isBefore(currentWeekStart) && !date.isAfter(today)
    }
    val todaySeconds = sessions.filter { Instant.ofEpochMilli(it.startEpochMillis).atZone(zone).toLocalDate() == today }.sumOf { it.actualSeconds }
    val weekSeconds = thisWeek.sumOf { it.actualSeconds }
    val subjectTotals = sessions.groupBy { it.subjectName }.mapValues { it.value.sumOf(StudySessionEntity::actualSeconds) }.toList().sortedByDescending { it.second }
    var showManual by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<StudySessionEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<StudySessionEntity?>(null) }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Insights", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("A record of the work you actually did.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Today", formatMinutes(todaySeconds), Modifier.weight(1f))
            StatCard("This week", formatMinutes(weekSeconds), Modifier.weight(1f))
            StatCard("Sessions", sessions.size.toString(), Modifier.weight(1f))
        }
        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Study activity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("${currentStudyStreak(sessions)} day streak", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                ActivityHeatmap(sessions = sessions)
                Text("Your activity is based on completed sessions, not planned time.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Time by subject", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (subjectTotals.isEmpty()) Text("Your subject breakdown will appear here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                subjectTotals.take(6).forEach { (subject, seconds) ->
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(subject, fontWeight = FontWeight.Medium)
                            Text(formatMinutes(seconds), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val max = subjectTotals.firstOrNull()?.second?.coerceAtLeast(1L) ?: 1L
                        LinearProgressIndicator(progress = (seconds.toFloat() / max).coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth().height(7.dp))
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Session history", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            FilledTonalButton(onClick = { showManual = true }) {
                Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(5.dp))
                Text("Add manually")
            }
        }
        if (sessions.isEmpty()) {
            Text("No completed study sessions yet. Start a timer and your work will be recorded here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            sessions.take(30).forEach { session ->
                SessionHistoryCard(session, onEdit = { editing = session }, onDelete = { deleteTarget = session })
            }
        }
    }

    if (showManual) ManualSessionDialog(subjects = subjects, onDismiss = { showManual = false }, onSave = { onAddManualSession(it); showManual = false })
    editing?.let { session ->
        EditSessionDialog(session, onDismiss = { editing = null }, onSave = { onUpdateSession(it); editing = null })
    }
    deleteTarget?.let { session ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete session?") },
            text = { Text("This removes the recorded session from your local history.") },
            confirmButton = { TextButton(onClick = { onDeleteSession(session.id); deleteTarget = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun StatCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SessionHistoryCard(session: StudySessionEntity, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(5.dp).height(48.dp).background(parseHexColor(session.subjectColor), RoundedCornerShape(50)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(session.taskTitle.ifBlank { session.subjectName }, fontWeight = FontWeight.SemiBold)
                Text(listOf(session.subjectName, session.course, session.chapter, session.project).filter { it.isNotBlank() }.joinToString(" · ") + " · ${formatMinutes(session.actualSeconds)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Instant.ofEpochMilli(session.startEpochMillis).atZone(ZoneId.systemDefault()).toLocalDate().toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Edit session") }
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete session", tint = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun ManualSessionDialog(subjects: List<SubjectEntity>, onDismiss: () -> Unit, onSave: (StudySessionEntity) -> Unit) {
    var subject by remember { mutableStateOf("General") }
    var task by remember { mutableStateOf("") }
    var course by remember { mutableStateOf("") }
    var chapter by remember { mutableStateOf("") }
    var project by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("25") }
    var jalaliDate by remember { mutableStateOf(formatJalaliInput(LocalDate.now())) }
    var startTime by remember { mutableStateOf(LocalTime.now().minusMinutes(25).format(DateTimeFormatter.ofPattern("HH:mm"))) }
    var chosenColor by remember { mutableStateOf<String?>(null) }
    val palette = listOf("#5277D8", "#0F9D8A", "#D58B37", "#8E63C7", "#D56B65", "#3986A8")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add past session") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(subject, { subject = it; chosenColor = null }, label = { Text("Subject") }, singleLine = true)
                Text("Block color", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = chosenColor == null, onClick = { chosenColor = null }, label = { Text("Auto") })
                    palette.forEach { color ->
                        FilterChip(selected = chosenColor == color, onClick = { chosenColor = color }, label = {
                            androidx.compose.foundation.layout.Box(Modifier.size(14.dp).background(parseHexColor(color), RoundedCornerShape(50)))
                        })
                    }
                }
                OutlinedTextField(task, { task = it }, label = { Text("What did you study?") }, singleLine = true)
                OutlinedTextField(course, { course = it }, label = { Text("Course (optional)") }, singleLine = true)
                OutlinedTextField(chapter, { chapter = it }, label = { Text("Chapter (optional)") }, singleLine = true)
                OutlinedTextField(project, { project = it }, label = { Text("Project (optional)") }, singleLine = true)
                OutlinedTextField(jalaliDate, { jalaliDate = it.filter { ch -> ch.isDigit() || ch == '/' }.take(10) }, label = { Text("Jalali date (yyyy/mm/dd)") }, singleLine = true, placeholder = { Text("1405/09/06") })
                OutlinedTextField(startTime, { startTime = it.take(5) }, label = { Text("Start time (HH:mm)") }, singleLine = true, placeholder = { Text("09:30") })
                OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(4) }, label = { Text("Duration (minutes)") }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, minLines = 2)
                OutlinedTextField(tags, { tags = it }, label = { Text("Tags") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                val duration = minutes.toLongOrNull()?.coerceIn(1L, 1440L) ?: 25L
                val start = parseJalaliStart(jalaliDate, startTime) ?: return@Button
                val name = subject.ifBlank { "General" }
                val autoColor = subjects.firstOrNull { it.name.equals(name, true) }?.colorHex ?: suggestedSubjectColor(name)
                onSave(StudySessionEntity(subjectName = name, subjectColor = chosenColor ?: autoColor, taskTitle = task, course = course, chapter = chapter, project = project, notes = notes, tagsCsv = tags, startEpochMillis = start, endEpochMillis = start + duration * 60_000L, actualSeconds = duration * 60L))
            }, enabled = parseJalaliStart(jalaliDate, startTime) != null) { Text("Save session") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun EditSessionDialog(session: StudySessionEntity, onDismiss: () -> Unit, onSave: (StudySessionEntity) -> Unit) {
    var subject by remember(session.id) { mutableStateOf(session.subjectName) }
    var task by remember(session.id) { mutableStateOf(session.taskTitle) }
    var course by remember(session.id) { mutableStateOf(session.course) }
    var chapter by remember(session.id) { mutableStateOf(session.chapter) }
    var project by remember(session.id) { mutableStateOf(session.project) }
    var notes by remember(session.id) { mutableStateOf(session.notes) }
    var tags by remember(session.id) { mutableStateOf(session.tagsCsv) }
    var minutes by remember(session.id) { mutableStateOf((session.actualSeconds / 60L).toString()) }
    val existingStart = Instant.ofEpochMilli(session.startEpochMillis).atZone(ZoneId.systemDefault())
    var jalaliDate by remember(session.id) { mutableStateOf(formatJalaliInput(existingStart.toLocalDate())) }
    var startTime by remember(session.id) { mutableStateOf(existingStart.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))) }
    var color by remember(session.id) { mutableStateOf(session.subjectColor) }
    val palette = listOf("#5277D8", "#0F9D8A", "#D58B37", "#8E63C7", "#D56B65", "#3986A8")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit session") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(subject, { subject = it }, label = { Text("Subject") }, singleLine = true)
                Text("Block color", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    palette.forEach { option ->
                        FilterChip(selected = color == option, onClick = { color = option }, label = {
                            androidx.compose.foundation.layout.Box(Modifier.size(14.dp).background(parseHexColor(option), RoundedCornerShape(50)))
                        })
                    }
                }
                OutlinedTextField(task, { task = it }, label = { Text("Task") }, singleLine = true)
                OutlinedTextField(course, { course = it }, label = { Text("Course") }, singleLine = true)
                OutlinedTextField(chapter, { chapter = it }, label = { Text("Chapter") }, singleLine = true)
                OutlinedTextField(project, { project = it }, label = { Text("Project") }, singleLine = true)
                OutlinedTextField(jalaliDate, { jalaliDate = it.filter { ch -> ch.isDigit() || ch == '/' }.take(10) }, label = { Text("Jalali date (yyyy/mm/dd)") }, singleLine = true)
                OutlinedTextField(startTime, { startTime = it.take(5) }, label = { Text("Start time (HH:mm)") }, singleLine = true)
                OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(4) }, label = { Text("Duration (minutes)") }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, minLines = 2)
                OutlinedTextField(tags, { tags = it }, label = { Text("Tags") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                val duration = minutes.toLongOrNull()?.coerceIn(1L, 1440L) ?: (session.actualSeconds / 60L).coerceAtLeast(1L)
                val start = parseJalaliStart(jalaliDate, startTime) ?: return@Button
                onSave(session.copy(subjectName = subject.ifBlank { "General" }, subjectColor = color, taskTitle = task, course = course, chapter = chapter, project = project, notes = notes, tagsCsv = tags, startEpochMillis = start, endEpochMillis = start + duration * 60_000L, actualSeconds = duration * 60L))
            }, enabled = parseJalaliStart(jalaliDate, startTime) != null) { Text("Save changes") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun formatJalaliInput(date: LocalDate): String {
    val jalali = JalaliDate.from(date)
    return "%04d/%02d/%02d".format(jalali.year, jalali.month, jalali.day)
}

private fun parseJalaliStart(dateText: String, timeText: String): Long? = runCatching {
    val dateParts = dateText.split("/")
    val timeParts = timeText.split(":")
    require(dateParts.size == 3 && timeParts.size == 2)
    val year = dateParts[0].toInt()
    val month = dateParts[1].toInt()
    val day = dateParts[2].toInt()
    val hour = timeParts[0].toInt()
    val minute = timeParts[1].toInt()
    val jalali = JalaliDate(year, month, day)
    require(year > 0 && month in 1..12 && day in 1..jalali.monthLength())
    require(hour in 0..23 && minute in 0..59)
    jalali.toLocalDate().atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}.getOrNull()

private fun currentStudyStreak(sessions: List<StudySessionEntity>): Int {
    val zone = ZoneId.systemDefault()
    val studiedDays = sessions.map { Instant.ofEpochMilli(it.startEpochMillis).atZone(zone).toLocalDate() }.toSet()
    var cursor = LocalDate.now()
    if (cursor !in studiedDays) cursor = cursor.minusDays(1)
    var streak = 0
    while (cursor in studiedDays) {
        streak++
        cursor = cursor.minusDays(1)
    }
    return streak
}
