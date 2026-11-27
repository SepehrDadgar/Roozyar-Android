package com.sepehr.timebox.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.data.DailyPlanEntity
import com.sepehr.timebox.data.PlannedTaskEntity
import com.sepehr.timebox.data.StudySessionEntity
import com.sepehr.timebox.data.SubjectEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import kotlinx.coroutines.flow.first

object BackupManager {
    suspend fun export(context: Context, database: AppDatabase, uri: Uri) = withContext(Dispatchers.IO) {
        val subjects = database.subjectDao().observeAll().first()
        val sessions = database.studySessionDao().observeAll().first()
        val tasks = database.plannedTaskDao().observeAll().first()
        val plans = database.dailyPlanDao().all()

        val root = JSONObject().apply {
            put("app", "Daymark")
            put("schemaVersion", 1)
            put("exportedAt", System.currentTimeMillis())
            put("subjects", JSONArray().apply {
                subjects.forEach { s -> put(JSONObject().put("name", s.name).put("colorHex", s.colorHex)) }
            })
            put("sessions", JSONArray().apply {
                sessions.forEach { s -> put(JSONObject()
                    .put("subjectName", s.subjectName).put("subjectColor", s.subjectColor)
                    .put("taskId", s.taskId ?: JSONObject.NULL).put("taskTitle", s.taskTitle)
                    .put("course", s.course).put("chapter", s.chapter).put("project", s.project)
                    .put("notes", s.notes).put("tagsCsv", s.tagsCsv)
                    .put("startEpochMillis", s.startEpochMillis).put("endEpochMillis", s.endEpochMillis)
                    .put("actualSeconds", s.actualSeconds)) }
            })
            put("tasks", JSONArray().apply {
                tasks.forEach { t -> put(JSONObject()
                    .put("title", t.title).put("description", t.description).put("category", t.category)
                    .put("dateEpochDay", t.dateEpochDay).put("startMinute", t.startMinute ?: JSONObject.NULL)
                    .put("durationMinutes", t.durationMinutes).put("priority", t.priority)
                    .put("completed", t.completed).put("brainDump", t.brainDump)
                    .put("trackAsStudy", t.trackAsStudy).put("createdAt", t.createdAt)) }
            })
            put("dailyPlans", JSONArray().apply {
                plans.forEach { p -> put(JSONObject()
                    .put("dateEpochDay", p.dateEpochDay).put("priorityOne", p.priorityOne)
                    .put("priorityTwo", p.priorityTwo).put("priorityThree", p.priorityThree)
                    .put("brainDump", p.brainDump)) }
            })
            val preferences = context.getSharedPreferences("daymark_settings", Context.MODE_PRIVATE)
            put("settings", JSONObject().apply {
                listOf(
                    "daily_goal_minutes", "weekly_goal_minutes", "focus_minutes",
                    "short_break_minutes", "long_break_minutes", "long_break_after",
                    "last_goal_adjustment_week"
                ).forEach { key ->
                    if (preferences.contains(key)) put(key, preferences.all[key])
                }
            })
        }
        context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(root.toString(2)) }
            ?: throw IllegalStateException("Could not open the selected backup destination")
    }

    suspend fun import(context: Context, database: AppDatabase, uri: Uri): Int = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalStateException("Could not read the selected backup file")
        val root = JSONObject(text)
        val sessionsArray = root.optJSONArray("sessions") ?: JSONArray()
        val tasksArray = findTasksArray(root)
        val plansArray = root.optJSONArray("dailyPlans") ?: JSONArray()
        val subjectsArray = root.optJSONArray("subjects") ?: JSONArray()
        val isDaymarkBackup = root.optString("app") == "Daymark" && root.has("schemaVersion") &&
            root.optJSONArray("subjects") != null && root.optJSONArray("sessions") != null &&
            root.optJSONArray("tasks") != null && root.optJSONArray("dailyPlans") != null
        val isRecognizedLegacyBackup = root.optJSONArray("tasks") != null ||
            root.optJSONArray("priorities") != null || root.opt("brainDump") is String ||
            root.optJSONObject("data")?.optJSONArray("tasks") != null ||
            root.optJSONObject("state")?.optJSONArray("tasks") != null
        require(isDaymarkBackup || isRecognizedLegacyBackup) {
            "This file does not look like a Daymark backup or a supported Time Box export. Your existing data was not changed."
        }
        var imported = 0

        database.withTransaction {
            // A full Daymark backup replaces all local planner records. A legacy Time Box
            // export only replaces planning data, so it cannot erase study history.
            if (isDaymarkBackup) {
                database.subjectDao().clearAll()
                database.studySessionDao().clearAll()
            }
            database.plannedTaskDao().clearAll()
            database.dailyPlanDao().clearAll()
            if (isDaymarkBackup) for (i in 0 until subjectsArray.length()) {
                val item = subjectsArray.optJSONObject(i) ?: continue
                val name = item.optString("name").trim()
                if (name.isNotBlank()) database.subjectDao().insert(
                    SubjectEntity(name = name, colorHex = item.optString("colorHex", "#5277D8"))
                )
            }
            if (isDaymarkBackup) for (i in 0 until sessionsArray.length()) {
                val item = sessionsArray.optJSONObject(i) ?: continue
                val start = item.optLong("startEpochMillis", item.optLong("start", 0L))
                val end = item.optLong("endEpochMillis", item.optLong("end", start))
                if (start <= 0L) continue
                database.studySessionDao().insert(
                    StudySessionEntity(
                        subjectName = item.optString("subjectName", "General"),
                        subjectColor = item.optString("subjectColor", "#5277D8"),
                        taskTitle = item.optString("taskTitle", ""),
                        course = item.optString("course", ""),
                        chapter = item.optString("chapter", ""),
                        project = item.optString("project", ""),
                        notes = item.optString("notes", ""),
                        tagsCsv = item.optString("tagsCsv", ""),
                        startEpochMillis = start,
                        endEpochMillis = end,
                        actualSeconds = item.optLong("actualSeconds", ((end - start) / 1000L).coerceAtLeast(0L))
                    )
                )
                imported++
            }
            for (i in 0 until tasksArray.length()) {
                val item = tasksArray.optJSONObject(i) ?: continue
                val title = item.optString("title", item.optString("text", item.optString("task", item.optString("name", "")))).trim()
                if (title.isBlank()) continue
                val dateEpochDay = when {
                    item.has("dateEpochDay") -> item.optLong("dateEpochDay")
                    item.optString("date").isNotBlank() -> runCatching { LocalDate.parse(item.getString("date")).toEpochDay() }.getOrDefault(LocalDate.now().toEpochDay())
                    else -> LocalDate.now().toEpochDay()
                }
                val startMinute = when {
                    item.has("startMinute") && !item.isNull("startMinute") -> item.optInt("startMinute").takeIf { it in 0..1439 }
                    item.optString("time").contains(":") -> parseTime(item.optString("time"))
                    item.optString("startTime").contains(":") -> parseTime(item.optString("startTime"))
                    else -> null
                }
                database.plannedTaskDao().insert(
                    PlannedTaskEntity(
                        title = title,
                        description = item.optString("description", item.optString("notes", "")),
                        category = item.optString("category", "Personal"),
                        dateEpochDay = dateEpochDay,
                        startMinute = startMinute,
                        durationMinutes = item.optInt("durationMinutes", item.optInt("duration", 30)).coerceIn(15, 720),
                        priority = item.optInt("priority", 0).coerceIn(0, 3),
                        completed = item.optBoolean("completed", false),
                        brainDump = item.optBoolean("brainDump", false),
                        trackAsStudy = item.optBoolean("trackAsStudy", false)
                    )
                )
                imported++
            }
            for (i in 0 until plansArray.length()) {
                val item = plansArray.optJSONObject(i) ?: continue
                database.dailyPlanDao().save(
                    DailyPlanEntity(
                        dateEpochDay = item.optLong("dateEpochDay", LocalDate.now().toEpochDay()),
                        priorityOne = item.optString("priorityOne", ""),
                        priorityTwo = item.optString("priorityTwo", ""),
                        priorityThree = item.optString("priorityThree", ""),
                        brainDump = item.optString("brainDump", "")
                    )
                )
            }
            // The older browser planner used a single-day JSON shape; import its priorities and brain dump too.
            if (plansArray.length() == 0 && (root.has("brainDump") || root.has("priorities"))) {
                val priorities = root.optJSONArray("priorities")
                database.dailyPlanDao().save(
                    DailyPlanEntity(
                        dateEpochDay = runCatching { LocalDate.parse(root.optString("date")).toEpochDay() }.getOrDefault(LocalDate.now().toEpochDay()),
                        priorityOne = priorities?.optString(0, "") ?: root.optString("priority1", ""),
                        priorityTwo = priorities?.optString(1, "") ?: root.optString("priority2", ""),
                        priorityThree = priorities?.optString(2, "") ?: root.optString("priority3", ""),
                        brainDump = root.optString("brainDump", "")
                    )
                )
            }
        }
        root.optJSONObject("settings")?.let { settings ->
            val preferences = context.getSharedPreferences("daymark_settings", Context.MODE_PRIVATE).edit()
            listOf("daily_goal_minutes", "weekly_goal_minutes", "focus_minutes", "short_break_minutes", "long_break_minutes", "long_break_after").forEach { key ->
                if (settings.has(key) && !settings.isNull(key)) preferences.putInt(key, settings.optInt(key))
            }
            if (settings.has("last_goal_adjustment_week") && !settings.isNull("last_goal_adjustment_week")) {
                preferences.putLong("last_goal_adjustment_week", settings.optLong("last_goal_adjustment_week"))
            }
            preferences.apply()
        }
        imported
    }

    private fun findTasksArray(root: JSONObject): JSONArray {
        root.optJSONArray("tasks")?.let { return it }
        root.optJSONObject("data")?.optJSONArray("tasks")?.let { return it }
        root.optJSONObject("state")?.optJSONArray("tasks")?.let { return it }
        return JSONArray()
    }

    private fun parseTime(value: String): Int? = runCatching {
        val parts = value.split(":")
        parts[0].toInt() * 60 + parts[1].toInt()
    }.getOrNull()?.takeIf { it in 0..1439 }

}
