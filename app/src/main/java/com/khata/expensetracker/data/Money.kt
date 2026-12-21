package com.khata.expensetracker.data

import kotlin.math.abs

/** All amounts are stored as Long paise (1 rupee = 100 paise) to avoid floating point errors. */
object Money {
    /** ₹10 crore upper limit per transaction to catch accidental extra zeros. */
    const val MAX_PAISE = 10_00_00_000L * 100L

    enum class Error { EMPTY, INVALID, ZERO, TOO_LARGE, TOO_MANY_DECIMALS }

    sealed interface Result {
        data class Ok(val paise: Long) : Result
        data class Err(val error: Error) : Result
    }

    private val pattern = Regex("""^\d*(\.\d*)?$""")

    /** Converts Devanagari digits (०-९) to ASCII digits so Hindi keyboards work too. */
    fun normalizeDigits(s: String): String = buildString {
        for (c in s) append(if (c in '०'..'९') '0' + (c - '०') else c)
    }

    fun parse(input: String): Result {
        val s = normalizeDigits(input).trim().replace(",", "").replace("₹", "").replace(" ", "")
        if (s.isEmpty()) return Result.Err(Error.EMPTY)
        if (s == "." || !pattern.matches(s)) return Result.Err(Error.INVALID)
        val parts = s.split(".")
        val whole = parts[0].trimStart('0').ifEmpty { "0" }
        val frac = if (parts.size > 1) parts[1] else ""
        if (frac.length > 2) return Result.Err(Error.TOO_MANY_DECIMALS)
        if (whole.length > 10) return Result.Err(Error.TOO_LARGE)
        val paise = whole.toLong() * 100 + frac.padEnd(2, '0').toLong()
        if (paise == 0L) return Result.Err(Error.ZERO)
        if (paise > MAX_PAISE) return Result.Err(Error.TOO_LARGE)
        return Result.Ok(paise)
    }

    /** Indian digit grouping: 12,34,567 */
    fun groupIndian(n: Long): String {
        val s = n.toString()
        if (s.length <= 3) return s
        val last3 = s.takeLast(3)
        var rest = s.dropLast(3)
        val parts = ArrayList<String>()
        while (rest.length > 2) {
            parts.add(0, rest.takeLast(2))
            rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) parts.add(0, rest)
        return parts.joinToString(",") + "," + last3
    }

    /** ₹1,23,456 or ₹1,23,456.50 */
    fun format(paise: Long, symbol: Boolean = true): String {
        val a = abs(paise)
        val rupees = a / 100
        val p = a % 100
        val body = groupIndian(rupees) + if (p != 0L) "." + p.toString().padStart(2, '0') else ""
        val sign = if (paise < 0) "-" else ""
        return sign + (if (symbol) "₹" else "") + body
    }

    /** Short form for chart axes: ₹950, ₹12.5K, ₹3.2L, ₹1.1Cr */
    fun compact(paise: Long): String {
        val r = abs(paise) / 100.0
        val sign = if (paise < 0) "-" else ""
        fun f(v: Double) = if (v >= 100 || v % 1.0 == 0.0) v.toLong().toString() else String.format(java.util.Locale.US, "%.1f", v)
        return sign + when {
            r >= 1_00_00_000 -> "₹" + f(r / 1_00_00_000) + "Cr"
            r >= 1_00_000 -> "₹" + f(r / 1_00_000) + "L"
            r >= 1_000 -> "₹" + f(r / 1_000) + "K"
            else -> "₹" + r.toLong()
        }
    }

    /** Plain machine-readable value: 1234.50 */
    fun plain(paise: Long): String {
        val a = abs(paise)
        return (if (paise < 0) "-" else "") + (a / 100) + "." + (a % 100).toString().padStart(2, '0')
    }

    /** Value for an edit text field: 1234 or 1234.5 */
    fun editable(paise: Long): String {
        val r = paise / 100
        val p = paise % 100
        return when {
            p == 0L -> r.toString()
            p % 10 == 0L -> "$r.${p / 10}"
            else -> "$r.${p.toString().padStart(2, '0')}"
        }
    }
}
