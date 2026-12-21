package com.khata.expensetracker.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.khata.expensetracker.data.Money
import com.khata.expensetracker.data.Recurring
import com.khata.expensetracker.data.TxType
import com.khata.expensetracker.ui.*
import com.khata.expensetracker.ui.theme.LocalKhataColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CategoriesScreen(nav: Navigator) {
    val app = LocalApp.current
    val s = LocalStrings.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var type by rememberSaveable { mutableStateOf(TxType.EXPENSE) }
    var showAdd by remember { mutableStateOf(false) }
    val cats by remember(type) { app.repo.observe { app.repo.categories(type, includeHidden = true) } }.collectAsState(initial = emptyList())

    Column(Modifier.fillMaxSize()) {
        KhataTopBar(s.manageCategories, onBack = { nav.pop() })
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SelectChip(type == TxType.EXPENSE, s.expense, { type = TxType.EXPENSE }, modifier = Modifier.weight(1f))
            SelectChip(type == TxType.INCOME, s.income, { type = TxType.INCOME }, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { showAdd = true },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 56.dp),
            shape = RoundedCornerShape(16.dp),
        ) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text(s.addCategory, style = MaterialTheme.typography.titleMedium) }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(cats, key = { it.id }) { c ->
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CategoryIcon(c, 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name(s.lang), style = MaterialTheme.typography.titleSmall)
                            val sub = listOfNotNull(if (c.isCustom) s.customLabel else null, if (c.hidden) s.hiddenLabel else null).joinToString(" · ")
                            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (c.isCustom) {
                            IconButton(onClick = {
                                scope.launch {
                                    val deleted = withContext(Dispatchers.IO) { app.repo.deleteCustomCategory(c.id) }
                                    messenger.show(if (deleted) s.categoryDeleted else s.categoryHiddenInUse)
                                }
                            }, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.Delete, s.delete, tint = MaterialTheme.colorScheme.error) }
                        }
                        Switch(checked = !c.hidden, onCheckedChange = { v -> scope.launch(Dispatchers.IO) { app.repo.setCategoryHidden(c.id, !v) } })
                    }
                }
            }
        }
    }
    if (showAdd) {
        AddCategoryDialog(type, onDismiss = { showAdd = false }, onAdded = { showAdd = false; messenger.show(s.categoryAdded) })
    }
}

@Composable
fun RecurringScreen(nav: Navigator) {
    val app = LocalApp.current
    val s = LocalStrings.current
    val k = LocalKhataColors.current
    val scope = rememberCoroutineScope()
    val items by remember { app.repo.observe { app.repo.recurring() } }.collectAsState(initial = null)
    var toDelete by remember { mutableStateOf<Recurring?>(null) }

    Column(Modifier.fillMaxSize()) {
        KhataTopBar(s.recurringIncome, onBack = { nav.pop() })
        val list = items
        if (list != null && list.isEmpty()) {
            EmptyState(s.noRecurring, "🔁")
            Button(
                onClick = { nav.push(Route.Edit(TxType.INCOME)) },
                modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 60.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = k.incomeSolid, contentColor = androidx.compose.ui.graphics.Color.White),
            ) { Text(s.addIncome, style = MaterialTheme.typography.titleMedium) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list ?: emptyList(), key = { it.first.id }) { (r, c) ->
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        CategoryIcon(c, 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name(s.lang), style = MaterialTheme.typography.titleSmall)
                            Text(Money.format(r.amountPaise), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = k.income)
                            Text(s.everyMonthOnDay(r.dayOfMonth) + " · " + s.payment(r.payment), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = r.active, onCheckedChange = { v -> scope.launch(Dispatchers.IO) { app.repo.setRecurringActive(r.id, v) } })
                        IconButton(onClick = { toDelete = r }, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.Delete, s.delete, tint = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    toDelete?.let { r ->
        ConfirmDialog(s.deleteRecurringTitle, s.deleteRecurringMsg, s.delete, onConfirm = {
            toDelete = null
            scope.launch(Dispatchers.IO) { app.repo.deleteRecurring(r.id) }
        }, onDismiss = { toDelete = null }, destructive = true)
    }
}
