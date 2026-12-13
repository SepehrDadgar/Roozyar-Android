package com.sepehr.timebox

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sepehr.timebox.data.StudySessionEntity
import com.sepehr.timebox.calendar.JalaliDate
import com.sepehr.timebox.data.SubjectEntity
import android.content.Context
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

    ScreenColumn(modifier) {
        ScreenHeader(title = stringResource(R.string.box_ins_title), subtitle = stringResource(R.string.box_ins_subtitle))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.gap)) {
            StatTile(stringResource(R.string.box_today), formatMinutes(todaySeconds), Modifier.weight(1f))
            StatTile(stringResource(R.string.box_ins_this_week), formatMinutes(weekSeconds), Modifier.weight(1f))
            StatTile(stringResource(R.string.box_ins_sessions), sessions.size.toString(), Modifier.weight(1f))
        }
        RoozyarCard {
            SectionHeader(stringResource(R.string.box_ins_study_activity), trailing = {
                Text(stringResource(R.string.box_ins_streak, currentStudyStreak(sessions)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
            })
            ActivityHeatmap(sessions = sessions)
            Text(stringResource(R.string.box_ins_activity_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        RoozyarCard {
            SectionHeader(stringResource(R.string.box_ins_time_by_subject))
            if (subjectTotals.isEmpty()) EmptyHint(stringResource(R.string.box_ins_subject_empty))
            val subjectColors = sessions.associate { it.subjectName to it.subjectColor }
            val max = subjectTotals.firstOrNull()?.second?.coerceAtLeast(1L) ?: 1L
            subjectTotals.take(6).forEach { (subject, seconds) ->
                val color = parseHexColor(subjectColors[subject] ?: "#5277D8")
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(color, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(boxInsLabel(LocalContext.current, subject), fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text(formatMinutes(seconds), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    ProgressBar(progress = seconds.toFloat() / max, color = color)
                }
            }
        }
        SectionHeader(stringResource(R.string.box_ins_history), trailing = {
            FilledTonalButton(onClick = { showManual = true }) {
                Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(5.dp))
                Text(stringResource(R.string.box_ins_add_manually))
            }
        })
        if (sessions.isEmpty()) {
            EmptyHint(stringResource(R.string.box_ins_history_empty))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(Space.tight)) {
                sessions.take(30).forEach { session ->
                    SessionHistoryCard(session, onEdit = { editing = session }, onDelete = { deleteTarget = session })
                }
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
            title = { Text(stringResource(R.string.box_ins_delete_title)) },
            text = { Text(stringResource(R.string.box_ins_delete_text)) },
            confirmButton = { TextButton(onClick = { onDeleteSession(session.id); deleteTarget = null }) { Text(stringResource(R.string.box_delete)) } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.box_cancel)) } }
        )
    }
}

@Composable
private fun SessionHistoryCard(session: StudySessionEntity, onEdit: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val subjectLabel = boxInsLabel(ctx, session.subjectName)
    AccentCard(accent = parseHexColor(session.subjectColor), onClick = onEdit) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(session.taskTitle.ifBlank { subjectLabel }, style = MaterialTheme.typography.titleSmall)
            Text(listOf(subjectLabel, session.course, session.chapter, session.project).filter { it.isNotBlank() }.joinToString(" · ") + " · ${formatMinutes(session.actualSeconds)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Instant.ofEpochMilli(session.startEpochMillis).atZone(ZoneId.systemDefault()).toLocalDate().let { "${JalaliDate.from(it).format()} · $it" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.box_ins_edit_session_desc), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.box_ins_delete_session_desc), tint = MaterialTheme.colorScheme.error) }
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
        title = { Text(stringResource(R.string.box_ins_add_past)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(subject, { subject = it; chosenColor = null }, label = { Text(stringResource(R.string.box_subject)) }, singleLine = true)
                Text(stringResource(R.string.box_block_color), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = chosenColor == null, onClick = { chosenColor = null }, label = { Text(stringResource(R.string.box_ins_auto)) })
                    palette.forEach { color ->
                        FilterChip(selected = chosenColor == color, onClick = { chosenColor = color }, label = {
                            androidx.compose.foundation.layout.Box(Modifier.size(14.dp).background(parseHexColor(color), RoundedCornerShape(50)))
                        })
                    }
                }
                OutlinedTextField(task, { task = it }, label = { Text(stringResource(R.string.box_ins_what_studied)) }, singleLine = true)
                OutlinedTextField(course, { course = it }, label = { Text(stringResource(R.string.box_ins_course_optional)) }, singleLine = true)
                OutlinedTextField(chapter, { chapter = it }, label = { Text(stringResource(R.string.box_ins_chapter_optional)) }, singleLine = true)
                OutlinedTextField(project, { project = it }, label = { Text(stringResource(R.string.box_ins_project_optional)) }, singleLine = true)
                OutlinedTextField(jalaliDate, { jalaliDate = it.filter { ch -> ch.isDigit() || ch == '/' }.take(10) }, label = { Text(stringResource(R.string.box_jalali_date)) }, singleLine = true, placeholder = { Text("1405/09/06") })
                OutlinedTextField(startTime, { startTime = it.take(5) }, label = { Text(stringResource(R.string.box_start_time)) }, singleLine = true, placeholder = { Text("09:30") })
                OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(4) }, label = { Text(stringResource(R.string.box_duration_minutes)) }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.box_notes)) }, minLines = 2)
                OutlinedTextField(tags, { tags = it }, label = { Text(stringResource(R.string.box_tags)) }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                val duration = minutes.toLongOrNull()?.coerceIn(1L, 1440L) ?: 25L
                val start = parseJalaliStart(jalaliDate, startTime) ?: return@Button
                val name = subject.ifBlank { "General" }
                val autoColor = subjects.firstOrNull { it.name.equals(name, true) }?.colorHex ?: suggestedSubjectColor(name)
                onSave(StudySessionEntity(subjectName = name, subjectColor = chosenColor ?: autoColor, taskTitle = task, course = course, chapter = chapter, project = project, notes = notes, tagsCsv = tags, startEpochMillis = start, endEpochMillis = start + duration * 60_000L, actualSeconds = duration * 60L))
            }, enabled = parseJalaliStart(jalaliDate, startTime) != null) { Text(stringResource(R.string.box_ins_save_session)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.box_cancel)) } }
    )
}

