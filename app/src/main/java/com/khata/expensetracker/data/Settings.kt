package com.khata.expensetracker.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

data class AppSettings(
    val lang: Lang,
    val languageChosen: Boolean,
    val theme: ThemeMode,
    val intervalEnabled: Boolean,
    val intervalHours: Int,
    val activeStartHour: Int,
    val activeEndHour: Int,
    val closingEnabled: Boolean,
    val closingHour: Int,
    val closingMinute: Int,
    val snoozeMinutes: Int,
    val lastPayment: PaymentMethod,
    val firstRunDay: LocalDate,
    val notifPermissionAsked: Boolean,
) {
    val closingTime: LocalTime get() = LocalTime.of(closingHour, closingMinute)
}

/** Small key-value settings store (SharedPreferences) exposed as a StateFlow for Compose. */
class SettingsStore(context: Context, prefsName: String = "khata_settings") {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val _flow = MutableStateFlow(read())
    val flow: StateFlow<AppSettings> = _flow
    val current: AppSettings get() = _flow.value

    init {
        if (!prefs.contains("first_run_day")) {
            prefs.edit().putString("first_run_day", LocalDate.now().toString()).apply()
            _flow.value = read()
        }
    }

    private fun read(): AppSettings {
        val deviceHindi = Locale.getDefault().language == "hi"
        return AppSettings(
            lang = Lang.entries.firstOrNull { it.name == prefs.getString("lang", null) } ?: if (deviceHindi) Lang.HI else Lang.EN,
            languageChosen = prefs.getBoolean("lang_chosen", false),
            theme = ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemeMode.SYSTEM,
            intervalEnabled = prefs.getBoolean("interval_enabled", true),
            intervalHours = prefs.getInt("interval_hours", 3),
            activeStartHour = prefs.getInt("active_start", 9),
            activeEndHour = prefs.getInt("active_end", 21),
            closingEnabled = prefs.getBoolean("closing_enabled", true),
            closingHour = prefs.getInt("closing_hour", 21),
            closingMinute = prefs.getInt("closing_minute", 0),
            snoozeMinutes = prefs.getInt("snooze_minutes", 30),
            lastPayment = PaymentMethod.of(prefs.getString("last_payment", PaymentMethod.CASH.name)),
            firstRunDay = prefs.getString("first_run_day", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now(),
            notifPermissionAsked = prefs.getBoolean("notif_asked", false),
        )
    }

    @Synchronized
    fun update(transform: (AppSettings) -> AppSettings) {
        val n = transform(current)
        prefs.edit()
            .putString("lang", n.lang.name)
            .putBoolean("lang_chosen", n.languageChosen)
            .putString("theme", n.theme.name)
            .putBoolean("interval_enabled", n.intervalEnabled)
            .putInt("interval_hours", n.intervalHours)
            .putInt("active_start", n.activeStartHour)
            .putInt("active_end", n.activeEndHour)
            .putBoolean("closing_enabled", n.closingEnabled)
            .putInt("closing_hour", n.closingHour)
            .putInt("closing_minute", n.closingMinute)
            .putInt("snooze_minutes", n.snoozeMinutes)
            .putString("last_payment", n.lastPayment.name)
            .putString("first_run_day", n.firstRunDay.toString())
            .putBoolean("notif_asked", n.notifPermissionAsked)
            .apply()
        _flow.value = n
    }

    /** Day for which the closing notification is currently shown (if any). */
    var closingNotificationDay: String?
        get() = prefs.getString("closing_notif_day", null)
        set(v) { prefs.edit().putString("closing_notif_day", v).apply() }
}
