import Foundation
import SwiftData
import WatchConnectivity

/// Phone side of the phone<->watch bridge (mirrors android WearSync.kt +
/// WearListenerService.kt). The contract is shared with
/// `TrachTrackWatch/WatchSession.swift` — keep dictionary keys in sync there,
/// and event-type names matching `EventType` raw values in Models.swift.
///
/// WatchConnectivity is Bluetooth-local between paired devices; no internet.
/// The watch queues events via `transferUserInfo` (delivered in order, retried
/// until the phone is reachable); the phone answers with an
/// `applicationContext` status snapshot, which persists and reaches the watch
/// even when its app isn't running.
final class WatchSync: NSObject, WCSessionDelegate {
    static let shared = WatchSync()

    func activate() {
        guard WCSession.isSupported() else { return }
        let session = WCSession.default
        session.delegate = self
        session.activate()
    }

    /// Push current care status to the paired watch. Best effort: a no-op
    /// when no watch is paired or the watch app isn't installed.
    func pushStatus() {
        let session = WCSession.default
        guard WCSession.isSupported(),
              session.activationState == .activated,
              session.isPaired,
              session.isWatchAppInstalled else { return }

        let context = ModelContext(sharedModelContainer)
        let startOfDay = Calendar.current.startOfDay(for: Date())
        let suctionRaw = EventType.suction.rawValue
        let countDescriptor = FetchDescriptor<CareEvent>(
            predicate: #Predicate { $0.type == suctionRaw && $0.timestamp >= startOfDay }
        )
        let status: [String: Any] = [
            "lastSuction": lastEvent(.suction, context: context)?.timeIntervalSince1970 ?? 0,
            "suctionsToday": (try? context.fetchCount(countDescriptor)) ?? 0,
            "lastTrach": lastEvent(.trachChange, context: context)?.timeIntervalSince1970 ?? 0,
            "lastTie": lastEvent(.tieChange, context: context)?.timeIntervalSince1970 ?? 0,
            "lastFeed": lastEvent(.feeding, context: context)?.timeIntervalSince1970 ?? 0
        ]
        try? session.updateApplicationContext(status)
    }

    private func lastEvent(_ type: EventType, context: ModelContext) -> Date? {
        let raw = type.rawValue
        var descriptor = FetchDescriptor<CareEvent>(
            predicate: #Predicate { $0.type == raw },
            sortBy: [SortDescriptor(\.timestamp, order: .reverse)]
        )
        descriptor.fetchLimit = 1
        return try? context.fetch(descriptor).first?.timestamp
    }

    // MARK: - WCSessionDelegate

    func session(
        _ session: WCSession,
        activationDidCompleteWith activationState: WCSessionActivationState,
        error: Error?
    ) {
        if activationState == .activated { pushStatus() }
    }

    /// A care event queued on the watch. Runs on a background queue; a fresh
    /// ModelContext is safe to create and use on the calling thread.
    func session(_ session: WCSession, didReceiveUserInfo userInfo: [String: Any] = [:]) {
        guard let raw = userInfo["type"] as? String,
              let type = EventType(rawValue: raw) else { return }
        let timestamp = (userInfo["timestamp"] as? TimeInterval)
            .map { Date(timeIntervalSince1970: $0) } ?? Date()

        let context = ModelContext(sharedModelContainer)
        context.insert(CareEvent(type: type, timestamp: timestamp))
        try? context.save()
        careDataDidChange(context: context)
    }

    /// The watch asking for a fresh status push right after it launches.
    func session(_ session: WCSession, didReceiveMessage message: [String: Any]) {
        if message["request"] as? String == "status" { pushStatus() }
    }

    func sessionDidBecomeInactive(_ session: WCSession) {}

    func sessionDidDeactivate(_ session: WCSession) {
        // Re-activate so a newly paired watch keeps working.
        session.activate()
    }
}
