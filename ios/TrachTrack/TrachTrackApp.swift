import SwiftUI
import SwiftData

@main
struct TrachTrackApp: App {
    init() {
        // Watch bridge: receives watch-logged events, pushes status back.
        WatchSync.shared.activate()
        // Assign sync ids to rows that predate the sync schema.
        backfillSyncFields()
    }

    var body: some Scene {
        WindowGroup {
            RootView()
        }
        .modelContainer(sharedModelContainer)
    }
}

struct RootView: View {
    var body: some View {
        TabView {
            HomeView()
                .tabItem { Label("Today", systemImage: "house.fill") }
            HistoryView()
                .tabItem { Label("History", systemImage: "list.bullet.rectangle") }
            TrendsView()
                .tabItem { Label("Trends", systemImage: "chart.bar.fill") }
            SuppliesView()
                .tabItem { Label("Supplies", systemImage: "shippingbox.fill") }
            ChecklistView()
                .tabItem { Label("Go-bag", systemImage: "checklist") }
        }
        .tint(Theme.primary)
    }
}
