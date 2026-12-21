package com.khata.expensetracker.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.khata.expensetracker.KhataApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    receiverScope.launch {
        try { block() } finally { pending.finish() }
    }
}

/** Handles alarm triggers and notification action buttons. Not exported: only our own PendingIntents reach it. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        runAsync { handle(ctx, intent) }
    }

    private fun handle(ctx: Context, intent: Intent) {
        val app = KhataApplication.of(ctx)
        val settings = app.settings.current
        val repo = app.repo
        val day = intent.getStringExtra(ReminderScheduler.EXTRA_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
        val now = LocalDateTime.now()

        when (intent.action) {
            ReminderScheduler.ACTION_INTERVAL -> {
                ReminderScheduler.scheduleInterval(ctx)
                if (!settings.intervalEnabled) return
                if (!ReminderMath.isWithinActiveHours(now.toLocalTime(), settings.activeStartHour, settings.activeEndHour)) return
                // Don't nag if an expense was recorded within the last hour.
                val last = repo.lastExpenseCreatedAt()
                if (last != null && System.currentTimeMillis() - last < 60 * 60 * 1000L) return
                Notifier.showInterval(ctx)
            }

            ReminderScheduler.ACTION_CLOSING -> {
                repo.generateRecurring()
                ReminderScheduler.scheduleClosing(ctx)
                if (settings.closingEnabled && !repo.isDayClosed(LocalDate.now())) Notifier.showClosing(ctx, LocalDate.now())
            }

            ReminderScheduler.ACTION_CLOSING_RESHOW -> {
                if (settings.closingEnabled && !repo.isDayClosed(day)) Notifier.showClosing(ctx, day)
            }

            ReminderScheduler.ACTION_NO_SPEND -> {
                repo.markDayClosed(day, "no_spend")
                Notifier.cancelClosing(ctx)
                ReminderScheduler.cancelReshow(ctx)
            }

            ReminderScheduler.ACTION_SNOOZE -> {
                Notifier.cancelClosing(ctx)
                ReminderScheduler.scheduleReshow(ctx, day, now.plusMinutes(settings.snoozeMinutes.toLong()))
            }

            ReminderScheduler.ACTION_DISMISSED -> {
                // Dismissal never completes the day. Bring the reminder back later.
                app.settings.closingNotificationDay = null
                if (repo.isDayClosed(day) || !settings.closingEnabled) return
                val inAnHour = now.plusHours(1)
                val at = if (inAnHour.toLocalDate() == now.toLocalDate() && inAnHour.toLocalTime().isBefore(LocalTime.of(23, 30))) inAnHour
                else now.toLocalDate().plusDays(1).atTime(settings.activeStartHour.coerceIn(5, 12), 0)
                ReminderScheduler.scheduleReshow(ctx, day, at)
            }
        }
    }
}

/** Restores alarms after reboot, app update, time/timezone change, or exact-alarm permission change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        runAsync {
            val app = KhataApplication.of(ctx)
            app.repo.generateRecurring()
            ReminderScheduler.rescheduleAll(ctx)
            val s = app.settings.current
            if (intent.action == Intent.ACTION_BOOT_COMPLETED && s.closingEnabled) {
                val pending = ReminderMath.pendingDays(LocalDateTime.now(), s.closingTime, s.firstRunDay) { app.repo.isDayClosed(it) }
                pending.lastOrNull()?.let { Notifier.showClosing(ctx, it) }
            }
        }
    }
}
