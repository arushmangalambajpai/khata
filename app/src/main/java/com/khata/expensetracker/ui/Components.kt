@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.khata.expensetracker.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import com.khata.expensetracker.KhataApplication
import com.khata.expensetracker.data.Category
import com.khata.expensetracker.data.Dates
import com.khata.expensetracker.data.Money
import com.khata.expensetracker.data.TxRow
import com.khata.expensetracker.data.TxType
import com.khata.expensetracker.i18n.EnglishStrings
import com.khata.expensetracker.i18n.Strings
import com.khata.expensetracker.ui.theme.CategoryTints
import com.khata.expensetracker.ui.theme.LocalKhataColors
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.launch

val LocalStrings = compositionLocalOf<Strings> { EnglishStrings }
val LocalApp = staticCompositionLocalOf<KhataApplication> { error("No app") }

/** Shows a message, optionally with an Undo-style action. */
class Messenger(val host: SnackbarHostState, private val scope: kotlinx.coroutines.CoroutineScope) {
    /** Runs in the app-level scope so the message survives the screen that posted it. */
    fun show(message: String, action: String? = null, onAction: (suspend () -> Unit)? = null) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            val r = host.showSnackbar(message, actionLabel = action, withDismissAction = action == null, duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }
}

val LocalMessenger = staticCompositionLocalOf<Messenger> { error("No messenger") }

@Composable
fun typeColor(type: TxType): Color = if (type == TxType.INCOME) LocalKhataColors.current.income else LocalKhataColors.current.expense

fun signedAmount(type: TxType, paise: Long): String = (if (type == TxType.INCOME) "+ " else "− ") + Money.format(paise)

fun tintFor(c: Category): Color {
    val seed = c.key ?: c.id.toString()
    return CategoryTints[(seed.hashCode() and 0x7fffffff) % CategoryTints.size]
}

@Composable
fun CategoryIcon(category: Category, size: Dp = 48.dp) {
    val dark = LocalKhataColors.current.isDark
    val tint = tintFor(category)
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (dark) tint.copy(alpha = 0.18f) else tint),
        contentAlignment = Alignment.Center,
    ) {
        Text(category.icon, fontSize = (size.value * 0.48f).sp)
    }
}

@Composable
fun KhataTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val s = LocalStrings.current
    TopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.size(56.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, title: String? = null, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (LocalKhataColors.current.isDark) 0.dp else 1.dp),
    ) {
        Column(Modifier.padding(18.dp)) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    action?.invoke()
                }
                Spacer(Modifier.height(12.dp))
            }
            content()
        }
    }
}

@Composable
fun TransactionItem(row: TxRow, onClick: () -> Unit, onLongClick: (() -> Unit)? = null, showDate: Boolean = false) {
    val s = LocalStrings.current
    val dt = Dates.toDateTime(row.tx.timestamp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryIcon(row.category, 50.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(row.category.name(s.lang), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (row.tx.note.isNotBlank()) {
                Text(row.tx.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val meta = buildString {
                if (showDate) append(s.dayLabel(dt.toLocalDate())).append(" · ")
                append(s.time(dt.toLocalTime())).append(" · ").append(row.tx.payment.icon).append(" ").append(s.payment(row.tx.payment))
                if (row.tx.recurringId != null) append(" · 🔁")
            }
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            signedAmount(row.tx.type, row.tx.amountPaise),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = typeColor(row.tx.type),
        )
    }
}

@Composable
fun BigActionButton(text: String, icon: String, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 68.dp),
        shape = RoundedCornerShape(20.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Text(icon, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 2)
    }
}

@Composable
fun SelectChip(selected: Boolean, label: String, onClick: () -> Unit, leading: String? = null, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) cs.primaryContainer else cs.surface,
        contentColor = if (selected) cs.onPrimaryContainer else cs.onSurface,
        modifier = modifier
            .heightIn(min = 48.dp)
            .border(if (selected) 2.dp else 1.dp, if (selected) cs.primary else cs.outlineVariant, RoundedCornerShape(14.dp)),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) { Text(leading, fontSize = 18.sp); Spacer(Modifier.width(6.dp)) }
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
fun EmptyState(text: String, emoji: String = "📒") {
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 44.sp)
        Spacer(Modifier.height(8.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = false, dismiss: String? = null) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (destructive) ButtonDefaults.buttonColors(containerColor = LocalKhataColors.current.expenseSolid, contentColor = Color.White) else ButtonDefaults.buttonColors(),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(dismiss ?: s.cancel) } },
    )
}

// ------------------------------------------------------------------ native pickers

fun showDatePicker(ctx: Context, initial: LocalDate, max: LocalDate? = LocalDate.now(), min: LocalDate? = null, onPick: (LocalDate) -> Unit) {
    val d = DatePickerDialog(ctx, { _, y, m, day -> onPick(LocalDate.of(y, m + 1, day)) }, initial.year, initial.monthValue - 1, initial.dayOfMonth)
    if (max != null) d.datePicker.maxDate = Dates.startOfDay(max.plusDays(1)) - 1
    if (min != null) d.datePicker.minDate = Dates.startOfDay(min)
    d.show()
}

