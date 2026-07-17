import SwiftUI
import SwiftData
import UniformTypeIdentifiers

struct HistoryView: View {
    @Environment(\.modelContext) private var context
    @Query(filter: #Predicate<CareEvent> { !$0.deleted },
           sort: \CareEvent.timestamp, order: .reverse) private var allEvents: [CareEvent]

    @State private var filter: EventType?
    @State private var editing: CareEvent?
    @State private var pendingDelete: CareEvent?
    @State private var showExport = false
    @State private var showImporter = false
    @State private var importResult: String?

    private var filtered: [CareEvent] {
        guard let filter else { return allEvents }
        return allEvents.filter { $0.type == filter.rawValue }
    }

    /// Day buckets, newest day first (events within a day already newest-first).
    private var grouped: [(day: Date, events: [CareEvent])] {
        let cal = Calendar.current
        let dict = Dictionary(grouping: filtered) { cal.startOfDay(for: $0.timestamp) }
        return dict.keys.sorted(by: >).map { (day: $0, events: dict[$0]!) }
    }

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 0) {
                filterChips
                if filtered.isEmpty {
                    Spacer()
                    Text("No entries yet.")
                        .foregroundStyle(Theme.onSurfaceVariant)
                        .frame(maxWidth: .infinity)
                    Spacer()
                } else {
                    List {
                        ForEach(grouped, id: \.day) { group in
                            Section(formatDay(group.day)) {
                                ForEach(group.events) { event in
                                    EventRow(event: event)
                                        .onTapGesture { editing = event }
                                        .swipeActions {
                                            Button("Delete", role: .destructive) {
                                                pendingDelete = event
                                            }
                                        }
                                }
                            }
                        }
                    }
                    .listStyle(.insetGrouped)
                }
            }
            .background(Theme.background)
            .navigationTitle("History")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Menu {
                        Button {
                            showExport = true
                        } label: {
                            Label("Export…", systemImage: "square.and.arrow.up")
                        }
                        Button {
                            showImporter = true
                        } label: {
                            Label("Import CSV…", systemImage: "square.and.arrow.down")
                        }
                    } label: {
                        Image(systemName: "square.and.arrow.up")
                    }
                }
            }
        }
        .sheet(item: $editing) { LogSheet(type: $0.eventType, existing: $0) }
        .sheet(isPresented: $showExport) { ExportSheet(events: allEvents) }
        .fileImporter(
            isPresented: $showImporter,
            allowedContentTypes: [.commaSeparatedText, .plainText]
        ) { result in
            switch result {
            case .success(let url):
                importResult = importCSV(from: url, context: context)
                careDataDidChange(context: context)
            case .failure(let error):
                importResult = "Import failed: \(error.localizedDescription)"
            }
        }
        .alert("Import", isPresented: .init(
            get: { importResult != nil },
            set: { if !$0 { importResult = nil } }
        )) {
            Button("OK") { importResult = nil }
        } message: {
            Text(importResult ?? "")
        }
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

    private var filterChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                chip("All", isSelected: filter == nil) { filter = nil }
                ForEach(EventType.allCases) { type in
                    chip(type.label, isSelected: filter == type) {
                        filter = filter == type ? nil : type
                    }
                }
            }
            .padding(.horizontal)
            .padding(.vertical, 8)
        }
    }

    private func chip(_ label: String, isSelected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            ChipLabel(text: label, isSelected: isSelected)
        }
        .buttonStyle(.plain)
    }
}
