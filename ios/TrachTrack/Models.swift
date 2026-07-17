import Foundation
import SwiftData

// Data layer in one file, mirroring android/.../data/Database.kt.
// Field names must stay aligned with the Android entities — they are the
// contract for the CSV transfer format (and any future sync).

let appGroupID = "group.com.trachtrack.app"

enum EventType: String, CaseIterable, Identifiable {
    case suction = "SUCTION"
    case trachChange = "TRACH_CHANGE"
    case tieChange = "TIE_CHANGE"
    case hmeChange = "HME_CHANGE"
    case feeding = "FEEDING"
    case medication = "MEDICATION"
    case o2Sat = "O2_SAT"
    case note = "NOTE"

    var id: String { rawValue }

    var label: String {
        switch self {
        case .suction: "Suction"
        case .trachChange: "Trach change"
        case .tieChange: "Tie change"
        case .hmeChange: "HME change"
        case .feeding: "Feeding"
        case .medication: "Medication"
        case .o2Sat: "O2 / vitals"
        case .note: "Note"
        }
    }
}

@Model
final class CareEvent {
    // EventType raw value; stored as String (like Room's TypeConverter) so
    // #Predicate filters can compare it directly.
    var type: String = EventType.note.rawValue
    var timestamp: Date = Date()
    // Device-sync identity (see DeviceSync.swift): stable cross-device id,
    // last-write-wins stamp, and tombstone. Deletes must be soft — call
    // markDeleted(), never context.delete — so they sync. Every visible-data
    // fetch must filter !deleted. The "" default exists only for lightweight
    // migration; backfillSyncFields() assigns real UUIDs on launch.
    var syncId: String = ""
    var modifiedAt: Date = Date()
    var deleted: Bool = false
    // Suction-specific
    var secretionColor: String?      // Clear / White / Yellow / Green / Blood-tinged
    var secretionConsistency: String? // Thin / Thick
    var secretionAmount: String?      // Small / Moderate / Large
    // Feeding-specific
    var feedAmountMl: Int?
    var feedMethod: String?           // Bottle / NG tube / G-tube / Oral trial
    // Vitals
    var o2Sat: Int?
    var heartRate: Int?
    // Medication
    var medName: String?
    var medDose: String?
    // Free text on anything
    var note: String?

    init(
        type: EventType,
        timestamp: Date = Date(),
        secretionColor: String? = nil,
        secretionConsistency: String? = nil,
        secretionAmount: String? = nil,
        feedAmountMl: Int? = nil,
        feedMethod: String? = nil,
        o2Sat: Int? = nil,
        heartRate: Int? = nil,
        medName: String? = nil,
        medDose: String? = nil,
        note: String? = nil,
        syncId: String = UUID().uuidString,
        modifiedAt: Date = Date(),
        deleted: Bool = false
    ) {
        self.type = type.rawValue
        self.timestamp = timestamp
        self.syncId = syncId
        self.modifiedAt = modifiedAt
        self.deleted = deleted
        self.secretionColor = secretionColor
        self.secretionConsistency = secretionConsistency
        self.secretionAmount = secretionAmount
        self.feedAmountMl = feedAmountMl
        self.feedMethod = feedMethod
        self.o2Sat = o2Sat
        self.heartRate = heartRate
        self.medName = medName
        self.medDose = medDose
        self.note = note
    }

    var eventType: EventType { EventType(rawValue: type) ?? .note }

    /// Soft delete: tombstones sync to the other device, so never hard-delete.
    func markDeleted() {
        deleted = true
        modifiedAt = Date()
    }
}

/// One-time launch fixup: rows created before the sync fields existed migrate
/// with syncId == "" (SwiftData schema defaults are constants, so they can't
/// mint unique UUIDs). Assign real ids and sensible modifiedAt stamps here.
func backfillSyncFields() {
    let context = ModelContext(sharedModelContainer)
    let descriptor = FetchDescriptor<CareEvent>(predicate: #Predicate { $0.syncId == "" })
    guard let rows = try? context.fetch(descriptor), !rows.isEmpty else { return }
    for row in rows {
        row.syncId = UUID().uuidString
        row.modifiedAt = row.timestamp
    }
    try? context.save()
}

@Model
final class SupplyItem {
    var name: String = ""
    var quantity: Int = 0
    var lowThreshold: Int = 0
    var notes: String?

    init(name: String, quantity: Int, lowThreshold: Int, notes: String? = nil) {
        self.name = name
        self.quantity = quantity
        self.lowThreshold = lowThreshold
        self.notes = notes
    }

    var isLow: Bool { quantity <= lowThreshold }
}

@Model
final class ChecklistItem {
    var label: String = ""
    var checked: Bool = false
    var sortOrder: Int = 0

    init(label: String, checked: Bool = false, sortOrder: Int = 0) {
        self.label = label
        self.checked = checked
        self.sortOrder = sortOrder
    }
}

// Default emergency go-bag contents, seeded on first launch.
let defaultChecklist = [
    "Spare trach tube (same size)",
    "Spare trach tube (one size smaller)",
    "Obturator",
    "Suction catheters",
    "Portable suction machine (charged)",
    "Ambu bag with trach adapter",
    "Saline bullets",
    "Water-based lubricant",
    "Spare trach ties",
    "Blunt-tip scissors",
    "HMEs",
    "Gauze / split sponges",
    "Pulse oximeter (charged)",
    "Emergency contact card"
]

/// One store, shared with the widget through the app group. Global `let` is
/// lazily initialized exactly once per process — both the app and the widget
/// extension use this instead of building containers per call.
let sharedModelContainer = makeModelContainer()

private func makeModelContainer() -> ModelContainer {
    let schema = Schema([CareEvent.self, SupplyItem.self, ChecklistItem.self])
    let config = ModelConfiguration(
        "TrachTrack",
        schema: schema,
        groupContainer: .identifier(appGroupID)
    )
    do {
        return try ModelContainer(for: schema, configurations: [config])
    } catch {
        fatalError("Could not create SwiftData container: \(error)")
    }
}
