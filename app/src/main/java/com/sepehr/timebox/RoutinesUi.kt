package com.sepehr.timebox

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sepehr.timebox.calendar.JalaliDate
import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.data.RoutineEntity
import com.sepehr.timebox.data.Routines
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Time Box card that lists repeating routines and lets you add, edit, pause or delete them. */
@Composable
fun RoutinesCard(database: AppDatabase) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val routines by database.routineDao().observeAll().collectAsState(initial = emptyList())
    val instances by database.plannedTaskDao().observeRoutineInstances().collectAsState(initial = emptyList())
    val today = LocalDate.now().toEpochDay()
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<RoutineEntity?>(null) }
    var deleting by remember { mutableStateOf<RoutineEntity?>(null) }

    RoozyarCard {
        SectionHeader(
            stringResource(R.string.routine_title),
            trailing = {
                TextButton(onClick = { creating = true }) {
                    Icon(Icons.Default.Add, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.routine_new))
                }
            }
        )
        if (routines.isEmpty()) {
            EmptyHint(stringResource(R.string.routine_empty))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(Space.tight)) {
                routines.forEach { routine ->
                    val streak = Routines.streak(instances.filter { it.routineId == routine.id }, today)
                    val meta = listOfNotNull(
                        repeatSummary(context, routine),
                        routine.startMinute?.let(::formatTime),
                        context.getString(R.string.routine_minutes, routine.durationMinutes)
                    ).joinToString(" · ")
                    AccentCard(accent = parseHexColor(categoryColor(routine.category)), inset = true, onClick = { editing = routine }) {
                        Column(Modifier.weight(1f).padding(end = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                routine.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (routine.active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (routine.active && streak > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.LocalFireDepartment, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.tertiary)
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        stringResource(R.string.routine_streak, streak),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                        }
                        Switch(
                            checked = routine.active,
                            onCheckedChange = { on ->
                                scope.launch(Dispatchers.IO) { Routines.save(database, routine.copy(active = on)) }
                            },
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                }
            }
        }
    }

    if (creating) {
        RoutineEditorDialog(
            initial = null,
            onDismiss = { creating = false },
            onSave = { routine ->
                scope.launch(Dispatchers.IO) { Routines.save(database, routine) }
                creating = false
            },
            onDelete = null
        )
    }
    editing?.let { routine ->
        RoutineEditorDialog(
            initial = routine,
            onDismiss = { editing = null },
            onSave = { edited ->
                scope.launch(Dispatchers.IO) { Routines.save(database, edited) }
                editing = null
            },
            onDelete = { deleting = routine; editing = null }
        )
    }
    deleting?.let { routine ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.routine_delete_title)) },
            text = { Text(stringResource(R.string.routine_delete_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch(Dispatchers.IO) { Routines.delete(database, routine.id) }
                        deleting = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.box_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.box_cancel)) } }
        )
    }
}

private fun repeatSummary(context: Context, routine: RoutineEntity): String = when (routine.repeatType) {
    Routines.REPEAT_INTERVAL -> context.getString(R.string.routine_every_n_days, routine.intervalDays)
    Routines.REPEAT_MONTHLY -> context.getString(R.string.routine_monthly_on, routine.monthDay)
    else -> if (routine.weekdayMask == Routines.ALL_DAYS) {
        context.getString(R.string.routine_every_day)
    } else {
        (0..6).filter { routine.weekdayMask and (1 shl it) != 0 }.joinToString(" · ") { JalaliDate.weekdayName(it) }
    }
}

