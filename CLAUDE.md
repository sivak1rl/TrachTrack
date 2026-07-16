# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project overview

TrachTrack is a pair of local-first apps (Android in `android/`, iOS in `ios/`) for tracking tracheostomy care for an infant. No accounts, no network access — everything stays on the device. Not a medical device; informational logging only.

**Hard constraints — do not violate:**
- No network access. Never add libraries, APIs, or features that require internet connectivity or accounts.
- Everything persists locally (Room on Android, SwiftData on iOS). Don't introduce cloud sync, analytics, or remote logging.
- The CSV export format (`Export.kt` / `ExportImport.swift`) is the cross-platform data-transfer contract — keep column names/order identical on both platforms.

## Build & run

- **Android**: open `android/` in Android Studio, or `cd android && ./gradlew assembleDebug`. Emulator testing: AVD `Medium_Phone_API_36` exists on this machine (`~/Android/Sdk`); there is no Wear OS emulator image — the watch app (`./gradlew :wear:assembleDebug`) is compile-checked here and tested on a real watch.
- **iOS**: cannot be built on this Linux machine — no Swift/SwiftUI toolchain. The user builds on their Mac: `cd ios && xcodegen generate`, open in Xcode. Write Swift carefully and rely on review; expect a fix-up round from Mac build errors.
- No test suite exists on either platform — don't assume test commands work.

## Android architecture

Two Gradle modules: `:app` (phone) and `:wear` (Wear OS companion), no DI framework. Phone code lives under `android/app/src/main/java/com/trachtrack/app/`:

- `data/Database.kt` — the entire Room layer in one file: entities (`CareEvent`, `SupplyItem`, `ChecklistItem`), DAOs, type converters, the `AppDatabase` singleton (accessed via `AppDatabase.get(context)`), and `DEFAULT_CHECKLIST` (the seed data for the go-bag checklist).
- `data/Settings.kt` — SharedPreferences-backed singleton (`Settings.get(context)`) exposing `StateFlow`s for care intervals (trach/tie/go-bag; null = feature off) and the reminders toggle.
- `MainViewModel.kt` — single `AndroidViewModel` holding all app state as `StateFlow`s (via `.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ...)`) and all mutating actions (`logEvent`, `saveEvent`, `addSupply`, `toggleChecklist`, etc.). Screens read state and call actions directly on this one VM — there's no per-screen ViewModel split. Day-scoped flows derive from a ticking `startOfTodayFlow` so "today" rolls over at midnight.
- `MainActivity.kt` — bottom-nav `Scaffold` + `NavHost` wiring the five tabs (`home`, `history`, `trends`, `supplies`, `gobag`) to their screens.
- `ui/screens/` — one file per tab plus `SettingsSheet.kt` (bottom sheet opened from the Home gear), `Export.kt` (CSV/text-summary builders + share intents), and `Util.kt` (time-formatting helpers). `LogSheet` in `HomeScreen.kt` handles both new entries and editing/backdating (`existing` param; `CareEvent.id == 0` means insert).
- `reminders/ReminderWorker.kt` — hourly WorkManager worker posting overdue-care notifications; scheduled/cancelled from the settings toggle and re-ensured in `MainActivity.onCreate`.
- `widget/SuctionWidget.kt` — Glance home-screen widget; in-app suction mutations call `SuctionWidget().updateAll(...)` to keep it fresh.
- `ui/theme/Theme.kt` — light/dark `Material3` theme. Dark mode is deliberately tuned for 3 AM use (low brightness, no harsh whites) — keep that in mind for any color changes.
- `wear/WearSync.kt` + `wear/WearListenerService.kt` — phone side of the watch bridge: pushes a `/status` data item (last suction/trach/tie/feed + today's suction count) and inserts watch-queued events into Room.

The `:wear` module (`android/wear/`, namespace `com.trachtrack.wear`, same `applicationId` as the phone app — required for companion install) is a single-screen Wear Compose app: quick-log chips plus last-care status. It talks to the phone only through the Wearable Data Layer (Bluetooth-local, no internet): events are queued as data items under `/events/<uuid>` so logging works while disconnected; the phone inserts and deletes them. The path/key contract is duplicated in `WearSync.kt` and `PhoneRelay.kt` — keep both in sync, and keep event-type names matching `EventType` in `Database.kt`. Watch events carry only `type` + `timestamp` (no detail fields).

`CareEvent` is a single wide entity covering all log types (suction, trach/tie/HME change, feeding, medication, vitals, note) via a shared `type: EventType` discriminator and nullable type-specific columns, rather than per-type tables/subclasses. Follow this pattern when adding a new loggable event type: add an `EventType` enum value and the relevant nullable columns, don't create a new entity.

## iOS architecture

`ios/` mirrors the Android app: SwiftUI + SwiftData, iOS 17+, no architecture framework. `Models.swift` mirrors `Database.kt` field-for-field (same wide `CareEvent` with `EventType` string discriminator), `AppSettings.swift` mirrors `Settings.kt`, one view file per tab under `Screens/`. The Xcode project is generated from `ios/project.yml` by XcodeGen — never hand-edit or commit `*.xcodeproj`. Widget lives in `TrachTrackWidget/` sharing the app-group SwiftData store.

The watchOS companion (`TrachTrackWatch/`, watchOS 10+) mirrors the `:wear` module: a single quick-log + status screen with no store of its own. It talks to the phone only via WatchConnectivity (Bluetooth-local): the watch queues bare events (type + timestamp) with `transferUserInfo`; the phone (`TrachTrack/WatchSync.swift`) inserts them into SwiftData and pushes a status snapshot back as `applicationContext`. `careDataDidChange` in `Reminders.swift` is the phone-side choke point that keeps reminders, widget, and watch fresh — route any new mutation through it. The dictionary-key contract is duplicated in `WatchSync.swift` and `TrachTrackWatch/WatchSession.swift` — keep both in sync, with event-type names matching `EventType` raw values.

## Conventions

- Keep the architecture flat and simple — single module, single ViewModel/store, no Clean Architecture layers, no DI framework, unless a change genuinely can't be done without them.
- When adding a field or event type, change both platforms (Room entity + SwiftData model + both CSV codecs) or note explicitly that they've diverged.
- New log types should support quick, one-tap entry from the Home screen where possible, matching the existing suction/feeding/etc. quick-entry patterns.
- Room schema is at `version = 1` with `exportSchema = false`; if you change entities, bump the version and add a migration (or accept destructive fallback only if explicitly instructed — this is local user data).
