package com.khata.expensetracker.data

import com.khata.expensetracker.i18n.Strings
import java.time.format.DateTimeFormatter

object CsvExporter {
    private val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    fun escape(v: String): String {
        val needsQuotes = v.any { it == ',' || it == '"' || it == '\n' || it == '\r' } || v.startsWith(" ") || v.endsWith(" ")
        // Prevent spreadsheet formula injection from descriptions such as "=SUM(...)".
        val safe = if (v.isNotEmpty() && v[0] in "=+-@") "'$v" else v
        return if (needsQuotes || safe != v) "\"" + safe.replace("\"", "\"\"") + "\"" else v
    }

    /** CSV text with a UTF-8 BOM so Excel shows Hindi correctly. Rows are written oldest first. */
    fun build(rows: List<TxRow>, s: Strings): String {
        val sb = StringBuilder("\uFEFF")
        sb.append(s.csvHeader.joinToString(",") { escape(it) }).append("\r\n")
        for (r in rows.sortedWith(compareBy({ it.tx.timestamp }, { it.tx.id }))) {
            val dt = Dates.toDateTime(r.tx.timestamp)
            val cols = listOf(
                dt.toLocalDate().format(dateFmt),
                dt.toLocalTime().format(timeFmt),
                s.type(r.tx.type),
                r.category.name(s.lang),
                Money.plain(r.tx.amountPaise),
                s.payment(r.tx.payment),
                r.tx.note,
            )
            sb.append(cols.joinToString(",") { escape(it) }).append("\r\n")
        }
        return sb.toString()
    }
}
