package com.khata.expensetracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.khata.expensetracker.data.*
import com.khata.expensetracker.i18n.Strings
import com.khata.expensetracker.ui.*
import com.khata.expensetracker.ui.theme.ChartPalette
import com.khata.expensetracker.ui.theme.LocalKhataColors
import java.time.LocalDate
import java.time.YearMonth

data class ReportData(
    val income: Long,
    val expense: Long,
    val categories: List<Pair<Category, Long>>,
    val payments: List<Pair<PaymentMethod, Long>>,
    val expenseSeries: List<Long>,
    val incomeSeries: List<Long>,
    val seriesDates: List<LocalDate>,
    val monthly: Boolean,
    val rows: List<TxRow>,
)

fun buildReport(repo: Repository, range: DayRange, period: Period): ReportData {
    val from = range.fromMillis()
    val to = range.toMillis()
    val monthly = period == Period.YEAR || (period == Period.CUSTOM && range.days > 62)
    val expDaily = repo.dailyTotals(TxType.EXPENSE, range)
    val incDaily = repo.dailyTotals(TxType.INCOME, range)
    val dates: List<LocalDate>
    val exp: List<Long>
    val inc: List<Long>
    if (monthly) {
        val months = generateSequence(YearMonth.from(range.start)) { it.plusMonths(1) }.takeWhile { !it.atDay(1).isAfter(range.lastDay) }.toList()
        dates = months.map { it.atDay(1) }
        exp = months.map { m -> expDaily.filterKeys { YearMonth.from(it) == m }.values.sum() }
        inc = months.map { m -> incDaily.filterKeys { YearMonth.from(it) == m }.values.sum() }
    } else {
        dates = (0 until range.days).map { range.start.plusDays(it) }
        exp = dates.map { expDaily[it] ?: 0L }
        inc = dates.map { incDaily[it] ?: 0L }
    }
    return ReportData(
        income = repo.sum(TxType.INCOME, from, to),
        expense = repo.sum(TxType.EXPENSE, from, to),
        categories = repo.categoryTotals(TxType.EXPENSE, from, to),
        payments = repo.paymentTotals(TxType.EXPENSE, from, to),
        expenseSeries = exp, incomeSeries = inc, seriesDates = dates, monthly = monthly,
        rows = if (period == Period.DAY) repo.transactions(TxFilter(from = from, to = to)) else emptyList(),
    )
}

private fun periodTitle(s: Strings, period: Period, range: DayRange): String = when (period) {
    Period.DAY -> s.fullDate(range.start)
    Period.WEEK -> s.shortDate(range.start) + " – " + s.shortDate(range.lastDay)
    Period.MONTH -> s.monthYear(range.start)
    Period.YEAR -> range.start.year.toString()
    Period.CUSTOM -> s.shortDate(range.start) + " – " + s.shortDate(range.lastDay)
}

