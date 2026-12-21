package com.khata.expensetracker.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class DefaultCategory(val key: String, val en: String, val hi: String, val icon: String, val type: TxType)

object DefaultCategories {
    val expense = listOf(
        DefaultCategory("vegetables", "Vegetables", "सब्ज़ियाँ", "🥦", TxType.EXPENSE),
        DefaultCategory("fruits", "Fruits", "फल", "🍎", TxType.EXPENSE),
        DefaultCategory("groceries", "Groceries", "किराना", "🛒", TxType.EXPENSE),
        DefaultCategory("food", "Food / Khaana", "खाना", "🍛", TxType.EXPENSE),
        DefaultCategory("milk", "Milk & Dairy", "दूध और डेयरी", "🥛", TxType.EXPENSE),
        DefaultCategory("petrol", "Petrol", "पेट्रोल", "⛽", TxType.EXPENSE),
        DefaultCategory("diesel", "Diesel", "डीज़ल", "🛢️", TxType.EXPENSE),
        DefaultCategory("transport", "Transport", "यातायात", "🚌", TxType.EXPENSE),
        DefaultCategory("medical", "Medical", "इलाज / डॉक्टर", "🏥", TxType.EXPENSE),
        DefaultCategory("medicines", "Medicines", "दवाइयाँ", "💊", TxType.EXPENSE),
        DefaultCategory("electricity", "Electricity", "बिजली", "💡", TxType.EXPENSE),
        DefaultCategory("water", "Water", "पानी", "🚰", TxType.EXPENSE),
        DefaultCategory("gas", "Gas Cylinder", "गैस सिलेंडर", "🔥", TxType.EXPENSE),
        DefaultCategory("rent", "Rent", "किराया", "🏠", TxType.EXPENSE),
        DefaultCategory("stationery", "Stationery", "स्टेशनरी", "✏️", TxType.EXPENSE),
        DefaultCategory("education", "Education", "शिक्षा", "🎓", TxType.EXPENSE),
        DefaultCategory("recharge", "Mobile Recharge", "मोबाइल रिचार्ज", "📱", TxType.EXPENSE),
        DefaultCategory("internet", "Internet", "इंटरनेट", "🌐", TxType.EXPENSE),
        DefaultCategory("shopping", "Shopping", "खरीदारी", "🛍️", TxType.EXPENSE),
        DefaultCategory("clothing", "Clothing", "कपड़े", "👕", TxType.EXPENSE),
        DefaultCategory("household", "Household Items", "घरेलू सामान", "🧺", TxType.EXPENSE),
        DefaultCategory("personal_care", "Personal Care", "व्यक्तिगत देखभाल", "🧴", TxType.EXPENSE),
        DefaultCategory("entertainment", "Entertainment", "मनोरंजन", "🎬", TxType.EXPENSE),
        DefaultCategory("travel", "Travel", "यात्रा", "✈️", TxType.EXPENSE),
        DefaultCategory("gifts", "Gifts", "उपहार", "🎁", TxType.EXPENSE),
        DefaultCategory("other", "Other", "अन्य", "📦", TxType.EXPENSE),
    )
    val income = listOf(
        DefaultCategory("salary", "Salary", "वेतन", "💼", TxType.INCOME),
        DefaultCategory("pension", "Pension", "पेंशन", "🧓", TxType.INCOME),
        DefaultCategory("business", "Business Income", "व्यापार की आय", "🏪", TxType.INCOME),
        DefaultCategory("interest", "Interest", "ब्याज", "📈", TxType.INCOME),
        DefaultCategory("rent_received", "Rent Received", "किराया प्राप्त", "🏘️", TxType.INCOME),
        DefaultCategory("money_received", "Money Received", "प्राप्त धन", "💰", TxType.INCOME),
        DefaultCategory("gifts_received", "Gifts", "उपहार", "🎁", TxType.INCOME),
        DefaultCategory("other_income", "Other", "अन्य", "➕", TxType.INCOME),
    )
    val all = expense + income

    /** Shown first in Add Expense before the user has any history. */
    val quickExpenseKeys = listOf("vegetables", "groceries", "food", "milk", "petrol", "medicines", "transport", "other")
    val quickIncomeKeys = listOf("salary", "pension", "business", "interest", "rent_received", "money_received", "gifts_received", "other_income")

    /** Emoji choices for custom categories. */
    val iconChoices = listOf(
        "🏷️", "🍞", "🍚", "🥚", "🍗", "🐟", "☕", "🍬", "🧂", "🚗", "🛵", "🚕", "🚆", "🔧", "🧾", "🏦",
        "📚", "🧸", "🐄", "🐕", "🌱", "🙏", "🪔", "💇", "🧹", "🪑", "📺", "💻", "⚽", "🎉", "❤️", "💸",
    )
}

class KhataDb(context: Context, name: String = DB_NAME) : SQLiteOpenHelper(context, name, null, VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE categories(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ckey TEXT UNIQUE,
                name_en TEXT NOT NULL,
                name_hi TEXT NOT NULL,
                icon TEXT NOT NULL,
                type TEXT NOT NULL,
                is_custom INTEGER NOT NULL DEFAULT 0,
                hidden INTEGER NOT NULL DEFAULT 0,
                sort INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL(
            """CREATE TABLE transactions(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                type TEXT NOT NULL,
                amount_paise INTEGER NOT NULL CHECK(amount_paise > 0),
                category_id INTEGER NOT NULL,
                payment TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                ts INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                recurring_id INTEGER)"""
        )
        db.execSQL("CREATE INDEX idx_tx_ts ON transactions(ts)")
        db.execSQL("CREATE INDEX idx_tx_cat ON transactions(category_id)")
        db.execSQL(
            """CREATE TABLE recurring(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                amount_paise INTEGER NOT NULL CHECK(amount_paise > 0),
                category_id INTEGER NOT NULL,
                payment TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                day_of_month INTEGER NOT NULL,
                last_month TEXT NOT NULL,
                active INTEGER NOT NULL DEFAULT 1)"""
        )
        db.execSQL("CREATE TABLE daily_closing(day TEXT PRIMARY KEY, how TEXT NOT NULL, at INTEGER NOT NULL)")
        seedCategories(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 is the first schema. Future migrations go here – never drop user data.
    }

    companion object {
        const val DB_NAME = "khata.db"
        const val VERSION = 1

        fun seedCategories(db: SQLiteDatabase) {
            DefaultCategories.all.forEachIndexed { i, c ->
                val cv = ContentValues().apply {
                    put("ckey", c.key); put("name_en", c.en); put("name_hi", c.hi); put("icon", c.icon)
                    put("type", c.type.name); put("is_custom", 0); put("hidden", 0); put("sort", i)
                }
                db.insertWithOnConflict("categories", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            }
        }
    }
}
