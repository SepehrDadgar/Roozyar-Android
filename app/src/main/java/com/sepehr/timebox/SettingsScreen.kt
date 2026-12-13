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
import androidx.compose.ui.res.stringResource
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
    calendarAccess: Boolean,
    onRequestCalendarAccess: () -> Unit,
    onSyncCalendars: () -> Unit,
    onToggleCalendar: (String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences = remember { context.getSharedPreferences("daymark_settings", 0) }
    var focus by remember { mutableStateOf(preferences.getInt("focus_minutes", 25).toString()) }
    var shortBreak by remember { mutableStateOf(preferences.getInt("short_break_minutes", 5).toString()) }
    var longBreak by remember { mutableStateOf(preferences.getInt("long_break_minutes", 20).toString()) }
    var longBreakAfter by remember { mutableStateOf(preferences.getInt("long_break_after", 4).toString()) }
    var pendingImportUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            runCatching { BackupManager.export(context, database, uri) }
                .onSuccess { launch(Dispatchers.Main) { Toast.makeText(context, context.getString(R.string.settings_backup_exported), Toast.LENGTH_SHORT).show() } }
                .onFailure { error -> launch(Dispatchers.Main) { Toast.makeText(context, context.getString(R.string.settings_export_failed, error.message ?: ""), Toast.LENGTH_LONG).show() } }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> pendingImportUri = uri }

    ScreenColumn(modifier) {
        ScreenHeader(title = stringResource(R.string.settings_title), subtitle = stringResource(R.string.settings_subtitle))

        RoozyarCard {
            CardTitle(stringResource(R.string.settings_language_title), stringResource(R.string.settings_language_desc))
            val language = AppLanguage.current(context)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                listOf(AppLanguage.FA to R.string.settings_language_fa, AppLanguage.EN to R.string.settings_language_en).forEach { (code, label) ->
                    if (language == code) {
                        Button(onClick = {}, modifier = Modifier.weight(1f)) { Text(stringResource(label)) }
                    } else {
                        OutlinedButton(onClick = { AppLanguage.set(context, code) }, modifier = Modifier.weight(1f)) { Text(stringResource(label)) }
                    }
                }
            }
        }

        RoozyarCard {
            CardTitle(
                stringResource(R.string.settings_cal_title),
                if (calendarAccess) stringResource(R.string.settings_cal_connected) else stringResource(R.string.settings_cal_not_connected)
            )
            if (!calendarAccess) {
                Text(
                    stringResource(R.string.settings_cal_explain),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onRequestCalendarAccess, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_cal_allow)) }
                TextButton(onClick = {
                    context.startActivity(
                        android.content.Intent(
                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.fromParts("package", context.packageName, null)
                        )
                    )
                }) { Text(stringResource(R.string.settings_cal_open_settings)) }
            } else {
                OutlinedButton(onClick = onSyncCalendars, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.settings_cal_sync))
                }
                if (calendars.isNotEmpty()) {
                    Hairline()
                    Text(stringResource(R.string.settings_cal_show), style = MaterialTheme.typography.labelLarge)
                    calendars.forEach { calendar ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(12.dp).background(parseHexColor(calendar.color), RoundedCornerShape(4.dp)))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(calendar.summary, style = MaterialTheme.typography.bodyMedium)
                                if (calendar.accountEmail.isNotBlank()) {
                                    Text(calendar.accountEmail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Switch(checked = calendar.visible, onCheckedChange = { onToggleCalendar(calendar.calendarId, it) })
                        }
                    }
                } else {
                    Text(
                        stringResource(R.string.settings_cal_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    stringResource(R.string.settings_cal_footer),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        RoozyarCard {
            CardTitle(stringResource(R.string.settings_timer_title), stringResource(R.string.settings_timer_desc))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                OutlinedTextField(focus, { focus = it.filter(Char::isDigit).take(3) }, modifier = Modifier.weight(1f), label = { Text(stringResource(R.string.settings_focus_min)) }, singleLine = true)
                OutlinedTextField(shortBreak, { shortBreak = it.filter(Char::isDigit).take(3) }, modifier = Modifier.weight(1f), label = { Text(stringResource(R.string.settings_short_break)) }, singleLine = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                OutlinedTextField(longBreak, { longBreak = it.filter(Char::isDigit).take(3) }, modifier = Modifier.weight(1f), label = { Text(stringResource(R.string.settings_long_break)) }, singleLine = true)
                OutlinedTextField(longBreakAfter, { longBreakAfter = it.filter(Char::isDigit).take(2) }, modifier = Modifier.weight(1f), label = { Text(stringResource(R.string.settings_long_break_after)) }, singleLine = true)
            }
            Button(onClick = {
                preferences.edit()
                    .putInt("focus_minutes", focus.toIntOrNull()?.coerceIn(1, 240) ?: 25)
                    .putInt("short_break_minutes", shortBreak.toIntOrNull()?.coerceIn(1, 60) ?: 5)
                    .putInt("long_break_minutes", longBreak.toIntOrNull()?.coerceIn(1, 120) ?: 20)
                    .putInt("long_break_after", longBreakAfter.toIntOrNull()?.coerceIn(1, 12) ?: 4)
                    .apply()
                Toast.makeText(context, context.getString(R.string.settings_timer_saved), Toast.LENGTH_SHORT).show()
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_timer_save)) }
        }

        RoozyarCard {
            CardTitle(stringResource(R.string.settings_appearance_title), stringResource(R.string.settings_appearance_desc))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_match_system), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = RoozyarAppearance.useSystemColors,
                    enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                    onCheckedChange = { enabled ->
                        RoozyarAppearance.useSystemColors = enabled
                        preferences.edit().putBoolean("dynamic_color", enabled).apply()
                    }
                )
            }
        }

        RoozyarCard {
            CardTitle(stringResource(R.string.settings_backup_title), stringResource(R.string.settings_backup_desc))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                Button(onClick = { exportLauncher.launch("roozyar-backup-${LocalDate.now()}.json") }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.CloudUpload, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text(stringResource(R.string.settings_export))
                }
                OutlinedButton(onClick = { importLauncher.launch("application/json") }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.CloudDownload, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text(stringResource(R.string.settings_import))
                }
            }
            Text(stringResource(R.string.settings_import_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        RoozyarCard(verticalSpacing = 4.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                RoozyarMark(size = 40.dp)
                CardTitle(stringResource(R.string.settings_about_title))
            }
            Text(stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.settings_about_offline), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    pendingImportUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImportUri = null },
            title = { Text(stringResource(R.string.settings_import_confirm_title)) },
            text = { Text(stringResource(R.string.settings_import_confirm_text)) },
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
                                Toast.makeText(context, context.getString(R.string.settings_import_done, it), Toast.LENGTH_LONG).show()
                            }
                            .onFailure { Toast.makeText(context, context.getString(R.string.settings_import_failed, it.message ?: ""), Toast.LENGTH_LONG).show() }
                    }
                }) { Text(stringResource(R.string.settings_import_replace)) }
            },
            dismissButton = { TextButton(onClick = { pendingImportUri = null }) { Text(stringResource(R.string.settings_cancel)) } }
        )
    }
}

