import SwiftUI
import SwiftData
import UniformTypeIdentifiers

// CSV + text-summary export and CSV import.
// The CSV columns/format are the cross-platform contract with
// android/.../ui/screens/Export.kt — change both or neither.

private let csvDateFormatter: DateFormatter = {
    let f = DateFormatter()
    f.dateFormat = "yyyy-MM-dd HH:mm"
    f.locale = Locale(identifier: "en_US_POSIX")
    return f
}()

private let csvHeader = [
    "time", "type", "secretion_color", "secretion_consistency", "secretion_amount",
    "feed_ml", "feed_method", "spo2", "heart_rate", "med_name", "med_dose", "note"
].joined(separator: ",")

private func csvCell(_ value: String?) -> String {
    "\"" + (value ?? "").replacingOccurrences(of: "\"", with: "\"\"") + "\""
}

func buildCSV(_ events: [CareEvent]) -> String {
    var lines = [csvHeader]
    for e in events.sorted(by: { $0.timestamp < $1.timestamp }) {
        lines.append([
            csvDateFormatter.string(from: e.timestamp),
            e.eventType.label,  // Android writes the display label, not the enum name
            e.secretionColor, e.secretionConsistency, e.secretionAmount,
            e.feedAmountMl.map(String.init), e.feedMethod,
            e.o2Sat.map(String.init), e.heartRate.map(String.init),
            e.medName, e.medDose, e.note
        ].map(csvCell).joined(separator: ","))
    }
    return lines.joined(separator: "\n") + "\n"
}

/// Per-day human-readable summary, oldest day first (mirrors Android).
func buildTextSummary(_ events: [CareEvent]) -> String {
    if events.isEmpty { return "No entries in the selected range." }
    let cal = Calendar.current
    let byDay = Dictionary(grouping: events.sorted { $0.timestamp < $1.timestamp }) {
        cal.startOfDay(for: $0.timestamp)
    }
    var out = ["TrachTrack summary"]
    for day in byDay.keys.sorted() {
        let dayEvents = byDay[day]!
        out.append("")
        out.append(formatDay(day))
        let suctions = dayEvents.filter { $0.eventType == .suction }
        if !suctions.isEmpty {
            // First-seen order, matching Android's distinct().
            var colors: [String] = []
            for c in suctions.compactMap(\.secretionColor) where !colors.contains(c) {
                colors.append(c)
            }
            let suffix = colors.isEmpty ? "" : " (\(colors.joined(separator: ", ")))"
            out.append("  Suctions: \(suctions.count)\(suffix)")
        }
        let feeds = dayEvents.filter { $0.eventType == .feeding }
        if !feeds.isEmpty {
            let total = feeds.compactMap(\.feedAmountMl).reduce(0, +)
            out.append("  Feeds: \(feeds.count), total \(total) mL")
        }
        for med in dayEvents.filter({ $0.eventType == .medication }) {
            let name = [med.medName, med.medDose].compactMap { $0 }.joined(separator: " ")
            out.append("  Med: \(name) at \(formatTime(med.timestamp))")
        }
        let sats = dayEvents.filter { $0.eventType == .o2Sat }.compactMap(\.o2Sat)
        if let lo = sats.min(), let hi = sats.max() {
            out.append("  SpO2: \(lo)–\(hi)%")
        }
        for change in dayEvents.filter({
            [.trachChange, .tieChange, .hmeChange].contains($0.eventType)
        }) {
            out.append("  \(change.eventType.label) at \(formatTime(change.timestamp))")
        }
        for e in dayEvents {
            if let note = e.note {
                out.append("  Note (\(formatTime(e.timestamp))): \(note)")
            }
        }
    }
    return out.joined(separator: "\n")
}

/// Wraps CSV text so ShareLink offers it as a named .csv file.
struct CSVFile: Transferable {
    var text: String

    static var transferRepresentation: some TransferRepresentation {
        DataRepresentation(exportedContentType: .commaSeparatedText) { file in
            file.text.data(using: .utf8) ?? Data()
        }
        .suggestedFileName("trachtrack-history.csv")
    }
}

// MARK: - Export sheet

private let exportRanges: [(label: String, days: Int?)] = [
    ("7 days", 7), ("30 days", 30), ("90 days", 90), ("All", nil)
]

struct ExportSheet: View {
    let events: [CareEvent]
    @Environment(\.dismiss) private var dismiss
    @State private var rangeLabel: String? = "30 days"

