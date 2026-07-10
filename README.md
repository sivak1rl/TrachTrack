# TrachTrack

Local-first Android app for tracking tracheostomy care for an infant. No accounts, no network access — everything stays in a Room database on the device.

## Features
- **Today** — at-a-glance status (time since last suction, trach change, tie change, feed; suction count today) and one-tap logging with type-specific quick entry: suction (secretion color/consistency/amount), trach/tie/HME changes, feeds (mL + method incl. G-tube and oral trials), meds (with presets from prior entries), SpO2/HR, free notes. Entries can be edited and backdated. Status cards turn red when a configurable trach/tie interval is exceeded.
- **History** — full log grouped by day, filterable by event type; export a CSV or per-day text summary via the share sheet for ENT/pulm clinic visits.
- **Trends** — suctions per day, feed volume per day, and secretion color mix over the last 14 days.
- **Supplies** — inventory with +/− steppers and per-item reorder thresholds; low-stock banner.
- **Go-bag** — emergency kit checklist pre-seeded with standard trach go-bag contents (spare tube same size + one smaller, obturator, ambu with trach adapter, etc.). Reset before each outing.
- **Reminders** — optional local notifications (WorkManager) when a trach change, tie change, or go-bag check is overdue.
- **Widget** — home-screen widget with time since last suction and a one-tap log button.

## Build
- Android Studio (Koala or newer). Open the project root, let it sync, run on a device. minSdk 26, targetSdk 35.
- Stack: Kotlin 2.0, Jetpack Compose (Material 3), Room + KSP, Navigation Compose. Single module, no DI framework.
- If building from CLI, run `gradle wrapper` once (wrapper jar not committed) then `./gradlew assembleDebug`.

## Structure
```
app/src/main/java/com/trachtrack/app/
  data/Database.kt    # Room entities, DAOs, DB singleton, default go-bag list
  data/Settings.kt    # SharedPreferences-backed intervals + reminder prefs
  MainViewModel.kt    # All state flows + actions
  MainActivity.kt     # Bottom-nav scaffold
  reminders/          # WorkManager worker for overdue-care notifications
  widget/             # Glance home-screen widget (one-tap suction)
  ui/theme/Theme.kt   # Light/dark (dark tuned for 3 AM suctioning)
  ui/screens/         # Home, History, Trends, Supplies, Checklist, Settings, Export, Util
```

## Ideas for later
- PDF export for clinic visits
- Health Connect write-through for feeds/vitals

Not a medical device; informational logging only.