@Composable
private fun RoutineEditorDialog(
    initial: RoutineEntity?,
    onDismiss: () -> Unit,
    onSave: (RoutineEntity) -> Unit,
    onDelete: (() -> Unit)?
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var category by remember { mutableStateOf(initial?.category ?: "Exercise") }
    var mask by remember { mutableIntStateOf(initial?.weekdayMask ?: Routines.ALL_DAYS) }
    var repeatType by remember { mutableIntStateOf(initial?.repeatType ?: Routines.REPEAT_WEEKLY) }
    var interval by remember { mutableStateOf((initial?.intervalDays ?: 2).toString()) }
    var monthDay by remember { mutableStateOf((initial?.monthDay ?: 1).toString()) }
    var time by remember { mutableStateOf(initial?.startMinute?.let(::formatTime).orEmpty()) }
    var duration by remember { mutableStateOf((initial?.durationMinutes ?: 30).toString()) }
    var trackAsStudy by remember { mutableStateOf(initial?.trackAsStudy ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.routine_new_title else R.string.routine_edit_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.routine_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Exercise", "Study", "Health", "Personal", "Work").forEach { preset ->
                        FilterChip(
                            selected = category.equals(preset, ignoreCase = true),
                            onClick = { category = preset },
                            label = { Text(boxTbLabel(context, preset)) }
                        )
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(repeatType == Routines.REPEAT_WEEKLY, { repeatType = Routines.REPEAT_WEEKLY }, label = { Text(stringResource(R.string.routine_repeat_weekly)) })
                    FilterChip(repeatType == Routines.REPEAT_INTERVAL, { repeatType = Routines.REPEAT_INTERVAL }, label = { Text(stringResource(R.string.routine_repeat_interval)) })
                    FilterChip(repeatType == Routines.REPEAT_MONTHLY, { repeatType = Routines.REPEAT_MONTHLY }, label = { Text(stringResource(R.string.routine_repeat_monthly)) })
                }
                when (repeatType) {
                    Routines.REPEAT_INTERVAL -> OutlinedTextField(
                        interval, { interval = it.filter(Char::isDigit).take(3) },
                        label = { Text(stringResource(R.string.routine_interval_label)) },
                        supportingText = { Text(stringResource(R.string.routine_interval_note)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    Routines.REPEAT_MONTHLY -> OutlinedTextField(
                        monthDay, { monthDay = it.filter(Char::isDigit).take(2) },
                        label = { Text(stringResource(R.string.routine_month_day_label)) },
                        supportingText = { Text(stringResource(R.string.routine_month_note)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    else -> {
                        Text(stringResource(R.string.routine_days), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        WeekdayPicker(mask) { mask = it }
                        TextButton(onClick = { mask = Routines.ALL_DAYS }, enabled = mask != Routines.ALL_DAYS) {
                            Text(stringResource(R.string.routine_every_day))
                        }
                    }
                }
                OutlinedTextField(
                    time, { time = it },
                    label = { Text(stringResource(R.string.box_tb_start_time_optional)) },
                    placeholder = { Text(stringResource(R.string.box_tb_time_example)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    duration, { duration = it.filter(Char::isDigit).take(3) },
                    label = { Text(stringResource(R.string.box_tb_estimated_minutes)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = trackAsStudy, onCheckedChange = { trackAsStudy = it })
                    Text(stringResource(R.string.box_tb_track_study), style = MaterialTheme.typography.bodySmall)
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Text(stringResource(R.string.box_delete))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val base = initial ?: RoutineEntity(title = "", startEpochDay = 0L, generatedThroughEpochDay = 0L)
                    onSave(
                        base.copy(
                            title = title.trim(),
                            category = category.trim().ifBlank { "Exercise" },
                            startMinute = parseTimeInput(time),
                            durationMinutes = duration.toIntOrNull()?.coerceIn(15, 960) ?: 30,
                            weekdayMask = mask,
                            repeatType = repeatType,
                            intervalDays = interval.toIntOrNull()?.coerceIn(2, 365) ?: 2,
                            monthDay = monthDay.toIntOrNull()?.coerceIn(1, 31) ?: 1,
                            trackAsStudy = trackAsStudy
                        )
                    )
                },
                enabled = title.isNotBlank() && when (repeatType) {
                    Routines.REPEAT_INTERVAL -> (interval.toIntOrNull() ?: 0) in 2..365
                    Routines.REPEAT_MONTHLY -> (monthDay.toIntOrNull() ?: 0) in 1..31
                    else -> mask != 0
                }
            ) { Text(stringResource(R.string.routine_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.box_cancel)) } }
    )
}

@Composable
private fun WeekdayPicker(mask: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        (0..6).forEach { index ->
            val selected = mask and (1 shl index) != 0
            Box(
                Modifier
                    .weight(1f)
                    .aspectRatio(1f)
                    .clip(CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onChange(mask xor (1 shl index)) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    JalaliDate.weekdayShort(index),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
