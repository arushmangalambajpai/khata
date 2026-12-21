package com.khata.expensetracker.i18n

import com.khata.expensetracker.data.Lang
import com.khata.expensetracker.data.Money
import com.khata.expensetracker.data.PaymentMethod
import com.khata.expensetracker.data.TxType
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * All user-visible text. The compiler guarantees that Hindi and English stay complete,
 * because every entry is abstract.
 */
abstract class Strings {
    abstract val lang: Lang
    val locale: Locale get() = if (lang == Lang.HI) Locale.forLanguageTag("hi-IN") else Locale.forLanguageTag("en-IN")

    abstract val appName: String
    abstract val tagline: String
    abstract val home: String
    abstract val history: String
    abstract val reports: String
    abstract val settings: String

    abstract val addExpense: String
    abstract val addIncome: String
    abstract val editExpense: String
    abstract val editIncome: String
    abstract val expense: String
    abstract val income: String
    abstract val expenses: String
    abstract val all: String

    abstract val availableBalance: String
    abstract val totalIncome: String
    abstract val totalExpense: String
    abstract val today: String
    abstract val yesterday: String
    abstract val thisWeek: String
    abstract val thisMonth: String
    abstract val thisYear: String
    abstract val spentToday: String
    abstract val last7Days: String
    abstract val recentTransactions: String
    abstract val seeAll: String
    abstract val noTransactions: String
    abstract val monthSummary: String

    abstract val amount: String
    abstract val category: String
    abstract val date: String
    abstract val time: String
    abstract val paymentMethod: String
    abstract val receivedVia: String
    abstract val description: String
    abstract val descriptionHint: String
    abstract val optional: String

    abstract val save: String
    abstract val saving: String
    abstract val cancel: String
    abstract val delete: String
    abstract val edit: String
    abstract val ok: String
    abstract val close: String
    abstract val back: String
    abstract val search: String
    abstract val searchHint: String
    abstract val searchCategories: String
    abstract val allCategories: String
    abstract val frequentlyUsed: String
    abstract val more: String
    abstract val noMatches: String

    abstract val addCategory: String
    abstract val newCategoryName: String
    abstract val chooseIcon: String
    abstract val categoryAdded: String
    abstract val manageCategories: String
    abstract val manageCategoriesDesc: String
    abstract val customLabel: String
    abstract val hiddenLabel: String
    abstract val show: String
    abstract val categoryHiddenInUse: String
    abstract val categoryDeleted: String

    abstract val errAmountEmpty: String
    abstract val errAmountInvalid: String
    abstract val errAmountZero: String
    abstract val errAmountTooLarge: String
    abstract val errAmountDecimals: String
    abstract val errCategory: String
    abstract val errNameEmpty: String
    abstract val errSave: String

    abstract val saved: String
    abstract val deleted: String
    abstract val undo: String
    abstract val deleteConfirmTitle: String
    abstract fun deleteConfirmMsg(amount: String, category: String): String
    abstract val discardTitle: String
    abstract val discardMsg: String
    abstract val discard: String
    abstract val keepEditing: String

    abstract val repeatMonthly: String
    abstract fun repeatMonthlyDesc(day: Int): String
    abstract val recurringIncome: String
    abstract val recurringIncomeDesc: String
    abstract val noRecurring: String
    abstract fun everyMonthOnDay(day: Int): String
    abstract val deleteRecurringTitle: String
    abstract val deleteRecurringMsg: String
    abstract val autoAdded: String

    abstract val filterType: String
    abstract val anyCategory: String
    abstract val anyPayment: String
    abstract val allTime: String
    abstract val last30Days: String
    abstract val customRange: String
    abstract val from: String
    abstract val to: String
    abstract val clearFilters: String
    abstract fun txCount(n: Int): String
    abstract val pickStartDate: String
    abstract val pickEndDate: String

    abstract val daily: String
    abstract val weekly: String
    abstract val monthly: String
    abstract val yearly: String
    abstract val custom: String
    abstract val incomeVsExpense: String
    abstract val categoryWise: String
    abstract val paymentBreakdown: String
    abstract val net: String
    abstract val spendingTrend: String
    abstract val yearlyOverview: String
    abstract val noDataPeriod: String
    abstract val transactionsInPeriod: String
    abstract val savedMoney: String
    abstract val overspent: String