fun showTimePicker(ctx: Context, initial: LocalTime, onPick: (LocalTime) -> Unit) {
    TimePickerDialog(ctx, { _, h, m -> onPick(LocalTime.of(h, m)) }, initial.hour, initial.minute, false).show()
}

/** Pick a start date and then an end date. */
fun showRangePicker(ctx: Context, s: Strings, start: LocalDate, end: LocalDate, onPick: (LocalDate, LocalDate) -> Unit) {
    android.widget.Toast.makeText(ctx, s.pickStartDate, android.widget.Toast.LENGTH_SHORT).show()
    showDatePicker(ctx, start) { a ->
        android.widget.Toast.makeText(ctx, s.pickEndDate, android.widget.Toast.LENGTH_SHORT).show()
        showDatePicker(ctx, if (end < a) a else end, min = a) { b -> onPick(a, b) }
    }
}

// ------------------------------------------------------------------ charts

@Composable
fun BarChart(
    values: List<Long>,
    labels: List<String>,
    color: Color,
    modifier: Modifier = Modifier,
    highlight: Int = -1,
    labelEvery: Int = 1,
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier) {
        val n = values.size
        if (n == 0) return@Canvas
        val max = (values.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
        val labelH = 20.dp.toPx()
        val chartH = size.height - labelH
        val slot = size.width / n
        val barW = (slot * 0.62f).coerceAtMost(30.dp.toPx())
        values.forEachIndexed { i, v ->
            val x = i * slot + (slot - barW) / 2
            drawRoundRect(track, Offset(x, 0f), Size(barW, chartH), CornerRadius(barW / 2))
            if (v > 0) {
                val h = (v / max * chartH).coerceAtLeast(barW.coerceAtMost(6.dp.toPx()))
                drawRoundRect(
                    if (highlight == -1 || i == highlight) color else color.copy(alpha = 0.55f),
                    Offset(x, chartH - h), Size(barW, h), CornerRadius(barW / 2),
                )
            }
            if (i < labels.size && (i % labelEvery == 0 || i == highlight)) {
                val m = measurer.measure(labels[i], labelStyle)
                drawText(m, topLeft = Offset(i * slot + slot / 2 - m.size.width / 2f, chartH + 4.dp.toPx()))
            }
        }
    }
}

@Composable
fun GroupedBarChart(income: List<Long>, expense: List<Long>, labels: List<String>, modifier: Modifier = Modifier) {
    val k = LocalKhataColors.current
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    Canvas(modifier) {
        val n = maxOf(income.size, expense.size)
        if (n == 0) return@Canvas
        val max = (income + expense).maxOrNull()?.coerceAtLeast(1L)?.toFloat() ?: 1f
        val labelH = 20.dp.toPx()
        val chartH = size.height - labelH
        val slot = size.width / n
        val barW = (slot * 0.34f).coerceAtMost(14.dp.toPx())
        val gap = 2.dp.toPx()
        for (i in 0 until n) {
            val cx = i * slot + slot / 2
            listOf(income.getOrElse(i) { 0L } to k.income, expense.getOrElse(i) { 0L } to k.expense).forEachIndexed { j, (v, c) ->
                if (v > 0) {
                    val h = (v / max * chartH).coerceAtLeast(3.dp.toPx())
                    val x = if (j == 0) cx - barW - gap / 2 else cx + gap / 2
                    drawRoundRect(c, Offset(x, chartH - h), Size(barW, h), CornerRadius(barW / 3))
                }
            }
            if (i < labels.size) {
                val m = measurer.measure(labels[i], labelStyle)
                drawText(m, topLeft = Offset(cx - m.size.width / 2f, chartH + 4.dp.toPx()))
            }
        }
    }
}

@Composable
fun DonutChart(values: List<Long>, colors: List<Color>, modifier: Modifier = Modifier, center: @Composable () -> Unit = {}) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = size.minDimension * 0.16f
            val d = size.minDimension - stroke
            val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
            val total = values.sum().toFloat()
            drawArc(track, 0f, 360f, false, topLeft, Size(d, d), style = Stroke(stroke))
            if (total <= 0f) return@Canvas
            var start = -90f
            val gap = if (values.count { it > 0 } > 1) 2f else 0f
            values.forEachIndexed { i, v ->
                val sweep = v / total * 360f
                if (sweep > 0f) {
                    drawArc(colors[i % colors.size], start + gap / 2, (sweep - gap).coerceAtLeast(0.5f), false, topLeft, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Butt))
                }
                start += sweep
            }
        }
        center()
    }
}

@Composable
fun ProgressBarRow(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(5.dp))
                .background(color)
        )
    }
}
