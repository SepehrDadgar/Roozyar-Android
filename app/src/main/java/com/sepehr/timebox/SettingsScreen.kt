package com.sepehr.timebox

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sepehr.timebox.backup.BackupManager
import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.data.GoogleCalendarEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    database: AppDatabase,
    calendars: List<GoogleCalendarEntity>,
    onConnectGoogle: () -> Unit,
    onSyncGoogle: () -> Unit,
    onToggleCalendar: (String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences = remember { context.getSharedPreferences("daymark_settings", 0) }
    val email = preferences.getString("google_email", null)
    var focus by remember { mutableStateOf(preferences.getInt("focus_minutes", 25).toString()) }
    var shortBreak by remember { mutableStateOf(preferences.getInt("short_break_minutes", 5).toString()) }
    var longBreak by remember { mutableStateOf(preferences.getInt("long_break_minutes", 20).toString()) }
    var longBreakAfter by remember { mutableStateOf(preferences.getInt("long_break_after", 4).toString()) }
    var pendingImportUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            runCatching { BackupManager.export(context, database, uri) }
                .onSuccess { launch(Dispatchers.Main) { Toast.makeText(context, "Backup exported", Toast.LENGTH_SHORT).show() } }
                .onFailure { error -> launch(Dispatchers.Main) { Toast.makeText(context, "Export failed: ${error.message}", Toast.LENGTH_LONG).show() } }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> pendingImportUri = uri }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Your app, your rhythm.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Google Calendar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(if (email.isNullOrBlank()) "Not connected" else "Connected as $email", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onConnectGoogle, modifier = Modifier.weight(1f)) { Text(if (email.isNullOrBlank()) "Connect account" else "Reconnect") }
                    OutlinedButton(onClick = onSyncGoogle, enabled = !email.isNullOrBlank(), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Refresh, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Sync")
                    }
                }
                if (calendars.isNotEmpty()) {
                    Divider()
                    Text("Show calendars", fontWeight = FontWeight.Medium)
                    calendars.forEach { calendar ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(11.dp).padding(1.dp), contentAlignment = Alignment.Center) {
                                Surface(color = parseHexColor(calendar.color), shape = RoundedCornerShape(3.dp), modifier = Modifier.fillMaxSize()) { }
                            }
                            Spacer(Modifier.width(9.dp))
                            Text(calendar.summary, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = calendar.visible, onCheckedChange = { onToggleCalendar(calendar.calendarId, it) })
                        }
                    }
                } else {
                    Text("Connect one Google account to choose which calendars appear alongside your plans. Access is read-only.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Pomodoro timer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("The timer keeps running after the target until you finish it. Notifications include sound and vibration.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(focus, { focus = it.filter(Char::isDigit).take(3) }, modifier = Modifier.weight(1f), label = { Text("Focus min") }, singleLine = true)
                    OutlinedTextField(shortBreak, { shortBreak = it.filter(Char::isDigit).take(3) }, modifier = Modifier.weight(1f), label = { Text("Short break") }, singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(longBreak, { longBreak = it.filter(Char::isDigit).take(3) }, modifier = Modifier.weight(1f), label = { Text("Long break") }, singleLine = true)
                    OutlinedTextField(longBreakAfter, { longBreakAfter = it.filter(Char::isDigit).take(2) }, modifier = Modifier.weight(1f), label = { Text("Long break after") }, singleLine = true)
                }
                Button(onClick = {
                    preferences.edit()
                        .putInt("focus_minutes", focus.toIntOrNull()?.coerceIn(1, 240) ?: 25)
                        .putInt("short_break_minutes", shortBreak.toIntOrNull()?.coerceIn(1, 60) ?: 5)
                        .putInt("long_break_minutes", longBreak.toIntOrNull()?.coerceIn(1, 120) ?: 20)
                        .putInt("long_break_after", longBreakAfter.toIntOrNull()?.coerceIn(1, 12) ?: 4)
                        .apply()
                    Toast.makeText(context, "Timer settings saved", Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.fillMaxWidth()) { Text("Save timer settings") }
            }
        }

        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Backup and restore", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Your planner data lives on this device. Export backups regularly, especially before changing phones or reinstalling.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { exportLauncher.launch("daymark-backup-${LocalDate.now()}.json") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.CloudUpload, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text("Export")
                    }
                    OutlinedButton(onClick = { importLauncher.launch("application/json") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.CloudDownload, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text("Import JSON")
                    }
                }
                Text("You can also import a JSON export from your old browser-based Time Box planner. Import replaces local planner data but leaves Google Calendar settings alone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("About Daymark", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Version 0.1.0 · English interface · Persian calendar · Saturday week start", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Offline-first. No account or server required for your local planner data.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    pendingImportUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImportUri = null },
            title = { Text("Replace local planner data?") },
            text = { Text("A Daymark backup replaces your local tasks, plans, subjects, study sessions, goals, and timer settings. A legacy Time Box export replaces planning tasks and daily priorities but preserves your study history and subjects. Export a backup first if you need the current planner data.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingImportUri = null
                    scope.launch {
                        runCatching { BackupManager.import(context, database, uri) }
                            .onSuccess {
                                focus = preferences.getInt("focus_minutes", 25).toString()
                                shortBreak = preferences.getInt("short_break_minutes", 5).toString()
                                longBreak = preferences.getInt("long_break_minutes", 20).toString()
                                longBreakAfter = preferences.getInt("long_break_after", 4).toString()
                                Toast.makeText(context, "Imported $it records", Toast.LENGTH_LONG).show()
                            }
                            .onFailure { Toast.makeText(context, "Import failed: ${it.message}", Toast.LENGTH_LONG).show() }
                    }
                }) { Text("Replace and import") }
            },
            dismissButton = { TextButton(onClick = { pendingImportUri = null }) { Text("Cancel") } }
        )
    }
}
