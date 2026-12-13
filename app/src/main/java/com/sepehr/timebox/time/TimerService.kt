package com.sepehr.timebox.time

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.sepehr.timebox.RoozyarApplication
import com.sepehr.timebox.MainActivity
import com.sepehr.timebox.R
import com.sepehr.timebox.data.StudySessionEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object TimerState {
    const val PREFS = "timer_state"
    const val KEY_RUNNING = "running"
    const val KEY_MODE = "mode"
    const val KEY_START = "start_epoch"
    const val KEY_TARGET = "target_seconds"
    const val KEY_NOTIFIED = "notified"
    const val KEY_SUBJECT = "subject"
    const val KEY_COLOR = "color"
    const val KEY_TASK_ID = "task_id"
    const val KEY_TASK_TITLE = "task_title"
    const val KEY_COURSE = "course"
    const val KEY_CHAPTER = "chapter"
    const val KEY_PROJECT = "project"
    const val KEY_NOTES = "notes"
    const val KEY_TAGS = "tags"
    const val KEY_COMPLETED = "completed_focus_count"

    fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun isRunning(context: Context) = prefs(context).getBoolean(KEY_RUNNING, false)
    fun startedAt(context: Context) = prefs(context).getLong(KEY_START, 0L)
    fun mode(context: Context) = prefs(context).getString(KEY_MODE, "FOCUS") ?: "FOCUS"
    fun elapsedSeconds(context: Context): Long {
        if (!isRunning(context)) return 0L
        return ((System.currentTimeMillis() - startedAt(context)) / 1000L).coerceAtLeast(0L)
    }
    fun targetSeconds(context: Context) = prefs(context).getLong(KEY_TARGET, 25L * 60L)
}

object TimerNotifications {
    const val CHANNEL_TIMER = "roozyar_timer"
    const val CHANNEL_ALERTS = "roozyar_alerts"
    const val NOTIFICATION_ID = 4102

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val timer = NotificationChannel(CHANNEL_TIMER, context.getString(R.string.core_channel_timer_name), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.core_channel_timer_desc)
                setShowBadge(false)
            }
            val alerts = NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.core_channel_alerts_name), NotificationManager.IMPORTANCE_HIGH).apply {
                description = context.getString(R.string.core_channel_alerts_desc)
                enableVibration(true)
                setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI, null)
            }
            manager.createNotificationChannel(timer)
            manager.createNotificationChannel(alerts)
        }
    }
}

