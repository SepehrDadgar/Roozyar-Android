package com.sepehr.timebox

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sepehr.timebox.backup.BackupManager
import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.data.GoogleCalendarEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.security.MessageDigest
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

    ScreenColumn(modifier) {
        ScreenHeader(title = "Settings", subtitle = "Your app, your rhythm.")

        DaymarkCard {
            CardTitle(
                "Google Calendar",
                if (email.isNullOrBlank()) "Not connected" else "Connected as $email"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                Button(onClick = onConnectGoogle, modifier = Modifier.weight(1f)) { Text(if (email.isNullOrBlank()) "Connect account" else "Reconnect") }
                OutlinedButton(onClick = onSyncGoogle, enabled = !email.isNullOrBlank(), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Sync")
                }
            }
            if (calendars.isNotEmpty()) {
                Hairline()
                Text("Show calendars", style = MaterialTheme.typography.labelLarge)
                calendars.forEach { calendar ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).background(parseHexColor(calendar.color), RoundedCornerShape(4.dp)))
                        Spacer(Modifier.width(10.dp))
                        Text(calendar.summary, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = calendar.visible, onCheckedChange = { onToggleCalendar(calendar.calendarId, it) })
                    }
                }
            } else {
                Text("Connect one Google account to choose which calendars appear alongside your plans. Access is read-only.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            var showGoogleHelp by remember { mutableStateOf(false) }
            TextButton(onClick = { showGoogleHelp = !showGoogleHelp }) { Text(if (showGoogleHelp) "Hide setup help" else "Having trouble connecting?") }
            if (showGoogleHelp) {
                val signingSha1 = remember { appSigningSha1(context) }
                Text(
                    "Google only lets an app connect when it recognizes this exact build. If you see \"authorization was canceled\" or a Google error screen:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "1. In Google Cloud Console, enable the Google Calendar API.\n" +
                        "2. OAuth consent screen: add your Google account under Test users.\n" +
                        "3. Credentials > Create OAuth client ID > Android, using the package name and SHA-1 below.",
                    style = MaterialTheme.typography.bodySmall
                )
                CopyableValue("Package name", context.packageName)
                CopyableValue("SHA-1", signingSha1 ?: "Unavailable")
            }
        }

        DaymarkCard {
            CardTitle("Pomodoro timer", "The timer keeps running after the target until you finish it. Notifications include sound and vibration.")
            Row(horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                OutlinedTextField(focus, { focus = it.filter(Char::isDigit).take(3) }, modifier = Modifier.weight(1f), label = { Text("Focus min") }, singleLine = true)
                OutlinedTextField(shortBreak, { shortBreak = it.filter(Char::isDigit).take(3) }, modifier = Modifier.weight(1f), label = { Text("Short break") }, singleLine = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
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

        DaymarkCard {
            CardTitle("Appearance", "Daymark uses its own calm palette so it looks the same everywhere. Turn this on to follow your phone's wallpaper colors instead (Android 12+).")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Match system colors", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = DaymarkAppearance.useSystemColors,
                    enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                    onCheckedChange = { enabled ->
                        DaymarkAppearance.useSystemColors = enabled
                        preferences.edit().putBoolean("dynamic_color", enabled).apply()
                    }
                )
            }
        }

        DaymarkCard {
            CardTitle("Backup and restore", "Your planner data lives on this device. Export backups regularly, especially before changing phones or reinstalling.")
            Row(horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                Button(onClick = { exportLauncher.launch("daymark-backup-${LocalDate.now()}.json") }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.CloudUpload, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text("Export")
                }
                OutlinedButton(onClick = { importLauncher.launch("application/json") }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.CloudDownload, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text("Import JSON")
                }
            }
            Text("You can also import a JSON export from your old browser-based Time Box planner. Import replaces local planner data but leaves Google Calendar settings alone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        DaymarkCard(verticalSpacing = 4.dp) {
            CardTitle("About Daymark")
            Text("Version 0.1.0 · English interface · Persian calendar · Saturday week start", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Offline-first. No account or server required for your local planner data.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable
private fun CopyableValue(label: String, value: String) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
        }
        IconButton(onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
            Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
        }) { Icon(Icons.Default.ContentCopy, contentDescription = "Copy $label") }
    }
}

/** SHA-1 of the certificate this installed build is signed with, formatted like keytool prints it. */
@Suppress("DEPRECATION")
internal fun appSigningSha1(context: Context): String? = runCatching {
    val packageManager = context.packageManager
    val signature = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            .signingInfo?.apkContentsSigners?.firstOrNull()
    } else {
        packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            .signatures?.firstOrNull()
    }
    signature?.toByteArray()?.let { bytes ->
        MessageDigest.getInstance("SHA-1").digest(bytes).joinToString(":") { "%02X".format(it) }
    }
}.getOrNull()
