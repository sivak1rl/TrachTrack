# Gemini AI Context & Guidelines

Welcome to the TrachTrack project! This file provides context and guidelines to help you assist with development.

## Project Overview
TrachTrack is a local-first Android app designed for tracking tracheostomy care for an infant. It prioritizes privacy, speed, and ease of use, especially during late-night care.

**Key constraints:**
- **No network access:** Everything stays in a Room database on the device. Do not add libraries or features that require internet access or accounts.
- **No medical advice:** The app is for informational logging only, not a medical device.

## Tech Stack
- **Language:** Kotlin 2.0
- **UI Toolkit:** Jetpack Compose (Material 3)
- **Database:** Room with KSP
- **Navigation:** Navigation Compose
- **Architecture:** Single module, no Dependency Injection (DI) framework.
- **Minimum SDK:** 26
- **Target SDK:** 35

## Architecture & Conventions
- **Data Layer:** Contained in `data/Database.kt`. Includes Room entities, DAOs, and the database singleton.
- **State Management:** `MainViewModel.kt` handles all state flows and actions. Follow the existing patterns for state updates.
- **UI Structure:** `MainActivity.kt` sets up the bottom-nav scaffold. Individual screens are located in `ui/screens/` (Home, History, Supplies, Checklist, Util).
- **Design Guidelines:** The theme (`ui/theme/Theme.kt`) is tuned for light/dark modes, with dark mode specifically optimized for 3 AM usage (e.g., suctioning). Avoid overly bright colors in dark mode.
- **Simplicity:** Keep the architecture simple. Avoid introducing complex patterns (like full Clean Architecture or heavy DI frameworks) unless absolutely necessary, as this is currently a single-module, straightforward app.

## Feature Implementation Rules
- When adding new log types, ensure they follow the pattern of quick entry (one-tap logging where possible).
- Respect the offline-first, local-only nature of the app.
- For UI changes, prioritize Material 3 guidelines and Jetpack Compose best practices.