@Composable
fun ReportsScreen() {
    val app = LocalApp.current
    val s = LocalStrings.current
    val k = LocalKhataColors.current
    val ctx = LocalContext.current

    var period by rememberSaveable { mutableStateOf(Period.MONTH) }
    var anchor by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var customFrom by rememberSaveable { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var customTo by rememberSaveable { mutableStateOf(LocalDate.now()) }
    val range = Dates.range(period, anchor, customFrom, customTo)
    val data by remember(range, period) { app.repo.observe { buildReport(app.repo, range, period) } }.collectAsState(initial = null)

    Column(Modifier.fillMaxSize()) {
        KhataTopBar(s.reports)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Period.DAY to s.daily, Period.WEEK to s.weekly, Period.MONTH to s.monthly, Period.YEAR to s.yearly, Period.CUSTOM to s.custom).forEach { (p, label) ->
                SelectChip(period == p, label, {
                    if (p == Period.CUSTOM) {
                        showRangePicker(ctx, s, customFrom, customTo) { a, b -> customFrom = a; customTo = b; period = Period.CUSTOM }
                    } else { period = p; anchor = LocalDate.now() }
                })
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val canShift = period != Period.CUSTOM
            IconButton(onClick = { anchor = Dates.shift(period, anchor, -1) }, enabled = canShift, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.ChevronLeft, s.back, modifier = Modifier.size(32.dp))
            }
            Text(periodTitle(s, period, range), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            val nextOk = canShift && Dates.shift(period, anchor, 1).let { Dates.range(period, it).start <= LocalDate.now() }
            IconButton(onClick = { anchor = Dates.shift(period, anchor, 1) }, enabled = nextOk, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.ChevronRight, s.more, modifier = Modifier.size(32.dp))
            }
        }

        val d = data
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (d == null) return@LazyColumn
            item { IncomeVsExpenseCard(d) }
            if (period != Period.DAY && (d.expense > 0 || d.income > 0)) {
                item {
                    SectionCard(title = if (d.monthly) s.yearlyOverview else s.spendingTrend) {
                        val labels = d.seriesDates.map { if (d.monthly) it.format(s.fmt("MMMMM")) else if (period == Period.WEEK) it.format(s.fmt("EEE")) else it.dayOfMonth.toString() }
                        val every = if (d.monthly || d.seriesDates.size <= 8) 1 else 5
                        if (d.monthly) {
                            GroupedBarChart(d.incomeSeries, d.expenseSeries, labels, Modifier.fillMaxWidth().height(170.dp))
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LegendDot(k.income); Text(" " + s.income + "   ", style = MaterialTheme.typography.bodySmall)
                                LegendDot(k.expense); Text(" " + s.expense, style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            val todayIdx = d.seriesDates.indexOf(LocalDate.now())
                            BarChart(d.expenseSeries, labels, k.expense, Modifier.fillMaxWidth().height(160.dp), highlight = todayIdx, labelEvery = every)
                        }
                        val maxIdx = d.expenseSeries.indices.maxByOrNull { d.expenseSeries[it] }
                        if (maxIdx != null && d.expenseSeries[maxIdx] > 0) {
                            Spacer(Modifier.height(6.dp))
                            val when_ = if (d.monthly) s.monthYear(d.seriesDates[maxIdx]) else s.dayLabel(d.seriesDates[maxIdx])
                            Text("▲ $when_: ${Money.format(d.expenseSeries[maxIdx])}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item {
                SectionCard(title = s.categoryWise) {
                    if (d.categories.isEmpty()) EmptyState(s.noDataPeriod, "📊") else CategoryBreakdown(d.categories, d.expense)
                }
            }
            item {
                SectionCard(title = s.paymentBreakdown) {
                    if (d.payments.isEmpty()) EmptyState(s.noDataPeriod, "💳")
                    d.payments.forEach { (p, v) ->
                        val frac = if (d.expense > 0) v.toFloat() / d.expense else 0f
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(p.icon + "  " + s.payment(p), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Text(Money.format(v), style = MaterialTheme.typography.titleSmall)
                                Text("  ${(frac * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(4.dp))
                            ProgressBarRow(frac, MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            if (period == Period.DAY) {
                item {
                    SectionCard(title = s.transactionsInPeriod) {
                        if (d.rows.isEmpty()) EmptyState(s.noDataPeriod)
                        d.rows.forEach { TransactionItem(it, onClick = {}) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(c: Color) = Box(Modifier.size(12.dp).clip(CircleShape).background(c))

@Composable
private fun IncomeVsExpenseCard(d: ReportData) {
    val s = LocalStrings.current
    val k = LocalKhataColors.current
    val max = maxOf(d.income, d.expense, 1L).toFloat()
    SectionCard(title = s.incomeVsExpense) {
        FigureBar(s.income, d.income, d.income / max, k.income)
        Spacer(Modifier.height(10.dp))
        FigureBar(s.expense, d.expense, d.expense / max, k.expense)
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(10.dp))
        val net = d.income - d.expense
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.net, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                (if (net >= 0) "+" else "") + Money.format(net),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = if (net >= 0) k.income else k.expense,
            )
        }
        if (d.income > 0 || d.expense > 0) {
            Text(
                if (net >= 0) "${s.savedMoney} ${Money.format(net)}" else "${s.overspent} ${Money.format(-net)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FigureBar(label: String, value: Long, frac: Float, color: Color) {
    Column {
        Row {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(Money.format(value), style = MaterialTheme.typography.titleMedium, color = color)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(7.dp)).background(color))
        }
    }
}

@Composable
private fun CategoryBreakdown(items: List<Pair<Category, Long>>, total: Long) {
    val s = LocalStrings.current
    // Top 7 categories, rest grouped as "Other".
    val top = items.take(7)
    val rest = items.drop(7).sumOf { it.second }
    val slices = top.map { it.second } + if (rest > 0) listOf(rest) else emptyList()
    val colors = ChartPalette
    Row(verticalAlignment = Alignment.CenterVertically) {
        DonutChart(slices, colors, Modifier.size(150.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(s.expenses, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Money.compact(total), style = MaterialTheme.typography.titleMedium)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            top.forEachIndexed { i, (c, v) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                    LegendDot(colors[i % colors.size])
                    Text(" " + c.name(s.lang), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${(v * 100 / total.coerceAtLeast(1))}%", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (rest > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                LegendDot(colors[top.size % colors.size]); Text(" " + s.more, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    items.forEachIndexed { i, (c, v) ->
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            CategoryIcon(c, 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row {
                    Text(c.name(s.lang), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Money.format(v), style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(4.dp))
                ProgressBarRow(v.toFloat() / total.coerceAtLeast(1), colors[minOf(i, 7) % colors.size])
            }
        }
    }
}