    abstract val language: String
    abstract val theme: String
    abstract val themeSystem: String
    abstract val themeLight: String
    abstract val themeDark: String

    abstract val reminders: String
    abstract val intervalReminder: String
    abstract fun intervalReminderDesc(hours: Int): String
    abstract val remindEvery: String
    abstract fun hours(n: Int): String
    abstract val activeHours: String
    abstract val startTime: String
    abstract val endTime: String
    abstract val closingReminder: String
    abstract val closingReminderDesc: String
    abstract val closingTime: String
    abstract val snoozeFor: String
    abstract fun minutes(n: Int): String
    abstract val testReminder: String
    abstract val testReminderSent: String
    abstract val errActiveHours: String

    abstract val permissions: String
    abstract val notifPermission: String
    abstract val exactAlarmPermission: String
    abstract val allowed: String
    abstract val notAllowed: String
    abstract val allow: String
    abstract val notifPermissionNeeded: String

    abstract val dataBackup: String
    abstract val exportCsv: String
    abstract val exportCsvDesc: String
    abstract val exportAll: String
    abstract val exportRange: String
    abstract val saveToFile: String
    abstract val shareFile: String
    abstract fun exportDone(n: Int): String
    abstract val exportFailed: String
    abstract val nothingToExport: String
    abstract val backup: String
    abstract val backupDesc: String
    abstract val restore: String
    abstract val restoreDesc: String
    abstract val restoreConfirmTitle: String
    abstract fun restoreConfirmMsg(tx: Int): String
    abstract val restoreDone: String
    abstract val restoreFailed: String
    abstract val backupDone: String

    abstract fun closingPendingTitle(day: String): String
    abstract val closingPendingMsg: String
    abstract val spentNothing: String
    abstract val dayClosed: String
    abstract fun morePending(n: Int): String

    abstract val notifIntervalTitle: String
    abstract val notifIntervalText: String
    abstract val notifClosingTitle: String
    abstract fun notifClosingText(day: String): String
    abstract val actionAddExpense: String
    abstract val actionNoSpend: String
    abstract fun actionSnooze(min: Int): String
    abstract val channelReminders: String
    abstract val channelClosing: String

    abstract val chooseLanguage: String
    abstract val welcomeText: String
    abstract val about: String
    abstract val aboutText: String
    abstract val version: String

    // CSV
    abstract val csvHeader: List<String>

    abstract fun payment(p: PaymentMethod): String
    fun type(t: TxType) = if (t == TxType.EXPENSE) expense else income

    fun amountError(e: Money.Error): String = when (e) {
        Money.Error.EMPTY -> errAmountEmpty
        Money.Error.INVALID -> errAmountInvalid
        Money.Error.ZERO -> errAmountZero
        Money.Error.TOO_LARGE -> errAmountTooLarge
        Money.Error.TOO_MANY_DECIMALS -> errAmountDecimals
    }

    // ---------- date formatting helpers
    fun fmt(pattern: String): DateTimeFormatter = DateTimeFormatter.ofPattern(pattern, locale)

    fun dayLabel(d: LocalDate, now: LocalDate = LocalDate.now()): String = when (d) {
        now -> today
        now.minusDays(1) -> yesterday
        else -> if (d.year == now.year) d.format(fmt("EEE, d MMM")) else d.format(fmt("d MMM yyyy"))
    }

    fun fullDate(d: LocalDate): String = d.format(fmt("EEE, d MMM yyyy"))
    fun shortDate(d: LocalDate): String = d.format(fmt("d MMM yyyy"))
    fun time(t: java.time.LocalTime): String = t.format(fmt("h:mm a"))
    fun monthYear(d: LocalDate): String = d.format(fmt("MMMM yyyy"))
}

fun stringsFor(lang: Lang): Strings = if (lang == Lang.HI) HindiStrings else EnglishStrings
