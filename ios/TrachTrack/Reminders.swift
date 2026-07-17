import Foundation
import SwiftData
import UserNotifications

/// Single choke point for CareEvent mutations: every insert/update/delete/import
/// goes through this so notifications, the widget, and the watch app never
/// silently go stale. (The widget's own log intent can't call this — it runs in
/// the extension process, where WidgetRefresh and WCSession aren't available —
/// it reloads timelines directly; the watch catches up on the next app-side push.)
func careDataDidChange(context: ModelContext) {
    Reminders.reschedule(context: context)
    WidgetRefresh.request()
    WatchSync.shared.pushStatus()
}

/// Care reminders. Unlike Android's hourly WorkManager poll, iOS gets exact
/// local notifications: whenever a relevant event or setting changes we
/// (re)schedule one notification per care item at its computed due time.
/// Stable identifiers make rescheduling replace, not stack.
enum Reminders {
    private static let trachID = "trach_due"
    private static let tieID = "tie_due"
    private static let goBagID = "gobag_due"

    static func requestPermission(completion: @escaping (Bool) -> Void) {
        UNUserNotificationCenter.current()
            .requestAuthorization(options: [.alert, .sound]) { granted, _ in
                DispatchQueue.main.async { completion(granted) }
            }
    }

    /// Recompute all due times from the latest events + settings.
    static func reschedule(context: ModelContext) {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [trachID, tieID, goBagID])

        let settings = AppSettings.shared
        guard settings.remindersEnabled else { return }

        if let days = settings.trachChangeIntervalDays,
           let last = lastEvent(ofType: .trachChange, context: context) {
            schedule(
                id: trachID,
                title: "Trach change due",
                body: "Interval of \(days) days has passed.",
                at: last.addingTimeInterval(Double(days) * 86_400)
            )
        }
        if let hours = settings.tieChangeIntervalHours,
           let last = lastEvent(ofType: .tieChange, context: context) {
            schedule(
                id: tieID,
                title: "Tie change due",
                body: "Interval of \(hours)h has passed.",
                at: last.addingTimeInterval(Double(hours) * 3_600)
            )
        }
        if let days = settings.goBagCheckIntervalDays,
           let last = settings.lastGoBagResetAt {
            schedule(
                id: goBagID,
                title: "Go-bag check due",
                body: "It's been \(days) days since the last check.",
                at: last.addingTimeInterval(Double(days) * 86_400)
            )
        }
    }

    private static func lastEvent(ofType type: EventType, context: ModelContext) -> Date? {
        let raw = type.rawValue
        var descriptor = FetchDescriptor<CareEvent>(
            predicate: #Predicate { $0.type == raw && !$0.deleted },
            sortBy: [SortDescriptor(\.timestamp, order: .reverse)]
        )
        descriptor.fetchLimit = 1
        return try? context.fetch(descriptor).first?.timestamp
    }

    private static func schedule(id: String, title: String, body: String, at dueDate: Date) {
        // Already overdue → fire shortly; otherwise fire at the due time.
        let fireDate = max(dueDate, Date().addingTimeInterval(60))
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default

        let components = Calendar.current.dateComponents(
            [.year, .month, .day, .hour, .minute], from: fireDate
        )
        let trigger = UNCalendarNotificationTrigger(dateMatching: components, repeats: false)
        UNUserNotificationCenter.current().add(
            UNNotificationRequest(identifier: id, content: content, trigger: trigger)
        )
    }
}
