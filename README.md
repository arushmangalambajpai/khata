# KHATA · खाता

A simple, offline personal finance diary for Android. Record daily income and expenses in English or Hindi, get gentle reminders to keep your records up to date, and see where your money goes.

Designed to be easy for everyone, including elderly users: large text, large buttons, and adding an expense takes about 10 seconds.

## Features

- **Quick entry** – Add Expense / Add Income screens with a numeric keypad, current date and time filled in, frequently used categories first, and validated amounts.
- **Categories** – 26 expense and 8 income categories with icons and Hindi/English names, plus searchable and custom categories.
- **Payment methods** – Cash, UPI, Bank Transfer, Debit Card, Credit Card, Cheque, Other.
- **Monthly income** – Mark salary, pension, etc. as "repeat every month" and it is added automatically.
- **Dashboard** – Available balance, total income and expenses, today / this week / this month spending, 7‑day chart, recent entries.
- **History** – Search, filter by type, category, payment method and date range; edit, delete with confirmation, and undo.
- **Reports** – Daily, weekly, monthly, yearly and custom periods: income vs expenditure, spending trend, category-wise and payment-method breakdowns.
- **Reminders**
  - Regular expense reminder (default every 3 hours) within configurable active hours. Tapping it opens Add Expense.
  - Daily closing reminder (default 9 PM) with *Add expense*, *Spent nothing* and *Snooze* actions. There is no "skip": the day stays pending until an expense is added or the user confirms no spending. Dismissing it brings it back later.
  - Reminders are rescheduled after a phone restart, app update or time change.
- **English & Hindi** – Switch any time in Settings; covers menus, categories, reports, notifications and CSV export. Switching never changes saved entries.
- **Export & backup** – CSV export (all entries or a date range) via save-to-file or share; full JSON backup and restore.
- **Light & dark themes.**
- **Private by design** – No login, no cloud, no internet needed. All data stays on the phone.

## Tech stack

- Kotlin, Jetpack Compose, Material 3
- SQLite (`SQLiteOpenHelper`) for data; SharedPreferences for settings
- `AlarmManager` + native notifications for reminders, with a boot receiver to restore them
- Charts drawn with Compose `Canvas`
- Min SDK 26 (Android 8.0), target SDK 37

## Project structure

```
app/src/main/java/com/khata/expensetracker/
├── data/        Database, repository, money/date helpers, CSV export, settings
├── i18n/        English and Hindi string tables
├── reminders/   Scheduling logic, notifications, alarm and boot receivers
└── ui/          Navigation, shared components, charts, theme and screens
```

## Building

Requires the Android SDK and a JDK (Android Studio's bundled JDK works; set `JAVA_HOME` to it when building from a terminal).

```bash
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Copy it to a phone and open it to install (allow "install unknown apps" when asked).

## Tests

```bash
./gradlew testDebugUnitTest            # JVM tests: money parsing, dates, reminder scheduling, CSV, translations
./gradlew connectedDebugAndroidTest    # Database tests on a device or emulator
```

## Notes

- For reminders to arrive exactly on time, allow **Settings → Permissions → On-time alarms** in the app. Without it Android may deliver them up to about 10 minutes late.
- On Android 14 and newer, users can swipe away any notification. KHATA cannot prevent that, so it re-shows the daily closing reminder later instead of treating the day as complete.
