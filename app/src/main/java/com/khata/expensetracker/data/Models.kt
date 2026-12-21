package com.khata.expensetracker.data

enum class Lang { EN, HI }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class TxType { EXPENSE, INCOME;
    companion object {
        fun of(s: String?): TxType = entries.firstOrNull { it.name == s } ?: EXPENSE
    }
}

enum class PaymentMethod(val icon: String) {
    CASH("💵"), UPI("📲"), BANK_TRANSFER("🏦"), DEBIT_CARD("💳"), CREDIT_CARD("💳"), CHEQUE("🧾"), OTHER("🔖");

    companion object {
        fun of(s: String?): PaymentMethod = entries.firstOrNull { it.name == s } ?: OTHER
    }
}

data class Category(
    val id: Long,
    val key: String?,
    val nameEn: String,
    val nameHi: String,
    val icon: String,
    val type: TxType,
    val isCustom: Boolean,
    val hidden: Boolean,
) {
    fun name(lang: Lang): String =
        if (lang == Lang.HI) nameHi.ifBlank { nameEn } else nameEn.ifBlank { nameHi }

    fun matches(query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return nameEn.contains(q, ignoreCase = true) || nameHi.contains(q, ignoreCase = true) ||
            (key?.replace('_', ' ')?.contains(q, ignoreCase = true) ?: false)
    }

    companion object {
        val UNKNOWN = Category(-1, null, "Unknown", "अज्ञात", "❔", TxType.EXPENSE, false, false)
    }
}

data class Transaction(
    val id: Long = 0,
    val type: TxType,
    val amountPaise: Long,
    val categoryId: Long,
    val payment: PaymentMethod,
    val note: String,
    val timestamp: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val recurringId: Long? = null,
)

data class TxRow(val tx: Transaction, val category: Category)

data class Recurring(
    val id: Long = 0,
    val amountPaise: Long,
    val categoryId: Long,
    val payment: PaymentMethod,
    val note: String,
    val dayOfMonth: Int,
    /** yyyy-MM of the last month for which an entry was generated */
    val lastMonth: String,
    val active: Boolean = true,
)

data class TxFilter(
    val query: String = "",
    val type: TxType? = null,
    val categoryId: Long? = null,
    val payment: PaymentMethod? = null,
    /** inclusive epoch millis */
    val from: Long? = null,
    /** exclusive epoch millis */
    val to: Long? = null,
)

data class Dashboard(
    val balance: Long,
    val totalIncome: Long,
    val totalExpense: Long,
    val todayExpense: Long,
    val weekExpense: Long,
    val monthExpense: Long,
    val monthIncome: Long,
    val last7Days: List<Long>,
    val recent: List<TxRow>,
)