@Composable
internal fun EditSessionDialog(session: StudySessionEntity, onDismiss: () -> Unit, onSave: (StudySessionEntity) -> Unit) {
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
        title = { Text(stringResource(R.string.box_ins_edit_session)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(subject, { subject = it }, label = { Text(stringResource(R.string.box_subject)) }, singleLine = true)
                Text(stringResource(R.string.box_block_color), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    palette.forEach { option ->
                        FilterChip(selected = color == option, onClick = { color = option }, label = {
                            androidx.compose.foundation.layout.Box(Modifier.size(14.dp).background(parseHexColor(option), RoundedCornerShape(50)))
                        })
                    }
                }
                OutlinedTextField(task, { task = it }, label = { Text(stringResource(R.string.box_task)) }, singleLine = true)
                OutlinedTextField(course, { course = it }, label = { Text(stringResource(R.string.box_course)) }, singleLine = true)
                OutlinedTextField(chapter, { chapter = it }, label = { Text(stringResource(R.string.box_chapter)) }, singleLine = true)
                OutlinedTextField(project, { project = it }, label = { Text(stringResource(R.string.box_project)) }, singleLine = true)
                OutlinedTextField(jalaliDate, { jalaliDate = it.filter { ch -> ch.isDigit() || ch == '/' }.take(10) }, label = { Text(stringResource(R.string.box_jalali_date)) }, singleLine = true)
                OutlinedTextField(startTime, { startTime = it.take(5) }, label = { Text(stringResource(R.string.box_start_time)) }, singleLine = true)
                OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(4) }, label = { Text(stringResource(R.string.box_duration_minutes)) }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.box_notes)) }, minLines = 2)
                OutlinedTextField(tags, { tags = it }, label = { Text(stringResource(R.string.box_tags)) }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                val duration = minutes.toLongOrNull()?.coerceIn(1L, 1440L) ?: (session.actualSeconds / 60L).coerceAtLeast(1L)
                val start = parseJalaliStart(jalaliDate, startTime) ?: return@Button
                onSave(session.copy(subjectName = subject.ifBlank { "General" }, subjectColor = color, taskTitle = task, course = course, chapter = chapter, project = project, notes = notes, tagsCsv = tags, startEpochMillis = start, endEpochMillis = start + duration * 60_000L, actualSeconds = duration * 60L))
            }, enabled = parseJalaliStart(jalaliDate, startTime) != null) { Text(stringResource(R.string.box_ins_save_changes)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.box_cancel)) } }
    )
}

private fun boxInsLabel(context: Context, name: String): String = when (name.lowercase()) {
    "general" -> context.getString(R.string.box_cat_general)
    "study" -> context.getString(R.string.box_cat_study)
    "university" -> context.getString(R.string.box_cat_university)
    "research" -> context.getString(R.string.box_cat_research)
    "work" -> context.getString(R.string.box_cat_work)
    "job" -> context.getString(R.string.box_cat_job)
    "exercise" -> context.getString(R.string.box_cat_exercise)
    "health" -> context.getString(R.string.box_cat_health)
    "personal" -> context.getString(R.string.box_cat_personal)
    "errands" -> context.getString(R.string.box_cat_errands)
    else -> name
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
