package com.sepehr.timebox

import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.sepehr.timebox.calendar.JalaliDate
import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.data.DailyPlanEntity
import com.sepehr.timebox.data.PlannedTaskEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun TimeboxScreen(
    modifier: Modifier = Modifier,
    selectedDate: LocalDate,
    onDateSelected: (LocalDate) -> Unit,
    database: AppDatabase,
    activeTimer: Boolean,
    onStartTask: (PlannedTaskEntity, String) -> Unit,
    onQuickStart: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val dayKey = selectedDate.toEpochDay()
    val tasks by database.plannedTaskDao().observeForDay(dayKey).collectAsState(initial = emptyList())
    val planFlow = remember(dayKey) { database.dailyPlanDao().observe(dayKey) }
    val plan by planFlow.collectAsState(initial = null)
    var p1 by remember(dayKey) { mutableStateOf("") }
    var p2 by remember(dayKey) { mutableStateOf("") }
    var p3 by remember(dayKey) { mutableStateOf("") }
    var brainDump by remember(dayKey) { mutableStateOf("") }
    var showTaskDialog by remember { mutableStateOf(false) }
    var taskStartMinute by remember { mutableStateOf<Int?>(null) }
    var taskDurationMinutes by remember { mutableIntStateOf(30) }
    var actionTask by remember { mutableStateOf<PlannedTaskEntity?>(null) }
    val hourHeight = rememberHourHeightState()
    val pageScroll = rememberScrollState()
    val zone = ZoneId.systemDefault()
    val context = LocalContext.current
    val timelineEvents = remember(tasks, selectedDate) {
        tasks.filter { it.startMinute != null }.map { task ->
            val start = selectedDate.atStartOfDay(zone).plusMinutes(task.startMinute!!.toLong()).toInstant().toEpochMilli()
            GridEvent(
                title = task.title,
                subtitle = context.getString(R.string.box_tb_task_meta, boxTbLabel(context, task.category), task.durationMinutes),
                startMillis = start,
                endMillis = start + task.durationMinutes * 60_000L,
                colorHex = categoryColor(task.category),
                done = task.completed,
                tag = task
            )
        }
    }
    var editingTask by remember { mutableStateOf<PlannedTaskEntity?>(null) }
    var showBrainDumpTask by remember { mutableStateOf(false) }

    LaunchedEffect(plan?.dateEpochDay) {
        p1 = plan?.priorityOne.orEmpty()
        p2 = plan?.priorityTwo.orEmpty()
        p3 = plan?.priorityThree.orEmpty()
        brainDump = plan?.brainDump.orEmpty()
    }
    fun savePlan() {
        scope.launch(Dispatchers.IO) {
            database.dailyPlanDao().save(DailyPlanEntity(dayKey, p1, p2, p3, brainDump))
        }
    }

    ScreenColumn(modifier, scrollState = pageScroll) {
        ScreenHeader(
            title = stringResource(R.string.box_tb_title),
            subtitle = JalaliDate.from(selectedDate).format(),
            trailing = {
                IconButton(onClick = { onDateSelected(selectedDate.minusDays(1)) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.box_tb_prev_day)) }
                IconButton(onClick = { onDateSelected(selectedDate.plusDays(1)) }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.box_tb_next_day)) }
            }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
            AssistChip(onClick = { onDateSelected(LocalDate.now()) }, label = { Text(stringResource(R.string.box_today)) })
            AssistChip(onClick = { showTaskDialog = true; taskStartMinute = null; taskDurationMinutes = 30 }, label = { Text(stringResource(R.string.box_tb_add_task)) }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) })
            AssistChip(onClick = { onQuickStart("General") }, enabled = !activeTimer, label = { Text(stringResource(R.string.box_tb_quick_focus)) }, leadingIcon = { Icon(Icons.Default.PlayArrow, null, Modifier.size(16.dp)) })
        }

        RoozyarCard {
            SectionHeader(stringResource(R.string.box_tb_top_priorities))
            PriorityField(1, p1, { p1 = it; savePlan() })
            PriorityField(2, p2, { p2 = it; savePlan() })
            PriorityField(3, p3, { p3 = it; savePlan() })
        }

        RoozyarCard {
            SectionHeader(stringResource(R.string.box_tb_brain_dump), trailing = { TextButton(onClick = { brainDump = ""; savePlan() }) { Text(stringResource(R.string.box_tb_clear)) } })
            OutlinedTextField(
                value = brainDump,
                onValueChange = { brainDump = it; savePlan() },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.box_tb_brain_dump_hint)) },
                minLines = 3,
                maxLines = 5
            )
            TextButton(onClick = { showBrainDumpTask = true }, enabled = brainDump.lines().any { it.isNotBlank() }) {
                Icon(Icons.Default.Add, null, Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text(stringResource(R.string.box_tb_create_from_dump))
            }
        }

        RoozyarCard {
            SectionHeader(stringResource(R.string.box_tb_your_tasks), supporting = stringResource(R.string.box_tb_done_count, tasks.count { it.completed }, tasks.size))
            val unscheduled = tasks.filter { it.startMinute == null }
            if (unscheduled.isEmpty()) {
                EmptyHint(if (tasks.isEmpty()) stringResource(R.string.box_tb_no_tasks) else stringResource(R.string.box_tb_all_scheduled))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Space.tight)) {
                    unscheduled.forEach { task ->
                        TaskCard(task, activeTimer, canStartFocus = task.trackAsStudy, onToggle = { scope.launch(Dispatchers.IO) { database.plannedTaskDao().setCompleted(task.id, !task.completed) } }, onStart = { onStartTask(task, task.category) }, onEdit = { editingTask = task }, onDelete = { scope.launch(Dispatchers.IO) { database.plannedTaskDao().delete(task.id) } })
                    }
                }
            }
        }

        RoutinesCard(database)

        RoozyarCard(contentPadding = PaddingValues(0.dp), verticalSpacing = 0.dp) {
            Column(Modifier.padding(start = Space.card, end = Space.card, top = Space.card, bottom = Space.tight), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionHeader(stringResource(R.string.box_tb_day_timeline))
                Text(stringResource(R.string.box_tb_timeline_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TimeGrid(
                dates = listOf(selectedDate),
                events = timelineEvents,
                hourHeight = hourHeight.value,
                onHourHeightChange = { hourHeight.value = it },
                scrollState = pageScroll,
                selfScroll = false,
                startHour = 6,
                endHour = 24,
                showDayHeader = false,
                onEventClick = { event -> actionTask = event.tag as? PlannedTaskEntity },
                onRangeSelected = { _, startMinute, durationMinutes ->
                    taskStartMinute = startMinute
                    taskDurationMinutes = durationMinutes
                    showTaskDialog = true
                }
            )
        }
    }

    if (showTaskDialog) {
        TaskEditorDialog(
            initial = null,
            initialDateEpochDay = dayKey,
            initialMinute = taskStartMinute,
            initialDurationMinutes = taskDurationMinutes,
            onDismiss = { showTaskDialog = false },
            onSave = { task -> scope.launch(Dispatchers.IO) { database.plannedTaskDao().insert(task) }; showTaskDialog = false }
        )
    }
    editingTask?.let { task ->
        TaskEditorDialog(
            initial = task,
            initialDateEpochDay = dayKey,
            initialMinute = task.startMinute,
            initialDurationMinutes = task.durationMinutes,
            onDismiss = { editingTask = null },
            onSave = { edited -> scope.launch(Dispatchers.IO) { database.plannedTaskDao().update(edited.id, edited.title, edited.description, edited.category, edited.dateEpochDay, edited.startMinute, edited.durationMinutes, edited.priority, edited.trackAsStudy) }; editingTask = null }
        )
    }
    actionTask?.let { task ->
        TaskActionsDialog(
            task = task,
            activeTimer = activeTimer,
            onToggle = { scope.launch(Dispatchers.IO) { database.plannedTaskDao().setCompleted(task.id, !task.completed) } },
            onStart = { onStartTask(task, task.category) },
            onEdit = { editingTask = task },
            onDelete = { scope.launch(Dispatchers.IO) { database.plannedTaskDao().delete(task.id) } },
            onDismiss = { actionTask = null }
        )
    }
    if (showBrainDumpTask) {
        val lines = brainDump.lines().map { it.trim().removePrefix("- ").removePrefix("• ") }.filter { it.isNotBlank() }
        AlertDialog(
            onDismissRequest = { showBrainDumpTask = false },
            title = { Text(stringResource(R.string.box_create_tasks)) },
            text = { Text(stringResource(R.string.box_tb_dump_confirm, lines.size)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch(Dispatchers.IO) {
                        lines.forEach { database.plannedTaskDao().insert(PlannedTaskEntity(title = it, category = "Personal", dateEpochDay = dayKey)) }
                    }
                    showBrainDumpTask = false
                }) { Text(stringResource(R.string.box_create_tasks)) }
            },
            dismissButton = { TextButton(onClick = { showBrainDumpTask = false }) { Text(stringResource(R.string.box_cancel)) } }
        )
    }
}

