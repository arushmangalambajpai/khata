@file:OptIn(ExperimentalLayoutApi::class)

package com.khata.expensetracker.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.khata.expensetracker.data.*
import com.khata.expensetracker.i18n.stringsFor
import com.khata.expensetracker.reminders.Notifier
import com.khata.expensetracker.reminders.ReminderScheduler
import com.khata.expensetracker.ui.*
import com.khata.expensetracker.ui.theme.LocalKhataColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun SettingsScreen(nav: Navigator) {
    val app = LocalApp.current
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val settings by app.settings.flow.collectAsState()
    val tick by app.repo.changes.collectAsState()

    fun update(reschedule: Boolean = true, t: (AppSettings) -> AppSettings) {
        app.settings.update(t)
        if (reschedule) scope.launch(Dispatchers.IO) { ReminderScheduler.rescheduleAll(app) }
    }

    // ---------------- permissions
    val notifAllowed = remember(tick, settings) { Notifier.canNotify(ctx) }
    val exactAllowed = remember(tick, settings) { ReminderScheduler.canExact(ctx) }
    fun openNotifSettings() {
        ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        app.settings.update { it.copy(notifPermissionAsked = true) }
        if (!granted) openNotifSettings()
        app.repo.notifyChanged()
    }

    // ---------------- export / backup
    var showExport by remember { mutableStateOf(false) }
    var pendingCsv by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<Pair<String, Repository.BackupInfo>?>(null) }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val csv = pendingCsv ?: return@rememberLauncherForActivityResult
        pendingCsv = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(csv.toByteArray(Charsets.UTF_8)) } }.isSuccess
            }
            messenger.show(if (ok) s.exportDone(csv.lines().count { it.isNotBlank() } - 1) else s.exportFailed)
        }
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(app.repo.backupJson().toByteArray(Charsets.UTF_8)) } }.isSuccess
            }
            messenger.show(if (ok) s.backupDone else s.exportFailed)
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                    text to app.repo.inspectBackup(text)
                }.getOrNull()
            }
            if (result == null) messenger.show(s.restoreFailed) else pendingRestore = result
        }
    }

    Column(Modifier.fillMaxSize()) {
        KhataTopBar(s.settings)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Language
            SectionCard(title = "🌐  " + s.language) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectChip(settings.lang == Lang.HI, "हिंदी", { update(false) { it.copy(lang = Lang.HI) } }, modifier = Modifier.weight(1f))
                    SelectChip(settings.lang == Lang.EN, "English", { update(false) { it.copy(lang = Lang.EN) } }, modifier = Modifier.weight(1f))
                }
            }

            // Theme
            SectionCard(title = "🎨  " + s.theme) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ThemeMode.SYSTEM to s.themeSystem, ThemeMode.LIGHT to s.themeLight, ThemeMode.DARK to s.themeDark).forEach { (m, label) ->
                        SelectChip(settings.theme == m, label, { update(false) { it.copy(theme = m) } }, modifier = Modifier.weight(1f))
                    }
                }
            }

            // Reminders
            SectionCard(title = "🔔  " + s.reminders) {
                if (!notifAllowed) {
                    WarningBox(s.notifPermissionNeeded, s.allow) {
                        if (Build.VERSION.SDK_INT >= 33 && !Notifier.hasPermission(ctx)) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else openNotifSettings()
                    }
                    Spacer(Modifier.height(12.dp))
                }
                ToggleRow(s.intervalReminder, s.intervalReminderDesc(settings.intervalHours), settings.intervalEnabled) { v -> update { it.copy(intervalEnabled = v) } }
                if (settings.intervalEnabled) {
                    Spacer(Modifier.height(8.dp))
                    Text(s.remindEvery, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 2, 3, 4, 6).forEach { h -> SelectChip(settings.intervalHours == h, s.hours(h), { update { it.copy(intervalHours = h) } }) }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(s.activeHours, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TimeBox(s.startTime, LocalTime.of(settings.activeStartHour, 0), Modifier.weight(1f)) {
                            showTimePicker(ctx, LocalTime.of(settings.activeStartHour, 0)) { t ->
                                if (t.hour >= settings.activeEndHour) messenger.show(s.errActiveHours) else update { it.copy(activeStartHour = t.hour) }
                            }
                        }
                        TimeBox(s.endTime, LocalTime.of(settings.activeEndHour % 24, 0), Modifier.weight(1f)) {
                            showTimePicker(ctx, LocalTime.of(settings.activeEndHour % 24, 0)) { t ->
                                if (t.hour <= settings.activeStartHour) messenger.show(s.errActiveHours) else update { it.copy(activeEndHour = t.hour) }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(10.dp))
                ToggleRow(s.closingReminder, s.closingReminderDesc, settings.closingEnabled) { v -> update { it.copy(closingEnabled = v) } }
                if (settings.closingEnabled) {
                    Spacer(Modifier.height(8.dp))
                    TimeBox(s.closingTime, settings.closingTime, Modifier.fillMaxWidth()) {
                        showTimePicker(ctx, settings.closingTime) { t -> update { it.copy(closingHour = t.hour, closingMinute = t.minute) } }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(s.snoozeFor, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(10, 15, 30, 60).forEach { m -> SelectChip(settings.snoozeMinutes == m, s.minutes(m), { update(false) { it.copy(snoozeMinutes = m) } }) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        val ok = Notifier.showInterval(ctx)
                        messenger.show(if (ok) s.testReminderSent else s.notifPermissionNeeded)
                    }, modifier = Modifier.heightIn(min = 48.dp)) { Text("🔔 " + s.testReminder) }
                    TextButton(onClick = {
                        val ok = Notifier.showClosing(ctx, LocalDate.now())
                        messenger.show(if (ok) s.testReminderSent else s.notifPermissionNeeded)
                    }, modifier = Modifier.heightIn(min = 48.dp)) { Text("🌙 " + s.closingReminder) }
                }
            }

            // Permissions
            SectionCard(title = "🛡️  " + s.permissions) {
                PermissionRow(s.notifPermission, notifAllowed) {
                    if (Build.VERSION.SDK_INT >= 33 && !Notifier.hasPermission(ctx)) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else openNotifSettings()
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PermissionRow(s.exactAlarmPermission, exactAllowed) {
                        runCatching {
                            ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + ctx.packageName)))
                        }
                    }
                }
            }

            // Categories & recurring
            SectionCard {
                NavRow("🏷️", s.manageCategories, s.manageCategoriesDesc) { nav.push(Route.Categories) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavRow("🔁", s.recurringIncome, s.recurringIncomeDesc) { nav.push(Route.Recurring) }
            }

            // Data
            SectionCard(title = "💾  " + s.dataBackup) {
                NavRow("📄", s.exportCsv, s.exportCsvDesc) { showExport = true }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavRow("🗄️", s.backup, s.backupDesc) { backupLauncher.launch("khata_backup_${LocalDate.now()}.json") }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavRow("♻️", s.restore, s.restoreDesc) { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) }
            }

            SectionCard(title = "ℹ️  " + s.about) {
                Text(s.aboutText, style = MaterialTheme.typography.bodyMedium)
                val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
                Text("${s.version} $version", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (showExport) {
        ExportDialog(
            onDismiss = { showExport = false },
            onExport = { range, share ->
                showExport = false
                scope.launch {
                    val csv = withContext(Dispatchers.IO) {
                        val rows = app.repo.transactions(TxFilter(from = range?.fromMillis(), to = range?.toMillis()))
                        if (rows.isEmpty()) null else CsvExporter.build(rows, stringsFor(settings.lang))
                    }
                    if (csv == null) { messenger.show(s.nothingToExport); return@launch }
                    val name = "khata_" + (range?.let { "${it.start}_to_${it.lastDay}" } ?: "all_${LocalDate.now()}") + ".csv"
                    if (share) {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
                                dir.listFiles()?.forEach { it.delete() }
                                File(dir, name).apply { writeText(csv, Charsets.UTF_8) }
                            }.getOrNull()
                        }
                        if (ok == null) { messenger.show(s.exportFailed); return@launch }
                        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", ok)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(Intent.EXTRA_SUBJECT, name)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(Intent.createChooser(send, s.shareFile))
                    } else {
                        pendingCsv = csv
                        csvLauncher.launch(name)
                    }
                }
            },
        )
    }
    pendingRestore?.let { (json, info) ->
        ConfirmDialog(
            s.restoreConfirmTitle, s.restoreConfirmMsg(info.transactions), s.restore,
            onConfirm = {
                pendingRestore = null
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { runCatching { app.repo.restoreBackup(json) }.isSuccess }
                    messenger.show(if (ok) s.restoreDone else s.restoreFailed)
                }
            },
            onDismiss = { pendingRestore = null }, destructive = true,
        )
    }
}

