import SwiftUI
import WatchKit

// Quick-loggable types; names must match EventType raw values in Models.swift.
// Watch events are bare (type + timestamp) — details are added on the phone.
private struct LogAction: Identifiable {
    let typeName: String
    let label: String
    let confirmation: String
    var id: String { typeName }
}

private let quickActions = [
    LogAction(typeName: "SUCTION", label: "Suction", confirmation: "Suction logged"),
    LogAction(typeName: "FEEDING", label: "Feeding", confirmation: "Feeding logged"),
    LogAction(typeName: "TIE_CHANGE", label: "Tie change", confirmation: "Tie change logged"),
    LogAction(typeName: "HME_CHANGE", label: "HME change", confirmation: "HME change logged"),
    LogAction(typeName: "TRACH_CHANGE", label: "Trach change", confirmation: "Trach change logged")
]

// Dark palette from Theme.swift (which isn't shared here — it imports UIKit).
// The watch is always dark; keep it dim for 3 AM use.
private enum WatchTheme {
    static let primary = Color(red: 0x80 / 255, green: 0xD4 / 255, blue: 0xD8 / 255)
    static let onPrimary = Color(red: 0x00 / 255, green: 0x37 / 255, blue: 0x39 / 255)
    static let container = Color(red: 0x32 / 255, green: 0x4B / 255, blue: 0x4C / 255)
    static let onSurfaceVariant = Color(red: 0xBE / 255, green: 0xC9 / 255, blue: 0xC8 / 255)
}

struct ContentView: View {
    @State private var session = WatchSession.shared
    @State private var confirmation: String?

    var body: some View {
        NavigationStack {
            // Re-evaluates every 30s so "Xh Ym ago" stays fresh while visible.
            TimelineView(.periodic(from: .now, by: 30)) { timeline in
                content(now: timeline.date)
            }
        }
        .overlay { confirmationOverlay }
    }

    private func content(now: Date) -> some View {
        let status = session.status
        return List {
            Section {
                VStack(spacing: 2) {
                    Text("Suction \(elapsed(status?.lastSuction, now: now))")
                        .font(.headline)
                        .multilineTextAlignment(.center)
                    Text("\(status?.suctionsToday ?? 0) today")
                        .font(.caption2)
                        .foregroundStyle(WatchTheme.onSurfaceVariant)
                }
                .frame(maxWidth: .infinity)
                .listRowBackground(Color.clear)
            }

            Section {
                ForEach(quickActions) { action in
                    Button {
                        logTapped(action)
                    } label: {
                        Text(action.label)
                            .font(.body.weight(action.typeName == "SUCTION" ? .semibold : .regular))
                            .frame(maxWidth: .infinity)
                            .foregroundStyle(action.typeName == "SUCTION"
                                             ? WatchTheme.onPrimary : Color.primary)
                    }
                    .listRowBackground(
                        RoundedRectangle(cornerRadius: 12)
                            .fill(action.typeName == "SUCTION"
                                  ? WatchTheme.primary : WatchTheme.container)
                    )
                }
            }

            Section {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Trach \(elapsed(status?.lastTrach, now: now))")
                    Text("Ties \(elapsed(status?.lastTie, now: now))")
                    Text("Feed \(elapsed(status?.lastFeed, now: now))")
                }
                .font(.caption2)
                .foregroundStyle(WatchTheme.onSurfaceVariant)
                .listRowBackground(Color.clear)
            }
        }
        .navigationTitle("TrachTrack")
    }

    private func logTapped(_ action: LogAction) {
        session.log(typeName: action.typeName)
        WKInterfaceDevice.current().play(.success)
        withAnimation { confirmation = action.confirmation }
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) {
            withAnimation { confirmation = nil }
        }
    }

    @ViewBuilder
    private var confirmationOverlay: some View {
        if let confirmation {
            VStack(spacing: 8) {
                Image(systemName: "checkmark.circle.fill")
                    .font(.system(size: 44))
                    .foregroundStyle(WatchTheme.primary)
                Text(confirmation)
                    .font(.headline)
                    .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(.black.opacity(0.85))
            .transition(.opacity)
        }
    }
}
