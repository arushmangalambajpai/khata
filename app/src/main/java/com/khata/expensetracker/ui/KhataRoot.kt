package com.khata.expensetracker.ui

import android.Manifest
import android.graphics.Color as AColor
import android.os.Build
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.khata.expensetracker.KhataApplication
import com.khata.expensetracker.MainActivity
import com.khata.expensetracker.data.Lang
import com.khata.expensetracker.data.ThemeMode
import com.khata.expensetracker.data.TxType
import com.khata.expensetracker.i18n.EnglishStrings
import com.khata.expensetracker.i18n.HindiStrings
import com.khata.expensetracker.i18n.stringsFor
import com.khata.expensetracker.reminders.Notifier
import com.khata.expensetracker.reminders.ReminderScheduler
import com.khata.expensetracker.ui.screens.*
import com.khata.expensetracker.ui.theme.KhataTheme
import java.time.LocalDate

data class LaunchRequest(val open: String, val day: LocalDate?, val nonce: Long)

sealed interface Route {
    val key: String
    data object Home : Route { override val key = "home" }
    data object History : Route { override val key = "history" }
    data object Reports : Route { override val key = "reports" }
    data object Settings : Route { override val key = "settings" }
    data object Categories : Route { override val key = "categories" }
    data object Recurring : Route { override val key = "recurring" }
    data class Edit(val type: TxType, val editId: Long? = null, val presetDay: LocalDate? = null, val nonce: Long = System.nanoTime()) : Route {
        override val key = "edit-$type-$editId-$nonce"
    }
}

class Navigator(private val stack: SnapshotStateList<Route>) {
    val current: Route get() = stack.last()
    val canPop: Boolean get() = stack.size > 1
    fun push(r: Route) { stack.add(r) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun tab(r: Route) {
        stack.clear(); stack.add(Route.Home)
        if (r != Route.Home) stack.add(r)
    }
}

@Composable
fun KhataRoot(activity: MainActivity) {
    val app = KhataApplication.of(activity)
    val settings by app.settings.flow.collectAsState()
    val strings = stringsFor(settings.lang)
    val dark = when (settings.theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    LaunchedEffect(dark) {
        val t = AColor.TRANSPARENT
        activity.enableEdgeToEdge(
            statusBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
            navigationBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
        )
    }
    LaunchedEffect(settings.lang) { Notifier.ensureChannels(app) }

    CompositionLocalProvider(LocalStrings provides strings, LocalApp provides app) {
        KhataTheme(dark) {
            Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                if (!settings.languageChosen) {
                    WelcomeScreen { lang -> app.settings.update { it.copy(lang = lang, languageChosen = true) } }
                } else {
                    MainScaffold(activity)
                }
            }
        }
    }
}

@Composable
private fun MainScaffold(activity: MainActivity) {
    val app = LocalApp.current
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val stack = remember { mutableStateListOf<Route>(Route.Home) }
    val nav = remember { Navigator(stack) }
    val snackbar = remember { SnackbarHostState() }
    val rootScope = rememberCoroutineScope()
    val messenger = remember { Messenger(snackbar, rootScope) }
    val holder = rememberSaveableStateHolder()

    // Ask for notification permission once (Android 13+), so reminders can be shown.
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        app.settings.update { it.copy(notifPermissionAsked = true) }
        ReminderScheduler.rescheduleAll(app)
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !Notifier.hasPermission(ctx) && !app.settings.current.notifPermissionAsked) {
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Open screens requested by notifications.
    val request by activity.launchRequest
    LaunchedEffect(request) {
        val r = request ?: return@LaunchedEffect
        when (r.open) {
            MainActivity.OPEN_ADD_EXPENSE -> { nav.tab(Route.Home); nav.push(Route.Edit(TxType.EXPENSE, presetDay = r.day)) }
            else -> nav.tab(Route.Home)
        }
        activity.launchRequest.value = null
    }

    BackHandler(enabled = nav.canPop) { nav.pop() }

    val current = nav.current
    val isTab = current == Route.Home || current == Route.History || current == Route.Reports || current == Route.Settings

    CompositionLocalProvider(LocalMessenger provides messenger) {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (isTab) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                        TabItem(current == Route.Home, Icons.Filled.Home, s.home) { nav.tab(Route.Home) }
                        TabItem(current == Route.History, Icons.Filled.History, s.history) { nav.tab(Route.History) }
                        TabItem(current == Route.Reports, Icons.Filled.BarChart, s.reports) { nav.tab(Route.Reports) }
                        TabItem(current == Route.Settings, Icons.Filled.Settings, s.settings) { nav.tab(Route.Settings) }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                Crossfade(targetState = current, animationSpec = tween(180), label = "nav") { route ->
                    holder.SaveableStateProvider(route.key) {
                        when (route) {
                            Route.Home -> HomeScreen(nav)
                            Route.History -> HistoryScreen(nav)
                            Route.Reports -> ReportsScreen()
                            Route.Settings -> SettingsScreen(nav)
                            Route.Categories -> CategoriesScreen(nav)
                            Route.Recurring -> RecurringScreen(nav)
                            is Route.Edit -> AddTransactionScreen(route, nav)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.TabItem(selected: Boolean, icon: ImageVector, label: String, onClick: () -> Unit) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp)) },
        label = { Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1) },
    )
}

@Composable
private fun WelcomeScreen(onChoose: (Lang) -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("📒", fontSize = 72.sp)
        Spacer(Modifier.height(12.dp))
        Text("KHATA · खाता", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text(EnglishStrings.welcomeText, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(HindiStrings.welcomeText, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(32.dp))
        Text("${EnglishStrings.chooseLanguage} / ${HindiStrings.chooseLanguage}", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = { onChoose(Lang.HI) }, modifier = Modifier.fillMaxWidth().height(68.dp), shape = RoundedCornerShape(20.dp)) {
            Text("हिंदी", style = MaterialTheme.typography.headlineSmall)
        }
        Spacer(Modifier.height(14.dp))
        OutlinedButton(onClick = { onChoose(Lang.EN) }, modifier = Modifier.fillMaxWidth().height(68.dp), shape = RoundedCornerShape(20.dp)) {
            Text("English", style = MaterialTheme.typography.headlineSmall)
        }
    }
}
