import Foundation
import Observation
import WatchConnectivity
import WidgetKit

/// Watch side of the phone<->watch bridge. Mirrors `TrachTrack/WatchSync.swift`
/// — keep dictionary keys in sync there. All data still lives in the phone's
/// SwiftData store; the watch only queues bare events (type, timestamp, and a
/// watch-generated syncId — the event's cross-device identity) and displays
/// the status snapshot the phone pushes back. An undo either cancels the
/// still-queued transfer or sends a `kind: delete` payload the phone
/// tombstones by syncId. Status is also mirrored into the app-group defaults
/// for the watch-face complication (widgets can't use WatchConnectivity).

private let watchAppGroup = "group.com.trachtrack.app"
struct WatchStatus {
    var lastSuction: Date?
    var suctionsToday: Int
    var lastTrach: Date?
    var lastTie: Date?
    var lastFeed: Date?
}

@Observable
final class WatchSession: NSObject, WCSessionDelegate {
    static let shared = WatchSession()

    private(set) var status: WatchStatus?

    func activate() {
        let session = WCSession.default
        session.delegate = self
        session.activate()
    }

    /// Queue a care event for the phone. `transferUserInfo` delivers in order
    /// and retries until the phone is reachable, so logging works offline.
    /// Returns the event's syncId so the caller can offer an undo.
    @discardableResult
    func log(typeName: String) -> String {
        let syncId = UUID().uuidString
        WCSession.default.transferUserInfo([
            "type": typeName,
            "timestamp": Date().timeIntervalSince1970,
            "syncId": syncId
        ])
        return syncId
    }

    /// Retract a just-logged event: cancel the transfer if it hasn't left the
    /// watch yet, otherwise queue a delete the phone applies as a tombstone.
    func undo(syncId: String) {
        let session = WCSession.default
        if let transfer = session.outstandingUserInfoTransfers.first(where: {
            $0.userInfo["syncId"] as? String == syncId
        }) {
            transfer.cancel()
        } else {
            session.transferUserInfo(["kind": "delete", "syncId": syncId])
        }
    }

    // MARK: - WCSessionDelegate

    func session(
        _ session: WCSession,
        activationDidCompleteWith activationState: WCSessionActivationState,
        error: Error?
    ) {
        // The last snapshot the phone pushed, delivered even while it's away.
        parse(session.receivedApplicationContext)
        // And ask for a fresh one in case that snapshot is stale.
        if session.isReachable {
            session.sendMessage(["request": "status"], replyHandler: nil, errorHandler: nil)
        }
    }

    func session(_ session: WCSession, didReceiveApplicationContext applicationContext: [String: Any]) {
        parse(applicationContext)
    }

    private func parse(_ dict: [String: Any]) {
        guard !dict.isEmpty else { return }
        func date(_ key: String) -> Date? {
            (dict[key] as? TimeInterval).flatMap { $0 > 0 ? Date(timeIntervalSince1970: $0) : nil }
        }
        let parsed = WatchStatus(
            lastSuction: date("lastSuction"),
            suctionsToday: dict["suctionsToday"] as? Int ?? 0,
            lastTrach: date("lastTrach"),
            lastTie: date("lastTie"),
            lastFeed: date("lastFeed")
        )
        DispatchQueue.main.async { self.status = parsed }

        // Mirror to the app group for the watch-face complication.
        if let defaults = UserDefaults(suiteName: watchAppGroup) {
            defaults.set(dict["lastSuction"] as? Double ?? 0, forKey: "lastSuction")
            defaults.set(parsed.suctionsToday, forKey: "suctionsToday")
        }
        WidgetCenter.shared.reloadAllTimelines()
    }
}
