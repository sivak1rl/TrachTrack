import SwiftUI

// Shared UI pieces mirroring StatusCard / EventRow / ChipPicker on Android.

struct StatusCard: View {
    let label: String
    let value: String
    var overdue: Bool = false

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label)
                .font(.caption)
                .foregroundStyle(overdue ? Theme.onErrorContainer : Theme.onSurfaceVariant)
            Text(overdue ? "\(value) · due" : value)
                .font(.subheadline.bold())
                .foregroundStyle(overdue ? Theme.onErrorContainer : .primary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(overdue ? Theme.errorContainer : Theme.surfaceVariant)
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }
}

/// The one chip pill style, shared by every chip-shaped control in the app.
struct ChipLabel: View {
    let text: String
    let isSelected: Bool

    var body: some View {
        Text(text)
            .font(.subheadline)
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .background(isSelected ? Theme.secondaryContainer : Color.clear)
            .overlay(
                Capsule().strokeBorder(
                    isSelected ? Color.clear : Theme.onSurfaceVariant.opacity(0.4)
                )
            )
            .clipShape(Capsule())
    }
}

/// Horizontal row of single-select chips; tapping the selected chip deselects it.
struct ChipRow: View {
    let label: String
    let options: [String]
    @Binding var selected: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.footnote.weight(.medium))
                .foregroundStyle(Theme.onSurfaceVariant)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(options, id: \.self) { opt in
                        Button {
                            selected = selected == opt ? nil : opt
                        } label: {
                            ChipLabel(text: opt, isSelected: selected == opt)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }
}

extension CareEvent {
    /// One-line summary of the type-specific fields (mirrors eventDetail on Android).
    var detailText: String {
        var parts: [String] = []
        if let secretionColor { parts.append(secretionColor) }
        if let secretionConsistency { parts.append(secretionConsistency) }
        if let secretionAmount { parts.append("\(secretionAmount) amount") }
        if let feedAmountMl { parts.append("\(feedAmountMl) mL") }
        if let feedMethod { parts.append(feedMethod) }
        if let o2Sat { parts.append("SpO2 \(o2Sat)%") }
        if let heartRate { parts.append("HR \(heartRate)") }
        if let medName { parts.append(medDose.map { "\(medName) \($0)" } ?? medName) }
        if let note { parts.append(note) }
        return parts.joined(separator: " · ")
    }
}

struct EventRow: View {
    let event: CareEvent
    var showDate: Bool = false

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 8) {
                Text(event.eventType.label)
                    .font(.subheadline.weight(.semibold))
                Text(showDate ? formatDateTime(event.timestamp) : formatTime(event.timestamp))
                    .font(.caption)
                    .foregroundStyle(Theme.onSurfaceVariant)
            }
            if !event.detailText.isEmpty {
                Text(event.detailText)
                    .font(.caption)
                    .foregroundStyle(Theme.onSurfaceVariant)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
    }
}
