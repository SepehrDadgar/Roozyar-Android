package com.sepehr.timebox

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.widget.RemoteViews
import com.sepehr.timebox.calendar.saturdayBasedDayIndex
import com.sepehr.timebox.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Home screen widget with the study-activity heatmap from the Insights tab: the last 26 weeks,
 * one square per day, same colour steps, plus the current streak and today's study time.
 * The grid is drawn into a bitmap, since a widget cannot host a Compose canvas.
 */
class RoozyarHeatmapWidgetProvider : AppWidgetProvider() {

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

    companion object {
        private const val WEEKS = 26
        private const val STREAK_LOOKBACK_WEEKS = 52L

        private val EMPTY = 0xFF2A2F3B.toInt()
        private val TEAL = 0xFF7ED6C7.toInt()

        /** Asks the launcher to redraw the widgets. Cheap, and does nothing when none are placed. */
        fun requestRefresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RoozyarHeatmapWidgetProvider::class.java))
            if (ids.isEmpty()) return
            context.sendBroadcast(
                Intent(context, RoozyarHeatmapWidgetProvider::class.java)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            )
        }

        private suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            val localized = AppLanguage.wrap(context)
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now()
            val gridStart = today.minusWeeks(WEEKS - 1L).let { it.minusDays(it.saturdayBasedDayIndex().toLong()) }
            val dataStart = today.minusWeeks(STREAK_LOOKBACK_WEEKS).let { it.minusDays(it.saturdayBasedDayIndex().toLong()) }

            val sessions = AppDatabase.get(context).studySessionDao().observeBetween(
                dataStart.atStartOfDay(zone).toInstant().toEpochMilli(),
                today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            ).first()
            val secondsByDate = sessions.filter { it.actualSeconds > 0L }
                .groupBy { Instant.ofEpochMilli(it.startEpochMillis).atZone(zone).toLocalDate() }
                .mapValues { (_, daySessions) -> daySessions.sumOf { it.actualSeconds } }

            // Same rule as the Insights tab: today does not break a streak while it is still empty.
            var cursor = if ((secondsByDate[today] ?: 0L) > 0L) today else today.minusDays(1)
            var streak = 0
            while ((secondsByDate[cursor] ?: 0L) > 0L) {
                streak++
                cursor = cursor.minusDays(1)
            }

            val open = PendingIntent.getActivity(
                context, 1, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val views = RemoteViews(context.packageName, R.layout.widget_heatmap)
            views.setOnClickPendingIntent(R.id.widget_heat_root, open)
            views.setTextViewText(R.id.widget_heat_title, localized.getString(R.string.widget_heat_title))
            views.setTextViewText(R.id.widget_heat_streak, if (streak > 0) localized.getString(R.string.routine_streak, streak) else "")
            views.setTextViewText(R.id.widget_heat_stats, localized.getString(R.string.widget_heat_today, formatMinutes(secondsByDate[today] ?: 0L)))
            views.setImageViewBitmap(R.id.widget_heat_image, drawHeatmap(secondsByDate, gridStart, today))
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun drawHeatmap(secondsByDate: Map<LocalDate, Long>, start: LocalDate, today: LocalDate): Bitmap {
            val cell = 20f
            val gap = 5f
            val width = (WEEKS * (cell + gap) - gap).toInt()
            val height = (7 * (cell + gap) - gap).toInt()
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val ramp = listOf(.35f, .6f, .82f, 1f).map { blend(EMPTY, TEAL, it) }
            val future = (EMPTY and 0x00FFFFFF) or (102 shl 24)

            for (week in 0 until WEEKS) {
                for (day in 0..6) {
                    val date = start.plusDays(week * 7L + day)
                    val seconds = secondsByDate[date] ?: 0L
                    paint.color = when {
                        date.isAfter(today) -> future
                        seconds <= 0L -> EMPTY
                        seconds < 30 * 60L -> ramp[0]
                        seconds < 60 * 60L -> ramp[1]
                        seconds < 120 * 60L -> ramp[2]
                        else -> ramp[3]
                    }
                    val left = week * (cell + gap)
                    val top = day * (cell + gap)
                    canvas.drawRoundRect(left, top, left + cell, top + cell, 4f, 4f, paint)
                }
            }
            return bitmap
        }

        private fun blend(from: Int, to: Int, amount: Float): Int {
            fun channel(shift: Int): Int {
                val a = (from shr shift) and 0xFF
                val b = (to shr shift) and 0xFF
                return (a + (b - a) * amount).toInt()
            }
            return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
    }
}
