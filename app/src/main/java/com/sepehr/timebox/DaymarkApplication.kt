package com.sepehr.timebox

import android.app.Application
import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.time.TimerNotifications

class DaymarkApplication : Application() {
    val database: AppDatabase by lazy { AppDatabase.get(this) }

    override fun onCreate() {
        super.onCreate()
        TimerNotifications.createChannels(this)
    }
}