    private var selected: [CareEvent] {
        guard let days = exportRanges.first(where: { $0.label == rangeLabel })?.days else {
            return events
        }
        let cutoff = Date().addingTimeInterval(-Double(days) * 86_400)
        return events.filter { $0.timestamp >= cutoff }
    }

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 16) {
                ChipRow(label: "Range", options: exportRanges.map(\.label), selected: $rangeLabel)
                Text("CSV holds every entry and detail; the summary is a readable per-day digest.")
                    .font(.footnote)
                    .foregroundStyle(Theme.onSurfaceVariant)
                HStack(spacing: 12) {
                    ShareLink(
                        item: CSVFile(text: buildCSV(selected)),
                        preview: SharePreview("TrachTrack history (CSV)")
                    ) {
                        Label("CSV", systemImage: "tablecells")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    ShareLink(item: buildTextSummary(selected)) {
                        Label("Summary", systemImage: "doc.plaintext")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                }
                Spacer()
            }
            .padding()
            .navigationTitle("Export history")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium])
    }
}

// MARK: - Import

/// Parses a TrachTrack CSV (from either platform) and inserts new events.
/// Rows whose (timestamp, type) already exist are skipped so re-import is safe.
func importCSV(from url: URL, context: ModelContext) -> String {
    let secured = url.startAccessingSecurityScopedResource()
    defer { if secured { url.stopAccessingSecurityScopedResource() } }

    guard let text = try? String(contentsOf: url, encoding: .utf8) else {
        return "Could not read the file."
    }
    let rows = parseCSV(text)
    guard rows.count > 1 else { return "No data rows found." }

    let labelToType = Dictionary(uniqueKeysWithValues: EventType.allCases.map { ($0.label, $0) })
    let existing: Set<String> = Set(
        ((try? context.fetch(FetchDescriptor<CareEvent>())) ?? []).map {
            "\(csvDateFormatter.string(from: $0.timestamp))|\($0.type)"
        }
    )

    var imported = 0, skipped = 0, malformed = 0
    for row in rows.dropFirst() {  // header
        guard row.count >= 12,
              let timestamp = csvDateFormatter.date(from: row[0]),
              let type = labelToType[row[1]] ?? EventType(rawValue: row[1])
        else { malformed += 1; continue }

        if existing.contains("\(row[0])|\(type.rawValue)") { skipped += 1; continue }

        func opt(_ i: Int) -> String? { row[i].isEmpty ? nil : row[i] }
        context.insert(CareEvent(
            type: type,
            timestamp: timestamp,
            secretionColor: opt(2),
            secretionConsistency: opt(3),
            secretionAmount: opt(4),
            feedAmountMl: opt(5).flatMap(Int.init),
            feedMethod: opt(6),
            o2Sat: opt(7).flatMap(Int.init),
            heartRate: opt(8).flatMap(Int.init),
            medName: opt(9),
            medDose: opt(10),
            note: opt(11)
        ))
        imported += 1
    }

    var parts = ["Imported \(imported) entr\(imported == 1 ? "y" : "ies")."]
    if skipped > 0 { parts.append("Skipped \(skipped) already present.") }
    if malformed > 0 { parts.append("\(malformed) rows could not be parsed.") }
    return parts.joined(separator: " ")
}

/// Minimal RFC-4180-ish parser: handles quoted cells, escaped quotes, and
/// newlines inside quotes.
func parseCSV(_ text: String) -> [[String]] {
    var rows: [[String]] = []
    var row: [String] = []
    var cell = ""
    var inQuotes = false
    var i = text.startIndex

    while i < text.endIndex {
        let c = text[i]
        if inQuotes {
            if c == "\"" {
                let next = text.index(after: i)
                if next < text.endIndex, text[next] == "\"" {
                    cell.append("\"")
                    i = next
                } else {
                    inQuotes = false
                }
            } else {
                cell.append(c)
            }
        } else {
            switch c {
            case "\"": inQuotes = true
            case ",": row.append(cell); cell = ""
            case "\n", "\r":
                if c == "\r" {
                    let next = text.index(after: i)
                    if next < text.endIndex, text[next] == "\n" { i = next }
                }
                row.append(cell); cell = ""
                if !(row.count == 1 && row[0].isEmpty) { rows.append(row) }
                row = []
            default: cell.append(c)
            }
        }
        i = text.index(after: i)
    }
    if !cell.isEmpty || !row.isEmpty {
        row.append(cell)
        rows.append(row)
    }
    return rows
}