@Composable
private fun ExportDialog(onDismiss: () -> Unit, onExport: (DayRange?, Boolean) -> Unit) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    var useRange by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var to by remember { mutableStateOf(LocalDate.now()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.exportCsv) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SelectChip(!useRange, s.exportAll, { useRange = false }, leading = "📚", modifier = Modifier.fillMaxWidth())
                SelectChip(useRange, s.exportRange, { useRange = true }, leading = "📅", modifier = Modifier.fillMaxWidth())
                if (useRange) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showDatePicker(ctx, from) { from = it; if (to < it) to = it } }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                            Column { Text(s.from, style = MaterialTheme.typography.labelSmall); Text(s.shortDate(from)) }
                        }
                        OutlinedButton(onClick = { showDatePicker(ctx, to, min = from) { to = it } }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                            Column { Text(s.to, style = MaterialTheme.typography.labelSmall); Text(s.shortDate(to)) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onExport(if (useRange) Dates.range(Period.CUSTOM, from, from, to) else null, true) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(s.shareFile) }
                Button(onClick = { onExport(if (useRange) Dates.range(Period.CUSTOM, from, from, to) else null, false) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(s.saveToFile) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
    )
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Surface(onClick = { onChange(!checked) }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun TimeBox(label: String, time: LocalTime, modifier: Modifier, onClick: () -> Unit) {
    val s = LocalStrings.current
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 56.dp), shape = RoundedCornerShape(14.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text("🕘 " + s.time(time), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun PermissionRow(title: String, allowed: Boolean, onFix: () -> Unit) {
    val s = LocalStrings.current
    val k = LocalKhataColors.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(if (allowed) "✅ " + s.allowed else "⚠️ " + s.notAllowed, style = MaterialTheme.typography.bodySmall, color = if (allowed) k.income else k.expense)
        }
        if (!allowed) Button(onClick = onFix, modifier = Modifier.heightIn(min = 48.dp)) { Text(s.allow) }
    }
}

@Composable
private fun WarningBox(text: String, action: String, onClick: () -> Unit) {
    val k = LocalKhataColors.current
    Surface(shape = RoundedCornerShape(14.dp), color = k.expenseContainer) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("⚠️", fontSize = 22.sp)
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Button(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(action) }
        }
    }
}

@Composable
private fun NavRow(icon: String, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(icon, fontSize = 26.sp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
