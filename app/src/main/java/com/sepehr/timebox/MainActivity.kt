package com.sepehr.timebox

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.rememberCoroutineScope
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.sepehr.timebox.calendar.GoogleCalendarApi
import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.data.DailyPlanEntity
import com.sepehr.timebox.data.GoogleCalendarEntity
import com.sepehr.timebox.data.PlannedTaskEntity
import com.sepehr.timebox.data.StudySessionEntity
import com.sepehr.timebox.data.SubjectEntity
import com.sepehr.timebox.time.TimerService
import com.sepehr.timebox.time.TimerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

class MainActivity : ComponentActivity() {
    private val database: AppDatabase by lazy { (application as DaymarkApplication).database }

    private val authorizationLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        if (activityResult.resultCode == RESULT_OK) {
            try {
                val data = activityResult.data ?: error("Google authorization returned no result data")
                val authorization = Identity.getAuthorizationClient(this)
                    .getAuthorizationResultFromIntent(data)
                handleGoogleAuthorization(authorization)
            } catch (error: Exception) {
                Toast.makeText(this, "Google authorization failed: ${error.message}", Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(this, "Google Calendar authorization was canceled", Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestGoogleCalendarAuthorization() {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope(GoogleCalendarApi.SCOPE),
                    Scope("openid"),
                    Scope("email"),
                    Scope("profile")
                )
            )
            .build()

        Identity.getAuthorizationClient(this)
            .authorize(request)
            .addOnSuccessListener { authorization ->
                if (authorization.hasResolution()) {
                    val pendingIntent = authorization.pendingIntent
                    if (pendingIntent == null) {
                        Toast.makeText(this, "Google did not return an authorization prompt", Toast.LENGTH_LONG).show()
                    } else {
                        authorizationLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                        )
                    }
                } else {
                    handleGoogleAuthorization(authorization)
                }
            }
            .addOnFailureListener { error ->
                Toast.makeText(this, "Google authorization failed: ${error.message}", Toast.LENGTH_LONG).show()
            }
    }

    private fun handleGoogleAuthorization(authorization: AuthorizationResult) {
        val token = authorization.accessToken
        if (token.isNullOrBlank()) {
            Toast.makeText(this, "Google returned an empty access token", Toast.LENGTH_LONG).show()
            return
        }
        lifecycleScope.launch {
            runCatching {
                val email = GoogleCalendarApi.fetchAccountEmail(token)
                val preferences = getSharedPreferences("daymark_settings", MODE_PRIVATE)
                val previousEmail = preferences.getString("google_email", null)
                if (!previousEmail.isNullOrBlank() && !previousEmail.equals(email, ignoreCase = true)) {
                    database.googleCalendarDao().clearEvents()
                    database.googleCalendarDao().clearCalendars()
                }
                val count = GoogleCalendarApi.sync(database, token, email)
                preferences.edit().putString("google_email", email).apply()
                "Connected · synced $count events for $email"
            }.onSuccess { message ->
                Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
            }.onFailure { error ->
                Toast.makeText(this@MainActivity, "Calendar sync failed: ${error.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Restore the wall-clock timer after the activity is reopened if Android or
        // the user previously stopped the service. A force-stop cannot notify while stopped.
        if (TimerState.isRunning(this)) TimerService.refresh(this)
        setContent {
            DaymarkTheme {
                val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                            this@MainActivity, Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                DaymarkApp(
                    database = database,
                    onConnectGoogle = { requestGoogleCalendarAuthorization() },
                    onSyncGoogle = {
                        val email = getSharedPreferences("daymark_settings", MODE_PRIVATE).getString("google_email", null)
                        if (email == null) {
                            Toast.makeText(this, "Connect your Google account first", Toast.LENGTH_SHORT).show()
                        } else {
                            // AuthorizationClient returns a cached token silently when the grant is still valid.
                            requestGoogleCalendarAuthorization()
                        }
                    }
                )
            }
        }
    }
}

private enum class MainTab(val title: String) {
    DASHBOARD("Home"), CALENDAR("Calendar"), TIMEBOX("Time Box"), STATS("Insights"), SETTINGS("Settings")
}

@Composable
private fun DaymarkApp(
    database: AppDatabase,
    onConnectGoogle: () -> Unit,
    onSyncGoogle: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(MainTab.DASHBOARD) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var timerTick by remember { mutableLongStateOf(0L) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val subjects by database.subjectDao().observeAll().collectAsState(initial = emptyList())
    val sessions by database.studySessionDao().observeAll().collectAsState(initial = emptyList())
    val tasks by database.plannedTaskDao().observeAll().collectAsState(initial = emptyList())
    val todayPlan by database.dailyPlanDao().observe(LocalDate.now().toEpochDay()).collectAsState(initial = null)
    val calendars by database.googleCalendarDao().observeCalendars().collectAsState(initial = emptyList())
    val calendarRangeStart = LocalDate.now().minusDays(90).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val calendarRangeEnd = LocalDate.now().plusDays(370).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val googleEvents by database.googleCalendarDao().observeEventsBetween(calendarRangeStart, calendarRangeEnd).collectAsState(initial = emptyList())

    LaunchedEffect(Unit) {
        while (true) {
            timerTick++
            delay(1000)
        }
    }

    LaunchedEffect(subjects.size) {
        if (subjects.isEmpty()) {
            listOf(
                SubjectEntity(name = "General", colorHex = "#5277D8"),
                SubjectEntity(name = "Study", colorHex = "#0F9D8A")
            ).forEach { database.subjectDao().insert(it) }
        }
    }

    val active = TimerState.isRunning(context)
    val elapsed = TimerState.elapsedSeconds(context)
    val target = TimerState.targetSeconds(context)
    val visibleCalendarIds = calendars.filter { it.visible }.map { it.calendarId }.toSet()
    val visibleEvents = googleEvents.filter { it.calendarId in visibleCalendarIds }

    Scaffold(
        modifier = Modifier.testTag("daymark-root-$timerTick"),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == MainTab.DASHBOARD,
                    onClick = { selectedTab = MainTab.DASHBOARD },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("Home") }
                )
                NavigationBarItem(
                    selected = selectedTab == MainTab.CALENDAR,
                    onClick = { selectedTab = MainTab.CALENDAR },
                    icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                    label = { Text("Calendar") }
                )
                NavigationBarItem(
                    selected = selectedTab == MainTab.TIMEBOX,
                    onClick = { selectedTab = MainTab.TIMEBOX },
                    icon = { Icon(Icons.Default.ViewWeek, contentDescription = null) },
                    label = { Text("Time Box") }
                )
                NavigationBarItem(
                    selected = selectedTab == MainTab.STATS,
                    onClick = { selectedTab = MainTab.STATS },
                    icon = { Icon(Icons.Default.Insights, contentDescription = null) },
                    label = { Text("Insights") }
                )
                NavigationBarItem(
                    selected = selectedTab == MainTab.SETTINGS,
                    onClick = { selectedTab = MainTab.SETTINGS },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Settings") }
                )
            }
        }
    ) { padding ->
        when (selectedTab) {
            MainTab.DASHBOARD -> DashboardScreen(
                modifier = Modifier.padding(padding),
                selectedDate = selectedDate,
                sessions = sessions,
                tasks = tasks,
                todayPlan = todayPlan,
                subjects = subjects,
                activeTimer = active,
                elapsedSeconds = elapsed,
                targetSeconds = target,
                onQuickStart = {
                    if (!active) TimerService.start(context, "FOCUS", context.getSharedPreferences("daymark_settings", 0).getInt("focus_minutes", 25) * 60L)
                },
                onStartBreak = {
                    if (!active) {
                        val settings = context.getSharedPreferences("daymark_settings", 0)
                        val completed = TimerState.prefs(context).getInt(TimerState.KEY_COMPLETED, 0)
                        val every = settings.getInt("long_break_after", 4).coerceAtLeast(1)
                        val minutes = if (completed > 0 && completed % every == 0) settings.getInt("long_break_minutes", 20) else settings.getInt("short_break_minutes", 5)
                        TimerService.start(context, "BREAK", minutes * 60L)
                    }
                },
                onNewSession = { subject, color, taskTitle, notes, tags, course, chapter, project ->
                    if (!active) {
                        if (subjects.none { it.name.equals(subject, true) }) {
                            coroutineScope.launch(Dispatchers.IO) {
                                database.subjectDao().insert(SubjectEntity(name = subject, colorHex = suggestedSubjectColor(subject)))
                            }
                        }
                        TimerService.start(
                            context,
                            "FOCUS",
                            context.getSharedPreferences("daymark_settings", 0).getInt("focus_minutes", 25) * 60L,
                            subject,
                            color,
                            taskTitle = taskTitle,
                            notes = notes,
                            tags = tags,
                            course = course,
                            chapter = chapter,
                            project = project
                        )
                    }
                },
                onOpenCalendar = { selectedTab = MainTab.CALENDAR },
                onOpenTimebox = { selectedTab = MainTab.TIMEBOX },
                onFinishTimer = { TimerService.finish(context) }
            )
            MainTab.CALENDAR -> CalendarScreen(
                modifier = Modifier.padding(padding),
                selectedDate = selectedDate,
                onDateSelected = { selectedDate = it },
                sessions = sessions,
                tasks = tasks,
                googleEvents = visibleEvents,
                calendars = calendars
            )
            MainTab.TIMEBOX -> TimeboxScreen(
                modifier = Modifier.padding(padding),
                selectedDate = selectedDate,
                onDateSelected = { selectedDate = it },
                database = database,
                activeTimer = active,
                onStartTask = { task, subject ->
                    if (!active) {
                        val color = subjects.firstOrNull { it.name.equals(subject, true) }?.colorHex ?: suggestedSubjectColor(subject)
                        if (subjects.none { it.name.equals(subject, true) }) {
                            coroutineScope.launch(Dispatchers.IO) {
                                database.subjectDao().insert(SubjectEntity(name = subject, colorHex = color))
                            }
                        }
                        TimerService.start(
                            context, "FOCUS",
                            context.getSharedPreferences("daymark_settings", 0).getInt("focus_minutes", 25) * 60L,
                            subject, color, task.id, task.title
                        )
                    }
                },
                onQuickStart = { subject ->
                    if (!active) TimerService.start(context, "FOCUS", context.getSharedPreferences("daymark_settings", 0).getInt("focus_minutes", 25) * 60L, subject, subjects.firstOrNull { it.name == subject }?.colorHex ?: "#5277D8")
                }
            )
            MainTab.STATS -> InsightsScreen(
                modifier = Modifier.padding(padding),
                sessions = sessions,
                subjects = subjects,
                onAddManualSession = { session ->
                    coroutineScope.launch(Dispatchers.IO) { database.studySessionDao().insert(session) }
                },
                onUpdateSession = { session ->
                    coroutineScope.launch(Dispatchers.IO) { database.studySessionDao().update(session.id, session.subjectName, session.subjectColor, session.taskTitle, session.course, session.chapter, session.project, session.notes, session.tagsCsv, session.startEpochMillis, session.endEpochMillis, session.actualSeconds) }
                },
                onDeleteSession = { id ->
                    coroutineScope.launch(Dispatchers.IO) { database.studySessionDao().delete(id) }
                }
            )
            MainTab.SETTINGS -> SettingsScreen(
                modifier = Modifier.padding(padding),
                database = database,
                calendars = calendars,
                onConnectGoogle = onConnectGoogle,
                onSyncGoogle = onSyncGoogle,
                onToggleCalendar = { id, visible ->
                    coroutineScope.launch(Dispatchers.IO) { database.googleCalendarDao().setVisible(id, visible) }
                }
            )
        }
    }
}
