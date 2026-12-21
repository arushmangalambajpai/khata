package com.khata.expensetracker.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

object RecurringMath {
    /** Dates for which a monthly rule must still generate an entry, oldest first. */
    fun dueDates(lastMonth: String, dayOfMonth: Int, today: LocalDate): List<LocalDate> {
        val last = runCatching { YearMonth.parse(lastMonth) }.getOrNull() ?: return emptyList()
        val out = ArrayList<LocalDate>()
        var m = last.plusMonths(1)
        val current = YearMonth.from(today)
        while (m <= current && out.size < 120) {
            val d = m.atDay(dayOfMonth.coerceIn(1, m.lengthOfMonth()))
            if (d > today) break
            out.add(d)
            m = m.plusMonths(1)
        }
        return out
    }
}

/**
 * Single source of truth for all financial data. Everything is stored locally in SQLite.
 * Reads are blocking (call from Dispatchers.IO or via [observe]); writes bump [changes]
 * so every observing screen recomputes from the database.
 */
class Repository(context: Context, dbName: String = KhataDb.DB_NAME) {
    private val helper = KhataDb(context.applicationContext, dbName)
    private val db: SQLiteDatabase get() = helper.writableDatabase

    private val _changes = MutableStateFlow(0L)
    val changes: StateFlow<Long> = _changes

    fun notifyChanged() = _changes.update { it + 1 }

    fun <T> observe(block: () -> T): Flow<T> = _changes.map { block() }.flowOn(Dispatchers.IO)

    // ---------------------------------------------------------------- categories

    private fun Cursor.toCategory(o: Int = 0): Category = Category(
        id = getLong(o), key = if (isNull(o + 1)) null else getString(o + 1),
        nameEn = getString(o + 2), nameHi = getString(o + 3), icon = getString(o + 4),
        type = TxType.of(getString(o + 5)), isCustom = getInt(o + 6) == 1, hidden = getInt(o + 7) == 1,
    )

    private val catCols = "id,ckey,name_en,name_hi,icon,type,is_custom,hidden"

    fun categories(type: TxType? = null, includeHidden: Boolean = false): List<Category> {
        val where = ArrayList<String>()
        val args = ArrayList<String>()
        if (type != null) { where += "type=?"; args += type.name }
        if (!includeHidden) where += "hidden=0"
        val sql = "SELECT $catCols FROM categories" + (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) + " ORDER BY sort, id"
        return db.rawQuery(sql, args.toTypedArray()).use { c -> buildList { while (c.moveToNext()) add(c.toCategory()) } }
    }

    fun category(id: Long): Category? =
        db.rawQuery("SELECT $catCols FROM categories WHERE id=?", arrayOf(id.toString())).use { if (it.moveToFirst()) it.toCategory() else null }

    fun addCategory(name: String, icon: String, type: TxType): Long {
        val n = name.trim()
        require(n.isNotEmpty())
        val maxSort = db.rawQuery("SELECT COALESCE(MAX(sort),0) FROM categories", null).use { it.moveToFirst(); it.getInt(0) }
        val id = db.insertOrThrow("categories", null, ContentValues().apply {
            putNull("ckey"); put("name_en", n); put("name_hi", n); put("icon", icon); put("type", type.name)
            put("is_custom", 1); put("hidden", 0); put("sort", maxSort + 1)
        })
        notifyChanged()
        return id
    }

    fun setCategoryHidden(id: Long, hidden: Boolean) {
        db.update("categories", ContentValues().apply { put("hidden", if (hidden) 1 else 0) }, "id=?", arrayOf(id.toString()))
        notifyChanged()
    }

    fun categoryUsage(id: Long): Int =
        db.rawQuery("SELECT COUNT(*) FROM transactions WHERE category_id=?", arrayOf(id.toString())).use { it.moveToFirst(); it.getInt(0) } +
            db.rawQuery("SELECT COUNT(*) FROM recurring WHERE category_id=?", arrayOf(id.toString())).use { it.moveToFirst(); it.getInt(0) }

    /** Deletes a custom category if unused, otherwise hides it. Returns true if deleted. */
    fun deleteCustomCategory(id: Long): Boolean {
        val c = category(id) ?: return false
        if (!c.isCustom) return false
        return if (categoryUsage(id) == 0) {
            db.delete("categories", "id=?", arrayOf(id.toString())); notifyChanged(); true
        } else {
            setCategoryHidden(id, true); false
        }
    }