@Composable
private fun PriorityField(number: Int, value: String, onValueChange: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NumberBadge(number, size = 28.dp)
        OutlinedTextField(value, onValueChange, modifier = Modifier.weight(1f), placeholder = { Text(stringResource(R.string.box_tb_priority_n, number)) }, singleLine = true)
    }
}

@Composable
private fun TaskCard(
    task: PlannedTaskEntity,
    activeTimer: Boolean,
    compact: Boolean = false,
    canStartFocus: Boolean = true,
    onToggle: () -> Unit,
    onStart: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val categoryLabel = boxTbLabel(context, task.category)
    AccentCard(accent = parseHexColor(categoryColor(task.category)), inset = true, compact = compact) {
        IconButton(onClick = onToggle, modifier = Modifier.size(32.dp)) {
            Icon(
                if (task.completed) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = if (task.completed) stringResource(R.string.box_mark_not_done) else stringResource(R.string.box_mark_done),
                tint = if (task.completed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                task.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                textDecoration = if (task.completed) TextDecoration.LineThrough else null,
                color = if (task.completed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (task.routineId != null) {
                    Icon(Icons.Default.Repeat, stringResource(R.string.routine_repeat_desc), Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                }
                Text(if (task.priority > 0) stringResource(R.string.box_tb_task_meta_p, categoryLabel, task.durationMinutes, task.priority) else stringResource(R.string.box_tb_task_meta, categoryLabel, task.durationMinutes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (canStartFocus) {
            IconButton(onClick = onStart, enabled = !activeTimer, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.PlayArrow, stringResource(R.string.box_tb_start_focus_desc), tint = if (activeTimer) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .4f) else MaterialTheme.colorScheme.primary) }
        }
        IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Edit, stringResource(R.string.box_tb_edit_task_desc), modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Delete, stringResource(R.string.box_tb_delete_task_desc), modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error) }
    }
}

@Composable
internal fun TaskActionsDialog(
    task: PlannedTaskEntity,
    activeTimer: Boolean,
    onToggle: () -> Unit,
    onStart: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val categoryLabel = boxTbLabel(context, task.category)
    val whenText = task.startMinute?.let(::formatTime) ?: stringResource(R.string.box_tb_unscheduled)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(task.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.box_tb_task_when, categoryLabel, whenText, task.durationMinutes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (task.description.isNotBlank()) Text(task.description, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(Space.tight))
                TextButton(onClick = { onToggle(); onDismiss() }) {
                    Icon(if (task.completed) Icons.Default.RadioButtonUnchecked else Icons.Default.CheckCircle, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (task.completed) stringResource(R.string.box_mark_not_done) else stringResource(R.string.box_mark_done))
                }
                if (task.trackAsStudy) {
                    TextButton(onClick = { onStart(); onDismiss() }, enabled = !activeTimer) {
                        Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.box_tb_start_focus))
                    }
                }
                TextButton(onClick = { onEdit(); onDismiss() }) {
                    Icon(Icons.Default.Edit, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.box_edit))
                }
                TextButton(onClick = { onDelete(); onDismiss() }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.box_delete))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.box_tb_close)) } }
    )
}

