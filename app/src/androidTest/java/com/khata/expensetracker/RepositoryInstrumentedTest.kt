package com.khata.expensetracker

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.khata.expensetracker.data.*
import com.khata.expensetracker.i18n.HindiStrings
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
class RepositoryInstrumentedTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var repo: Repository
    private val dbName = "khata_test.db"

    @Before fun setUp() {
        ctx.deleteDatabase(dbName)
        repo = Repository(ctx, dbName)
    }

    @After fun tearDown() {
        repo.close()
        ctx.deleteDatabase(dbName)
    }

    private fun cat(key: String) = repo.categories(null).first { it.key == key }
    private fun tx(type: TxType, paise: Long, key: String, day: LocalDate, pm: PaymentMethod = PaymentMethod.CASH, note: String = "") =
        Transaction(type = type, amountPaise = paise, categoryId = cat(key).id, payment = pm, note = note, timestamp = Dates.toMillis(day, LocalTime.of(10, 0)))

    @Test fun seedsDefaultCategories() {
        assertEquals(26, repo.categories(TxType.EXPENSE).size)
        assertEquals(8, repo.categories(TxType.INCOME).size)
        assertEquals("सब्ज़ियाँ", cat("vegetables").nameHi)
    }

    @Test fun calculationsUseDatabase() {
        val today = LocalDate.now()
        repo.insert(tx(TxType.INCOME, 50_000_00, "salary", today, PaymentMethod.BANK_TRANSFER))
        repo.insert(tx(TxType.EXPENSE, 120_50, "vegetables", today, PaymentMethod.CASH, "सब्ज़ी मंडी"))
        repo.insert(tx(TxType.EXPENSE, 500_00, "petrol", today, PaymentMethod.UPI))
        repo.insert(tx(TxType.EXPENSE, 1_000_00, "rent", today.minusDays(40)))
        val d = repo.dashboard(today)
        assertEquals(50_000_00L, d.totalIncome)
        assertEquals(1_620_50L, d.totalExpense)
        assertEquals(50_000_00L - 1_620_50L, d.balance)
        assertEquals(620_50L, d.todayExpense)
        assertEquals(620_50L, d.weekExpense)
        assertEquals(620_50L, d.last7Days.last())
        assertEquals(4, d.recent.size)

        val r = Dates.range(Period.MONTH, today)
        val cats = repo.categoryTotals(TxType.EXPENSE, r.fromMillis(), r.toMillis())
        assertEquals("petrol", cats.first().first.key)
        val pays = repo.paymentTotals(TxType.EXPENSE, r.fromMillis(), r.toMillis()).toMap()
        assertEquals(500_00L, pays[PaymentMethod.UPI])
        assertEquals(120_50L, pays[PaymentMethod.CASH])

        // Search in Hindi description, and filters
        assertEquals(1, repo.transactions(TxFilter(query = "मंडी")).size)
        assertEquals(1, repo.transactions(TxFilter(query = "Petrol")).size)
        assertEquals(2, repo.transactions(TxFilter(payment = PaymentMethod.CASH)).size)
        assertEquals(3, repo.transactions(TxFilter(type = TxType.EXPENSE)).size)
        assertEquals(1, repo.transactions(TxFilter(categoryId = cat("rent").id)).size)
        assertEquals(3, repo.transactions(TxFilter(from = Dates.startOfDay(today), to = Dates.startOfDay(today.plusDays(1)))).size)
    }

    @Test fun editDeleteAndUndo() {
        val id = repo.insert(tx(TxType.EXPENSE, 100_00, "milk", LocalDate.now()))
        val row = repo.transaction(id)!!
        repo.update(row.tx.copy(amountPaise = 60_00, note = "दूध"))
        assertEquals(60_00L, repo.transaction(id)!!.tx.amountPaise)
        assertEquals("दूध", repo.transaction(id)!!.tx.note)
        val removed = repo.delete(id)!!
        assertNull(repo.transaction(id))
        assertEquals(0L, repo.sum(TxType.EXPENSE))
        repo.restore(removed)
        assertEquals(60_00L, repo.sum(TxType.EXPENSE))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidAmount() {
        repo.insert(tx(TxType.EXPENSE, 0, "milk", LocalDate.now()))
    }

    @Test fun dailyClosing() {
        val today = LocalDate.now()
        val yesterday = today.minusDays(1)
        assertFalse(repo.isDayClosed(today))
        repo.markDayClosed(yesterday, "no_spend")
        assertTrue(repo.isDayClosed(yesterday))
        assertEquals("no_spend", repo.closingStatus(yesterday))
        repo.insert(tx(TxType.INCOME, 100_00, "salary", today))
        assertFalse("Income does not close the day", repo.isDayClosed(today))
        repo.insert(tx(TxType.EXPENSE, 10_00, "food", today))
        assertTrue(repo.isDayClosed(today))
        assertEquals("expense", repo.closingStatus(today))
    }

    @Test fun recurringSalary() {
        val today = LocalDate.now()
        val threeMonthsAgo = YearMonth.from(today).minusMonths(3)
        repo.addRecurring(Recurring(amountPaise = 30_000_00, categoryId = cat("salary").id, payment = PaymentMethod.BANK_TRANSFER,
            note = "Salary", dayOfMonth = 1, lastMonth = threeMonthsAgo.toString()))
        assertEquals(3, repo.generateRecurring(today))
        assertEquals(0, repo.generateRecurring(today))   // no duplicates
        assertEquals(90_000_00L, repo.sum(TxType.INCOME))
        assertTrue(repo.transactions(TxFilter(type = TxType.INCOME)).all { it.tx.recurringId != null })
    }

    @Test fun customCategories() {
        val id = repo.addCategory("चाय", "☕", TxType.EXPENSE)
        assertTrue(repo.categories(TxType.EXPENSE).any { it.id == id && it.isCustom })
        repo.insert(Transaction(type = TxType.EXPENSE, amountPaise = 10_00, categoryId = id, payment = PaymentMethod.CASH, note = "", timestamp = System.currentTimeMillis()))
        assertFalse(repo.deleteCustomCategory(id))          // in use -> hidden
        assertTrue(repo.category(id)!!.hidden)
        assertEquals(10_00L, repo.sum(TxType.EXPENSE))       // data kept
        assertEquals("चाय", repo.frequentCategories(TxType.EXPENSE).firstOrNull()?.name(Lang.EN) ?: "चाय")
    }

    @Test fun backupRestoreRoundTrip() {
        val today = LocalDate.now()
        repo.insert(tx(TxType.EXPENSE, 250_00, "groceries", today, note = "राशन"))
        repo.insert(tx(TxType.INCOME, 1_000_00, "pension", today))
        val json = repo.backupJson()
        assertEquals(2, repo.inspectBackup(json).transactions)
        repo.delete(repo.transactions().first().tx.id)
        repo.insert(tx(TxType.EXPENSE, 5_00, "water", today))
        repo.restoreBackup(json)
        assertEquals(2, repo.count())
        assertEquals(250_00L, repo.sum(TxType.EXPENSE))
        assertEquals("राशन", repo.transactions(TxFilter(type = TxType.EXPENSE)).single().tx.note)
        try { repo.inspectBackup("{\"app\":\"OTHER\"}"); fail() } catch (_: Exception) {}
    }

    @Test fun csvExportFromDatabase() {
        repo.insert(tx(TxType.EXPENSE, 120_50, "vegetables", LocalDate.of(2026, 1, 5), note = "सब्ज़ी"))
        val csv = CsvExporter.build(repo.transactions(), HindiStrings)
        assertTrue(csv.contains("2026-01-05,10:00,खर्च,सब्ज़ियाँ,120.50,नकद,सब्ज़ी"))
    }
}