    /** Most used categories in the last 120 days. */
    fun frequentCategories(type: TxType, limit: Int = 8): List<Category> {
        val since = System.currentTimeMillis() - 120L * 24 * 3600 * 1000
        val ids = db.rawQuery(
            "SELECT category_id, COUNT(*) n FROM transactions WHERE type=? AND created_at>=? GROUP BY category_id ORDER BY n DESC, MAX(created_at) DESC LIMIT ?",
            arrayOf(type.name, since.toString(), limit.toString())
        ).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }
        val all = categories(type).associateBy { it.id }
        return ids.mapNotNull { all[it] }
    }

    // ---------------------------------------------------------------- transactions

    private val txSelect = """SELECT t.id,t.type,t.amount_paise,t.category_id,t.payment,t.note,t.ts,t.created_at,t.recurring_id,
        c.id,c.ckey,c.name_en,c.name_hi,c.icon,c.type,c.is_custom,c.hidden
        FROM transactions t LEFT JOIN categories c ON c.id=t.category_id"""

    private fun Cursor.toRow(): TxRow {
        val tx = Transaction(
            id = getLong(0), type = TxType.of(getString(1)), amountPaise = getLong(2), categoryId = getLong(3),
            payment = PaymentMethod.of(getString(4)), note = getString(5) ?: "", timestamp = getLong(6),
            createdAt = getLong(7), recurringId = if (isNull(8)) null else getLong(8),
        )
        val cat = if (isNull(9)) Category.UNKNOWN.copy(type = tx.type) else toCategory(9)
        return TxRow(tx, cat)
    }

    fun transactions(f: TxFilter = TxFilter(), limit: Int? = null): List<TxRow> {
        val where = ArrayList<String>()
        val args = ArrayList<String>()
        if (f.type != null) { where += "t.type=?"; args += f.type.name }
        if (f.categoryId != null) { where += "t.category_id=?"; args += f.categoryId.toString() }
        if (f.payment != null) { where += "t.payment=?"; args += f.payment.name }
        if (f.from != null) { where += "t.ts>=?"; args += f.from.toString() }
        if (f.to != null) { where += "t.ts<?"; args += f.to.toString() }
        val q = Money.normalizeDigits(f.query.trim())
        if (q.isNotEmpty()) {
            val like = "%" + q.replace("%", "").replace("_", "") + "%"
            where += "(t.note LIKE ? OR c.name_en LIKE ? OR c.name_hi LIKE ? OR CAST(t.amount_paise/100 AS TEXT) LIKE ?)"
            args += listOf(like, like, like, like)
        }
        val sql = txSelect + (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) +
            " ORDER BY t.ts DESC, t.id DESC" + (if (limit != null) " LIMIT $limit" else "")
        return db.rawQuery(sql, args.toTypedArray()).use { c -> buildList { while (c.moveToNext()) add(c.toRow()) } }
    }

    fun transaction(id: Long): TxRow? =
        db.rawQuery("$txSelect WHERE t.id=?", arrayOf(id.toString())).use { if (it.moveToFirst()) it.toRow() else null }

    private fun Transaction.values(includeId: Boolean) = ContentValues().apply {
        if (includeId) put("id", id)
        put("type", type.name); put("amount_paise", amountPaise); put("category_id", categoryId)
        put("payment", payment.name); put("note", note.trim()); put("ts", timestamp); put("created_at", createdAt)
        if (recurringId != null) put("recurring_id", recurringId) else putNull("recurring_id")
    }

    private fun validate(tx: Transaction) {
        require(tx.amountPaise in 1..Money.MAX_PAISE) { "Invalid amount" }
    }

    fun insert(tx: Transaction): Long {
        validate(tx)
        val id = db.insertOrThrow("transactions", null, tx.copy(id = 0).values(false))
        if (tx.type == TxType.EXPENSE) markExpenseDay(Dates.toDate(tx.timestamp))
        notifyChanged()
        return id
    }

    /** Re-inserts a deleted transaction with its original id (used by Undo). */
    fun restore(tx: Transaction) {
        validate(tx)
        db.insertWithOnConflict("transactions", null, tx.values(true), SQLiteDatabase.CONFLICT_REPLACE)
        notifyChanged()
    }

    fun update(tx: Transaction) {
        validate(tx)
        db.update("transactions", tx.values(false), "id=?", arrayOf(tx.id.toString()))
        if (tx.type == TxType.EXPENSE) markExpenseDay(Dates.toDate(tx.timestamp))
        notifyChanged()
    }

    fun delete(id: Long): Transaction? {
        val row = transaction(id) ?: return null
        db.delete("transactions", "id=?", arrayOf(id.toString()))
        notifyChanged()
        return row.tx
    }

    fun lastExpenseCreatedAt(): Long? =
        db.rawQuery("SELECT MAX(created_at) FROM transactions WHERE type='EXPENSE'", null).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }

    fun count(): Int = db.rawQuery("SELECT COUNT(*) FROM transactions", null).use { it.moveToFirst(); it.getInt(0) }

    // ---------------------------------------------------------------- aggregates

    fun sum(type: TxType, from: Long? = null, to: Long? = null): Long {
        val where = arrayListOf("type=?")
        val args = arrayListOf(type.name)
        if (from != null) { where += "ts>=?"; args += from.toString() }
        if (to != null) { where += "ts<?"; args += to.toString() }
        return db.rawQuery("SELECT COALESCE(SUM(amount_paise),0) FROM transactions WHERE " + where.joinToString(" AND "), args.toTypedArray())
            .use { it.moveToFirst(); it.getLong(0) }
    }

    fun categoryTotals(type: TxType, from: Long, to: Long): List<Pair<Category, Long>> {
        val totals = db.rawQuery(
            "SELECT category_id, SUM(amount_paise) s FROM transactions WHERE type=? AND ts>=? AND ts<? GROUP BY category_id ORDER BY s DESC",
            arrayOf(type.name, from.toString(), to.toString())
        ).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0) to c.getLong(1)) } }
        val cats = categories(null, includeHidden = true).associateBy { it.id }
        return totals.map { (id, s) -> (cats[id] ?: Category.UNKNOWN) to s }
    }

    fun paymentTotals(type: TxType, from: Long, to: Long): List<Pair<PaymentMethod, Long>> =
        db.rawQuery(
            "SELECT payment, SUM(amount_paise) s FROM transactions WHERE type=? AND ts>=? AND ts<? GROUP BY payment ORDER BY s DESC",
            arrayOf(type.name, from.toString(), to.toString())
        ).use { c -> buildList { while (c.moveToNext()) add(PaymentMethod.of(c.getString(0)) to c.getLong(1)) } }

    /** Totals per local day for [range]. */
    fun dailyTotals(type: TxType, range: DayRange): Map<LocalDate, Long> {
        val out = HashMap<LocalDate, Long>()
        db.rawQuery(
            "SELECT ts, amount_paise FROM transactions WHERE type=? AND ts>=? AND ts<?",
            arrayOf(type.name, range.fromMillis().toString(), range.toMillis().toString())
        ).use { c -> while (c.moveToNext()) { val d = Dates.toDate(c.getLong(0)); out[d] = (out[d] ?: 0L) + c.getLong(1) } }
        return out
    }

    fun dashboard(today: LocalDate = LocalDate.now()): Dashboard {
        val inc = sum(TxType.INCOME)
        val exp = sum(TxType.EXPENSE)
        val tomorrow = Dates.startOfDay(today.plusDays(1))
        val todayExp = sum(TxType.EXPENSE, Dates.startOfDay(today), tomorrow)
        val weekExp = sum(TxType.EXPENSE, Dates.startOfDay(Dates.weekStart(today)), tomorrow)
        val monthStart = Dates.startOfDay(today.withDayOfMonth(1))
        val monthExp = sum(TxType.EXPENSE, monthStart, tomorrow)
        val monthInc = sum(TxType.INCOME, monthStart, tomorrow)
        val r7 = DayRange(today.minusDays(6), today.plusDays(1))
        val daily = dailyTotals(TxType.EXPENSE, r7)
        val last7 = (0..6).map { daily[r7.start.plusDays(it.toLong())] ?: 0L }
        return Dashboard(inc - exp, inc, exp, todayExp, weekExp, monthExp, monthInc, last7, transactions(limit = 6))
    }

    // ---------------------------------------------------------------- recurring income

    fun recurring(): List<Pair<Recurring, Category>> {
        val cats = categories(null, includeHidden = true).associateBy { it.id }
        return db.rawQuery("SELECT id,amount_paise,category_id,payment,note,day_of_month,last_month,active FROM recurring ORDER BY id", null).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val r = Recurring(c.getLong(0), c.getLong(1), c.getLong(2), PaymentMethod.of(c.getString(3)), c.getString(4) ?: "",
                        c.getInt(5), c.getString(6), c.getInt(7) == 1)
                    add(r to (cats[r.categoryId] ?: Category.UNKNOWN))
                }
            }
        }
    }

    fun addRecurring(r: Recurring): Long {
        require(r.amountPaise in 1..Money.MAX_PAISE)
        val id = db.insertOrThrow("recurring", null, ContentValues().apply {
            put("amount_paise", r.amountPaise); put("category_id", r.categoryId); put("payment", r.payment.name)
            put("note", r.note); put("day_of_month", r.dayOfMonth.coerceIn(1, 31)); put("last_month", r.lastMonth)
            put("active", if (r.active) 1 else 0)
        })
        notifyChanged()
        return id
    }

    fun setRecurringActive(id: Long, active: Boolean) {
        val values = ContentValues().apply { put("active", if (active) 1 else 0) }
        if (active) {
            // Do not back-fill months that passed while the rule was paused.
            values.put("last_month", YearMonth.now().minusMonths(1).toString())
        }
        db.update("recurring", values, "id=?", arrayOf(id.toString()))
        notifyChanged()
    }

    fun deleteRecurring(id: Long) {
        db.delete("recurring", "id=?", arrayOf(id.toString()))
        notifyChanged()
    }

    /** Adds any monthly income entries that have become due. Returns number added. */
    fun generateRecurring(today: LocalDate = LocalDate.now()): Int {
        var added = 0
        val rules = recurring().map { it.first }.filter { it.active }
        for (r in rules) {
            val dates = RecurringMath.dueDates(r.lastMonth, r.dayOfMonth, today)
            if (dates.isEmpty()) continue
            db.beginTransaction()
            try {
                for (d in dates) {
                    db.insertOrThrow("transactions", null, Transaction(
                        type = TxType.INCOME, amountPaise = r.amountPaise, categoryId = r.categoryId, payment = r.payment,
                        note = r.note, timestamp = Dates.toMillis(d, LocalTime.of(10, 0)), recurringId = r.id,
                    ).values(false))
                    added++
                }
                db.update("recurring", ContentValues().apply { put("last_month", YearMonth.from(dates.last()).toString()) }, "id=?", arrayOf(r.id.toString()))
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        if (added > 0) notifyChanged()
        return added
    }

    // ---------------------------------------------------------------- daily closing

    private fun markExpenseDay(day: LocalDate) {
        if (day <= LocalDate.now()) markDayClosed(day, "expense", notify = false)
    }

    fun markDayClosed(day: LocalDate, how: String, notify: Boolean = true) {
        db.insertWithOnConflict("daily_closing", null, ContentValues().apply {
            put("day", day.toString()); put("how", how); put("at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_IGNORE)
        if (notify) notifyChanged()
    }

    fun closingStatus(day: LocalDate): String? =
        db.rawQuery("SELECT how FROM daily_closing WHERE day=?", arrayOf(day.toString())).use { if (it.moveToFirst()) it.getString(0) else null }

    fun isDayClosed(day: LocalDate): Boolean {
        if (closingStatus(day) != null) return true
        // An expense recorded for that day also completes it.
        val has = db.rawQuery(
            "SELECT 1 FROM transactions WHERE type='EXPENSE' AND ts>=? AND ts<? LIMIT 1",
            arrayOf(Dates.startOfDay(day).toString(), Dates.startOfDay(day.plusDays(1)).toString())
        ).use { it.moveToFirst() }
        if (has) markDayClosed(day, "expense", notify = false)
        return has
    }

    // ---------------------------------------------------------------- backup / restore

    fun backupJson(): String {
        val root = JSONObject()
        root.put("app", "KHATA"); root.put("format", 1); root.put("createdAt", System.currentTimeMillis())
        root.put("categories", JSONArray().apply {
            categories(null, includeHidden = true).forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id); put("key", c.key ?: JSONObject.NULL); put("nameEn", c.nameEn); put("nameHi", c.nameHi)
                    put("icon", c.icon); put("type", c.type.name); put("custom", c.isCustom); put("hidden", c.hidden)
                })
            }
        })
        root.put("transactions", JSONArray().apply {
            transactions().forEach { r ->
                val t = r.tx
                put(JSONObject().apply {
                    put("id", t.id); put("type", t.type.name); put("amountPaise", t.amountPaise); put("categoryId", t.categoryId)
                    put("payment", t.payment.name); put("note", t.note); put("ts", t.timestamp); put("createdAt", t.createdAt)
                    put("recurringId", t.recurringId ?: JSONObject.NULL)
                })
            }
        })
        root.put("recurring", JSONArray().apply {
            recurring().forEach { (r, _) ->
                put(JSONObject().apply {
                    put("id", r.id); put("amountPaise", r.amountPaise); put("categoryId", r.categoryId); put("payment", r.payment.name)
                    put("note", r.note); put("day", r.dayOfMonth); put("lastMonth", r.lastMonth); put("active", r.active)
                })
            }
        })
        root.put("closing", JSONArray().apply {
            db.rawQuery("SELECT day,how,at FROM daily_closing", null).use { c ->
                while (c.moveToNext()) put(JSONObject().apply { put("day", c.getString(0)); put("how", c.getString(1)); put("at", c.getLong(2)) })
            }
        })
        return root.toString()
    }

    data class BackupInfo(val transactions: Int, val categories: Int, val recurring: Int)

    /** Parses and validates a backup without changing anything. Throws on invalid file. */
    fun inspectBackup(json: String): BackupInfo {
        val root = JSONObject(json)
        require(root.optString("app") == "KHATA") { "Not a KHATA backup" }
        return BackupInfo(
            root.getJSONArray("transactions").length(),
            root.getJSONArray("categories").length(),
            root.optJSONArray("recurring")?.length() ?: 0,
        )
    }

    /** Replaces all data with the backup contents in a single database transaction. */
    fun restoreBackup(json: String) {
        val root = JSONObject(json)
        require(root.optString("app") == "KHATA") { "Not a KHATA backup" }
        val cats = root.getJSONArray("categories")
        val txs = root.getJSONArray("transactions")
        val recs = root.optJSONArray("recurring") ?: JSONArray()
        val closing = root.optJSONArray("closing") ?: JSONArray()
        db.beginTransaction()
        try {
            db.delete("transactions", null, null)
            db.delete("categories", null, null)
            db.delete("recurring", null, null)
            db.delete("daily_closing", null, null)
            for (i in 0 until cats.length()) {
                val o = cats.getJSONObject(i)
                db.insertOrThrow("categories", null, ContentValues().apply {
                    put("id", o.getLong("id"))
                    if (o.isNull("key")) putNull("ckey") else put("ckey", o.getString("key"))
                    put("name_en", o.getString("nameEn")); put("name_hi", o.getString("nameHi")); put("icon", o.getString("icon"))
                    put("type", TxType.of(o.getString("type")).name); put("is_custom", if (o.optBoolean("custom")) 1 else 0)
                    put("hidden", if (o.optBoolean("hidden")) 1 else 0); put("sort", i)
                })
            }
            // Make sure default categories exist even if the backup is older.
            KhataDb.seedCategories(db)
            for (i in 0 until txs.length()) {
                val o = txs.getJSONObject(i)
                val amount = o.getLong("amountPaise")
                require(amount in 1..Money.MAX_PAISE) { "Invalid amount in backup" }
                db.insertOrThrow("transactions", null, ContentValues().apply {
                    put("id", o.getLong("id")); put("type", TxType.of(o.getString("type")).name); put("amount_paise", amount)
                    put("category_id", o.getLong("categoryId")); put("payment", PaymentMethod.of(o.getString("payment")).name)
                    put("note", o.optString("note", "")); put("ts", o.getLong("ts")); put("created_at", o.optLong("createdAt", o.getLong("ts")))
                    if (o.isNull("recurringId")) putNull("recurring_id") else put("recurring_id", o.getLong("recurringId"))
                })
            }
            for (i in 0 until recs.length()) {
                val o = recs.getJSONObject(i)
                db.insertOrThrow("recurring", null, ContentValues().apply {
                    put("id", o.getLong("id")); put("amount_paise", o.getLong("amountPaise")); put("category_id", o.getLong("categoryId"))
                    put("payment", PaymentMethod.of(o.getString("payment")).name); put("note", o.optString("note", ""))
                    put("day_of_month", o.getInt("day")); put("last_month", o.getString("lastMonth")); put("active", if (o.optBoolean("active", true)) 1 else 0)
                })
            }
            for (i in 0 until closing.length()) {
                val o = closing.getJSONObject(i)
                db.insertWithOnConflict("daily_closing", null, ContentValues().apply {
                    put("day", o.getString("day")); put("how", o.getString("how")); put("at", o.getLong("at"))
                }, SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyChanged()
    }

    fun close() = helper.close()
}
