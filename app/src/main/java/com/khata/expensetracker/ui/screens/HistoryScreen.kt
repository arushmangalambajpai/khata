@file:OptIn(ExperimentalMaterial3Api::class)

package com.khata.expensetracker.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.khata.expensetracker.data.*
import com.khata.expensetracker.ui.*
import com.khata.expensetracker.ui.theme.LocalKhataColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

enum class DateFilter { ALL, TODAY, WEEK, MONTH, LAST30, CUSTOM }

@Composable
fun HistoryScreen(nav: Navigator) {
    val app = LocalApp.current
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val k = LocalKhataColors.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()

    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf<TxType?>(null) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var payment by rememberSaveable { mutableStateOf<PaymentMethod?>(null) }
    var dateFilter by rememberSaveable { mutableStateOf(DateFilter.ALL) }
    var customFrom by rememberSaveable { mutableStateOf(LocalDate.now().minusDays(30)) }
    var customTo by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var showCategorySheet by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<TxRow?>(null) }

    val today = LocalDate.now()
    val range: DayRange? = when (dateFilter) {
        DateFilter.ALL -> null
        DateFilter.TODAY -> Dates.range(Period.DAY, today)
        DateFilter.WEEK -> Dates.range(Period.WEEK, today)
        DateFilter.MONTH -> Dates.range(Period.MONTH, today)
        DateFilter.LAST30 -> DayRange(today.minusDays(29), today.plusDays(1))
        DateFilter.CUSTOM -> Dates.range(Period.CUSTOM, today, customFrom, customTo)
    }
    val filter = TxFilter(query, type, categoryId, payment, range?.fromMillis(), range?.toMillis())
    val rows by remember(filter) { app.repo.observe { app.repo.transactions(filter) } }.collectAsState(initial = null)
    val allCategories by remember { app.repo.observe { app.repo.categories(null, includeHidden = true) } }.collectAsState(initial = emptyList())
    val selectedCategory = allCategories.firstOrNull { it.id == categoryId }

    Column(Modifier.fillMaxSize()) {
        KhataTopBar(s.history)
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text(s.searchHint, maxLines = 1) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, s.close) } },
            singleLine = true, shape = RoundedCornerShape(18.dp),
        )
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DropChip(
                label = type?.let { s.type(it) } ?: "${s.filterType}: ${s.all}", active = type != null,
                options = listOf<Pair<String, () -> Unit>>(
                    s.all to { type = null; categoryId = null },
                    s.expense to { type = TxType.EXPENSE; if (selectedCategory?.type == TxType.INCOME) categoryId = null },
                    s.income to { type = TxType.INCOME; if (selectedCategory?.type == TxType.EXPENSE) categoryId = null },
                ),
            )
            FilterChipButton(
                label = selectedCategory?.let { it.icon + " " + it.name(s.lang) } ?: s.anyCategory,
                active = categoryId != null,
            ) { showCategorySheet = true }
            DropChip(
                label = payment?.let { it.icon + " " + s.payment(it) } ?: s.anyPayment, active = payment != null,
                options = listOf<Pair<String, () -> Unit>>(s.anyPayment to { payment = null }) +
                    PaymentMethod.entries.map { p -> (p.icon + " " + s.payment(p)) to { payment = p } },
            )
            DropChip(
                label = when (dateFilter) {
                    DateFilter.ALL -> s.allTime
                    DateFilter.TODAY -> s.today
                    DateFilter.WEEK -> s.thisWeek
                    DateFilter.MONTH -> s.thisMonth
                    DateFilter.LAST30 -> s.last30Days
                    DateFilter.CUSTOM -> s.shortDate(customFrom) + " – " + s.shortDate(customTo)
                },
                active = dateFilter != DateFilter.ALL,
                options = listOf<Pair<String, () -> Unit>>(
                    s.allTime to { dateFilter = DateFilter.ALL },
                    s.today to { dateFilter = DateFilter.TODAY },
                    s.thisWeek to { dateFilter = DateFilter.WEEK },
                    s.thisMonth to { dateFilter = DateFilter.MONTH },
                    s.last30Days to { dateFilter = DateFilter.LAST30 },
                    s.customRange to {
                        showRangePicker(ctx, s, customFrom, customTo) { a, b -> customFrom = a; customTo = b; dateFilter = DateFilter.CUSTOM }
                    },
                ),
            )
            if (type != null || categoryId != null || payment != null || dateFilter != DateFilter.ALL || query.isNotEmpty()) {
                TextButton(onClick = { type = null; categoryId = null; payment = null; dateFilter = DateFilter.ALL; query = "" }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(s.clearFilters)
                }
            }
        }

        val list = rows
        if (list != null) {
            val inc = list.filter { it.tx.type == TxType.INCOME }.sumOf { it.tx.amountPaise }
            val exp = list.filter { it.tx.type == TxType.EXPENSE }.sumOf { it.tx.amountPaise }
            Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(s.txCount(list.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (inc > 0) Text("+" + Money.format(inc), color = k.income, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                if (inc > 0 && exp > 0) Spacer(Modifier.width(10.dp))
                if (exp > 0) Text("−" + Money.format(exp), color = k.expense, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
            }
        }

        if (list != null && list.isEmpty()) {
            EmptyState(if (filter == TxFilter()) s.noTransactions else s.noMatches, "🔍")
        } else if (list != null) {
            val grouped = remember(list) { list.groupBy { Dates.toDate(it.tx.timestamp) } }
            LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp), modifier = Modifier.weight(1f)) {
                grouped.forEach { (day, items) ->
                    item(key = "h-$day") {
                        val dayExp = items.filter { it.tx.type == TxType.EXPENSE }.sumOf { it.tx.amountPaise }
                        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 4.dp)) {
                            Text(s.dayLabel(day), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            if (dayExp > 0) Text("−" + Money.format(dayExp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(items, key = { it.tx.id }) { row ->
                        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.padding(vertical = 3.dp)) {
                            Box(Modifier.padding(horizontal = 6.dp)) {
                                TransactionItem(
                                    row,
                                    onClick = { nav.push(Route.Edit(row.tx.type, editId = row.tx.id)) },
                                    onLongClick = { toDelete = row },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCategorySheet) {
        CategoryPickerSheet(
            type = type ?: TxType.EXPENSE,
            categories = allCategories.filter { type == null || it.type == type },
            selectedId = categoryId,
            onPick = { categoryId = it.id; showCategorySheet = false },
            onDismiss = { showCategorySheet = false },
            anyLabel = s.anyCategory,
            onAny = { categoryId = null; showCategorySheet = false },
        )
    }
    toDelete?.let { row ->
        ConfirmDialog(
            s.deleteConfirmTitle, s.deleteConfirmMsg(Money.format(row.tx.amountPaise), row.category.name(s.lang)), s.delete,
            onConfirm = {
                toDelete = null
                scope.launch {
                    val removed = withContext(Dispatchers.IO) { app.repo.delete(row.tx.id) }
                    if (removed != null) messenger.show(s.deleted, s.undo) { withContext(Dispatchers.IO) { app.repo.restore(removed) } }
                }
            },
            onDismiss = { toDelete = null }, destructive = true,
        )
    }
}

@Composable
private fun FilterChipButton(label: String, active: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = active, onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1) },
        trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
        modifier = Modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
    )
}

@Composable
private fun DropChip(label: String, active: Boolean, options: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChipButton(label, active) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (text, action) ->
                DropdownMenuItem(
                    text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
                    onClick = { open = false; action() },
                    modifier = Modifier.heightIn(min = 52.dp),
                )
            }
        }
    }
}
