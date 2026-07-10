import SwiftUI
import SwiftData

private let trachOptions: [(String, Int)] = [("5 days", 5), ("7 days", 7), ("10 days", 10), ("14 days", 14)]
private let tieOptions: [(String, Int)] = [("12 h", 12), ("24 h", 24), ("48 h", 48)]
private let goBagOptions: [(String, Int)] = [("3 days", 3), ("7 days", 7), ("14 days", 14)]

struct SettingsSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.modelContext) private var context
    @State private var settings = AppSettings.shared
    @State private var permissionDenied = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("Due intervals — status cards turn red when exceeded. Tap a selected chip to turn an interval off.")
                        .font(.footnote)
                        .foregroundStyle(Theme.onSurfaceVariant)

                    intervalPicker("Trach change due every", options: trachOptions,
                                   value: binding(\.trachChangeIntervalDays))
                    intervalPicker("Tie change due every", options: tieOptions,
                                   value: binding(\.tieChangeIntervalHours))
                    intervalPicker("Go-bag check due every", options: goBagOptions,
                                   value: binding(\.goBagCheckIntervalDays))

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
    }

    /// Maps an optional-Int setting onto ChipRow's optional-String selection.
    private func intervalPicker(
        _ label: String,
        options: [(String, Int)],
        value: Binding<Int?>
    ) -> some View {
        ChipRow(
            label: label,
            options: options.map(\.0),
            selected: Binding(
                get: { options.first { $0.1 == value.wrappedValue }?.0 },
                set: { selectedLabel in
                    value.wrappedValue = options.first { $0.0 == selectedLabel }?.1
                }
            )
        )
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
