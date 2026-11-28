package com.sepehr.timebox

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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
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
    var dragStartIndex by remember(dayKey) { mutableIntStateOf(-1) }
    var dragEndIndex by remember(dayKey) { mutableIntStateOf(-1) }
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

    ScreenColumn(modifier) {
        ScreenHeader(
            title = "Time Box",
            subtitle = JalaliDate.from(selectedDate).format(),
            trailing = {
                IconButton(onClick = { onDateSelected(selectedDate.minusDays(1)) }) { Icon(Icons.Default.ArrowBack, "Previous day") }
                IconButton(onClick = { onDateSelected(selectedDate.plusDays(1)) }) { Icon(Icons.Default.ArrowForward, "Next day") }
            }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
            AssistChip(onClick = { onDateSelected(LocalDate.now()) }, label = { Text("Today") })
            AssistChip(onClick = { showTaskDialog = true; taskStartMinute = null; taskDurationMinutes = 30 }, label = { Text("Add task") }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) })
            AssistChip(onClick = { onQuickStart("General") }, enabled = !activeTimer, label = { Text("Quick focus") }, leadingIcon = { Icon(Icons.Default.PlayArrow, null, Modifier.size(16.dp)) })
        }

        DaymarkCard {
            SectionHeader("Top priorities")
            PriorityField(1, p1, { p1 = it; savePlan() })
            PriorityField(2, p2, { p2 = it; savePlan() })
            PriorityField(3, p3, { p3 = it; savePlan() })
        }

        DaymarkCard {
            SectionHeader("Brain dump", trailing = { TextButton(onClick = { brainDump = ""; savePlan() }) { Text("Clear") } })
            OutlinedTextField(
                value = brainDump,
                onValueChange = { brainDump = it; savePlan() },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Get everything out of your head…") },
                minLines = 3,
                maxLines = 5
            )
            TextButton(onClick = { showBrainDumpTask = true }, enabled = brainDump.lines().any { it.isNotBlank() }) {
                Icon(Icons.Default.Add, null, Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("Create tasks from brain dump lines")
            }
        }

        DaymarkCard {
            SectionHeader("Your tasks", supporting = "${tasks.count { it.completed }}/${tasks.size} done")
            val unscheduled = tasks.filter { it.startMinute == null }
            if (unscheduled.isEmpty()) {
                EmptyHint(if (tasks.isEmpty()) "No tasks yet. Add a task, or tap a half-hour slot below to time-box it." else "Everything is on the timeline. Add a task above, or tap a slot below.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Space.tight)) {
                    unscheduled.forEach { task ->
                        TaskCard(task, activeTimer, canStartFocus = task.trackAsStudy, onToggle = { scope.launch(Dispatchers.IO) { database.plannedTaskDao().setCompleted(task.id, !task.completed) } }, onStart = { onStartTask(task, task.category) }, onEdit = { editingTask = task }, onDelete = { scope.launch(Dispatchers.IO) { database.plannedTaskDao().delete(task.id) } })
                    }
                }
            }
        }

        DaymarkCard {
            SectionHeader("Day timeline")
            Text("Tap a half-hour row for a 30-minute block, or long-press and drag across rows to select a longer time range.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val slotHeight = 48.dp
            val slotHeightPx = with(LocalDensity.current) { slotHeight.toPx() }
            Box(
                Modifier.fillMaxWidth().pointerInput(dayKey, slotHeightPx) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { offset ->
                            val index = (offset.y / slotHeightPx).toInt().coerceIn(0, 31)
                            dragStartIndex = index
                            dragEndIndex = index
                        },
                        onDrag = { change, _ ->
                            dragEndIndex = (change.position.y / slotHeightPx).toInt().coerceIn(0, 31)
                            change.consume()
                        },
                        onDragEnd = {
                            if (dragStartIndex >= 0) {
                                val first = minOf(dragStartIndex, dragEndIndex).coerceIn(0, 31)
                                val last = maxOf(dragStartIndex, dragEndIndex).coerceIn(first, 31)
                                taskStartMinute = 7 * 60 + first * 30
                                taskDurationMinutes = (last - first + 1) * 30
                                showTaskDialog = true
                            }
                            dragStartIndex = -1
                            dragEndIndex = -1
                        },
                        onDragCancel = {
                            dragStartIndex = -1
                            dragEndIndex = -1
                        }
                    )
                }
            ) {
                Column {
                    for (slotIndex in 0 until 32) {
                        val minute = 7 * 60 + slotIndex * 30
                        val atSlot = tasks.filter { it.startMinute == minute }
                        val firstSelected = if (dragStartIndex >= 0) minOf(dragStartIndex, dragEndIndex) else -1
                        val lastSelected = if (dragStartIndex >= 0) maxOf(dragStartIndex, dragEndIndex) else -1
                        val isSelected = slotIndex in firstSelected..lastSelected && firstSelected >= 0
                        Row(Modifier.fillMaxWidth().height(slotHeight), verticalAlignment = Alignment.CenterVertically) {
                            Text(formatTime(minute), modifier = Modifier.width(54.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (atSlot.isEmpty()) {
                                Surface(
                                    modifier = Modifier.weight(1f).fillMaxHeight().padding(vertical = 2.dp)
                                        .clickable {
                                            taskStartMinute = minute
                                            taskDurationMinutes = 30
                                            showTaskDialog = true
                                        },
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Add, null, tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(7.dp))
                                        Text(if (isSelected) "Selected" else "Add a time block", color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            } else {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    atSlot.forEach { task ->
                                        TaskCard(task, activeTimer, compact = true, canStartFocus = task.trackAsStudy, onToggle = { scope.launch(Dispatchers.IO) { database.plannedTaskDao().setCompleted(task.id, !task.completed) } }, onStart = { onStartTask(task, task.category) }, onEdit = { editingTask = task }, onDelete = { scope.launch(Dispatchers.IO) { database.plannedTaskDao().delete(task.id) } })
                                    }
                                }
                            }
                        }
                    }
                }
            }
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
    if (showBrainDumpTask) {
        val lines = brainDump.lines().map { it.trim().removePrefix("- ").removePrefix("• ") }.filter { it.isNotBlank() }
        AlertDialog(
            onDismissRequest = { showBrainDumpTask = false },
            title = { Text("Create tasks") },
            text = { Text("Create ${lines.size} unscheduled tasks from the non-empty lines in your brain dump?") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch(Dispatchers.IO) {
                        lines.forEach { database.plannedTaskDao().insert(PlannedTaskEntity(title = it, category = "Personal", dateEpochDay = dayKey)) }
                    }
                    showBrainDumpTask = false
                }) { Text("Create tasks") }
            },
            dismissButton = { TextButton(onClick = { showBrainDumpTask = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PriorityField(number: Int, value: String, onValueChange: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NumberBadge(number, size = 28.dp)
        OutlinedTextField(value, onValueChange, modifier = Modifier.weight(1f), placeholder = { Text("Priority $number") }, singleLine = true)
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
    AccentCard(accent = parseHexColor(categoryColor(task.category)), inset = true, compact = compact) {
        IconButton(onClick = onToggle, modifier = Modifier.size(32.dp)) {
            Icon(
                if (task.completed) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = if (task.completed) "Mark as not done" else "Mark as done",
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
            Text("${task.category} · ${task.durationMinutes} min${if (task.priority > 0) " · P${task.priority}" else ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (canStartFocus) {
            IconButton(onClick = onStart, enabled = !activeTimer, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.PlayArrow, "Start study focus session", tint = if (activeTimer) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .4f) else MaterialTheme.colorScheme.primary) }
        }
        IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Edit, "Edit task", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Delete, "Delete task", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun TaskEditorDialog(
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
        title = { Text(if (initial == null) "New task" else "Edit task") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Task") }, singleLine = true)
                OutlinedTextField(category, { category = it }, label = { Text("Category / subject") }, singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text("Notes") }, minLines = 2)
                OutlinedTextField(duration, { duration = it.filter(Char::isDigit).take(3) }, label = { Text("Estimated minutes") }, singleLine = true)
                OutlinedTextField(time, { time = it }, label = { Text("Start time (HH:mm, 00 or 30, optional)") }, singleLine = true, placeholder = { Text("e.g. 09:30") })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = trackAsStudy, onCheckedChange = { trackAsStudy = it })
                    Text("Track with study timer and study goals", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Priority", modifier = Modifier.weight(1f))
                    (0..3).forEach { value ->
                        FilterChip(selected = priority == value, onClick = { priority = value }, label = { Text(if (value == 0) "—" else "P$value") })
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
                    createdAt = initial?.createdAt ?: System.currentTimeMillis()
                )
                if (entity.title.isNotBlank()) onSave(entity)
            }, enabled = title.isNotBlank()) { Text("Save task") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun parseTimeInput(value: String): Int? = runCatching {
    val parts = value.split(":")
    val hour = parts[0].toInt()
    val minute = parts[1].toInt()
    (hour * 60 + minute).takeIf { hour in 0..23 && minute in listOf(0, 30) }
}.getOrNull()
