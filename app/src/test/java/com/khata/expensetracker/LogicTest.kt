package com.khata.expensetracker

import com.khata.expensetracker.data.*
import com.khata.expensetracker.i18n.EnglishStrings
import com.khata.expensetracker.i18n.HindiStrings
import com.khata.expensetracker.reminders.ReminderMath
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class MoneyTest {
    private fun ok(s: String) = (Money.parse(s) as Money.Result.Ok).paise
    private fun err(s: String) = (Money.parse(s) as Money.Result.Err).error

    @Test fun parsesValidAmounts() {
        assertEquals(15000L, ok("150"))
        assertEquals(15050L, ok("150.5"))
        assertEquals(15005L, ok("150.05"))
        assertEquals(123456700L, ok("12,34,567"))
        assertEquals(50L, ok(".5"))
        assertEquals(25000L, ok("₹ 250"))
        assertEquals(12300L, ok("१२३"))          // Devanagari digits
    }

    @Test fun rejectsInvalidAmounts() {
        assertEquals(Money.Error.EMPTY, err(""))
        assertEquals(Money.Error.EMPTY, err("   "))
        assertEquals(Money.Error.INVALID, err("abc"))
        assertEquals(Money.Error.INVALID, err("-50"))
        assertEquals(Money.Error.INVALID, err("1.2.3"))
        assertEquals(Money.Error.INVALID, err("."))
        assertEquals(Money.Error.ZERO, err("0"))
        assertEquals(Money.Error.ZERO, err("0.00"))
        assertEquals(Money.Error.TOO_MANY_DECIMALS, err("10.505"))
        assertEquals(Money.Error.TOO_LARGE, err("100000001"))
        assertEquals(Money.Error.TOO_LARGE, err("99999999999999"))
    }

    @Test fun formatsIndianGrouping() {
        assertEquals("₹0", Money.format(0))
        assertEquals("₹999", Money.format(99900))
        assertEquals("₹1,000", Money.format(100000))
        assertEquals("₹1,23,456.50", Money.format(12345650))
        assertEquals("₹1,00,00,000", Money.format(1_00_00_000L * 100))
        assertEquals("-₹250", Money.format(-25000))
        assertEquals("1234.50", Money.plain(123450))
        assertEquals("150.5", Money.editable(15050))
        assertEquals("150.05", Money.editable(15005))
        assertEquals("150", Money.editable(15000))
        assertEquals("₹12.5K", Money.compact(1250000))
        assertEquals("₹3.2L", Money.compact(32000000))
    }

    @Test fun parseFormatRoundTrip() {
        for (p in listOf(1L, 99L, 100L, 15050L, 999999999L)) assertEquals(p, ok(Money.editable(p)))
    }
}

class DatesTest {
    @Test fun ranges() {
        val d = LocalDate.of(2026, 12, 21) // Monday
        assertEquals(DayRange(d, d.plusDays(1)), Dates.range(Period.DAY, d))
        val wed = LocalDate.of(2026, 12, 23)
        assertEquals(DayRange(d, d.plusDays(7)), Dates.range(Period.WEEK, wed))
        assertEquals(DayRange(LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1)), Dates.range(Period.MONTH, d))
        assertEquals(DayRange(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1)), Dates.range(Period.YEAR, d))
        val c = Dates.range(Period.CUSTOM, d, LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 20))
        assertEquals(LocalDate.of(2026, 12, 20), c.start)
        assertEquals(LocalDate.of(2026, 12, 26), c.endExclusive)
        assertEquals(6, c.days)
        assertEquals(LocalDate.of(2026, 11, 21), Dates.shift(Period.MONTH, d, -1))
    }
}

class ReminderMathTest {
    private val day = LocalDate.of(2026, 12, 21)

    @Test fun intervalSlotsSkipClosingTime() {
        val slots = ReminderMath.slotsForDay(day, 3, 9, 21, LocalTime.of(21, 0))
        assertEquals(listOf(12, 15, 18), slots.map { it.hour })
        val noClosing = ReminderMath.slotsForDay(day, 3, 9, 21, null)
        assertEquals(listOf(12, 15, 18, 21), noClosing.map { it.hour })
    }

    @Test fun nextIntervalTrigger() {
        val c = LocalTime.of(21, 0)
        assertEquals(day.atTime(12, 0), ReminderMath.nextIntervalTrigger(day.atTime(7, 0), 3, 9, 21, c))
        assertEquals(day.atTime(15, 0), ReminderMath.nextIntervalTrigger(day.atTime(12, 0), 3, 9, 21, c))
        assertEquals(day.atTime(15, 0), ReminderMath.nextIntervalTrigger(day.atTime(12, 30), 3, 9, 21, c))
        // After the last slot -> tomorrow's first slot
        assertEquals(day.plusDays(1).atTime(12, 0), ReminderMath.nextIntervalTrigger(day.atTime(18, 1), 3, 9, 21, c))
        // Window shorter than interval -> one slot at the end of the window
        assertEquals(day.atTime(11, 0), ReminderMath.nextIntervalTrigger(day.atTime(8, 0), 6, 9, 11, null))
    }

    @Test fun activeHours() {
        assertTrue(ReminderMath.isWithinActiveHours(LocalTime.of(12, 0), 9, 21))
        assertFalse(ReminderMath.isWithinActiveHours(LocalTime.of(8, 59), 9, 21))
        assertFalse(ReminderMath.isWithinActiveHours(LocalTime.of(22, 0), 9, 21))
    }

