import Foundation
import Observation
import WatchConnectivity

/// Watch side of the phone<->watch bridge. Mirrors `TrachTrack/WatchSync.swift`
/// — keep dictionary keys in sync there. All data still lives in the phone's
/// SwiftData store; the watch only queues bare events and displays the status
/// snapshot the phone pushes back.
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
    func log(typeName: String) {
        WCSession.default.transferUserInfo([
            "type": typeName,
            "timestamp": Date().timeIntervalSince1970
        ])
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
    }
}
