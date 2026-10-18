package com.afiq.italeem

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        OfflineNet.start()
        ThemeStore.load()
        Prefs.loadSession()?.let {
            MoodleAPI.token = it.token
            MoodleAPI.privateToken = it.privateToken
            SyncScheduler.schedule(this)
        }
        Notifier.setup(this)
        OfflineQueue.start(this)
        // reminders for the to-dos already saved on the phone (assignment reminders follow the first load)
        if (MoodleAPI.token.isNotEmpty()) {
            Notifier.scheduleTodos(TodoStore.visible())
            OfflineFileStore.scheduleWork(this)
        }
    }
}
