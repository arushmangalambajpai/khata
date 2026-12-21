package com.khata.expensetracker

import android.app.Application
import android.content.Context
import com.khata.expensetracker.data.Repository
import com.khata.expensetracker.data.SettingsStore
import com.khata.expensetracker.reminders.Notifier
import com.khata.expensetracker.reminders.ReminderScheduler
import kotlin.concurrent.thread

class KhataApplication : Application() {
    val repo: Repository by lazy { Repository(this) }
    val settings: SettingsStore by lazy { SettingsStore(this) }

    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannels(this)
        thread(name = "khata-startup") {
            runCatching {
                repo.generateRecurring()
                ReminderScheduler.rescheduleAll(this)
            }
        }
    }

    companion object {
        fun of(ctx: Context): KhataApplication = ctx.applicationContext as KhataApplication
    }
}
