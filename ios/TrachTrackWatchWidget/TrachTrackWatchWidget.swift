import SwiftUI
import WidgetKit

// Watch-face complication: time since last suction; tapping opens the watch
// app via trachtrack://log-suction, which auto-logs with an Undo window
// (see TrachTrackWatch/ContentView.swift). Status arrives through the app
// group defaults written by WatchSession — widget extensions can't use
// WatchConnectivity themselves.

private let appGroup = "group.com.trachtrack.app"

struct SuctionEntry: TimelineEntry {
    let date: Date
    let lastSuction: Date?
    let todayCount: Int
}

struct SuctionProvider: TimelineProvider {
    func placeholder(in context: Context) -> SuctionEntry {
        SuctionEntry(date: .now, lastSuction: .now.addingTimeInterval(-8100), todayCount: 4)
    }

    func getSnapshot(in context: Context, completion: @escaping (SuctionEntry) -> Void) {
        completion(load())
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<SuctionEntry>) -> Void) {
        // The relative-time text updates itself; refresh occasionally so the
        // today-count doesn't go stale if no push arrives.
        completion(Timeline(entries: [load()], policy: .after(.now.addingTimeInterval(30 * 60))))
    }

    private func load() -> SuctionEntry {
        let defaults = UserDefaults(suiteName: appGroup)
        let timestamp = defaults?.double(forKey: "lastSuction") ?? 0
        return SuctionEntry(
            date: .now,
            lastSuction: timestamp > 0 ? Date(timeIntervalSince1970: timestamp) : nil,
            todayCount: defaults?.integer(forKey: "suctionsToday") ?? 0
        )
    }
}

struct SuctionComplicationView: View {
    @Environment(\.widgetFamily) private var family
    let entry: SuctionEntry

    var body: some View {
        Group {
            switch family {
            case .accessoryRectangular:
                VStack(alignment: .leading, spacing: 1) {
                    Text("Suction")
                        .font(.headline)
                    relativeText
                        .font(.body)
                    Text("\(entry.todayCount) today")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            default: // circular / corner
                VStack(spacing: 0) {
                    Image(systemName: "wind")
                        .font(.caption2)
                    relativeText
                        .font(.caption2)
                        .minimumScaleFactor(0.6)
                }
            }
        }
        .widgetURL(URL(string: "trachtrack://log-suction"))
    }

    private var relativeText: Text {
        if let last = entry.lastSuction {
            Text(last, style: .relative)
        } else {
            Text("—")
        }
    }
}

@main
struct TrachTrackWatchWidgetBundle: WidgetBundle {
    var body: some Widget {
        SuctionComplication()
    }
}

struct SuctionComplication: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "SuctionComplication", provider: SuctionProvider()) { entry in
            SuctionComplicationView(entry: entry)
                .containerBackground(.clear, for: .widget)
        }
        .configurationDisplayName("Log suction")
        .description("Time since the last suction. Tap to log one (with undo).")
        .supportedFamilies([.accessoryRectangular, .accessoryCircular, .accessoryCorner])
    }
}
