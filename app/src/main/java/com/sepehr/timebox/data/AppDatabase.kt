package com.sepehr.timebox.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SubjectEntity::class,
        StudySessionEntity::class,
        PlannedTaskEntity::class,
        DailyPlanEntity::class,
        GoogleCalendarEntity::class,
        GoogleEventEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun studySessionDao(): StudySessionDao
    abstract fun plannedTaskDao(): PlannedTaskDao
    abstract fun dailyPlanDao(): DailyPlanDao
    abstract fun googleCalendarDao(): GoogleCalendarDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "daymark.db"
            ).build().also { INSTANCE = it }
        }
    }
}
