package com.schedulezero.app

import android.app.Application
import com.schedulezero.app.data.ScheduleRepository
import com.schedulezero.app.notify.Notifications
import com.schedulezero.app.notify.ReminderScheduler
import com.schedulezero.app.sync.SyncManager

class ScheduleZeroApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        SyncManager.init(this)
        ReminderScheduler.syncAll(this, ScheduleRepository.get(this).current)
    }
}
