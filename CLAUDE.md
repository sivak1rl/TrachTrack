# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project overview

TrachTrack is a local-first Android app for tracking tracheostomy care for an infant. No accounts, no network access — everything stays in a Room database on the device. Not a medical device; informational logging only.

**Hard constraints — do not violate:**
- No network access. Never add libraries, APIs, or features that require internet connectivity or accounts.
- Everything persists locally in Room. Don't introduce cloud sync, analytics, or remote logging.

## Build & run

- Android Studio (Koala+): open project root, sync, run on a device/emulator.
- From CLI: run `gradle wrapper` once (the wrapper jar isn't committed), then `./gradlew assembleDebug`.
- No test suite exists in this repo (no `app/src/test` or `app/src/androidTest` dirs) — don't assume test commands work.

## Architecture

Single Gradle module (`:app`), no DI framework. Everything lives under `app/src/main/java/com/trachtrack/app/`:

- `data/Database.kt` — the entire Room layer in one file: entities (`CareEvent`, `SupplyItem`, `ChecklistItem`), DAOs, type converters, the `AppDatabase` singleton (accessed via `AppDatabase.get(context)`), and `DEFAULT_CHECKLIST` (the seed data for the go-bag checklist).
- `data/Settings.kt` — SharedPreferences-backed singleton (`Settings.get(context)`) exposing `StateFlow`s for care intervals (trach/tie/go-bag; null = feature off) and the reminders toggle.
- `MainViewModel.kt` — single `AndroidViewModel` holding all app state as `StateFlow`s (via `.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ...)`) and all mutating actions (`logEvent`, `saveEvent`, `addSupply`, `toggleChecklist`, etc.). Screens read state and call actions directly on this one VM — there's no per-screen ViewModel split. Day-scoped flows derive from a ticking `startOfTodayFlow` so "today" rolls over at midnight.
- `MainActivity.kt` — bottom-nav `Scaffold` + `NavHost` wiring the five tabs (`home`, `history`, `trends`, `supplies`, `gobag`) to their screens.
- `ui/screens/` — one file per tab plus `SettingsSheet.kt` (bottom sheet opened from the Home gear), `Export.kt` (CSV/text-summary builders + share intents), and `Util.kt` (time-formatting helpers). `LogSheet` in `HomeScreen.kt` handles both new entries and editing/backdating (`existing` param; `CareEvent.id == 0` means insert).
- `reminders/ReminderWorker.kt` — hourly WorkManager worker posting overdue-care notifications; scheduled/cancelled from the settings toggle and re-ensured in `MainActivity.onCreate`.
- `widget/SuctionWidget.kt` — Glance home-screen widget; in-app suction mutations call `SuctionWidget().updateAll(...)` to keep it fresh.
- `ui/theme/Theme.kt` — light/dark `Material3` theme. Dark mode is deliberately tuned for 3 AM use (low brightness, no harsh whites) — keep that in mind for any color changes.

`CareEvent` is a single wide entity covering all log types (suction, trach/tie/HME change, feeding, medication, vitals, note) via a shared `type: EventType` discriminator and nullable type-specific columns, rather than per-type tables/subclasses. Follow this pattern when adding a new loggable event type: add an `EventType` enum value and the relevant nullable columns, don't create a new entity.

## Conventions

- Keep the architecture flat and simple — single module, single ViewModel, no Clean Architecture layers, no DI framework, unless a change genuinely can't be done without them.
- New log types should support quick, one-tap entry from the Home screen where possible, matching the existing suction/feeding/etc. quick-entry patterns.
- Room schema is at `version = 1` with `exportSchema = false`; if you change entities, bump the version and add a migration (or accept destructive fallback only if explicitly instructed — this is local user data).
