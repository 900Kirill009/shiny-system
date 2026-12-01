package ru.cu.deadlines

import android.app.Application
import ru.cu.deadlines.notify.Notifications
import ru.cu.deadlines.work.RefreshScheduler

class DeadlinesApp : Application() {

    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannel(this)
        RefreshScheduler.ensurePeriodic(this)
    }
}
