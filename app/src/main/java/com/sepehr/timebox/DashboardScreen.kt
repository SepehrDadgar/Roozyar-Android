package com.sepehr.timebox

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sepehr.timebox.calendar.JalaliDate
import com.sepehr.timebox.data.PlannedTaskEntity
import com.sepehr.timebox.data.DailyPlanEntity
import com.sepehr.timebox.data.StudySessionEntity
import com.sepehr.timebox.data.SubjectEntity
import com.sepehr.timebox.time.TimerState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun DashboardScreen(
    modifier: Modifier = Modifier,
    selectedDate: LocalDate,
    sessions: List<StudySessionEntity>,
    tasks: List<PlannedTaskEntity>,
    todayPlan: DailyPlanEntity?,
    subjects: List<SubjectEntity>,
    activeTimer: Boolean,
    elapsedSeconds: Long,
    targetSeconds: Long,
    onQuickStart: () -> Unit,
    onStartBreak: () -> Unit,
    onNewSession: (String, String, String, String, String, String, String, String) -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenTimebox: () -> Unit,
    onFinishTimer: () -> Unit
) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("daymark_settings", 0) }
    var dailyGoal by remember { mutableIntStateOf(preferences.getInt("daily_goal_minutes", 90)) }
    var weeklyGoal by remember { mutableIntStateOf(preferences.getInt("weekly_goal_minutes", 600)) }
    var showNewSession by remember { mutableStateOf(false) }
    var showGoalEditor by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val todaySessions = sessions.filter { Instant.ofEpochMilli(it.startEpochMillis).atZone(zone).toLocalDate() == today }
    val todaySeconds = todaySessions.sumOf { it.actualSeconds }
    val todayTasks = tasks.filter { it.dateEpochDay == today.toEpochDay() }
    val todayCompletedTasks = todayTasks.count { it.completed }
    val goalSeconds = dailyGoal * 60L
    val currentWeekStart = today.minusDays(today.saturdayBasedOffset().toLong())
    val weeklySeconds = sessions.filter {
        val date = Instant.ofEpochMilli(it.startEpochMillis).atZone(zone).toLocalDate()
        !date.isBefore(currentWeekStart) && !date.isAfter(today)
    }.sumOf { it.actualSeconds }

    // A small, opt-in-feeling nudge: hit the weekly target and the next week's target rises gradually.
    LaunchedEffect(weeklySeconds, currentWeekStart) {
        val weekKey = currentWeekStart.toEpochDay()
        val adjustedWeek = preferences.getLong("last_goal_adjustment_week", Long.MIN_VALUE)
        if (weeklySeconds >= weeklyGoal * 60L && adjustedWeek != weekKey && weeklyGoal < 2400) {
            dailyGoal = (dailyGoal + 5).coerceAtMost(360)
            weeklyGoal = (weeklyGoal + 30).coerceAtMost(2400)
            preferences.edit()
                .putInt("daily_goal_minutes", dailyGoal)
                .putInt("weekly_goal_minutes", weeklyGoal)
                .putLong("last_goal_adjustment_week", weekKey)
                .apply()
        }
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(greeting(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Your day, in focus.", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("${JalaliDate.from(today).format()}  ·  ${today.format(DateTimeFormatter.ofPattern("EEEE, d MMM"))}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(if (activeTimer) if (TimerState.mode(context) == "BREAK") "Break in progress" else "Focus in progress" else "Ready for a focus session", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(if (activeTimer) "The timer keeps running when you leave the app." else "Start a quick session or plan what you're working on.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .75f))
                    }
                    Icon(if (activeTimer && TimerState.mode(context) == "BREAK") Icons.Default.Coffee else Icons.Default.PlayArrow, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                if (activeTimer) {
                    val over = elapsedSeconds >= targetSeconds
                    Text(formatClock(elapsedSeconds), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(if (over) "Target reached · ${formatClock(elapsedSeconds - targetSeconds)} overtime" else "${formatClock(targetSeconds - elapsedSeconds)} remaining", color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .8f))
                    LinearProgressIndicator(
                        progress = if (over) 1f else (elapsedSeconds.toFloat() / targetSeconds.coerceAtLeast(1L)).coerceIn(0f, 1f),
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .16f)
                    )
                    OutlinedButton(onClick = onFinishTimer, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) {
                        Icon(Icons.Default.Stop, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (TimerState.mode(context) == "BREAK") "Finish break" else "Finish and save session")
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = onQuickStart, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.PlayArrow, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Quick Start")
                        }
                        OutlinedButton(onClick = { showNewSession = true }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(6.dp))
                            Text("New Session")
                        }
                    }
                    TextButton(onClick = onStartBreak, modifier = Modifier.align(Alignment.End)) { Text("Start a break") }
                }
            }
        }

        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Today's focus", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${formatMinutes(todaySeconds)} studied · ${formatMinutes(goalSeconds)} goal", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { showGoalEditor = true }) { Text("Edit goal") }
                }
                LinearProgressIndicator(
                    progress = (todaySeconds.toFloat() / goalSeconds.coerceAtLeast(1L)).coerceIn(0f, 1f),
                    modifier = Modifier.fillMaxWidth().height(10.dp),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (todaySeconds >= goalSeconds) "Goal reached — nice work." else "${((goalSeconds - todaySeconds).coerceAtLeast(0L) / 60)} min to go", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("$todayCompletedTasks/${todayTasks.size} tasks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("This week", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                        Text(formatMinutes(weeklySeconds), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Weekly target", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                        Text(formatMinutes(weeklyGoal * 60L), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Activity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("Last 28 days", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
            ActivityHeatmap(sessions = sessions)
        }

        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Today's plan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onOpenTimebox) { Text("Open planner") }
                }
                val priorities = listOf(todayPlan?.priorityOne.orEmpty(), todayPlan?.priorityTwo.orEmpty(), todayPlan?.priorityThree.orEmpty()).filter { it.isNotBlank() }
                if (priorities.isNotEmpty()) {
                    priorities.forEachIndexed { index, priority ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                                    Text((index + 1).toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(priority, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                if (todayTasks.isEmpty()) {
                    if (priorities.isEmpty()) Text("Nothing planned yet. Give your day a shape.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    FilledTonalButton(onClick = onOpenTimebox) { Text(if (priorities.isEmpty()) "Plan today" else "Add tasks to priorities") }
                } else {
                    todayTasks.sortedWith(compareBy<PlannedTaskEntity> { it.startMinute ?: 1500 }.thenByDescending { it.priority }).take(5).forEach { task ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(if (task.completed) Icons.Default.CheckCircle else Icons.Default.ArrowForward, null, tint = if (task.completed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Column(Modifier.weight(1f)) {
                                Text(task.title, fontWeight = FontWeight.Medium)
                                Text("${task.category} · ${task.durationMinutes} min", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (task.startMinute != null) Text(formatTime(task.startMinute), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Calendar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenCalendar) { Text("Open calendar") }
        }
    }

    if (showNewSession) {
        NewStudySessionDialog(subjects = subjects, onDismiss = { showNewSession = false }) { subject, color, task, notes, tags, course, chapter, project ->
            onNewSession(subject, color, task, notes, tags, course, chapter, project)
            showNewSession = false
        }
    }
    if (showGoalEditor) {
        AlertDialog(
            onDismissRequest = { showGoalEditor = false },
            title = { Text("Study goals") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Daily goal: $dailyGoal minutes")
                    Slider(value = dailyGoal.toFloat(), onValueChange = { dailyGoal = it.toInt() }, valueRange = 15f..360f, steps = 22)
                    Text("Weekly goal: $weeklyGoal minutes")
                    Slider(value = weeklyGoal.toFloat(), onValueChange = { weeklyGoal = it.toInt() }, valueRange = 120f..2400f, steps = 37)
                    Text("When you meet your weekly target, Daymark suggests a small increase for the following week.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    preferences.edit().putInt("daily_goal_minutes", dailyGoal).putInt("weekly_goal_minutes", weeklyGoal).apply()
                    showGoalEditor = false
                }) { Text("Save goals") }
            },
            dismissButton = { TextButton(onClick = { showGoalEditor = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun ActivityHeatmap(sessions: List<StudySessionEntity>, days: Int = 28) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val intensity = (0 until days).map { offset ->
        val date = today.minusDays((days - 1 - offset).toLong())
        val seconds = sessions.filter { Instant.ofEpochMilli(it.startEpochMillis).atZone(zone).toLocalDate() == date }.sumOf { it.actualSeconds }
        date to seconds
    }
    val max = intensity.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            intensity.forEach { (date, seconds) ->
                val ratio = seconds.toFloat() / max
                val alpha = when {
                    seconds == 0L -> .08f
                    ratio < .25f -> .28f
                    ratio < .5f -> .48f
                    ratio < .75f -> .7f
                    else -> 1f
                }
                Box(
                    Modifier.weight(1f).aspectRatio(1f).background(MaterialTheme.colorScheme.primary.copy(alpha = alpha), RoundedCornerShape(4.dp)),
                    contentAlignment = Alignment.Center
                ) { }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${today.minusDays((days - 1).toLong()).dayOfMonth} ${today.minusDays((days - 1).toLong()).month.name.lowercase().take(3)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Today", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun NewStudySessionDialog(subjects: List<SubjectEntity>, onDismiss: () -> Unit, onStart: (String, String, String, String, String, String, String, String) -> Unit) {
    var subject by remember { mutableStateOf("General") }
    var chosenColor by remember { mutableStateOf<String?>(null) }
    val palette = listOf("#5277D8", "#0F9D8A", "#D58B37", "#8E63C7", "#D56B65", "#3986A8")
    var task by remember { mutableStateOf("") }
    var course by remember { mutableStateOf("") }
    var chapter by remember { mutableStateOf("") }
    var project by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New study session") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(subject, { subject = it; chosenColor = null }, label = { Text("Subject") }, singleLine = true)
                Text("Block color", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = chosenColor == null, onClick = { chosenColor = null }, label = { Text("Auto") })
                    palette.forEach { color ->
                        FilterChip(selected = chosenColor == color, onClick = { chosenColor = color }, label = {
                            Box(Modifier.size(14.dp).background(parseHexColor(color), CircleShape))
                        })
                    }
                }
                OutlinedTextField(task, { task = it }, label = { Text("What are you studying?") }, singleLine = true)
                OutlinedTextField(course, { course = it }, label = { Text("Course (optional)") }, singleLine = true)
                OutlinedTextField(chapter, { chapter = it }, label = { Text("Chapter (optional)") }, singleLine = true)
                OutlinedTextField(project, { project = it }, label = { Text("Project (optional)") }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes (optional)") }, minLines = 2)
                OutlinedTextField(tags, { tags = it }, label = { Text("Tags (comma separated)") }, singleLine = true)
            }
        },
        confirmButton = { Button(onClick = { val name = subject.ifBlank { "General" }; onStart(name, chosenColor ?: (subjects.firstOrNull { it.name.equals(name, true) }?.colorHex ?: suggestedSubjectColor(name)), task, notes, tags, course, chapter, project) }) { Text("Start timer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

fun parseHexColor(hex: String): Color = runCatching { Color(AndroidColor.parseColor(hex)) }.getOrDefault(Color(0xFF5277D8))
fun formatClock(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
fun formatMinutes(seconds: Long): String {
    val minutes = seconds / 60
    val hours = minutes / 60
    return if (hours > 0) "${hours}h ${minutes % 60}m" else "${minutes}m"
}
fun formatTime(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)
private fun greeting(): String = when (java.time.LocalTime.now().hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}
private fun LocalDate.saturdayBasedOffset(): Int = (dayOfWeek.value + 1) % 7

fun suggestedSubjectColor(subject: String): String {
    val palette = listOf("#5277D8", "#0F9D8A", "#D58B37", "#8E63C7", "#D56B65", "#3986A8")
    return palette[(subject.trim().lowercase().hashCode() and Int.MAX_VALUE) % palette.size]
}