    @Test fun closingTrigger() {
        val t = LocalTime.of(21, 0)
        assertEquals(day.atTime(21, 0), ReminderMath.nextClosingTrigger(day.atTime(20, 59), t))
        assertEquals(day.plusDays(1).atTime(21, 0), ReminderMath.nextClosingTrigger(day.atTime(21, 0), t))
    }

    @Test fun pendingDays() {
        val t = LocalTime.of(21, 0)
        val first = day.minusDays(2)
        // Before closing time today: only previous unclosed days are pending
        val before = ReminderMath.pendingDays(day.atTime(10, 0), t, first) { it == day.minusDays(1) }
        assertEquals(listOf(day.minusDays(2)), before)
        // After closing time today is pending too
        val after = ReminderMath.pendingDays(day.atTime(21, 5), t, first) { false }
        assertEquals(listOf(day.minusDays(2), day.minusDays(1), day), after)
        // Never before first run, and closed days are excluded
        assertEquals(emptyList<LocalDate>(), ReminderMath.pendingDays(day.atTime(22, 0), t, day) { true })
        // Lookback limit
        assertEquals(7, ReminderMath.pendingDays(day.atTime(22, 0), t, day.minusDays(100)) { false }.size)
    }
}

class RecurringMathTest {
    @Test fun dueDates() {
        val today = LocalDate.of(2026, 12, 21)
        assertEquals(emptyList<LocalDate>(), RecurringMath.dueDates("2026-12", 1, today))
        assertEquals(listOf(LocalDate.of(2026, 12, 1)), RecurringMath.dueDates("2026-11", 1, today))
        assertEquals(emptyList<LocalDate>(), RecurringMath.dueDates("2026-11", 25, today)) // not yet due
        assertEquals(
            listOf(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)),
            RecurringMath.dueDates("2026-09", 1, today),
        )
        // Day 31 in a short month falls on the last day
        assertEquals(listOf(LocalDate.of(2026, 2, 28)), RecurringMath.dueDates("2026-01", 31, LocalDate.of(2026, 3, 1)))
        assertEquals(emptyList<LocalDate>(), RecurringMath.dueDates("garbage", 1, today))
    }
}

class CsvAndStringsTest {
    private val cat = Category(1, "food", "Food / Khaana", "खाना", "🍛", TxType.EXPENSE, false, false)
    private fun row(note: String, paise: Long = 15050) = TxRow(
        Transaction(id = 1, type = TxType.EXPENSE, amountPaise = paise, categoryId = 1, payment = PaymentMethod.UPI, note = note,
            timestamp = Dates.toMillis(LocalDate.of(2026, 12, 21), LocalTime.of(9, 5))), cat)

    @Test fun csvEnglish() {
        val csv = CsvExporter.build(listOf(row("Lunch, with \"friends\"")), EnglishStrings)
        assertTrue(csv.startsWith("\uFEFF"))
        val lines = csv.removePrefix("\uFEFF").trim().split("\r\n")
        assertEquals("Date,Time,Type,Category,Amount,Payment Method,Description", lines[0])
        assertEquals("2026-12-21,09:05,Expense,Food / Khaana,150.50,UPI,\"Lunch, with \"\"friends\"\"\"", lines[1])
    }

    @Test fun csvHindiAndFormulaSafety() {
        val csv = CsvExporter.build(listOf(row("=1+1")), HindiStrings)
        val lines = csv.removePrefix("\uFEFF").trim().split("\r\n")
        assertEquals("तारीख़,समय,प्रकार,श्रेणी,रकम,भुगतान का तरीका,विवरण", lines[0])
        assertEquals("2026-12-21,09:05,खर्च,खाना,150.50,UPI,\"'=1+1\"", lines[1])
    }

    @Test fun languagesAreComplete() {
        for (s in listOf(EnglishStrings, HindiStrings)) {
            PaymentMethod.entries.forEach { assertTrue(s.payment(it).isNotBlank()) }
            assertEquals(7, s.csvHeader.size)
            assertEquals(s.today, s.dayLabel(LocalDate.now()))
            assertEquals(s.yesterday, s.dayLabel(LocalDate.now().minusDays(1)))
        }
        assertEquals("खर्च जोड़ें", HindiStrings.addExpense)
        assertEquals("क्या आपने हाल ही में कोई खर्च किया है? अपना खर्च दर्ज करना न भूलें।", HindiStrings.notifIntervalText)
        assertEquals("Have you spent any money recently? Remember to record your expenses.", EnglishStrings.notifIntervalText)
        // Category names switch with language, the stored record does not change
        assertEquals("खाना", cat.name(Lang.HI))
        assertEquals("Food / Khaana", cat.name(Lang.EN))
    }

    @Test fun allDefaultCategoriesPresent() {
        assertEquals(26, DefaultCategories.expense.size)
        assertEquals(8, DefaultCategories.income.size)
        assertEquals(DefaultCategories.all.size, DefaultCategories.all.map { it.key }.toSet().size)
        DefaultCategories.all.forEach { assertTrue(it.en.isNotBlank() && it.hi.isNotBlank() && it.icon.isNotBlank()) }
    }
}
