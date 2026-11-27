package com.sepehr.timebox.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "subjects")
data class SubjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: String = "#5277D8",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "study_sessions")
data class StudySessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subjectName: String,
    val subjectColor: String = "#5277D8",
    val taskId: Long? = null,
    val taskTitle: String = "",
    val course: String = "",
    val chapter: String = "",
    val project: String = "",
    val notes: String = "",
    val tagsCsv: String = "",
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val actualSeconds: Long
)

@Entity(tableName = "planned_tasks")
data class PlannedTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String = "",
    val category: String = "Personal",
    val dateEpochDay: Long,
    val startMinute: Int? = null,
    val durationMinutes: Int = 30,
    val priority: Int = 0,
    val completed: Boolean = false,
    val brainDump: Boolean = false,
    val trackAsStudy: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "daily_plans")
data class DailyPlanEntity(
    @PrimaryKey val dateEpochDay: Long,
    val priorityOne: String = "",
    val priorityTwo: String = "",
    val priorityThree: String = "",
    val brainDump: String = ""
)

@Entity(tableName = "google_calendars")
data class GoogleCalendarEntity(
    @PrimaryKey val calendarId: String,
    val summary: String,
    val color: String = "#4285F4",
    val visible: Boolean = true,
    val accountEmail: String = ""
)

@Entity(tableName = "google_events")
data class GoogleEventEntity(
    @PrimaryKey val eventKey: String,
    val calendarId: String,
    val title: String,
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val allDay: Boolean = false,
    val color: String = "#4285F4",
    val location: String = ""
)