class TimerService : Service() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.sepehr.timebox.AppLanguage.wrap(newBase))
    }

    private val handler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var targetWakeLock: PowerManager.WakeLock? = null

    /** Hold the CPU only until the target alert is due, then release it during overtime. */
    private fun holdCpuUntilTarget(elapsedSeconds: Long, targetSeconds: Long) {
        releaseTargetWakeLock()
        val remainingSeconds = (targetSeconds - elapsedSeconds).coerceAtLeast(0L)
        if (remainingSeconds == 0L) return
        val powerManager = getSystemService(PowerManager::class.java)
        targetWakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Roozyar:PomodoroTarget").apply {
            setReferenceCounted(false)
            acquire(remainingSeconds * 1000L + 10_000L)
        }
    }

    private fun releaseTargetWakeLock() {
        targetWakeLock?.let { if (it.isHeld) it.release() }
        targetWakeLock = null
    }

    private fun restoreTargetWakeLock() {
        val prefs = TimerState.prefs(this)
        if (!prefs.getBoolean(TimerState.KEY_RUNNING, false)) return
        val elapsed = TimerState.elapsedSeconds(this)
        holdCpuUntilTarget(elapsed, TimerState.targetSeconds(this))
    }

    private val ticker = object : Runnable {
        override fun run() {
            val prefs = TimerState.prefs(this@TimerService)
            if (!prefs.getBoolean(TimerState.KEY_RUNNING, false)) {
                stopSelf()
                return
            }
            val elapsed = ((System.currentTimeMillis() - prefs.getLong(TimerState.KEY_START, 0L)) / 1000L).coerceAtLeast(0L)
            val target = prefs.getLong(TimerState.KEY_TARGET, 1500L)
            val notified = prefs.getBoolean(TimerState.KEY_NOTIFIED, false)
            val mode = prefs.getString(TimerState.KEY_MODE, "FOCUS") ?: "FOCUS"

            if (elapsed >= target && !notified) {
                prefs.edit().putBoolean(TimerState.KEY_NOTIFIED, true).apply()
                releaseTargetWakeLock()
                showFinishedAlert(mode)
                // Keep the ongoing foreground notification on its quiet channel; the
                // separate alert notification is the one that makes sound/vibrates.
                updateForegroundNotification(mode, elapsed, target, alertChannel = false)
            } else if (notified && elapsed >= target) {
                releaseTargetWakeLock()
                if (elapsed % 60L == 0L) updateForegroundNotification(mode, elapsed, target)
            } else if (elapsed % 60L == 0L) {
                updateForegroundNotification(mode, elapsed, target)
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            null -> {
                if (TimerState.isRunning(this)) {
                    startForeground(TimerNotifications.NOTIFICATION_ID, buildNotification())
                    restoreTargetWakeLock()
                    handler.removeCallbacks(ticker)
                    handler.post(ticker)
                } else stopSelf()
            }
            ACTION_START -> startTimer(intent)
            ACTION_FINISH -> finishTimer()
            ACTION_REFRESH -> {
                if (TimerState.isRunning(this)) {
                    startForeground(TimerNotifications.NOTIFICATION_ID, buildNotification())
                    restoreTargetWakeLock()
                    handler.removeCallbacks(ticker)
                    handler.post(ticker)
                } else stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startTimer(intent: Intent) {
        val prefs = TimerState.prefs(this)
        val mode = intent.getStringExtra(EXTRA_MODE) ?: "FOCUS"
        val target = intent.getLongExtra(EXTRA_TARGET, 25L * 60L).coerceAtLeast(60L)
        prefs.edit()
            .putBoolean(TimerState.KEY_RUNNING, true)
            .putString(TimerState.KEY_MODE, mode)
            .putLong(TimerState.KEY_START, System.currentTimeMillis())
            .putLong(TimerState.KEY_TARGET, target)
            .putBoolean(TimerState.KEY_NOTIFIED, false)
            .putString(TimerState.KEY_SUBJECT, intent.getStringExtra(EXTRA_SUBJECT) ?: "General")
            .putString(TimerState.KEY_COLOR, intent.getStringExtra(EXTRA_COLOR) ?: "#5277D8")
            .putLong(TimerState.KEY_TASK_ID, intent.getLongExtra(EXTRA_TASK_ID, -1L))
            .putString(TimerState.KEY_TASK_TITLE, intent.getStringExtra(EXTRA_TASK_TITLE) ?: "")
            .putString(TimerState.KEY_COURSE, intent.getStringExtra(EXTRA_COURSE) ?: "")
            .putString(TimerState.KEY_CHAPTER, intent.getStringExtra(EXTRA_CHAPTER) ?: "")
            .putString(TimerState.KEY_PROJECT, intent.getStringExtra(EXTRA_PROJECT) ?: "")
            .putString(TimerState.KEY_NOTES, intent.getStringExtra(EXTRA_NOTES) ?: "")
            .putString(TimerState.KEY_TAGS, intent.getStringExtra(EXTRA_TAGS) ?: "")
            .apply()

        holdCpuUntilTarget(0L, target)
        startForeground(TimerNotifications.NOTIFICATION_ID, buildNotification())
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    private fun finishTimer() {
        handler.removeCallbacks(ticker)
        releaseTargetWakeLock()
        val prefs = TimerState.prefs(this)
        var sessionToSave: StudySessionEntity? = null
        if (prefs.getBoolean(TimerState.KEY_RUNNING, false)) {
            val start = prefs.getLong(TimerState.KEY_START, System.currentTimeMillis())
            val end = System.currentTimeMillis()
            val mode = prefs.getString(TimerState.KEY_MODE, "FOCUS") ?: "FOCUS"
            if (mode == "FOCUS") {
                val seconds = ((end - start) / 1000L).coerceAtLeast(1L)
                val taskId = prefs.getLong(TimerState.KEY_TASK_ID, -1L).takeIf { it > 0L }
                sessionToSave = StudySessionEntity(
                    subjectName = prefs.getString(TimerState.KEY_SUBJECT, "General") ?: "General",
                    subjectColor = prefs.getString(TimerState.KEY_COLOR, "#5277D8") ?: "#5277D8",
                    taskId = taskId,
                    taskTitle = prefs.getString(TimerState.KEY_TASK_TITLE, "") ?: "",
                    course = prefs.getString(TimerState.KEY_COURSE, "") ?: "",
                    chapter = prefs.getString(TimerState.KEY_CHAPTER, "") ?: "",
                    project = prefs.getString(TimerState.KEY_PROJECT, "") ?: "",
                    notes = prefs.getString(TimerState.KEY_NOTES, "") ?: "",
                    tagsCsv = prefs.getString(TimerState.KEY_TAGS, "") ?: "",
                    startEpochMillis = start,
                    endEpochMillis = end,
                    actualSeconds = seconds
                )
                prefs.edit().putInt(TimerState.KEY_COMPLETED, prefs.getInt(TimerState.KEY_COMPLETED, 0) + 1).apply()
            }
        }
        prefs.edit().putBoolean(TimerState.KEY_RUNNING, false).apply()

        val session = sessionToSave
        if (session != null) {
            // Keep the service alive until Room confirms that the completed session was written.
            serviceScope.launch {
                runCatching { (application as RoozyarApplication).database.studySessionDao().insert(session) }
                withContext(Dispatchers.Main) { finishServiceCleanup() }
            }
        } else {
            finishServiceCleanup()
        }
    }

    private fun finishServiceCleanup() {
        NotificationManagerCompat.from(this).cancel(TimerNotifications.NOTIFICATION_ID)
        NotificationManagerCompat.from(this).cancel(TimerNotifications.NOTIFICATION_ID + 1)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(): Notification {
        val prefs = TimerState.prefs(this)
        val mode = prefs.getString(TimerState.KEY_MODE, "FOCUS") ?: "FOCUS"
        val start = prefs.getLong(TimerState.KEY_START, System.currentTimeMillis())
        val elapsed = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
        val target = prefs.getLong(TimerState.KEY_TARGET, 1500L)
        return createNotification(mode, elapsed, target, false)
    }

    private fun updateForegroundNotification(mode: String, elapsed: Long, target: Long, alertChannel: Boolean = false) {
        val notification = createNotification(mode, elapsed, target, alertChannel)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(TimerNotifications.NOTIFICATION_ID, notification)
        } else {
            NotificationManagerCompat.from(this).notify(TimerNotifications.NOTIFICATION_ID, notification)
        }
    }

    private fun createNotification(mode: String, elapsed: Long, target: Long, alertChannel: Boolean): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val contentPendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val finishIntent = Intent(this, TimerService::class.java).setAction(ACTION_FINISH)
        val finishPendingIntent = PendingIntent.getService(this, 1, finishIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val overtime = elapsed >= target
        val title = if (overtime) {
            getString(if (mode == "BREAK") R.string.core_notif_break_finished_short else R.string.core_notif_focus_finished_short)
        } else {
            getString(if (mode == "BREAK") R.string.core_notif_break else R.string.core_notif_focus_session)
        }
        val subtitle = if (overtime) {
            getString(R.string.core_notif_overtime, formatDuration(elapsed - target))
        } else {
            getString(R.string.core_notif_remaining, formatDuration(target - elapsed))
        }
        return NotificationCompat.Builder(this, if (alertChannel) TimerNotifications.CHANNEL_ALERTS else TimerNotifications.CHANNEL_TIMER)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(contentPendingIntent)
            .setOnlyAlertOnce(!alertChannel)
            .setOngoing(!overtime)
            .setAutoCancel(false)
            .addAction(0, getString(R.string.core_notif_action_finish), finishPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .build()
    }

    private fun showFinishedAlert(mode: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        val title = getString(if (mode == "BREAK") R.string.core_notif_break_finished else R.string.core_notif_focus_target_reached)
        val notification = NotificationCompat.Builder(this, TimerNotifications.CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(title)
            .setContentText(getString(R.string.core_notif_still_running))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setVibrate(longArrayOf(0, 350, 180, 350))
            .setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI)
            .build()
        NotificationManagerCompat.from(this).notify(TimerNotifications.NOTIFICATION_ID + 1, notification)
    }

    private fun formatDuration(seconds: Long): String {
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, secs) else "%02d:%02d".format(minutes, secs)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        releaseTargetWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.sepehr.timebox.timer.START"
        const val ACTION_FINISH = "com.sepehr.timebox.timer.FINISH"
        const val ACTION_REFRESH = "com.sepehr.timebox.timer.REFRESH"
        const val EXTRA_MODE = "mode"
        const val EXTRA_TARGET = "target"
        const val EXTRA_SUBJECT = "subject"
        const val EXTRA_COLOR = "color"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_TASK_TITLE = "task_title"
        const val EXTRA_COURSE = "course"
        const val EXTRA_CHAPTER = "chapter"
        const val EXTRA_PROJECT = "project"
        const val EXTRA_NOTES = "notes"
        const val EXTRA_TAGS = "tags"

        fun start(
            context: Context,
            mode: String,
            targetSeconds: Long,
            subject: String = "General",
            color: String = "#5277D8",
            taskId: Long = -1L,
            taskTitle: String = "",
            notes: String = "",
            tags: String = "",
            course: String = "",
            chapter: String = "",
            project: String = ""
        ) {
            val intent = Intent(context, TimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MODE, mode)
                putExtra(EXTRA_TARGET, targetSeconds)
                putExtra(EXTRA_SUBJECT, subject)
                putExtra(EXTRA_COLOR, color)
                putExtra(EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_TASK_TITLE, taskTitle)
                putExtra(EXTRA_COURSE, course)
                putExtra(EXTRA_CHAPTER, chapter)
                putExtra(EXTRA_PROJECT, project)
                putExtra(EXTRA_NOTES, notes)
                putExtra(EXTRA_TAGS, tags)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun finish(context: Context) {
            val intent = Intent(context, TimerService::class.java).setAction(ACTION_FINISH)
            context.startService(intent)
        }

        fun refresh(context: Context) {
            val intent = Intent(context, TimerService::class.java).setAction(ACTION_REFRESH)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}

private fun formatDuration(seconds: Long): String {
    val minutes = seconds / 60
    val remainder = seconds % 60
    return "%02d:%02d".format(minutes, remainder)
}
