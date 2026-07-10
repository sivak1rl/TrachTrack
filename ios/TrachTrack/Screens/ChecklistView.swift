import SwiftUI
import SwiftData

struct ChecklistView: View {
    @Environment(\.modelContext) private var context
    @Query(sort: [SortDescriptor(\ChecklistItem.sortOrder), SortDescriptor(\ChecklistItem.label)])
    private var items: [ChecklistItem]

    @State private var settings = AppSettings.shared
    @State private var showAdd = false
    @State private var newLabel = ""
    @State private var pendingRemove: ChecklistItem?
    @State private var confirmRestore = false
    @State private var feedback: Feedback?

    private struct Feedback: Equatable {
        let id = UUID()
        let message: String
    }

    private var done: Int { items.filter(\.checked).count }

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 0) {
                header
                if !items.isEmpty {
                    ProgressView(value: Double(done), total: Double(items.count))
                        .tint(Theme.primary)
                        .padding(.horizontal)
                }
                List {
                    ForEach(items) { item in
                        HStack {
                            Button {
                                item.checked.toggle()
                            } label: {
                                Image(systemName: item.checked ? "checkmark.square.fill" : "square")
                                    .imageScale(.large)
                                    .foregroundStyle(item.checked ? Theme.primary : Theme.onSurfaceVariant)
                            }
                            .buttonStyle(.plain)
                            Text(item.label)
                                .strikethrough(item.checked)
                                .foregroundStyle(item.checked ? Theme.onSurfaceVariant : .primary)
                            Spacer()
                            Button("Remove") { pendingRemove = item }
                                .font(.subheadline)
                                .foregroundStyle(Theme.primary)
                                .buttonStyle(.plain)
                        }
                    }
                }
                .listStyle(.plain)
            }
            .background(Theme.background)
            .navigationTitle("Go-bag check")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { showAdd = true } label: {
                        Image(systemName: "plus")
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Menu {
                        Button("Restore default list") { confirmRestore = true }
                    } label: {
                        Image(systemName: "ellipsis.circle")
                    }
                }
            }
            .task { seedIfEmpty() }
        }
        .alert("Add go-bag item", isPresented: $showAdd) {
            TextField("Item", text: $newLabel)
            Button("Add") {
                let trimmed = newLabel.trimmingCharacters(in: .whitespaces)
                if !trimmed.isEmpty {
                    context.insert(ChecklistItem(label: trimmed, sortOrder: 999))
                }
                newLabel = ""
            }
            Button("Cancel", role: .cancel) { newLabel = "" }
        }
        .alert("Remove item?", isPresented: .init(
            get: { pendingRemove != nil },
            set: { if !$0 { pendingRemove = nil } }
        )) {
            Button("Remove", role: .destructive) {
                if let item = pendingRemove { context.delete(item) }
                pendingRemove = nil
            }
            Button("Cancel", role: .cancel) { pendingRemove = nil }
        } message: {
            Text(pendingRemove?.label ?? "")
        }
        .alert("Restore default list?", isPresented: $confirmRestore) {
            Button("Restore", role: .destructive) { restoreDefaults() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Replaces the list with the standard \(defaultChecklist.count) go-bag items in their original order. Items you added yourself will be removed.")
        }
        .overlay(alignment: .bottom) {
            if let feedback {
                Text(feedback.message)
                    .font(.subheadline)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(.thinMaterial, in: Capsule())
                    .padding(.bottom, 8)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .animation(.default, value: feedback)
        // task(id:) cancels the previous dismissal when a new toast arrives,
        // so rapid repeats each get their full display time.
        .task(id: feedback) {
            guard feedback != nil else { return }
            try? await Task.sleep(for: .seconds(2.5))
            feedback = nil
        }
    }

    private var header: some View {
        HStack {
            Text("\(done) of \(items.count) verified")
                .font(.subheadline)
                .foregroundStyle(
                    done == items.count && !items.isEmpty ? Theme.primary : Theme.onSurfaceVariant
                )
            Spacer()
            Button("Reset") { reset() }
                .foregroundStyle(Theme.primary)
        }
        .padding(.horizontal)
        .padding(.vertical, 8)
    }

    private func reset() {
        for item in items { item.checked = false }
        settings.lastGoBagResetAt = Date()
        Reminders.reschedule(context: context)
        showFeedback("All items unchecked — ready to verify")
    }

    private func restoreDefaults() {
        for item in items { context.delete(item) }
        seedDefaults()
        settings.lastGoBagResetAt = Date()
        Reminders.reschedule(context: context)
        showFeedback("Default go-bag list restored")
    }

    /// First launch only — an intentionally emptied list stays empty.
    private func seedIfEmpty() {
        guard items.isEmpty && !settings.goBagSeeded else { return }
        seedDefaults()
    }

    private func seedDefaults() {
        for (i, label) in defaultChecklist.enumerated() {
            context.insert(ChecklistItem(label: label, sortOrder: i))
        }
        settings.goBagSeeded = true
    }

    private func showFeedback(_ message: String) {
        feedback = Feedback(message: message)
    }
}
