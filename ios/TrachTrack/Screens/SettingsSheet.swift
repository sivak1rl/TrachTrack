import SwiftUI
import SwiftData

// Common presets; the Custom… chip covers any other schedule (e.g. monthly).
private let trachOptions: [(String, Int)] =
    [("5 days", 5), ("7 days", 7), ("10 days", 10), ("14 days", 14), ("21 days", 21), ("30 days", 30)]
private let tieOptions: [(String, Int)] = [("12 h", 12), ("24 h", 24), ("48 h", 48)]
private let goBagOptions: [(String, Int)] = [("3 days", 3), ("7 days", 7), ("14 days", 14), ("30 days", 30)]

struct SettingsSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.modelContext) private var context
    @State private var settings = AppSettings.shared
    @State private var permissionDenied = false
    @State private var showSync = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("Due intervals — status cards turn red when exceeded. Tap a selected chip to turn an interval off, or Custom… to enter any interval.")
                        .font(.footnote)
                        .foregroundStyle(Theme.onSurfaceVariant)

                    IntervalPicker(label: "Trach change due every", options: trachOptions,
                                   unit: "days", value: binding(\.trachChangeIntervalDays))
                    IntervalPicker(label: "Tie change due every", options: tieOptions,
                                   unit: "h", value: binding(\.tieChangeIntervalHours))
                    IntervalPicker(label: "Go-bag check due every", options: goBagOptions,
                                   unit: "days", value: binding(\.goBagCheckIntervalDays))

                    Divider()

                    Toggle(isOn: remindersBinding) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Reminders")
                            Text("Notify when an interval above is overdue")
                                .font(.caption)
                                .foregroundStyle(Theme.onSurfaceVariant)
                        }
                    }
                    .tint(Theme.primary)

                    if permissionDenied {
                        Text("Notifications are blocked for TrachTrack. Allow them in Settings → Notifications to receive reminders.")
                            .font(.caption)
                            .foregroundStyle(Theme.error)
                    }

                    Divider()

                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Sync devices")
                            Text("Merge the care log with another phone over local Wi-Fi")
                                .font(.caption)
                                .foregroundStyle(Theme.onSurfaceVariant)
                        }
                        Spacer()
                        Button("Open") { showSync = true }
                            .font(.subheadline)
                    }
                }
                .padding()
            }
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .sheet(isPresented: $showSync) { SyncSheet() }
    }

    /// Every interval write reschedules notifications — the side effect rides
    /// the setting mutation so no future control can forget it.
    private func binding(_ keyPath: ReferenceWritableKeyPath<AppSettings, Int?>) -> Binding<Int?> {
        Binding(
            get: { settings[keyPath: keyPath] },
            set: {
                settings[keyPath: keyPath] = $0
                Reminders.reschedule(context: context)
            }
        )
    }

    private var remindersBinding: Binding<Bool> {
        Binding(
            get: { settings.remindersEnabled },
            set: { enabled in
                if !enabled {
                    settings.remindersEnabled = false
                    Reminders.reschedule(context: context)
                    return
                }
                Reminders.requestPermission { granted in
                    permissionDenied = !granted
                    settings.remindersEnabled = granted
                    if granted { Reminders.reschedule(context: context) }
                }
            }
        )
    }
}

/// Preset chips plus a Custom… chip for any interval (e.g. monthly trach
/// changes), mirroring the Android IntervalPicker. When the stored value isn't
/// a preset, the custom chip shows it selected ("30 days"); tapping it reopens
/// the dialog to edit or turn off.
private struct IntervalPicker: View {
    let label: String
    let options: [(String, Int)]
    let unit: String
    @Binding var value: Int?

    @State private var showCustom = false
    @State private var customText = ""

    private var isCustom: Bool {
        guard let value else { return false }
        return !options.contains { $0.1 == value }
    }

    private var customChipLabel: String {
        if isCustom, let value { return "\(value) \(unit)" }
        return "Custom…"
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.footnote.weight(.medium))
                .foregroundStyle(Theme.onSurfaceVariant)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(options, id: \.0) { option in
                        Button {
                            value = value == option.1 ? nil : option.1
                        } label: {
                            ChipLabel(text: option.0, isSelected: value == option.1)
                        }
                        .buttonStyle(.plain)
                    }
                    Button {
                        customText = isCustom ? "\(value ?? 0)" : ""
                        showCustom = true
                    } label: {
                        ChipLabel(text: customChipLabel, isSelected: isCustom)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .alert(label, isPresented: $showCustom) {
            TextField("Number of \(unit)", text: $customText)
                .keyboardType(.numberPad)
            Button("Set") {
                if let n = Int(customText), (1...999).contains(n) { value = n }
            }
            if value != nil {
                Button("Turn off", role: .destructive) { value = nil }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Any number of \(unit), e.g. 30 for monthly.")
        }
    }
}
