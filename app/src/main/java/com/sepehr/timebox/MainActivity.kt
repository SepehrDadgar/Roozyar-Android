package com.sepehr.timebox

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.rememberCoroutineScope
import com.sepehr.timebox.calendar.DeviceCalendarSync
import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.data.DailyPlanEntity
import com.sepehr.timebox.data.GoogleCalendarEntity
import com.sepehr.timebox.data.PlannedTaskEntity
import com.sepehr.timebox.data.Routines
import com.sepehr.timebox.data.StudySessionEntity
import com.sepehr.timebox.data.SubjectEntity
import com.sepehr.timebox.time.TimerService
import com.sepehr.timebox.time.TimerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

class MainActivity : ComponentActivity() {
    private val database: AppDatabase by lazy { (application as RoozyarApplication).database }

    // Bumped every time the app comes to the foreground so phone calendars refresh on return.
    private var resumeTick by mutableIntStateOf(0)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RoozyarAppearance.useSystemColors = getSharedPreferences("daymark_settings", MODE_PRIVATE).getBoolean("dynamic_color", false)
        // Restore the wall-clock timer after the activity is reopened if Android or
        // the user previously stopped the service. A force-stop cannot notify while stopped.
        if (TimerState.isRunning(this)) TimerService.refresh(this)
        setContent {
            RoozyarTheme {
                val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                            this@MainActivity, Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                RoozyarApp(database = database, resumeTick = resumeTick)
            }
        }
    }
}

private enum class MainTab(@StringRes val titleRes: Int, val icon: ImageVector) {
    DASHBOARD(R.string.main_tab_home, Icons.Default.Home),
    CALENDAR(R.string.main_tab_calendar, Icons.Default.CalendarMonth),
    TIMEBOX(R.string.main_tab_timebox, Icons.Default.ViewWeek),
    STATS(R.string.main_tab_insights, Icons.Default.Insights),
    SETTINGS(R.string.main_tab_settings, Icons.Default.Settings)
}

@Composable
private fun RoozyarApp(
    database: AppDatabase,
    resumeTick: Int
) {
    var selectedTab by remember { mutableStateOf(MainTab.DASHBOARD) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var timerTick by remember { mutableLongStateOf(0L) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Calendars already on the phone (Google, Outlook, Samsung, ...), read through Android's Calendar Provider.
    var calendarAccess by remember { mutableStateOf(DeviceCalendarSync.hasPermission(context)) }
    val syncCalendars: (Boolean) -> Unit = { announce ->
        coroutineScope.launch {
            runCatching { DeviceCalendarSync.sync(context, database) }
                .onSuccess { count -> if (announce) Toast.makeText(context, context.getString(R.string.main_toast_synced, count), Toast.LENGTH_SHORT).show() }
                .onFailure { error -> if (announce) Toast.makeText(context, context.getString(R.string.main_toast_sync_failed, error.message ?: ""), Toast.LENGTH_LONG).show() }
        }
    }
    val calendarPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        calendarAccess = granted
        if (granted) syncCalendars(true)
        else Toast.makeText(context, context.getString(R.string.main_toast_cal_denied), Toast.LENGTH_LONG).show()
    }
    LaunchedEffect(resumeTick) {
        calendarAccess = DeviceCalendarSync.hasPermission(context)
        if (calendarAccess) syncCalendars(false)
    }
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

    // Fill in the next two weeks of repeating routines. Runs on every return to the app and when midnight passes.
    LaunchedEffect(resumeTick, LocalDate.now().toEpochDay()) {
        withContext(Dispatchers.IO) { Routines.materialize(database) }
    }

    // Keep the home screen widget in step with changes made inside the app.
    LaunchedEffect(tasks) {
        RoozyarWidgetProvider.requestRefresh(context)
    }
    LaunchedEffect(sessions) {
        RoozyarHeatmapWidgetProvider.requestRefresh(context)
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

    // Shared by Home, Calendar and Time Box: start a focus session for a planned task.
    val startPlannedTask: (PlannedTaskEntity, String) -> Unit = { task, subject ->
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
    }

    Scaffold(
        modifier = Modifier.testTag("roozyar-root-$timerTick"),
        bottomBar = {
            Column {
                Hairline()
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                    MainTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.titleRes)) }
                        )
                    }
                }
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
                onFinishTimer = { TimerService.finish(context) },
                database = database,
                onStartTask = startPlannedTask
            )
            MainTab.CALENDAR -> CalendarScreen(
                modifier = Modifier.padding(padding),
                selectedDate = selectedDate,
                onDateSelected = { selectedDate = it },
                sessions = sessions,
                tasks = tasks,
                googleEvents = visibleEvents,
                calendars = calendars,
                onCreateTask = { task ->
                    coroutineScope.launch(Dispatchers.IO) { database.plannedTaskDao().insert(task) }
                },
                database = database,
                activeTimer = active,
                onStartTask = startPlannedTask
            )
            MainTab.TIMEBOX -> TimeboxScreen(
                modifier = Modifier.padding(padding),
                selectedDate = selectedDate,
                onDateSelected = { selectedDate = it },
                database = database,
                activeTimer = active,
                onStartTask = startPlannedTask,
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
                calendarAccess = calendarAccess,
                onRequestCalendarAccess = { calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR) },
                onSyncCalendars = { syncCalendars(true) },
                onToggleCalendar = { id, visible ->
                    coroutineScope.launch(Dispatchers.IO) { database.googleCalendarDao().setVisible(id, visible) }
                }
            )
        }
    }
}
