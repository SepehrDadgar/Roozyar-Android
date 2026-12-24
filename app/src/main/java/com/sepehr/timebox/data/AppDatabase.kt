package com.sepehr.timebox.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SubjectEntity::class,
        StudySessionEntity::class,
        PlannedTaskEntity::class,
        DailyPlanEntity::class,
        GoogleCalendarEntity::class,
        GoogleEventEntity::class,
        RoutineEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun studySessionDao(): StudySessionDao
    abstract fun plannedTaskDao(): PlannedTaskDao
    abstract fun dailyPlanDao(): DailyPlanDao
    abstract fun googleCalendarDao(): GoogleCalendarDao
    abstract fun routineDao(): RoutineDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        /** v1 -> v2: repeating routines. Existing data is kept as it is. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `routines` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`category` TEXT NOT NULL, " +
                        "`startMinute` INTEGER, " +
                        "`durationMinutes` INTEGER NOT NULL, " +
                        "`weekdayMask` INTEGER NOT NULL, " +
                        "`trackAsStudy` INTEGER NOT NULL, " +
                        "`active` INTEGER NOT NULL, " +
                        "`startEpochDay` INTEGER NOT NULL, " +
                        "`generatedThroughEpochDay` INTEGER NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL("ALTER TABLE `planned_tasks` ADD COLUMN `routineId` INTEGER")
            }
        }

        /** v2 -> v3: routines can repeat every N days or monthly, not only on weekdays. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `routines` ADD COLUMN `repeatType` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `routines` ADD COLUMN `intervalDays` INTEGER NOT NULL DEFAULT 2")
                db.execSQL("ALTER TABLE `routines` ADD COLUMN `monthDay` INTEGER NOT NULL DEFAULT 1")
            }
        }

        fun get(context: Context): AppDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "daymark.db"
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { INSTANCE = it }
        }
    }
}
