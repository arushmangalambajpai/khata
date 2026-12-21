package com.khata.expensetracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.khata.expensetracker.data.Dashboard
import com.khata.expensetracker.data.Money
import com.khata.expensetracker.data.TxType
import com.khata.expensetracker.reminders.Notifier
import com.khata.expensetracker.reminders.ReminderMath
import com.khata.expensetracker.reminders.ReminderScheduler
import com.khata.expensetracker.ui.*
import com.khata.expensetracker.ui.theme.LocalKhataColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime

@Composable
fun HomeScreen(nav: Navigator) {
    val app = LocalApp.current
    val s = LocalStrings.current
    val k = LocalKhataColors.current
    val settings by app.settings.flow.collectAsState()
    val dash by remember { app.repo.observe { app.repo.dashboard() } }.collectAsState(initial = null)
    val pending by remember(settings.closingHour, settings.closingMinute, settings.closingEnabled, settings.firstRunDay) {
        app.repo.observe {
            if (!settings.closingEnabled) emptyList()
            else ReminderMath.pendingDays(LocalDateTime.now(), settings.closingTime, settings.firstRunDay) { app.repo.isDayClosed(it) }
        }
    }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val messenger = LocalMessenger.current

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                Text(s.appName, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                Text(s.fullDate(LocalDate.now()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { BalanceCard(dash) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigActionButton(s.addExpense, "−", k.expenseSolid, { nav.push(Route.Edit(TxType.EXPENSE)) }, Modifier.weight(1f))
                BigActionButton(s.addIncome, "+", k.incomeSolid, { nav.push(Route.Edit(TxType.INCOME)) }, Modifier.weight(1f))
            }
        }
        pending.firstOrNull()?.let { day ->
            item(key = "closing-$day") {
                ClosingCard(
                    dayLabel = s.dayLabel(day),
                    extra = pending.size - 1,
                    onAdd = { nav.push(Route.Edit(TxType.EXPENSE, presetDay = day)) },
                    onNoSpend = {
                        scope.launch {
                            withContext(Dispatchers.IO) { app.repo.markDayClosed(day, "no_spend") }
                            Notifier.onDayClosed(app, day)
                            ReminderScheduler.cancelReshow(app)
                            messenger.show(s.dayClosed)
                        }
                    },
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(s.today, dash?.todayExpense, Modifier.weight(1f))
                StatTile(s.thisWeek, dash?.weekExpense, Modifier.weight(1f))
                StatTile(s.thisMonth, dash?.monthExpense, Modifier.weight(1f))
            }
        }
        item {
            SectionCard(title = s.last7Days) {
                val today = LocalDate.now()
                val labels = (6 downTo 0).map { today.minusDays(it.toLong()).format(s.fmt("EEEEE")) }
                BarChart(dash?.last7Days ?: List(7) { 0L }, labels, k.expense, Modifier.fillMaxWidth().height(140.dp), highlight = 6)
                Spacer(Modifier.height(8.dp))
                Text(
                    "${s.spentToday}: ${Money.format(dash?.todayExpense ?: 0)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(title = s.recentTransactions, action = {
                TextButton(onClick = { nav.tab(Route.History) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(s.seeAll) }
            }) {
                val recent = dash?.recent
                if (recent != null && recent.isEmpty()) EmptyState(s.noTransactions)
                recent?.forEach { row ->
                    TransactionItem(row, onClick = { nav.push(Route.Edit(row.tx.type, editId = row.tx.id)) }, showDate = true)
                }
            }
        }
    }
}

@Composable
private fun BalanceCard(dash: Dashboard?) {
    val s = LocalStrings.current
    val gradient = Brush.linearGradient(listOf(Color(0xFF12A06E), Color(0xFF075C40)))
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(gradient)
            .padding(22.dp)
    ) {
        Column {
            Text(s.availableBalance, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyLarge)
            Text(
                dash?.let { Money.format(it.balance) } ?: "…",
                color = Color.White, style = MaterialTheme.typography.displaySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MiniFigure("↑ " + s.totalIncome, dash?.totalIncome, Modifier.weight(1f))
                MiniFigure("↓ " + s.totalExpense, dash?.totalExpense, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MiniFigure(label: String, value: Long?, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(label, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value?.let { Money.format(it) } ?: "…", color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StatTile(label: String, value: Long?, modifier: Modifier) {
    val k = LocalKhataColors.current
    Card(
        modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(if (k.isDark) 0.dp else 1.dp),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(
                value?.let { Money.format(it) } ?: "…",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = k.expense, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ClosingCard(dayLabel: String, extra: Int, onAdd: () -> Unit, onNoSpend: () -> Unit) {
    val s = LocalStrings.current
    val k = LocalKhataColors.current
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = if (k.isDark) Color(0xFF3A2E12) else Color(0xFFFFF4DC)),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🔔", fontSize = 26.sp)
                Spacer(Modifier.width(10.dp))
                Text(s.closingPendingTitle(dayLabel), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(6.dp))
            Text(s.closingPendingMsg, style = MaterialTheme.typography.bodyMedium)
            if (extra > 0) Text(s.morePending(extra), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onAdd, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = k.expenseSolid, contentColor = Color.White),
            ) { Text(s.addExpense, style = MaterialTheme.typography.titleMedium) }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onNoSpend, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            ) {
                Text(s.spentNothing, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