@Composable
internal fun TaskEditorDialog(
    initial: PlannedTaskEntity?,
    initialDateEpochDay: Long,
    initialMinute: Int?,
    initialDurationMinutes: Int = 30,
    onDismiss: () -> Unit,
    onSave: (PlannedTaskEntity) -> Unit
) {
    var title by remember(initial?.id, initialMinute, initialDurationMinutes) { mutableStateOf(initial?.title.orEmpty()) }
    var description by remember(initial?.id, initialMinute, initialDurationMinutes) { mutableStateOf(initial?.description.orEmpty()) }
    var category by remember(initial?.id, initialMinute, initialDurationMinutes) { mutableStateOf(initial?.category ?: "Personal") }
    var duration by remember(initial?.id, initialMinute, initialDurationMinutes) { mutableStateOf((initial?.durationMinutes ?: initialDurationMinutes).toString()) }
    var priority by remember(initial?.id, initialMinute, initialDurationMinutes) { mutableIntStateOf(initial?.priority ?: 0) }
    var trackAsStudy by remember(initial?.id, initialMinute, initialDurationMinutes) { mutableStateOf(initial?.trackAsStudy ?: false) }
    var time by remember(initial?.id, initialMinute, initialDurationMinutes) { mutableStateOf(initial?.startMinute?.let(::formatTime) ?: initialMinute?.let(::formatTime).orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) stringResource(R.string.box_tb_new_task) else stringResource(R.string.box_tb_edit_task)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.box_task)) }, singleLine = true)
                OutlinedTextField(category, { category = it }, label = { Text(stringResource(R.string.box_tb_category_subject)) }, singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text(stringResource(R.string.box_notes)) }, minLines = 2)
                OutlinedTextField(duration, { duration = it.filter(Char::isDigit).take(3) }, label = { Text(stringResource(R.string.box_tb_estimated_minutes)) }, singleLine = true)
                OutlinedTextField(time, { time = it }, label = { Text(stringResource(R.string.box_tb_start_time_optional)) }, singleLine = true, placeholder = { Text(stringResource(R.string.box_tb_time_example)) })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = trackAsStudy, onCheckedChange = { trackAsStudy = it })
                    Text(stringResource(R.string.box_tb_track_study), style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.box_tb_priority), modifier = Modifier.weight(1f))
                    (0..3).forEach { value ->
                        FilterChip(selected = priority == value, onClick = { priority = value }, label = { Text(if (value == 0) "—" else stringResource(R.string.box_priority_short, value)) })
                        Spacer(Modifier.width(3.dp))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val startMinute = parseTimeInput(time)
                val entity = PlannedTaskEntity(
                    id = initial?.id ?: 0L,
                    title = title.trim(),
                    description = description,
                    category = category.ifBlank { "Personal" },
                    dateEpochDay = initial?.dateEpochDay ?: initialDateEpochDay,
                    startMinute = startMinute,
                    durationMinutes = duration.toIntOrNull()?.coerceIn(15, 960) ?: 30,
                    priority = priority,
                    completed = initial?.completed ?: false,
                    brainDump = false,
                    trackAsStudy = trackAsStudy,
                    createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                    routineId = initial?.routineId
                )
                if (entity.title.isNotBlank()) onSave(entity)
            }, enabled = title.isNotBlank()) { Text(stringResource(R.string.box_tb_save_task)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.box_cancel)) } }
    )
}

internal fun boxTbLabel(context: Context, name: String): String = when (name.lowercase()) {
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

internal fun parseTimeInput(value: String): Int? = runCatching {
    val parts = value.split(":")
    val hour = parts[0].toInt()
    val minute = parts[1].toInt()
    (hour * 60 + minute).takeIf { hour in 0..23 && minute in 0..59 }
}.getOrNull()
