package com.sepehr.timebox

import androidx.compose.material.icons.automirrored.filled.ArrowForward
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sepehr.timebox.calendar.JalaliDate
import com.sepehr.timebox.data.PlannedTaskEntity
import com.sepehr.timebox.data.AppDatabase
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
    onFinishTimer: () -> Unit,
    database: AppDatabase,
    onStartTask: (PlannedTaskEntity, String) -> Unit
) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("daymark_settings", 0) }
    var dailyGoal by remember { mutableIntStateOf(preferences.getInt("daily_goal_minutes", 90)) }
    var weeklyGoal by remember { mutableIntStateOf(preferences.getInt("weekly_goal_minutes", 600)) }
    var showNewSession by remember { mutableStateOf(false) }
    var showGoalEditor by remember { mutableStateOf(false) }
    val entryActions = rememberEntryActionState()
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

    val isBreak = activeTimer && TimerState.mode(context) == "BREAK"

    ScreenColumn(modifier) {
        ScreenHeader(
            overline = greeting(),
            title = stringResource(R.string.dash_title),
            subtitle = "${JalaliDate.from(today).format()}  ·  ${today.format(DateTimeFormatter.ofPattern("EEEE, d MMM"))}",
            trailing = { RoozyarMark(size = 44.dp) }
        )

        RoozyarCard(tone = CardTone.Hero) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(if (activeTimer) (if (isBreak) stringResource(R.string.dash_break_in_progress) else stringResource(R.string.dash_focus_in_progress)) else stringResource(R.string.dash_ready_focus), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(if (activeTimer) stringResource(R.string.dash_timer_keeps_running) else stringResource(R.string.dash_start_or_plan), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .75f))
                }
                Icon(if (isBreak) Icons.Default.Coffee else Icons.Default.PlayArrow, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            if (activeTimer) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.gap)) {
                    CircularTimerClock(
                        modifier = Modifier.size(158.dp),
                        elapsedSeconds = elapsedSeconds,
                        targetSeconds = targetSeconds,
                        accent = if (isBreak) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.tight)) {
                        Text(if (isBreak) stringResource(R.string.dash_break_timer) else stringResource(R.string.dash_focus_timer), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(stringResource(R.string.dash_target, formatClock(targetSeconds)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .75f))
                        OutlinedButton(onClick = onFinishTimer, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) {
                            Icon(Icons.Default.Stop, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (isBreak) stringResource(R.string.dash_finish_break) else stringResource(R.string.dash_finish_session), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onQuickStart, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.dash_quick_start))
                    }
                    OutlinedButton(onClick = { showNewSession = true }, modifier = Modifier.weight(1f), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.dash_new_session))
                    }
                }
                TextButton(onClick = onStartBreak, modifier = Modifier.align(Alignment.End), colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) { Text(stringResource(R.string.dash_start_break)) }
            }
        }

        RoozyarCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.dash_todays_focus), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.dash_studied_goal, formatMinutes(todaySeconds), formatMinutes(goalSeconds)), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { showGoalEditor = true }) { Text(stringResource(R.string.dash_edit_goal)) }
            }
            ProgressBar(progress = todaySeconds.toFloat() / goalSeconds.coerceAtLeast(1L), height = 10.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (todaySeconds >= goalSeconds) stringResource(R.string.dash_goal_reached) else stringResource(R.string.dash_min_to_go, ((goalSeconds - todaySeconds).coerceAtLeast(0L) / 60).toInt()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.dash_tasks_count, todayCompletedTasks, todayTasks.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Hairline()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(stringResource(R.string.dash_this_week), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    Text(formatMinutes(weeklySeconds), style = MaterialTheme.typography.titleLarge)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(stringResource(R.string.dash_weekly_target), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    Text(formatMinutes(weeklyGoal * 60L), style = MaterialTheme.typography.titleLarge)
                }
            }
        }

        RoozyarCard {
            SectionHeader(stringResource(R.string.dash_activity), supporting = stringResource(R.string.dash_past_year))
            ActivityHeatmap(sessions = sessions, tasks = tasks)
        }

        RoozyarCard {
            SectionHeader(stringResource(R.string.dash_todays_plan), trailing = { TextButton(onClick = onOpenTimebox) { Text(stringResource(R.string.dash_open_planner)) } })
            val priorities = listOf(todayPlan?.priorityOne.orEmpty(), todayPlan?.priorityTwo.orEmpty(), todayPlan?.priorityThree.orEmpty()).filter { it.isNotBlank() }
            if (priorities.isNotEmpty()) {
                priorities.forEachIndexed { index, priority ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NumberBadge(index + 1, size = 24.dp)
                        Text(priority, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                }
            }
            if (todayTasks.isEmpty()) {
                if (priorities.isEmpty()) EmptyHint(stringResource(R.string.dash_nothing_planned))
                FilledTonalButton(onClick = onOpenTimebox) { Text(if (priorities.isEmpty()) stringResource(R.string.dash_plan_today) else stringResource(R.string.dash_add_tasks_priorities)) }
            } else {
                if (priorities.isNotEmpty()) Hairline()
                todayTasks.sortedWith(compareBy<PlannedTaskEntity> { it.startMinute ?: 1500 }.thenByDescending { it.priority }).take(5).forEach { task ->
                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { entryActions.open(task) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(if (task.completed) Icons.Default.CheckCircle else Icons.AutoMirrored.Filled.ArrowForward, null, tint = if (task.completed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        Column(Modifier.weight(1f)) {
                            Text(task.title, fontWeight = FontWeight.Medium)
                            Text(stringResource(R.string.dash_category_duration, task.category, task.durationMinutes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (task.startMinute != null) Text(formatTime(task.startMinute), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        RoozyarCard(onClick = onOpenCalendar) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.dash_calendar), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.dash_calendar_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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
            title = { Text(stringResource(R.string.dash_study_goals)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.dash_daily_goal, dailyGoal))
                    Slider(value = dailyGoal.toFloat(), onValueChange = { dailyGoal = it.toInt() }, valueRange = 15f..360f, steps = 22)
                    Text(stringResource(R.string.dash_weekly_goal, weeklyGoal))
                    Slider(value = weeklyGoal.toFloat(), onValueChange = { weeklyGoal = it.toInt() }, valueRange = 120f..2400f, steps = 37)
                    Text(stringResource(R.string.dash_goal_increase_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    preferences.edit().putInt("daily_goal_minutes", dailyGoal).putInt("weekly_goal_minutes", weeklyGoal).apply()
                    showGoalEditor = false
                }) { Text(stringResource(R.string.dash_save_goals)) }
            },
            dismissButton = { TextButton(onClick = { showGoalEditor = false }) { Text(stringResource(R.string.dash_cancel)) } }
        )
    }

    EntryActionDialogs(entryActions, database, activeTimer, onStartTask)
}

/** The year grid scrolls and lays out left to right in both languages, so it keeps a fixed layout direction. */
@Composable
fun ActivityHeatmap(sessions: List<StudySessionEntity>, tasks: List<PlannedTaskEntity> = emptyList()) {
    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
        ActivityHeatmapContent(sessions, tasks)
    }
}

@Composable
private fun ActivityHeatmapContent(sessions: List<StudySessionEntity>, tasks: List<PlannedTaskEntity>) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val startDate = today.minusWeeks(52).let { it.minusDays(it.saturdayBasedOffset().toLong()) }
    val weeks = remember(today) {
        (0 until 53).map { week ->
            (0..6).map { day -> startDate.plusDays((week * 7L) + day) }
        }
    }
    val studySecondsByDate = remember(sessions, today) {
        sessions.filter { it.actualSeconds > 0L }
            .groupBy { Instant.ofEpochMilli(it.startEpochMillis).atZone(zone).toLocalDate() }
            .mapValues { (_, daySessions) -> daySessions.sumOf { it.actualSeconds } }
    }
    val plannedStudyTasksByDate = remember(tasks, today) {
        tasks.filter { it.trackAsStudy && !it.completed && it.dateEpochDay > today.toEpochDay() }
            .groupBy { LocalDate.ofEpochDay(it.dateEpochDay) }
            .mapValues { it.value.size }
    }
    val activeDates = studySecondsByDate.filterValues { it > 0L }.keys
    val activeDayCount = activeDates.count { !it.isAfter(today) }
    val totalSeconds = studySecondsByDate.filterKeys { !it.isAfter(today) }.values.sum()
    val dailyAverage = if (activeDayCount == 0) 0L else totalSeconds / activeDayCount

    val currentStreak = remember(activeDates, today) {
        var cursor = if (today in activeDates) today else today.minusDays(1)
        var count = 0
        while (cursor in activeDates) {
            count++
            cursor = cursor.minusDays(1)
        }
        count
    }
    val longestStreak = remember(activeDates, today, startDate) {
        var best = 0
        var current = 0
        var date = startDate
        while (!date.isAfter(today)) {
            if (date in activeDates) {
                current++
                best = maxOf(best, current)
            } else current = 0
            date = date.plusDays(1)
        }
        best
    }

    val heatmapScroll = rememberScrollState()
    LaunchedEffect(heatmapScroll.maxValue) {
        heatmapScroll.scrollTo(heatmapScroll.maxValue)
    }
    var selectedDay by remember { mutableStateOf<LocalDate?>(null) }
    val emptyCell = MaterialTheme.colorScheme.surfaceVariant
    val plannedCell = MaterialTheme.colorScheme.outlineVariant
    val progressColor = MaterialTheme.colorScheme.tertiary
    // Explicit line height: the default text style's 24sp line height was clipping these tiny labels.
    val heatmapLabelStyle = TextStyle(fontSize = 9.sp, lineHeight = 10.sp)
    val ramp = listOf(.35f, .6f, .82f, 1f).map { lerp(emptyCell, progressColor, it) }
    // Jalali month name above the first week that contains the 1st of a Persian month.
    val monthLabels = remember(weeks) {
        weeks.map { week ->
            week.map { JalaliDate.from(it) }.firstOrNull { it.day == 1 }?.let { JalaliDate.monthName(it.month) }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.width(32.dp)) {
                Spacer(Modifier.height(15.dp))
                (0..6).map { if (it % 2 == 0) JalaliDate.weekdayShort(it) else "" }.forEach { label ->
                    Box(Modifier.height(13.dp).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                        if (label.isNotEmpty()) Text(label, modifier = Modifier.wrapContentHeight(Alignment.CenterVertically, unbounded = true), style = heatmapLabelStyle, maxLines = 1, softWrap = false, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(
                Modifier.horizontalScroll(heatmapScroll),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                weeks.forEachIndexed { weekIndex, week ->
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(Modifier.width(10.dp).height(12.dp), contentAlignment = Alignment.CenterStart) {
                            monthLabels[weekIndex]?.let { label ->
                                Text(label, modifier = Modifier.requiredWidth(46.dp).wrapContentHeight(Alignment.CenterVertically, unbounded = true), style = heatmapLabelStyle, maxLines = 1, softWrap = false, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        week.forEach { date ->
                            val seconds = studySecondsByDate[date] ?: 0L
                            val future = date.isAfter(today)
                            val planned = (plannedStudyTasksByDate[date] ?: 0) > 0
                            val cellColor = when {
                                future && planned -> plannedCell
                                future -> emptyCell.copy(alpha = .4f)
                                seconds <= 0L -> emptyCell
                                seconds < 30 * 60L -> ramp[0]
                                seconds < 60 * 60L -> ramp[1]
                                seconds < 120 * 60L -> ramp[2]
                                else -> ramp[3]
                            }
                            Box(
                                Modifier.size(10.dp)
                                    .background(cellColor, RoundedCornerShape(2.dp))
                                    .clickable { selectedDay = date }
                            )
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dash_plan), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.padding(start = 4.dp, end = 8.dp).size(10.dp).background(plannedCell, RoundedCornerShape(2.dp)))
            Text(stringResource(R.string.dash_less), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(5.dp))
            (listOf(emptyCell) + ramp).forEach { color ->
                Box(Modifier.padding(end = 3.dp).size(10.dp).background(color, RoundedCornerShape(2.dp)))
            }
            Spacer(Modifier.width(2.dp))
            Text(stringResource(R.string.dash_more), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            HeatmapStat(stringResource(R.string.dash_current_streak), stringResource(R.string.dash_days_short, currentStreak))
            HeatmapStat(stringResource(R.string.dash_longest), stringResource(R.string.dash_days_short, longestStreak))
            HeatmapStat(stringResource(R.string.dash_active_days), activeDayCount.toString())
            HeatmapStat(stringResource(R.string.dash_avg_active_day), formatMinutes(dailyAverage))
        }
    }

    selectedDay?.let { date ->
        val seconds = studySecondsByDate[date] ?: 0L
        val plannedCount = plannedStudyTasksByDate[date] ?: 0
        AlertDialog(
            onDismissRequest = { selectedDay = null },
            title = { Text("${JalaliDate.from(date).format()} · ${date.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.dash_study_time, formatMinutes(seconds)))
                    if (plannedCount > 0) Text(stringResource(R.string.dash_planned_blocks, plannedCount))
                    if (seconds == 0L && plannedCount == 0) Text(stringResource(R.string.dash_no_activity), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { selectedDay = null }) { Text(stringResource(R.string.dash_close)) } }
        )
    }
}

@Composable
private fun HeatmapStat(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, fontSize = 9.sp)
    }
}

@Composable
private fun CircularTimerClock(
    modifier: Modifier,
    elapsedSeconds: Long,
    targetSeconds: Long,
    accent: Color
) {
    val over = elapsedSeconds >= targetSeconds
    val remaining = (targetSeconds - elapsedSeconds).coerceAtLeast(0L)
    val progress = (elapsedSeconds.toFloat() / targetSeconds.coerceAtLeast(1L)).coerceIn(0f, 1f)
    val track = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .16f)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = 10.dp.toPx()
            val diameter = size.minDimension - stroke
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)
            drawArc(
                color = track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = accent,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerRadius = size.minDimension / 2f - stroke / 2f
            for (tick in 0 until 60) {
                val angle = Math.toRadians((tick * 6.0) - 90.0)
                val major = tick % 5 == 0
                val innerRadius = outerRadius - if (major) 7.dp.toPx() else 3.dp.toPx()
                val start = Offset(center.x + kotlin.math.cos(angle).toFloat() * innerRadius, center.y + kotlin.math.sin(angle).toFloat() * innerRadius)
                val end = Offset(center.x + kotlin.math.cos(angle).toFloat() * outerRadius, center.y + kotlin.math.sin(angle).toFloat() * outerRadius)
                drawLine(color = track.copy(alpha = if (major) .95f else .55f), start = start, end = end, strokeWidth = if (major) 1.4.dp.toPx() else .8.dp.toPx())
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(formatClock(elapsedSeconds), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1)
            Text(stringResource(R.string.dash_elapsed), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .7f), fontSize = 9.sp)
            Text(
                if (over) stringResource(R.string.dash_over, formatClock(elapsedSeconds - targetSeconds)) else stringResource(R.string.dash_left, formatClock(remaining)),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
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
        title = { Text(stringResource(R.string.dash_new_study_session)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(subject, { subject = it; chosenColor = null }, label = { Text(stringResource(R.string.dash_subject)) }, singleLine = true)
                Text(stringResource(R.string.dash_block_color), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = chosenColor == null, onClick = { chosenColor = null }, label = { Text(stringResource(R.string.dash_auto)) })
                    palette.forEach { color ->
                        FilterChip(selected = chosenColor == color, onClick = { chosenColor = color }, label = {
                            Box(Modifier.size(14.dp).background(parseHexColor(color), CircleShape))
                        })
                    }
                }
                OutlinedTextField(task, { task = it }, label = { Text(stringResource(R.string.dash_what_studying)) }, singleLine = true)
                OutlinedTextField(course, { course = it }, label = { Text(stringResource(R.string.dash_course_optional)) }, singleLine = true)
                OutlinedTextField(chapter, { chapter = it }, label = { Text(stringResource(R.string.dash_chapter_optional)) }, singleLine = true)
                OutlinedTextField(project, { project = it }, label = { Text(stringResource(R.string.dash_project_optional)) }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.dash_notes_optional)) }, minLines = 2)
                OutlinedTextField(tags, { tags = it }, label = { Text(stringResource(R.string.dash_tags_hint)) }, singleLine = true)
            }
        },
        confirmButton = { Button(onClick = { val name = subject.ifBlank { "General" }; onStart(name, chosenColor ?: (subjects.firstOrNull { it.name.equals(name, true) }?.colorHex ?: suggestedSubjectColor(name)), task, notes, tags, course, chapter, project) }) { Text(stringResource(R.string.dash_start_timer)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dash_cancel)) } }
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
    val rest = minutes % 60
    // No Context here, so the unit words follow the language AppLanguage set as the default locale.
    if (java.util.Locale.getDefault().language == "fa") {
        return when {
            hours > 0 && rest > 0 -> "$hours ساعت و $rest دقیقه"
            hours > 0 -> "$hours ساعت"
            else -> "$minutes دقیقه"
        }
    }
    return if (hours > 0) "${hours}h ${rest}m" else "${minutes}m"
}
fun formatTime(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)
@Composable
private fun greeting(): String = when (java.time.LocalTime.now().hour) {
    in 5..11 -> stringResource(R.string.dash_good_morning)
    in 12..16 -> stringResource(R.string.dash_good_afternoon)
    else -> stringResource(R.string.dash_good_evening)
}
private fun LocalDate.saturdayBasedOffset(): Int = (dayOfWeek.value + 1) % 7

fun suggestedSubjectColor(subject: String): String {
    val palette = listOf("#5277D8", "#0F9D8A", "#D58B37", "#8E63C7", "#D56B65", "#3986A8")
    return palette[(subject.trim().lowercase().hashCode() and Int.MAX_VALUE) % palette.size]
}
