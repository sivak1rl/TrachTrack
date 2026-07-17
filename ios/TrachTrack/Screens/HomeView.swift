import SwiftUI
import SwiftData

struct HomeView: View {
    @Environment(\.modelContext) private var context
    @Query(filter: #Predicate<CareEvent> { !$0.deleted },
           sort: \CareEvent.timestamp, order: .reverse) private var allEvents: [CareEvent]

    @State private var settings = AppSettings.shared
    @State private var logType: EventType?
    @State private var editing: CareEvent?
    @State private var pendingDelete: CareEvent?
    @State private var showSettings = false

    var body: some View {
        NavigationStack {
            // Re-evaluates every 30s so "Xh Ym ago", overdue state, and the
            // today window all stay fresh (elapsed ticking + midnight rollover).
            TimelineView(.periodic(from: .now, by: 30)) { timeline in
                content(now: timeline.date)
            }
            .background(Theme.background)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { showSettings = true } label: {
                        Image(systemName: "gearshape.fill")
                    }
                }
            }
            .navigationBarTitleDisplayMode(.inline)
        }
        .sheet(item: $logType) { LogSheet(type: $0) }
        .sheet(item: $editing) { LogSheet(type: $0.eventType, existing: $0) }
        .sheet(isPresented: $showSettings) { SettingsSheet() }
        .alert("Delete entry?", isPresented: .init(
            get: { pendingDelete != nil },
            set: { if !$0 { pendingDelete = nil } }
        )) {
            Button("Delete", role: .destructive) {
                if let e = pendingDelete {
                    e.markDeleted()
                    careDataDidChange(context: context)
                }
                pendingDelete = nil
            }
            Button("Cancel", role: .cancel) { pendingDelete = nil }
        } message: {
            if let e = pendingDelete {
                Text("\(e.eventType.label) at \(formatDateTime(e.timestamp))")
            }
        }
    }

    private func content(now: Date) -> some View {
        let startOfDay = Calendar.current.startOfDay(for: now)
        let todayEvents = allEvents.filter { $0.timestamp >= startOfDay }
        let suctionsToday = todayEvents.filter { $0.type == EventType.suction.rawValue }.count
        let lastSuction = last(.suction)
        let lastTrach = last(.trachChange)
        let lastTie = last(.tieChange)
        let lastFeed = last(.feeding)
        let trachOverdue = isOverdue(lastTrach, now: now,
                                     intervalHours: settings.trachChangeIntervalDays.map { $0 * 24 })
        let tieOverdue = isOverdue(lastTie, now: now,
                                   intervalHours: settings.tieChangeIntervalHours)

        return ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text(formatDay(now))
                    .font(.title2.bold())

                HStack(spacing: 12) {
                    StatusCard(label: "Last suction", value: elapsed(lastSuction, now: now))
                    StatusCard(label: "Suctions today", value: "\(suctionsToday)")
                }
                HStack(spacing: 12) {
                    StatusCard(label: "Trach change", value: elapsed(lastTrach, now: now),
                               overdue: trachOverdue)
                    StatusCard(label: "Tie change", value: elapsed(lastTie, now: now),
                               overdue: tieOverdue)
                    StatusCard(label: "Last feed", value: elapsed(lastFeed, now: now))
                }

                Text("Log")
                    .font(.headline)
                LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 8) {
                    ForEach(EventType.allCases) { type in
                        Button { logType = type } label: {
                            Text(type.label)
                                .frame(maxWidth: .infinity, minHeight: 40)
                        }
                        .buttonStyle(.bordered)
                        .tint(Theme.primary)
                    }
                }

                Text("Today's events")
                    .font(.headline)
                if todayEvents.isEmpty {
                    Text("Nothing logged yet today. Tap a button above to add the first entry.")
                        .font(.subheadline)
                        .foregroundStyle(Theme.onSurfaceVariant)
                } else {
                    ForEach(todayEvents) { event in
                        HStack {
                            EventRow(event: event)
                                .onTapGesture { editing = event }
                            Button("Delete") { pendingDelete = event }
                                .font(.subheadline)
                                .foregroundStyle(Theme.primary)
                        }
                        .padding(12)
                        .background(Theme.surfaceVariant)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                    }
                }
            }
            .padding()
        }
    }

    private func last(_ type: EventType) -> Date? {
        allEvents.first { $0.type == type.rawValue }?.timestamp
    }
}

/// True when a due interval is set, a record exists, and the interval has elapsed.
func isOverdue(_ last: Date?, now: Date, intervalHours: Int?) -> Bool {
    guard let last, let intervalHours else { return false }
    return now.timeIntervalSince(last) > Double(intervalHours) * 3_600
}
