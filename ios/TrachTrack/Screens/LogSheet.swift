import SwiftUI
import SwiftData

/// One sheet for both quick logging and editing, mirroring LogSheet on Android.
/// Pass `existing` to edit; fields prefill and Save updates in place.
struct LogSheet: View {
    let type: EventType
    var existing: CareEvent?

    @Environment(\.dismiss) private var dismiss
    @Environment(\.modelContext) private var context

    @Query(
        filter: #Predicate<CareEvent> { $0.type == "MEDICATION" && $0.medName != nil },
        sort: \CareEvent.timestamp, order: .reverse
    )
    private var medEvents: [CareEvent]

    @State private var timestamp: Date
    @State private var color: String?
    @State private var consistency: String?
    @State private var amount: String?
    @State private var feedMl: String
    @State private var feedMethod: String?
    @State private var o2: String
    @State private var hr: String
    @State private var medName: String
    @State private var medDose: String
    @State private var note: String

    init(type: EventType, existing: CareEvent? = nil) {
        self.type = type
        self.existing = existing
        _timestamp = State(initialValue: existing?.timestamp ?? Date())
        _color = State(initialValue: existing?.secretionColor)
        _consistency = State(initialValue: existing?.secretionConsistency)
        _amount = State(initialValue: existing?.secretionAmount)
        _feedMl = State(initialValue: existing?.feedAmountMl.map(String.init) ?? "")
        _feedMethod = State(initialValue: existing?.feedMethod)
        _o2 = State(initialValue: existing?.o2Sat.map(String.init) ?? "")
        _hr = State(initialValue: existing?.heartRate.map(String.init) ?? "")
        _medName = State(initialValue: existing?.medName ?? "")
        _medDose = State(initialValue: existing?.medDose ?? "")
        _note = State(initialValue: existing?.note ?? "")
    }

    private struct MedPreset: Identifiable {
        let name: String
        let dose: String?
        var id: String { "\(name)|\(dose ?? "")" }
        var display: String { [name, dose].compactMap { $0 }.joined(separator: " ") }
    }

    /// Distinct med name + dose combos for one-tap re-logging.
    private var medPresets: [MedPreset] {
        var seen = Set<String>()
        var result: [MedPreset] = []
        for e in medEvents {
            guard let name = e.medName else { continue }
            let preset = MedPreset(name: name, dose: e.medDose)
            if seen.insert(preset.id).inserted {
                result.append(preset)
            }
        }
        return result.sorted { $0.name < $1.name }
    }

    private var o2Invalid: Bool { (Int(o2) ?? 0) > 100 }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    timeRow
                    typeFields
                    TextField("Note (optional)", text: $note, axis: .vertical)
                        .textFieldStyle(.roundedBorder)
                    saveButton
                }
                .padding()
            }
            .navigationTitle(existing == nil ? type.label : "Edit \(type.label.lowercased())")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private var timeRow: some View {
        HStack(spacing: 8) {
            DatePicker("Time", selection: $timestamp)
                .labelsHidden()
            Spacer()
            Button("−15m") { timestamp.addTimeInterval(-15 * 60) }
                .buttonStyle(.bordered)
            Button("−1h") { timestamp.addTimeInterval(-60 * 60) }
                .buttonStyle(.bordered)
        }
        .font(.subheadline)
    }

    @ViewBuilder
    private var typeFields: some View {
        switch type {
        case .suction:
            ChipRow(label: "Color",
                    options: ["Clear", "White", "Yellow", "Green", "Blood-tinged"],
                    selected: $color)
            ChipRow(label: "Consistency", options: ["Thin", "Thick"], selected: $consistency)
            ChipRow(label: "Amount", options: ["Small", "Moderate", "Large"], selected: $amount)
        case .feeding:
            TextField("Amount (mL)", text: $feedMl)
                .keyboardType(.numberPad)
                .textFieldStyle(.roundedBorder)
                .onChange(of: feedMl) { _, new in feedMl = String(new.filter(\.isNumber).prefix(4)) }
            ChipRow(label: "Method",
                    options: ["Bottle", "NG tube", "G-tube", "Oral trial"],
                    selected: $feedMethod)
        case .o2Sat:
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    TextField("SpO2 %", text: $o2)
                        .keyboardType(.numberPad)
                        .textFieldStyle(.roundedBorder)
                        .onChange(of: o2) { _, new in o2 = String(new.filter(\.isNumber).prefix(3)) }
                    if o2Invalid {
                        Text("Max 100").font(.caption).foregroundStyle(Theme.error)
                    }
                }
                TextField("Heart rate", text: $hr)
                    .keyboardType(.numberPad)
                    .textFieldStyle(.roundedBorder)
                    .onChange(of: hr) { _, new in hr = String(new.filter(\.isNumber).prefix(3)) }
            }
        case .medication:
            if !medPresets.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(medPresets) { preset in
                            Button {
                                medName = preset.name
                                medDose = preset.dose ?? ""
                            } label: {
                                ChipLabel(text: preset.display, isSelected: true)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            TextField("Medication", text: $medName)
                .textFieldStyle(.roundedBorder)
            TextField("Dose", text: $medDose)
                .textFieldStyle(.roundedBorder)
        case .trachChange, .tieChange, .hmeChange, .note:
            EmptyView() // note field below covers these
        }
    }

    private var saveButton: some View {
        Button {
            save()
            dismiss()
        } label: {
            Text("Save")
                .frame(maxWidth: .infinity)
                .padding(.vertical, 8)
        }
        .buttonStyle(.borderedProminent)
        .disabled(o2Invalid)
    }

    private func save() {
        // One field mapping for both create and edit.
        let event = existing ?? CareEvent(type: type)
        event.timestamp = timestamp
        event.secretionColor = color
        event.secretionConsistency = consistency
        event.secretionAmount = amount
        event.feedAmountMl = Int(feedMl)
        event.feedMethod = feedMethod
        event.o2Sat = Int(o2)
        event.heartRate = Int(hr)
        event.medName = medName.isEmpty ? nil : medName
        event.medDose = medDose.isEmpty ? nil : medDose
        event.note = note.isEmpty ? nil : note
        event.modifiedAt = Date()
        if existing == nil {
            context.insert(event)
        }
        careDataDidChange(context: context)
    }
}
