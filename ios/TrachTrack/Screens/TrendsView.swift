import SwiftUI
import SwiftData
import Charts

// Chart styling follows the same rules as the Android TrendsScreen:
// single-series bars (the card title names the series, so no legend),
// rounded data ends, recessive grid, only the peak value labeled, and
// secretion-color identity carried by text labels — never by color alone.

private let windowDays = 14

private struct DayCount: Identifiable {
    let day: Date
    let value: Int
    var id: Date { day }
}

// Canonical secretion order: clinically benign → concerning.
private let secretionOrder = ["Clear", "White", "Yellow", "Green", "Blood-tinged"]

struct TrendsView: View {
    @Query(filter: #Predicate<CareEvent> { !$0.deleted },
           sort: \CareEvent.timestamp, order: .reverse) private var allEvents: [CareEvent]

    private var windowStart: Date {
        Calendar.current.date(
            byAdding: .day, value: -(windowDays - 1),
            to: Calendar.current.startOfDay(for: Date())
        )!
    }

    private func perDay(
        _ events: [CareEvent],
        from windowStart: Date,
        contribution: (CareEvent) -> Int
    ) -> [DayCount] {
        let cal = Calendar.current
        var buckets: [Date: Int] = [:]
        for i in 0..<windowDays {
            buckets[cal.date(byAdding: .day, value: i, to: windowStart)!] = 0
        }
        for e in events {
            let day = cal.startOfDay(for: e.timestamp)
            buckets[day, default: 0] += contribution(e)
        }
        return buckets.keys.sorted().map { DayCount(day: $0, value: buckets[$0]!) }
    }

    private func secretionCounts(_ events: [CareEvent]) -> [(label: String, count: Int)] {
        let raw = Dictionary(grouping: events.filter { $0.eventType == .suction }
            .compactMap(\.secretionColor)) { $0 }
            .mapValues(\.count)
        return secretionOrder.compactMap { label in
            raw[label].map { (label, $0) }
        }
    }

    var body: some View {
        // Slice the window once per render; helpers work on the slice.
        let windowStart = self.windowStart
        let events = allEvents.filter { $0.timestamp >= windowStart }
        let secretions = secretionCounts(events)

        return NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text("Last \(windowDays) days")
                        .font(.subheadline)
                        .foregroundStyle(Theme.onSurfaceVariant)

                    if events.isEmpty {
                        Text("Nothing logged in the last \(windowDays) days yet — charts will appear as entries accumulate.")
                            .font(.subheadline)
                            .foregroundStyle(Theme.onSurfaceVariant)
                    } else {
                        chartCard("Suctions per day") {
                            dailyBarChart(
                                perDay(events, from: windowStart) { $0.eventType == .suction ? 1 : 0 },
                                color: Theme.primary
                            )
                        }
                        chartCard("Feed volume per day (mL)") {
                            dailyBarChart(
                                perDay(events, from: windowStart) {
                                    $0.eventType == .feeding ? ($0.feedAmountMl ?? 0) : 0
                                },
                                color: Theme.tertiary
                            )
                        }
                        if !secretions.isEmpty {
                            chartCard("Secretion color (suction entries)") {
                                categoryBars(secretions)
                            }
                        }
                    }
                }
                .padding()
            }
            .background(Theme.background)
            .navigationTitle("Trends")
        }
    }

    private func chartCard(_ title: String, @ViewBuilder content: () -> some View) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.footnote.weight(.medium))
                .foregroundStyle(Theme.onSurfaceVariant)
            content()
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Theme.surfaceVariant)
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }

    private func dailyBarChart(_ data: [DayCount], color: Color) -> some View {
        let peak = data.max { $0.value < $1.value }
        return Chart(data) { point in
            BarMark(
                x: .value("Day", point.day, unit: .day),
                y: .value("Count", point.value)
            )
            .foregroundStyle(color)
            .cornerRadius(4)
            // Selective labeling: only the peak bar carries its value.
            .annotation(position: .top, spacing: 2) {
                if point.value > 0, point.day == peak?.day {
                    Text("\(point.value)")
                        .font(.caption2)
                        .foregroundStyle(Theme.onSurfaceVariant)
                }
            }
        }
        .chartXAxis {
            AxisMarks(values: .stride(by: .day, count: 2)) {
                AxisValueLabel(format: .dateTime.day())
                    .font(.caption2)
            }
        }
        .chartYAxis {
            AxisMarks(values: .automatic(desiredCount: 3)) {
                AxisGridLine()
                AxisValueLabel()
                    .font(.caption2)
            }
        }
        .frame(height: 150)
    }

    /// Horizontal labeled bars: identity comes from the text label, never from
    /// color, so the "secretion color" categories don't render literal colors.
    private func categoryBars(_ counts: [(label: String, count: Int)]) -> some View {
        let maxCount = counts.map(\.count).max() ?? 1
        return VStack(spacing: 6) {
            ForEach(counts, id: \.label) { entry in
                HStack(spacing: 8) {
                    Text(entry.label)
                        .font(.caption)
                        .foregroundStyle(Theme.onSurfaceVariant)
                        .frame(width: 92, alignment: .leading)
                    GeometryReader { geo in
                        UnevenRoundedRectangle(
                            topLeadingRadius: 0, bottomLeadingRadius: 0,
                            bottomTrailingRadius: 4, topTrailingRadius: 4
                        )
                        .fill(Theme.primary)
                        .frame(width: geo.size.width * CGFloat(entry.count) / CGFloat(maxCount))
                    }
                    .frame(height: 14)
                    Text("\(entry.count)")
                        .font(.caption)
                        .foregroundStyle(Theme.onSurfaceVariant)
                }
            }
        }
    }
}
