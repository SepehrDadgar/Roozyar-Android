package com.sepehr.timebox.data

import androidx.room.withTransaction
import com.sepehr.timebox.calendar.JalaliDate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/**
 * Turns routines into normal planned tasks.
 *
 * Why generate real rows instead of computing repeats on the fly: the calendar, Time Box,
 * Home progress, focus timer and goals all read `planned_tasks`, so they work for routines
 * without any change. Each routine remembers how far it has been generated, so a task you
 * delete is not brought back, and finished days stay as history for the streak.
 */
object Routines {
    /** Days generated ahead, counting today. */
    const val HORIZON_DAYS = 14L

    /** Days of missed history filled in if the app was not opened for a while. */
    private const val MAX_BACKFILL_DAYS = 60L

    const val ALL_DAYS = 127

    const val REPEAT_WEEKLY = 0
    const val REPEAT_INTERVAL = 1
    const val REPEAT_MONTHLY = 2

    private val mutex = Mutex()

    /** 0 = Saturday ... 6 = Friday, the same order the calendar uses. */
    fun weekdayIndex(epochDay: Long): Int = Math.floorMod(epochDay + 5L, 7L).toInt()

    /** Whether the routine is due on [epochDay]. Every N days counts from the day the routine was created. */
    fun runsOn(routine: RoutineEntity, epochDay: Long): Boolean = when (routine.repeatType) {
        REPEAT_INTERVAL ->
            routine.intervalDays >= 1 &&
                Math.floorMod(epochDay - routine.startEpochDay, routine.intervalDays.toLong()) == 0L
        REPEAT_MONTHLY -> {
            // Jalali day of the month; months that are shorter use their last day.
            val date = JalaliDate.from(LocalDate.ofEpochDay(epochDay))
            date.day == minOf(routine.monthDay, date.monthLength())
        }
        else -> routine.weekdayMask and (1 shl weekdayIndex(epochDay)) != 0
    }

    suspend fun materialize(database: AppDatabase, today: Long = LocalDate.now().toEpochDay()) {
        mutex.withLock { database.withTransaction { materializeLocked(database, today) } }
    }

    /** Creates or updates a routine and regenerates its upcoming, unfinished tasks. */
    suspend fun save(database: AppDatabase, routine: RoutineEntity, today: Long = LocalDate.now().toEpochDay()) {
        mutex.withLock {
            database.withTransaction {
                if (routine.id != 0L) database.plannedTaskDao().deleteOpenRoutineTasksFrom(routine.id, today)
                val toSave = if (routine.id == 0L) {
                    routine.copy(startEpochDay = today, generatedThroughEpochDay = today - 1)
                } else {
                    routine.copy(generatedThroughEpochDay = today - 1)
                }
                database.routineDao().insert(toSave)
                materializeLocked(database, today)
            }
        }
    }

    /** Removes the routine and its upcoming unfinished tasks. Finished history stays as ordinary tasks. */
    suspend fun delete(database: AppDatabase, routineId: Long, today: Long = LocalDate.now().toEpochDay()) {
        mutex.withLock {
            database.withTransaction {
                database.plannedTaskDao().deleteOpenRoutineTasksFrom(routineId, today)
                database.plannedTaskDao().detachRoutine(routineId)
                database.routineDao().delete(routineId)
            }
        }
    }

    private suspend fun materializeLocked(database: AppDatabase, today: Long) {
        val horizon = today + HORIZON_DAYS - 1
        val tasks = database.plannedTaskDao()
        database.routineDao().activeNow().forEach { routine ->
            val from = maxOf(routine.generatedThroughEpochDay + 1, routine.startEpochDay, today - MAX_BACKFILL_DAYS)
            if (from > horizon) return@forEach
            for (day in from..horizon) {
                if (!runsOn(routine, day)) continue
                if (tasks.routineInstanceCount(routine.id, day) > 0) continue
                tasks.insert(
                    PlannedTaskEntity(
                        title = routine.title,
                        category = routine.category,
                        dateEpochDay = day,
                        startMinute = routine.startMinute,
                        durationMinutes = routine.durationMinutes,
                        trackAsStudy = routine.trackAsStudy,
                        routineId = routine.id
                    )
                )
            }
            database.routineDao().setGeneratedThrough(routine.id, horizon)
        }
    }

    /**
     * Current streak: finished days in a row, counting back from today. Today does not break the
     * streak while it is still open; any earlier day that was scheduled but not finished does.
     */
    fun streak(instances: List<PlannedTaskEntity>, today: Long): Int {
        var count = 0
        for (task in instances.filter { it.dateEpochDay <= today }.sortedByDescending { it.dateEpochDay }) {
            when {
                task.completed -> count++
                task.dateEpochDay == today -> continue
                else -> break
            }
        }
        return count
    }
}
