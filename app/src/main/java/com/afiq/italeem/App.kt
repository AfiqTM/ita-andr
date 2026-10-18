package com.afiq.italeem

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        ThemeStore.load()
        Prefs.loadSession()?.let {
            MoodleAPI.token = it.token
            MoodleAPI.privateToken = it.privateToken
            SyncScheduler.schedule(this)
        }
    }
}
