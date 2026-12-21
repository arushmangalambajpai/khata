@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.khata.expensetracker.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.khata.expensetracker.data.*
import com.khata.expensetracker.reminders.Notifier
import com.khata.expensetracker.ui.*
import com.khata.expensetracker.ui.theme.LocalKhataColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

@Composable
fun AddTransactionScreen(route: Route.Edit, nav: Navigator) {
    val app = LocalApp.current
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val type = route.type
    val isEdit = route.editId != null
    val color = typeColor(type)

    var amountText by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var date by rememberSaveable { mutableStateOf(route.presetDay ?: LocalDate.now()) }
    var time by rememberSaveable { mutableStateOf(LocalTime.now().withSecond(0).withNano(0)) }
    var payment by rememberSaveable { mutableStateOf(if (type == TxType.EXPENSE) app.settings.current.lastPayment else PaymentMethod.BANK_TRANSFER) }
    var note by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf(false) }
    var loaded by rememberSaveable { mutableStateOf(!isEdit) }
    var original by remember { mutableStateOf<Transaction?>(null) }
    var amountError by remember { mutableStateOf<String?>(null) }
    var categoryError by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var showAllPayments by rememberSaveable { mutableStateOf(false) }

    val categories by remember(type) { app.repo.observe { app.repo.categories(type, includeHidden = true) } }.collectAsState(initial = emptyList())
    val frequent by remember(type) { app.repo.observe { app.repo.frequentCategories(type, 8) } }.collectAsState(initial = emptyList())

    // Load existing entry when editing.
    LaunchedEffect(route.editId) {
        val id = route.editId ?: return@LaunchedEffect
        val row = withContext(Dispatchers.IO) { app.repo.transaction(id) } ?: run { nav.pop(); return@LaunchedEffect }
        original = row.tx
        if (!loaded) {
            val dt = Dates.toDateTime(row.tx.timestamp)
            amountText = Money.editable(row.tx.amountPaise)
            categoryId = row.tx.categoryId
            date = dt.toLocalDate(); time = dt.toLocalTime()
            payment = row.tx.payment; note = row.tx.note
            loaded = true
        }
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!isEdit) runCatching { focus.requestFocus() } }

    val selected = categories.firstOrNull { it.id == categoryId }
    val quick: List<Category> = remember(categories, frequent, categoryId) {
        val visible = categories.filter { !it.hidden }
        val defaults = (if (type == TxType.EXPENSE) DefaultCategories.quickExpenseKeys else DefaultCategories.quickIncomeKeys)
            .mapNotNull { key -> visible.firstOrNull { it.key == key } }
        val base = (frequent + defaults).distinctBy { it.id }.take(8)
        val sel = categories.firstOrNull { it.id == categoryId }
        if (sel != null && base.none { it.id == sel.id }) listOf(sel) + base.take(7) else base
    }

    val dirty = if (isEdit) {
        val o = original
        o != null && (Money.parse(amountText).let { it !is Money.Result.Ok || it.paise != o.amountPaise } ||
            categoryId != o.categoryId || note.trim() != o.note || payment != o.payment ||
            Dates.toMillis(date, time) != o.timestamp)
    } else amountText.isNotBlank() || note.isNotBlank()

    fun leave() { if (dirty && !saving) showDiscard = true else nav.pop() }
    BackHandler { leave() }

    fun save() {
        if (saving) return
        val parsed = Money.parse(amountText)
        amountError = (parsed as? Money.Result.Err)?.let { s.amountError(it.error) }
        categoryError = categoryId == null
        val catId = categoryId
        if (parsed !is Money.Result.Ok || catId == null) return
        saving = true
        keyboard?.hide()
        val ts = Dates.toMillis(date, time)
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val o = original
                    if (isEdit && o != null) {
                        app.repo.update(o.copy(amountPaise = parsed.paise, categoryId = catId, payment = payment, note = note.trim(), timestamp = ts))
                    } else {
                        val tx = Transaction(type = type, amountPaise = parsed.paise, categoryId = catId, payment = payment, note = note.trim(), timestamp = ts)
                        val newId = app.repo.insert(tx)
                        if (repeat && type == TxType.INCOME) {
                            val rid = app.repo.addRecurring(Recurring(amountPaise = parsed.paise, categoryId = catId, payment = payment,
                                note = note.trim(), dayOfMonth = date.dayOfMonth, lastMonth = YearMonth.from(date).toString()))
                            app.repo.update(tx.copy(id = newId, recurringId = rid))
                        }
                    }
                }
                if (type == TxType.EXPENSE) {
                    app.settings.update { it.copy(lastPayment = payment) }
                    Notifier.onDayClosed(app, date)
                    Notifier.cancelInterval(app)
                }
                nav.pop()
                messenger.show(s.saved + " ✓  " + Money.format(parsed.paise))
            } catch (e: Exception) {
                saving = false
                messenger.show(s.errSave)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        KhataTopBar(
            title = when {
                isEdit && type == TxType.EXPENSE -> s.editExpense
                isEdit -> s.editIncome
                type == TxType.EXPENSE -> s.addExpense
                else -> s.addIncome
            },
            onBack = { leave() },
            actions = {
                if (isEdit) IconButton(onClick = { showDelete = true }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.Delete, contentDescription = s.delete, tint = MaterialTheme.colorScheme.error)
                }
            },
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Amount
            OutlinedTextField(
                value = amountText,
                onValueChange = { v ->
                    val clean = Money.normalizeDigits(v).filter { it.isDigit() || it == '.' || it == ',' }
                    if (clean.count { it == '.' } <= 1 && clean.length <= 14) { amountText = clean; amountError = null }
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                label = { Text(s.amount) },
                prefix = { Text("₹ ", style = MaterialTheme.typography.headlineMedium, color = color) },
                textStyle = MaterialTheme.typography.headlineMedium.copy(color = color, fontWeight = FontWeight.Bold),
                singleLine = true,
                isError = amountError != null,
                supportingText = amountError?.let { { Text(it, style = MaterialTheme.typography.bodyMedium) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                shape = RoundedCornerShape(18.dp),
            )

            // Category
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.category, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (frequent.isNotEmpty()) Text(s.frequentlyUsed, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
                CategoryGrid(quick, categoryId, onSelect = { categoryId = it.id; categoryError = false; keyboard?.hide() }, onMore = { showPicker = true })
                if (categoryError) Text(s.errCategory, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            // Payment method
            Column {
                Text(if (type == TxType.INCOME) s.receivedVia else s.paymentMethod, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                val main = listOf(PaymentMethod.CASH, PaymentMethod.UPI, PaymentMethod.BANK_TRANSFER)
                val shown = if (showAllPayments || payment !in main) PaymentMethod.entries else main
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    shown.forEach { p -> SelectChip(payment == p, s.payment(p), { payment = p }, leading = p.icon) }
                    if (!showAllPayments && payment in main) SelectChip(false, s.more + "…", { showAllPayments = true })
                }
            }

            // Date & time
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PickerButton(Icons.Filled.CalendarMonth, s.date, s.dayLabel(date), Modifier.weight(1.2f)) {
                    showDatePicker(ctx, date) { date = it }
                }
                PickerButton(Icons.Filled.Schedule, s.time, s.time(time), Modifier.weight(1f)) {
                    showTimePicker(ctx, time) { time = it }
                }
            }

            // Description
            OutlinedTextField(
                value = note,
                onValueChange = { if (it.length <= 200) note = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("${s.description} (${s.optional})") },
                placeholder = { Text(s.descriptionHint) },
                textStyle = MaterialTheme.typography.bodyLarge,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                shape = RoundedCornerShape(18.dp),
                maxLines = 3,
            )

            if (type == TxType.INCOME && !isEdit) {
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, onClick = { repeat = !repeat }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("🔁", fontSize = 24.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.repeatMonthly, style = MaterialTheme.typography.titleMedium)
                            Text(s.repeatMonthlyDesc(date.dayOfMonth), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = repeat, onCheckedChange = { repeat = it })
                    }
                }
            }
            if (isEdit && original?.recurringId != null) {
                Text("🔁 " + s.autoAdded, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
        }

        // Save bar
        Surface(color = MaterialTheme.colorScheme.background) {
            Button(
                onClick = { save() },
                enabled = !saving && loaded,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(16.dp)
                    .height(64.dp),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (type == TxType.INCOME) LocalKhataColors.current.incomeSolid else LocalKhataColors.current.expenseSolid,
                    contentColor = Color.White,
                ),
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text(if (saving) s.saving else s.save, style = MaterialTheme.typography.titleLarge)
            }
        }
    }

    if (showPicker) {
        CategoryPickerSheet(
            type = type,
            categories = categories.filter { !it.hidden || it.id == categoryId },
            selectedId = categoryId,
            onPick = { categoryId = it.id; categoryError = false; showPicker = false },
            onDismiss = { showPicker = false },
        )
    }
    if (showDiscard) {
        ConfirmDialog(s.discardTitle, s.discardMsg, s.discard, onConfirm = { showDiscard = false; nav.pop() }, onDismiss = { showDiscard = false }, destructive = true, dismiss = s.keepEditing)
    }
    if (showDelete) {
        val o = original
        ConfirmDialog(
            s.deleteConfirmTitle,
            s.deleteConfirmMsg(o?.let { Money.format(it.amountPaise) } ?: "", selected?.name(s.lang) ?: ""),
            s.delete,
            onConfirm = {
                showDelete = false
                scope.launch {
                    val removed = withContext(Dispatchers.IO) { route.editId?.let { app.repo.delete(it) } }
                    nav.pop()
                    if (removed != null) messenger.show(s.deleted, s.undo) { withContext(Dispatchers.IO) { app.repo.restore(removed) } }
                }
            },
            onDismiss = { showDelete = false },
            destructive = true,
        )
    }
}

@Composable
private fun PickerButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun CategoryGrid(items: List<Category>, selectedId: Long?, onSelect: (Category) -> Unit, onMore: () -> Unit) {
    val s = LocalStrings.current
    val rows = (items.map<Category, Category?> { it } + listOf(null)).chunked(4)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { c ->
                    if (c == null) {
                        CategoryTile(null, "⋯", s.allCategories, false, Modifier.weight(1f), onMore)
                    } else {
                        CategoryTile(c, c.icon, c.name(s.lang), c.id == selectedId, Modifier.weight(1f)) { onSelect(c) }
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun CategoryTile(category: Category?, icon: String, label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 104.dp)
            .border(if (selected) 2.5.dp else 1.dp, if (selected) cs.primary else cs.outlineVariant, RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) cs.primaryContainer else cs.surface,
    ) {
        Column(Modifier.padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (category != null) CategoryIcon(category, 48.dp) else {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Text(icon, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Searchable list of all categories with "add new category". */
@Composable
fun CategoryPickerSheet(
    type: TxType,
    categories: List<Category>,
    selectedId: Long?,
    onPick: (Category) -> Unit,
    onDismiss: () -> Unit,
    anyLabel: String? = null,
    onAny: (() -> Unit)? = null,
) {
    val s = LocalStrings.current
    var query by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.padding(horizontal = 16.dp).fillMaxHeight(0.92f)) {
            Text(s.allCategories, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(s.searchCategories) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, s.close) } },
                singleLine = true, shape = RoundedCornerShape(18.dp),
            )
            Spacer(Modifier.height(12.dp))
            val filtered = categories.filter { it.matches(query) }
            if (filtered.isEmpty() && anyLabel == null) Text(s.noMatches, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 32.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (anyLabel != null && onAny != null) {
                    item { CategoryTile(null, "✱", anyLabel, selectedId == null, Modifier, onAny) }
                }
                items(filtered, key = { it.id }) { c ->
                    CategoryTile(c, c.icon, c.name(s.lang), c.id == selectedId, Modifier) { onPick(c) }
                }
                if (anyLabel == null) {
                    item { CategoryTile(null, "＋", s.addCategory, false, Modifier) { showAdd = true } }
                }
            }
        }
    }
    if (showAdd) {
        AddCategoryDialog(type, initialName = query, onDismiss = { showAdd = false }, onAdded = { showAdd = false; onPick(it) })
    }
}

@Composable
fun AddCategoryDialog(type: TxType, initialName: String = "", onDismiss: () -> Unit, onAdded: (Category) -> Unit) {
    val app = LocalApp.current
    val s = LocalStrings.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initialName) }
    var icon by remember { mutableStateOf(DefaultCategories.iconChoices.first()) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.addCategory) },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { if (it.length <= 30) { name = it; error = false } },
                    label = { Text(s.newCategoryName) }, singleLine = true, isError = error,
                    supportingText = if (error) ({ Text(s.errNameEmpty) }) else null,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(s.chooseIcon, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DefaultCategories.iconChoices.forEach { e ->
                        Surface(
                            onClick = { icon = e },
                            shape = RoundedCornerShape(12.dp),
                            color = if (e == icon) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier.size(46.dp),
                        ) { Box(contentAlignment = Alignment.Center) { Text(e, fontSize = 24.sp) } }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isBlank()) { error = true; return@Button }
                scope.launch {
                    val c = withContext(Dispatchers.IO) { app.repo.category(app.repo.addCategory(name, icon, type)) }
                    if (c != null) onAdded(c)
                }
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(s.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(s.cancel) } },
    )
}
