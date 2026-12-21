package com.khata.expensetracker.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

enum class Period { DAY, WEEK, MONTH, YEAR, CUSTOM }

/** A range of whole days: [start, endExclusive) */
data class DayRange(val start: LocalDate, val endExclusive: LocalDate) {
    val days: Long get() = endExclusive.toEpochDay() - start.toEpochDay()
    fun fromMillis(zone: ZoneId = ZoneId.systemDefault()) = Dates.startOfDay(start, zone)
    fun toMillis(zone: ZoneId = ZoneId.systemDefault()) = Dates.startOfDay(endExclusive, zone)
    val lastDay: LocalDate get() = endExclusive.minusDays(1)
}

object Dates {
    fun zone(): ZoneId = ZoneId.systemDefault()

    fun startOfDay(d: LocalDate, zone: ZoneId = zone()): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()

    fun toMillis(d: LocalDate, t: LocalTime, zone: ZoneId = zone()): Long =
        LocalDateTime.of(d, t).atZone(zone).toInstant().toEpochMilli()

    fun toDateTime(millis: Long, zone: ZoneId = zone()): LocalDateTime =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)

    fun toDate(millis: Long, zone: ZoneId = zone()): LocalDate = toDateTime(millis, zone).toLocalDate()

    fun weekStart(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun range(period: Period, anchor: LocalDate, customStart: LocalDate? = null, customEnd: LocalDate? = null): DayRange =
        when (period) {
            Period.DAY -> DayRange(anchor, anchor.plusDays(1))
            Period.WEEK -> weekStart(anchor).let { DayRange(it, it.plusDays(7)) }
            Period.MONTH -> YearMonth.from(anchor).let { DayRange(it.atDay(1), it.plusMonths(1).atDay(1)) }
            Period.YEAR -> DayRange(LocalDate.of(anchor.year, 1, 1), LocalDate.of(anchor.year + 1, 1, 1))
            Period.CUSTOM -> {
                val s = customStart ?: anchor
                val e = customEnd ?: anchor
                if (e < s) DayRange(e, s.plusDays(1)) else DayRange(s, e.plusDays(1))
            }
        }

    fun shift(period: Period, anchor: LocalDate, delta: Long): LocalDate = when (period) {
        Period.DAY -> anchor.plusDays(delta)
        Period.WEEK -> anchor.plusWeeks(delta)
        Period.MONTH -> anchor.plusMonths(delta)
        Period.YEAR -> anchor.plusYears(delta)
        Period.CUSTOM -> anchor
    }
}
