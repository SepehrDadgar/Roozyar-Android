package com.sepehr.timebox

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sepehr.timebox.calendar.JalaliDate
import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.data.PlannedTaskEntity
import com.sepehr.timebox.data.StudySessionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/*
 * Tap any task or recorded study session, in any screen, and get the same choices:
 *   task:    mark done / start focus / edit / delete
 *   session: edit / delete
 * Screens only call EntryActionState.open(tag) and place EntryActionDialogs once.
 */

/** An item that can be viewed but not changed here (for example a Google Calendar event). */
data class ReadOnlyEntry(
    val title: String,
    val subtitle: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    /** Id in Android's Calendar Provider, used to open the event in the phone's Calendar app. */
    val deviceEventId: Long? = null
)

@Stable
class EntryActionState {
    var task by mutableStateOf<PlannedTaskEntity?>(null)
    var session by mutableStateOf<StudySessionEntity?>(null)
    var readOnly by mutableStateOf<ReadOnlyEntry?>(null)
    var editingTask by mutableStateOf<PlannedTaskEntity?>(null)
    var editingSession by mutableStateOf<StudySessionEntity?>(null)
    var deletingSession by mutableStateOf<StudySessionEntity?>(null)

    /** Pass whatever the tapped item carries (GridEvent.tag, or the entity itself). */
    fun open(tag: Any?) {
        when (tag) {
            is PlannedTaskEntity -> task = tag
            is StudySessionEntity -> session = tag
            is ReadOnlyEntry -> readOnly = tag
        }
    }
}

@Composable
fun rememberEntryActionState(): EntryActionState = remember { EntryActionState() }

@Composable
fun EntryActionDialogs(
    state: EntryActionState,
    database: AppDatabase,
    activeTimer: Boolean,
    onStartTask: (PlannedTaskEntity, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    state.task?.let { task ->
        TaskActionsDialog(
            task = task,
            activeTimer = activeTimer,
            onToggle = { scope.launch(Dispatchers.IO) { database.plannedTaskDao().setCompleted(task.id, !task.completed) } },
            onStart = { onStartTask(task, task.category) },
            onEdit = { state.editingTask = task },
            onDelete = { scope.launch(Dispatchers.IO) { database.plannedTaskDao().delete(task.id) } },
            onDismiss = { state.task = null }
        )
    }

    state.editingTask?.let { task ->
        TaskEditorDialog(
            initial = task,
            initialDateEpochDay = task.dateEpochDay,
            initialMinute = task.startMinute,
            initialDurationMinutes = task.durationMinutes,
            onDismiss = { state.editingTask = null },
            onSave = { edited ->
                scope.launch(Dispatchers.IO) {
                    database.plannedTaskDao().update(edited.id, edited.title, edited.description, edited.category, edited.dateEpochDay, edited.startMinute, edited.durationMinutes, edited.priority, edited.trackAsStudy)
                }
                state.editingTask = null
            }
        )
    }

    state.session?.let { session ->
        SessionActionsDialog(
            session = session,
            onEdit = { state.editingSession = session },
            onDelete = { state.deletingSession = session },
            onDismiss = { state.session = null }
        )
    }

    state.editingSession?.let { session ->
        EditSessionDialog(
            session = session,
            onDismiss = { state.editingSession = null },
            onSave = { edited ->
                scope.launch(Dispatchers.IO) {
                    database.studySessionDao().update(edited.id, edited.subjectName, edited.subjectColor, edited.taskTitle, edited.course, edited.chapter, edited.project, edited.notes, edited.tagsCsv, edited.startEpochMillis, edited.endEpochMillis, edited.actualSeconds)
                }
                state.editingSession = null
            }
        )
    }

    state.deletingSession?.let { session ->
        AlertDialog(
            onDismissRequest = { state.deletingSession = null },
            title = { Text(stringResource(R.string.cal_delete_session_title)) },
            text = { Text(stringResource(R.string.cal_delete_session_body)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch(Dispatchers.IO) { database.studySessionDao().delete(session.id) }
                    state.deletingSession = null
                }) { Text(stringResource(R.string.cal_delete)) }
            },
            dismissButton = { TextButton(onClick = { state.deletingSession = null }) { Text(stringResource(R.string.cal_cancel)) } }
        )
    }

    state.readOnly?.let { entry ->
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(entry.startMillis).atZone(zone)
        val end = Instant.ofEpochMilli(entry.endMillis).atZone(zone)
        AlertDialog(
            onDismissRequest = { state.readOnly = null },
            title = { Text(entry.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (entry.allDay) "${JalaliDate.from(start.toLocalDate()).format()} · ${stringResource(R.string.cal_all_day)}"
                        else "${JalaliDate.from(start.toLocalDate()).format()} · ${"%02d:%02d".format(start.hour, start.minute)} – ${"%02d:%02d".format(end.hour, end.minute)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (entry.subtitle.isNotBlank()) {
                        Text(entry.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        stringResource(R.string.cal_readonly_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            dismissButton = {
                if (entry.deviceEventId != null) {
                    TextButton(onClick = { openInCalendarApp(context, entry.deviceEventId, entry); state.readOnly = null }) { Text(stringResource(R.string.cal_open_in_calendar_app)) }
                }
            },
            confirmButton = { TextButton(onClick = { state.readOnly = null }) { Text(stringResource(R.string.cal_close)) } }
        )
    }
}

private fun openInCalendarApp(context: Context, eventId: Long, entry: ReadOnlyEntry) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setData(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId))
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, entry.startMillis)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, entry.endMillis)
    runCatching { context.startActivity(intent) }
        .onFailure { Toast.makeText(context, context.getString(R.string.cal_no_calendar_app), Toast.LENGTH_SHORT).show() }
}

@Composable
private fun SessionActionsDialog(
    session: StudySessionEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val start = Instant.ofEpochMilli(session.startEpochMillis).atZone(ZoneId.systemDefault())
    val details = listOf(session.subjectName, session.course, session.chapter, session.project).filter { it.isNotBlank() }.joinToString(" · ")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(session.taskTitle.ifBlank { session.subjectName }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "${JalaliDate.from(start.toLocalDate()).format()} · ${"%02d:%02d".format(start.hour, start.minute)} · ${formatMinutes(session.actualSeconds)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (session.notes.isNotBlank()) Text(session.notes, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(Space.tight))
                TextButton(onClick = { onEdit(); onDismiss() }) {
                    Icon(Icons.Default.Edit, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.cal_edit))
                }
                TextButton(onClick = { onDelete(); onDismiss() }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.cal_delete))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cal_close)) } }
    )
}
