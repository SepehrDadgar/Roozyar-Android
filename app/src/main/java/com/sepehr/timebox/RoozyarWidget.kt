package com.sepehr.timebox

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.data.Routines
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Home screen widget: today's tasks with a checkbox on each. Tapping a row ticks it off without
 * opening the app; tapping the header opens Roozyar. Rows are plain RemoteViews, so no extra library is needed.
 */
class RoozyarWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                render(context, appWidgetManager, appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_TOGGLE) {
            super.onReceive(context, intent)
            return
        }
        val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val tasks = AppDatabase.get(context).plannedTaskDao()
                val task = if (taskId > 0L) tasks.get(taskId) else null
                if (task != null) tasks.setCompleted(task.id, !task.completed)
                val manager = AppWidgetManager.getInstance(context)
                render(context, manager, manager.getAppWidgetIds(ComponentName(context, RoozyarWidgetProvider::class.java)))
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION_TOGGLE = "com.sepehrdadgar.roozyar.widget.TOGGLE"
        private const val EXTRA_TASK_ID = "task_id"
        private const val MAX_ROWS = 5

        private val ROWS = intArrayOf(R.id.widget_row_0, R.id.widget_row_1, R.id.widget_row_2, R.id.widget_row_3, R.id.widget_row_4)
        private val CHECKS = intArrayOf(R.id.widget_check_0, R.id.widget_check_1, R.id.widget_check_2, R.id.widget_check_3, R.id.widget_check_4)
        private val TEXTS = intArrayOf(R.id.widget_text_0, R.id.widget_text_1, R.id.widget_text_2, R.id.widget_text_3, R.id.widget_text_4)

        /** Asks the launcher to redraw the widgets. Cheap, and does nothing when none are placed. */
        fun requestRefresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RoozyarWidgetProvider::class.java))
            if (ids.isEmpty()) return
            context.sendBroadcast(
                Intent(context, RoozyarWidgetProvider::class.java)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            )
        }

        private suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            val localized = AppLanguage.wrap(context)
            val database = AppDatabase.get(context)
            val today = LocalDate.now().toEpochDay()
            // The app may not have been opened today, so make sure today's routine tasks exist.
            Routines.materialize(database, today)
            // Open tasks first, finished ones below, otherwise in time order.
            val tasks = database.plannedTaskDao().observeForDay(today).first()
                .filter { !it.brainDump }
                .sortedBy { it.completed }
            val done = tasks.count { it.completed }

            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val views = RemoteViews(context.packageName, R.layout.widget_today)
            views.setOnClickPendingIntent(R.id.widget_header, open)
            views.setOnClickPendingIntent(R.id.widget_empty, open)
            views.setOnClickPendingIntent(R.id.widget_more, open)
            views.setTextViewText(R.id.widget_title, localized.getString(R.string.widget_title))
            views.setTextViewText(R.id.widget_count, if (tasks.isEmpty()) "" else "$done/${tasks.size}")
            views.setTextViewText(R.id.widget_empty, localized.getString(R.string.widget_empty))
            views.setViewVisibility(R.id.widget_empty, if (tasks.isEmpty()) View.VISIBLE else View.GONE)

            for (i in 0 until MAX_ROWS) {
                val task = tasks.getOrNull(i)
                if (task == null) {
                    views.setViewVisibility(ROWS[i], View.GONE)
                    continue
                }
                views.setViewVisibility(ROWS[i], View.VISIBLE)
                views.setTextViewText(TEXTS[i], task.title)
                views.setTextColor(TEXTS[i], if (task.completed) Color.parseColor("#8E93AD") else Color.parseColor("#F1F2FA"))
                views.setImageViewResource(CHECKS[i], if (task.completed) R.drawable.widget_check_on else R.drawable.widget_check_off)
                views.setOnClickPendingIntent(ROWS[i], togglePending(context, task.id))
            }

            val hidden = tasks.size - MAX_ROWS
            if (hidden > 0) {
                views.setTextViewText(R.id.widget_more, localized.getString(R.string.widget_more, hidden))
                views.setViewVisibility(R.id.widget_more, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_more, View.GONE)
            }

            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun togglePending(context: Context, taskId: Long): PendingIntent {
            val intent = Intent(context, RoozyarWidgetProvider::class.java)
                .setAction(ACTION_TOGGLE)
                .setData(Uri.parse("roozyar://widget/toggle/$taskId"))
                .putExtra(EXTRA_TASK_ID, taskId)
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
