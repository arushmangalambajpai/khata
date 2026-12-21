package com.khata.expensetracker.reminders

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Pure scheduling logic, unit tested on the JVM. */
object ReminderMath {

    /**
     * Reminder slots for a day are startHour + k*interval (k >= 1) up to and including endHour.
     * Slots within 45 minutes of the daily closing reminder are skipped to avoid double notifications.
     * If the active window is shorter than the interval, a single slot at endHour is used.
     */
    fun slotsForDay(day: LocalDate, intervalHours: Int, startHour: Int, endHour: Int, closing: LocalTime?): List<LocalDateTime> {
        val interval = intervalHours.coerceIn(1, 12)
        val start = startHour.coerceIn(0, 23)
        val end = if (endHour <= start) 24 else endHour.coerceAtMost(24)
        val endTime = if (end == 24) day.plusDays(1).atStartOfDay().minusMinutes(1) else day.atTime(end, 0)
        val out = ArrayList<LocalDateTime>()
        var t = day.atTime(start, 0).plusHours(interval.toLong())
        while (!t.isAfter(endTime)) {
            out += t
            t = t.plusHours(interval.toLong())
        }
        if (out.isEmpty()) out += endTime
        if (closing == null) return out
        val c = day.atTime(closing)
        return out.filter { Duration.between(it, c).abs().toMinutes() >= 45 }
    }

    fun nextIntervalTrigger(now: LocalDateTime, intervalHours: Int, startHour: Int, endHour: Int, closing: LocalTime?): LocalDateTime {
        for (offset in 0L..2L) {
            val day = now.toLocalDate().plusDays(offset)
            val next = slotsForDay(day, intervalHours, startHour, endHour, closing).firstOrNull { it.isAfter(now) }
            if (next != null) return next
        }
        return now.toLocalDate().plusDays(1).atTime(startHour.coerceIn(0, 23), 0).plusHours(intervalHours.toLong())
    }

    fun isWithinActiveHours(t: LocalTime, startHour: Int, endHour: Int): Boolean {
        val end = if (endHour <= startHour) 24 else endHour
        val minutes = t.hour * 60 + t.minute
        return minutes >= startHour * 60 && minutes <= end * 60 + 5
    }

    fun nextClosingTrigger(now: LocalDateTime, closing: LocalTime): LocalDateTime {
        val today = now.toLocalDate().atTime(closing)
        return if (now.isBefore(today)) today else today.plusDays(1)
    }

    /**
     * Days whose daily closing is due and not completed, oldest first.
     * Looks back at most [lookbackDays] days and never before the first app run.
     */
    fun pendingDays(
        now: LocalDateTime,
        closing: LocalTime,
        firstRunDay: LocalDate,
        lookbackDays: Int = 7,
        isClosed: (LocalDate) -> Boolean,
    ): List<LocalDate> {
        val today = now.toLocalDate()
        var d = maxOf(firstRunDay, today.minusDays(lookbackDays.toLong() - 1))
        val out = ArrayList<LocalDate>()
        while (!d.isAfter(today)) {
            val due = d.isBefore(today) || !now.toLocalTime().isBefore(closing)
            if (due && !isClosed(d)) out += d
            d = d.plusDays(1)
        }
        return out
    }
}
