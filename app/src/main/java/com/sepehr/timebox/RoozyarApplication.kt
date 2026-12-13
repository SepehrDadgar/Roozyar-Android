package com.sepehr.timebox

import android.app.Application
import android.content.Context
import com.sepehr.timebox.data.AppDatabase
import com.sepehr.timebox.time.TimerNotifications

class RoozyarApplication : Application() {
    val database: AppDatabase by lazy { AppDatabase.get(this) }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        TimerNotifications.createChannels(this)
    }
}
