import WidgetKit
import SwiftUI
import SwiftData
import AppIntents

// Home-screen widget: last-suction status plus a one-tap log button,
// mirroring the Android Glance widget. Shares the app-group SwiftData store.

struct LogSuctionIntent: AppIntent {
    static var title: LocalizedStringResource = "Log suction"
    static var description = IntentDescription("Records a suction event in TrachTrack.")

    func perform() async throws -> some IntentResult {
        // Suction has no reminder, so reloading timelines is the only side
        // effect needed here (careDataDidChange lives in the app target).
        let context = ModelContext(sharedModelContainer)
        context.insert(CareEvent(type: .suction))
        try context.save()
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

struct SuctionEntry: TimelineEntry {
    let date: Date
    let lastSuction: Date?
    let todayCount: Int
}

struct SuctionProvider: TimelineProvider {
    func placeholder(in context: Context) -> SuctionEntry {
        SuctionEntry(date: .now, lastSuction: nil, todayCount: 0)
    }

    func getSnapshot(in context: Context, completion: @escaping (SuctionEntry) -> Void) {
        completion(load())
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<SuctionEntry>) -> Void) {
        // Refresh periodically so the elapsed text doesn't go too stale;
        // in-app logging and the button both force immediate reloads.
        completion(Timeline(
            entries: [load()],
            policy: .after(Date().addingTimeInterval(15 * 60))
        ))
    }

    private func load() -> SuctionEntry {
        let modelContext = ModelContext(sharedModelContainer)
        let suctionRaw = EventType.suction.rawValue

        var lastDescriptor = FetchDescriptor<CareEvent>(
            predicate: #Predicate { $0.type == suctionRaw && !$0.deleted },
            sortBy: [SortDescriptor(\.timestamp, order: .reverse)]
        )
        lastDescriptor.fetchLimit = 1
        let last = (try? modelContext.fetch(lastDescriptor))?.first?.timestamp

        let startOfDay = Calendar.current.startOfDay(for: Date())
        let countDescriptor = FetchDescriptor<CareEvent>(
            predicate: #Predicate { $0.type == suctionRaw && $0.timestamp >= startOfDay && !$0.deleted }
        )
        let count = (try? modelContext.fetchCount(countDescriptor)) ?? 0

        return SuctionEntry(date: .now, lastSuction: last, todayCount: count)
    }
}

struct SuctionWidgetView: View {
    let entry: SuctionEntry

    var body: some View {
        VStack(spacing: 8) {
            Text("Suction \(elapsed(entry.lastSuction, now: entry.date)) · \(entry.todayCount) today")
                .font(.caption)
                .foregroundStyle(Theme.onPrimaryContainer)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
            Button(intent: LogSuctionIntent()) {
                Text("Log suction")
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .tint(Theme.primary)
        }
        .containerBackground(for: .widget) {
            Theme.background
        }
    }
}

struct SuctionWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "SuctionWidget", provider: SuctionProvider()) { entry in
            SuctionWidgetView(entry: entry)
        }
        .configurationDisplayName("Log suction")
        .description("Time since last suction and one-tap logging.")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

@main
struct TrachTrackWidgetBundle: WidgetBundle {
    var body: some Widget {
        SuctionWidget()
    }
}
