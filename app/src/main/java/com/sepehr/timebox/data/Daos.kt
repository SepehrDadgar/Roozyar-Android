package com.sepehr.timebox.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SubjectDao {
    @Query("SELECT * FROM subjects ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<SubjectEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(subject: SubjectEntity): Long

    @Query("DELETE FROM subjects")
    suspend fun clearAll()

    @Query("SELECT * FROM subjects WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findByName(name: String): SubjectEntity?
}

@Dao
interface StudySessionDao {
    @Query("SELECT * FROM study_sessions ORDER BY startEpochMillis DESC")
    fun observeAll(): Flow<List<StudySessionEntity>>

    @Query("SELECT * FROM study_sessions WHERE startEpochMillis >= :from AND startEpochMillis < :until ORDER BY startEpochMillis")
    fun observeBetween(from: Long, until: Long): Flow<List<StudySessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: StudySessionEntity): Long

    @Query("UPDATE study_sessions SET subjectName=:subjectName, subjectColor=:subjectColor, taskTitle=:taskTitle, course=:course, chapter=:chapter, project=:project, notes=:notes, tagsCsv=:tagsCsv, startEpochMillis=:start, endEpochMillis=:end, actualSeconds=:seconds WHERE id=:id")
    suspend fun update(id: Long, subjectName: String, subjectColor: String, taskTitle: String, course: String, chapter: String, project: String, notes: String, tagsCsv: String, start: Long, end: Long, seconds: Long)

    @Query("DELETE FROM study_sessions")
    suspend fun clearAll()

    @Query("DELETE FROM study_sessions WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COALESCE(SUM(actualSeconds), 0) FROM study_sessions WHERE startEpochMillis >= :from AND startEpochMillis < :until")
    suspend fun totalSecondsBetween(from: Long, until: Long): Long
}

@Dao
interface PlannedTaskDao {
    @Query("SELECT * FROM planned_tasks WHERE dateEpochDay = :day ORDER BY CASE WHEN startMinute IS NULL THEN 1 ELSE 0 END, startMinute, priority DESC, createdAt")
    fun observeForDay(day: Long): Flow<List<PlannedTaskEntity>>

    @Query("SELECT * FROM planned_tasks ORDER BY dateEpochDay DESC, startMinute")
    fun observeAll(): Flow<List<PlannedTaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: PlannedTaskEntity): Long

    @Query("UPDATE planned_tasks SET completed=:completed WHERE id=:id")
    suspend fun setCompleted(id: Long, completed: Boolean)

    @Query("DELETE FROM planned_tasks")
    suspend fun clearAll()

    @Query("DELETE FROM planned_tasks WHERE id=:id")
    suspend fun delete(id: Long)

    @Query("UPDATE planned_tasks SET title=:title, description=:description, category=:category, dateEpochDay=:dateEpochDay, startMinute=:startMinute, durationMinutes=:durationMinutes, priority=:priority, trackAsStudy=:trackAsStudy WHERE id=:id")
    suspend fun update(id: Long, title: String, description: String, category: String, dateEpochDay: Long, startMinute: Int?, durationMinutes: Int, priority: Int, trackAsStudy: Boolean)

    @Query("SELECT * FROM planned_tasks WHERE routineId IS NOT NULL ORDER BY dateEpochDay DESC")
    fun observeRoutineInstances(): Flow<List<PlannedTaskEntity>>

    @Query("SELECT * FROM planned_tasks WHERE id=:id LIMIT 1")
    suspend fun get(id: Long): PlannedTaskEntity?

    @Query("SELECT COUNT(*) FROM planned_tasks WHERE routineId=:routineId AND dateEpochDay=:day")
    suspend fun routineInstanceCount(routineId: Long, day: Long): Int

    @Query("DELETE FROM planned_tasks WHERE routineId=:routineId AND dateEpochDay>=:fromDay AND completed=0")
    suspend fun deleteOpenRoutineTasksFrom(routineId: Long, fromDay: Long)

    @Query("UPDATE planned_tasks SET routineId=NULL WHERE routineId=:routineId")
    suspend fun detachRoutine(routineId: Long)
}

@Dao
interface RoutineDao {
    @Query("SELECT * FROM routines ORDER BY createdAt")
    fun observeAll(): Flow<List<RoutineEntity>>

    @Query("SELECT * FROM routines")
    suspend fun allNow(): List<RoutineEntity>

    @Query("SELECT * FROM routines WHERE active=1")
    suspend fun activeNow(): List<RoutineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(routine: RoutineEntity): Long

    @Query("UPDATE routines SET generatedThroughEpochDay=:day WHERE id=:id")
    suspend fun setGeneratedThrough(id: Long, day: Long)

    @Query("UPDATE routines SET generatedThroughEpochDay=:day")
    suspend fun resetAllGeneratedThrough(day: Long)

    @Query("DELETE FROM routines WHERE id=:id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM routines")
    suspend fun clearAll()
}

@Dao
interface DailyPlanDao {
    @Query("SELECT * FROM daily_plans WHERE dateEpochDay=:day LIMIT 1")
    suspend fun get(day: Long): DailyPlanEntity?

    @Query("SELECT * FROM daily_plans WHERE dateEpochDay=:day LIMIT 1")
    fun observe(day: Long): Flow<DailyPlanEntity?>

    @Query("SELECT * FROM daily_plans")
    suspend fun all(): List<DailyPlanEntity>

    @Query("DELETE FROM daily_plans")
    suspend fun clearAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(plan: DailyPlanEntity)
}

@Dao
interface GoogleCalendarDao {
    @Query("SELECT * FROM google_calendars ORDER BY summary COLLATE NOCASE")
    fun observeCalendars(): Flow<List<GoogleCalendarEntity>>

    @Query("SELECT * FROM google_calendars")
    suspend fun allCalendarsNow(): List<GoogleCalendarEntity>

    @Query("SELECT * FROM google_calendars WHERE visible=1")
    suspend fun visibleCalendars(): List<GoogleCalendarEntity>

    @Query("DELETE FROM google_calendars")
    suspend fun clearCalendars()

    @Query("DELETE FROM google_calendars WHERE calendarId NOT IN (:keepIds)")
    suspend fun deleteCalendarsExcept(keepIds: List<String>)

    @Query("DELETE FROM google_events WHERE calendarId NOT IN (:keepIds)")
    suspend fun deleteEventsExcept(keepIds: List<String>)

    @Query("DELETE FROM google_events")
    suspend fun clearEvents()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCalendars(items: List<GoogleCalendarEntity>)

    @Query("UPDATE google_calendars SET visible=:visible WHERE calendarId=:id")
    suspend fun setVisible(id: String, visible: Boolean)

    @Query("SELECT * FROM google_events WHERE startEpochMillis < :until AND endEpochMillis >= :from ORDER BY startEpochMillis")
    fun observeEventsBetween(from: Long, until: Long): Flow<List<GoogleEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveEvents(items: List<GoogleEventEntity>)

    @Query("DELETE FROM google_events WHERE calendarId=:calendarId AND startEpochMillis >= :from AND startEpochMillis < :until")
    suspend fun deleteEventsInRange(calendarId: String, from: Long, until: Long)
}
