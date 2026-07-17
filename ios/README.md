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
   personal team (do the same for `TrachTrackWidget`, `TrachTrackWatch`, and
   `TrachTrackWatchWidget`), or set `DEVELOPMENT_TEAM` in `project.yml`. The
   two watch targets share the same app group as the phone pair (complication
   status data) — with a free team it registers automatically, same caveat as
   below.

After installing on the watch, add the complication by long-pressing the watch
face → Edit → pick TrachTrack ("Log suction"). Tapping it logs a suction
immediately and shows an Undo button for a few seconds.
2. Both targets use the app group `group.com.trachtrack.app` (the widget shares
   the app's SwiftData store through it). With a personal (free) team, Xcode
   registers the group automatically; if it complains, change the group id to
   something unique (e.g. `group.<yourteamid>.trachtrack`) in **both**
   entitlements blocks in `project.yml` *and* in `Models.swift`
   (`appGroupID`), then regenerate.

## Device-to-device sync

Settings → Sync devices merges the care log with another phone (iOS or
Android) on the same Wi-Fi — LAN only, encrypted, never the internet. iOS
shows the local-network permission prompt on first use; if Bonjour discovery
doesn't find the other device (guest networks often block multicast), type the
`ip:port` shown on the hosting phone.

## Data transfer from Android

History → share icon → CSV on the Android app, then History → ⋯ → Import CSV
here (AirDrop / Files). Columns are identical across platforms — don't change
one exporter without the other.
