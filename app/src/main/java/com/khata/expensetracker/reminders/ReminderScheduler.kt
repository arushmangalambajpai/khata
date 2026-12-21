package com.khata.expensetracker.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.khata.expensetracker.KhataApplication
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

object ReminderScheduler {
    private const val P = "com.khata.expensetracker.action."
    const val ACTION_INTERVAL = P + "INTERVAL"
    const val ACTION_CLOSING = P + "CLOSING"
    const val ACTION_CLOSING_RESHOW = P + "CLOSING_RESHOW"
    const val ACTION_NO_SPEND = P + "NO_SPEND"
    const val ACTION_SNOOZE = P + "SNOOZE"
    const val ACTION_DISMISSED = P + "DISMISSED"
    const val EXTRA_DAY = "day"

    private const val RC_INTERVAL = 100
    private const val RC_CLOSING = 200
    private const val RC_RESHOW = 201

    private fun alarmManager(ctx: Context) = ctx.getSystemService(AlarmManager::class.java)

    fun canExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager(ctx).canScheduleExactAlarms()

    private fun pi(ctx: Context, rc: Int, action: String, day: LocalDate? = null, flags: Int = PendingIntent.FLAG_UPDATE_CURRENT): PendingIntent? {
        val i = Intent(ctx, ReminderReceiver::class.java).setAction(action)
        if (day != null) i.putExtra(EXTRA_DAY, day.toString())
        return PendingIntent.getBroadcast(ctx, rc, i, PendingIntent.FLAG_IMMUTABLE or flags)
    }

    private fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun set(ctx: Context, at: LocalDateTime, pending: PendingIntent, exact: Boolean) {
        val am = alarmManager(ctx)
        val time = millis(at)
        try {
            if (exact && canExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending)
            else if (exact) am.setWindow(AlarmManager.RTC_WAKEUP, time, 10 * 60 * 1000L, pending)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending)
        }
    }

    /** Schedules (or cancels) everything according to current settings. Safe to call any time. */
    fun rescheduleAll(ctx: Context) {
        scheduleInterval(ctx)
        scheduleClosing(ctx)
    }

    /** One pending alarm only (fixed request code) – re-scheduling replaces it, so no duplicates. */
    fun scheduleInterval(ctx: Context): LocalDateTime? {
        val s = KhataApplication.of(ctx).settings.current
        val p = pi(ctx, RC_INTERVAL, ACTION_INTERVAL)!!
        if (!s.intervalEnabled) {
            alarmManager(ctx).cancel(p); return null
        }
        val next = ReminderMath.nextIntervalTrigger(
            LocalDateTime.now(), s.intervalHours, s.activeStartHour, s.activeEndHour,
            if (s.closingEnabled) s.closingTime else null,
        )
        set(ctx, next, p, exact = true)
        return next
    }

    fun scheduleClosing(ctx: Context): LocalDateTime? {
        val s = KhataApplication.of(ctx).settings.current
        val p = pi(ctx, RC_CLOSING, ACTION_CLOSING)!!
        if (!s.closingEnabled) {
            alarmManager(ctx).cancel(p); cancelReshow(ctx); return null
        }
        val next = ReminderMath.nextClosingTrigger(LocalDateTime.now(), s.closingTime)
        set(ctx, next, p, exact = true)
        return next
    }

    /** Re-show the closing reminder for [day] at [at] (used by snooze and after dismissal). */
    fun scheduleReshow(ctx: Context, day: LocalDate, at: LocalDateTime) {
        set(ctx, at, pi(ctx, RC_RESHOW, ACTION_CLOSING_RESHOW, day)!!, exact = true)
    }

    fun cancelReshow(ctx: Context) {
        pi(ctx, RC_RESHOW, ACTION_CLOSING_RESHOW, null, PendingIntent.FLAG_NO_CREATE)?.let { alarmManager(ctx).cancel(it); it.cancel() }
    }
}
