package com.khata.expensetracker.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.khata.expensetracker.KhataApplication
import com.khata.expensetracker.MainActivity
import com.khata.expensetracker.R
import com.khata.expensetracker.data.Lang
import com.khata.expensetracker.i18n.Strings
import com.khata.expensetracker.i18n.stringsFor
import java.time.LocalDate

object Notifier {
    const val CH_REMIND = "expense_reminders"
    const val CH_CLOSING = "daily_closing"
    const val ID_INTERVAL = 100
    const val ID_CLOSING = 200

    private fun strings(ctx: Context): Strings = stringsFor(KhataApplication.of(ctx).settings.current.lang)

    fun ensureChannels(ctx: Context) {
        val s = strings(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_REMIND, s.channelReminders, NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_CLOSING, s.channelClosing, NotificationManager.IMPORTANCE_HIGH))
    }

    fun hasPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun canNotify(ctx: Context): Boolean = hasPermission(ctx) && NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    private fun openAppIntent(ctx: Context, requestCode: Int, open: String, day: LocalDate? = null): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN, open)
            if (day != null) putExtra(MainActivity.EXTRA_DAY, day.toString())
        }
        return PendingIntent.getActivity(ctx, requestCode, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun broadcast(ctx: Context, requestCode: Int, action: String, day: LocalDate): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java).setAction(action).putExtra(ReminderScheduler.EXTRA_DAY, day.toString())
        return PendingIntent.getBroadcast(ctx, requestCode, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun notify(ctx: Context, id: Int, n: android.app.Notification): Boolean {
        if (!canNotify(ctx)) return false
        return try {
            NotificationManagerCompat.from(ctx).notify(id, n); true
        } catch (_: SecurityException) {
            false
        }
    }

    /** The regular "have you spent money?" reminder. Same id each time, so it never stacks up. */
    fun showInterval(ctx: Context): Boolean {
        ensureChannels(ctx)
        val s = strings(ctx)
        val n = NotificationCompat.Builder(ctx, CH_REMIND)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF0B7A55.toInt())
            .setContentTitle(s.notifIntervalTitle)
            .setContentText(s.notifIntervalText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(s.notifIntervalText))
            .setContentIntent(openAppIntent(ctx, 1, MainActivity.OPEN_ADD_EXPENSE))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return notify(ctx, ID_INTERVAL, n)
    }

    fun dayPhrase(s: Strings, day: LocalDate): String {
        val isToday = day == LocalDate.now()
        return if (s.lang == Lang.HI) (if (isToday) "आज" else s.shortDate(day) + " को")
        else (if (isToday) "today" else "on " + s.shortDate(day))
    }

    /**
     * Daily closing reminder. Ongoing (not swipeable on most Android versions), no "skip" action.
     * If the user/OS dismisses it anyway, the delete intent schedules it to come back.
     */
    fun showClosing(ctx: Context, day: LocalDate): Boolean {
        ensureChannels(ctx)
        val app = KhataApplication.of(ctx)
        val s = strings(ctx)
        val snooze = app.settings.current.snoozeMinutes
        val text = s.notifClosingText(dayPhrase(s, day))
        val n = NotificationCompat.Builder(ctx, CH_CLOSING)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF0B7A55.toInt())
            .setContentTitle(s.notifClosingTitle + " – " + s.dayLabel(day))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent(ctx, 2, MainActivity.OPEN_HOME))
            .addAction(0, s.actionAddExpense, openAppIntent(ctx, 3, MainActivity.OPEN_ADD_EXPENSE, day))
            .addAction(0, s.actionNoSpend, broadcast(ctx, 4, ReminderScheduler.ACTION_NO_SPEND, day))
            .addAction(0, s.actionSnooze(snooze), broadcast(ctx, 5, ReminderScheduler.ACTION_SNOOZE, day))
            .setDeleteIntent(broadcast(ctx, 6, ReminderScheduler.ACTION_DISMISSED, day))
            .setOngoing(true)
            .setAutoCancel(false)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        val shown = notify(ctx, ID_CLOSING, n)
        if (shown) app.settings.closingNotificationDay = day.toString()
        return shown
    }

    fun cancelClosing(ctx: Context) {
        NotificationManagerCompat.from(ctx).cancel(ID_CLOSING)
        KhataApplication.of(ctx).settings.closingNotificationDay = null
    }

    fun cancelInterval(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(ID_INTERVAL)

    /** Called whenever a day gets completed (expense added or "spent nothing" confirmed). */
    fun onDayClosed(ctx: Context, day: LocalDate) {
        val app = KhataApplication.of(ctx)
        if (app.settings.closingNotificationDay == day.toString()) {
            cancelClosing(ctx)
            ReminderScheduler.cancelReshow(ctx)
        }
    }
}
