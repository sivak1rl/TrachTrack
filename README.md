# TrachTrack

Local-first Android app for tracking tracheostomy care for an infant. No accounts, no network access — everything stays in a Room database on the device.

## Features
- **Today** — at-a-glance status (time since last suction, trach change, tie change, feed; suction count today) and one-tap logging with type-specific quick entry: suction (secretion color/consistency/amount), trach/tie/HME changes, feeds (mL + method incl. G-tube and oral trials), meds, SpO2/HR, free notes.
- **History** — full log grouped by day, filterable by event type. Useful for showing trends to the ENT/pulm team at clinic visits.
- **Supplies** — inventory with +/− steppers and per-item reorder thresholds; low-stock banner.
- **Go-bag** — emergency kit checklist pre-seeded with standard trach go-bag contents (spare tube same size + one smaller, obturator, ambu with trach adapter, etc.). Reset before each outing.

## Build
- Android Studio (Koala or newer). Open the project root, let it sync, run on a device. minSdk 26, targetSdk 35.
- Stack: Kotlin 2.0, Jetpack Compose (Material 3), Room + KSP, Navigation Compose. Single module, no DI framework.
- If building from CLI, run `gradle wrapper` once (wrapper jar not committed) then `./gradlew assembleDebug`.

## Structure
```
app/src/main/java/com/trachtrack/app/
  data/Database.kt    # Room entities, DAOs, DB singleton, default go-bag list
  MainViewModel.kt    # All state flows + actions
  MainActivity.kt     # Bottom-nav scaffold
  ui/theme/Theme.kt   # Light/dark (dark tuned for 3 AM suctioning)
  ui/screens/         # Home, History, Supplies, Checklist, Util
```

## Ideas for later
- Export history to CSV/PDF for clinic visits
- Scheduled reminders (trach change due, tie change, go-bag check) via WorkManager
- Health Connect write-through for feeds/vitals
- Widget for one-tap suction logging from the home screen

Not a medical device; informational logging only.
