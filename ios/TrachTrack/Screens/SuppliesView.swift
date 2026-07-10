import SwiftUI
import SwiftData

struct SuppliesView: View {
    @Environment(\.modelContext) private var context
    @Query(sort: \SupplyItem.name) private var supplies: [SupplyItem]

    @State private var showAdd = false
    @State private var editing: SupplyItem?

    private var lowCount: Int { supplies.filter(\.isLow).count }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if lowCount > 0 {
                        Text("\(lowCount) item\(lowCount > 1 ? "s" : "") at or below reorder level")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Theme.onErrorContainer)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(12)
                            .background(Theme.errorContainer)
                            .clipShape(RoundedRectangle(cornerRadius: 12))
                    }
                    if supplies.isEmpty {
                        Text("No supplies tracked yet. Tap + to add suction catheters, HMEs, trach ties, saline, and anything else you reorder.")
                            .font(.subheadline)
                            .foregroundStyle(Theme.onSurfaceVariant)
                    }
                    ForEach(supplies) { item in
                        SupplyRow(item: item, onEdit: { editing = item })
                    }
                }
                .padding()
            }
            .background(Theme.background)
            .navigationTitle("Supplies")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { showAdd = true } label: {
                        Image(systemName: "plus")
                    }
                }
            }
        }
        .sheet(isPresented: $showAdd) {
            SupplyEditor(title: "Add supply", item: nil)
        }
        .sheet(item: $editing) { item in
            SupplyEditor(title: "Edit supply", item: item)
        }
    }
}

private struct SupplyRow: View {
    @Bindable var item: SupplyItem
    let onEdit: () -> Void

    var body: some View {
        HStack(spacing: 8) {
            VStack(alignment: .leading, spacing: 2) {
                Text(item.name).font(.subheadline.weight(.semibold))
                Text(item.isLow ? "Low — reorder at \(item.lowThreshold)" : "Reorder at \(item.lowThreshold)")
                    .font(.caption)
                    .foregroundStyle(item.isLow ? Theme.error : Theme.onSurfaceVariant)
                if let notes = item.notes {
                    Text(notes).font(.caption).foregroundStyle(Theme.onSurfaceVariant)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            Button {
                item.quantity = max(0, item.quantity - 1)
            } label: {
                Image(systemName: "minus.circle").imageScale(.large)
            }
            .buttonStyle(.plain)
            .foregroundStyle(Theme.primary)

            Text("\(item.quantity)")
                .font(.headline)
                .foregroundStyle(item.isLow ? Theme.error : .primary)
                .frame(minWidth: 32)

            Button {
                item.quantity += 1
            } label: {
                Image(systemName: "plus.circle").imageScale(.large)
            }
            .buttonStyle(.plain)
            .foregroundStyle(Theme.primary)

            Button("Edit", action: onEdit)
                .font(.subheadline)
                .foregroundStyle(Theme.primary)
        }
        .padding(12)
        .background(Theme.surfaceVariant)
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }
}

private struct SupplyEditor: View {
    let title: String
    let item: SupplyItem?

    @Environment(\.dismiss) private var dismiss
    @Environment(\.modelContext) private var context

    @State private var name: String
    @State private var quantity: String
    @State private var threshold: String
    @State private var notes: String
    @State private var confirmDelete = false

    init(title: String, item: SupplyItem?) {
        self.title = title
        self.item = item
        _name = State(initialValue: item?.name ?? "")
        _quantity = State(initialValue: item?.quantity.description ?? "")
        _threshold = State(initialValue: item?.lowThreshold.description ?? "5")
        _notes = State(initialValue: item?.notes ?? "")
    }

    var body: some View {
        NavigationStack {
            Form {
                TextField("Name", text: $name)
                HStack {
                    TextField("Quantity", text: $quantity)
                        .keyboardType(.numberPad)
                    TextField("Reorder at", text: $threshold)
                        .keyboardType(.numberPad)
                }
                TextField("Notes (size, supplier, etc.)", text: $notes)
                if item != nil {
                    Button("Delete", role: .destructive) { confirmDelete = true }
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") { save() }
                        .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
            .confirmationDialog("Delete this supply?", isPresented: $confirmDelete) {
                Button("Delete", role: .destructive) {
                    if let item { context.delete(item) }
                    dismiss()
                }
            }
        }
        .presentationDetents([.medium])
    }

    private func save() {
        let trimmed = name.trimmingCharacters(in: .whitespaces)
        if let item {
            item.name = trimmed
            item.quantity = Int(quantity) ?? 0
            item.lowThreshold = Int(threshold) ?? 0
            item.notes = notes.isEmpty ? nil : notes
        } else {
            context.insert(SupplyItem(
                name: trimmed,
                quantity: Int(quantity) ?? 0,
                lowThreshold: Int(threshold) ?? 0,
                notes: notes.isEmpty ? nil : notes
            ))
        }
        dismiss()
    }
}
