# TrachTrack iOS

SwiftUI + SwiftData port of the Android app. iOS 17+, plus a watchOS 10+
companion app (`TrachTrackWatch/`) for one-tap logging from the wrist.

## Building (on a Mac)

```sh
brew install xcodegen
cd ios
xcodegen generate
open TrachTrack.xcodeproj
```

The `.xcodeproj` is generated from `project.yml` and gitignored — regenerate after
pulling changes that add/remove files. Never edit the project in Xcode's file
navigator in a way you expect to persist; change `project.yml` instead.

## Signing

1. In Xcode: select the `TrachTrack` target → Signing & Capabilities → pick your
   personal team (do the same for `TrachTrackWidget` and `TrachTrackWatch`), or
   set `DEVELOPMENT_TEAM` in `project.yml`.
2. Both targets use the app group `group.com.trachtrack.app` (the widget shares
   the app's SwiftData store through it). With a personal (free) team, Xcode
   registers the group automatically; if it complains, change the group id to
   something unique (e.g. `group.<yourteamid>.trachtrack`) in **both**
   entitlements blocks in `project.yml` *and* in `Models.swift`
   (`appGroupID`), then regenerate.

## Data transfer from Android

History → share icon → CSV on the Android app, then History → ⋯ → Import CSV
here (AirDrop / Files). Columns are identical across platforms — don't change
one exporter without the other.
