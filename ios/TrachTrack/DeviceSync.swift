import CryptoKit
import Foundation
import Network
import Observation
import SwiftData
import UIKit

/// Two-device sync over the local network only — no internet, no cloud, no
/// accounts. Mirrors android/.../sync/DeviceSync.kt; the wire format is a
/// cross-platform contract like the CSV — change both or neither.
///
/// Discovery: Bonjour "_trachtrack._tcp" (plus a manual ip:port fallback).
/// Session:   ephemeral ECDH P-256 -> HKDF-SHA256 -> AES-256-GCM frames; a
///            6-digit PIN shown on the host is confirmed by HMAC before any
///            care data flows.
/// Frames:    [4-byte big-endian length][payload]; the two public-key frames
///            are plaintext (65-byte X9.63 uncompressed points), everything
///            after is AES-GCM combined format (nonce || ciphertext || tag)
///            sealing UTF-8 JSON.
/// Messages:  joiner -> {"kind":"confirm","mac":hex}      host -> same back
///            joiner -> {"kind":"events","events":[...]}
///            host   -> {"kind":"events","events":[...all, merged],"applied":n}
///            joiner -> {"kind":"done","applied":n}
/// Merge:     by syncId; last-write-wins on modifiedAt, tombstone wins ties.

let syncServiceType = "_trachtrack._tcp"
private let hkdfSalt = Data("TrachTrackSync1".utf8)

enum SyncError: LocalizedError {
    case pinMismatch
    case badMessage
    case connectionClosed

    var errorDescription: String? {
        switch self {
        case .pinMismatch: "PIN did not match"
        case .badMessage: "Unexpected message from the other device"
        case .connectionClosed: "Connection closed"
        }
    }
}

struct SyncOutcome {
    let sent: Int
    let received: Int
}

// MARK: - Wire format (cross-platform contract)

private struct WireEvent: Codable {
    var syncId: String
    var type: String
    var timestamp: Int64   // epoch ms
    var modifiedAt: Int64  // epoch ms
    var deleted: Bool
    var secretionColor: String?
    var secretionConsistency: String?
    var secretionAmount: String?
    var feedAmountMl: Int?
    var feedMethod: String?
    var o2Sat: Int?
    var heartRate: Int?
    var medName: String?
    var medDose: String?
    var note: String?

    init(_ e: CareEvent) {
        syncId = e.syncId
        type = e.type
        timestamp = Int64((e.timestamp.timeIntervalSince1970 * 1000).rounded())
        modifiedAt = Int64((e.modifiedAt.timeIntervalSince1970 * 1000).rounded())
        deleted = e.deleted
        secretionColor = e.secretionColor
        secretionConsistency = e.secretionConsistency
        secretionAmount = e.secretionAmount
        feedAmountMl = e.feedAmountMl
        feedMethod = e.feedMethod
        o2Sat = e.o2Sat
        heartRate = e.heartRate
        medName = e.medName
        medDose = e.medDose
        note = e.note
    }

    func toCareEvent() -> CareEvent? {
        guard let eventType = EventType(rawValue: type), !syncId.isEmpty else { return nil }
        return CareEvent(
            type: eventType,
            timestamp: Date(timeIntervalSince1970: Double(timestamp) / 1000),
            secretionColor: secretionColor,
            secretionConsistency: secretionConsistency,
            secretionAmount: secretionAmount,
            feedAmountMl: feedAmountMl,
            feedMethod: feedMethod,
            o2Sat: o2Sat,
            heartRate: heartRate,
            medName: medName,
            medDose: medDose,
            note: note,
            syncId: syncId,
            modifiedAt: Date(timeIntervalSince1970: Double(modifiedAt) / 1000),
            deleted: deleted
        )
    }

    /// Overwrites a local row with this (newer) remote version, keeping identity.
    func apply(to local: CareEvent) {
        local.timestamp = Date(timeIntervalSince1970: Double(timestamp) / 1000)
        local.modifiedAt = Date(timeIntervalSince1970: Double(modifiedAt) / 1000)
        local.deleted = deleted
        local.type = type
        local.secretionColor = secretionColor
        local.secretionConsistency = secretionConsistency
        local.secretionAmount = secretionAmount
        local.feedAmountMl = feedAmountMl
        local.feedMethod = feedMethod
        local.o2Sat = o2Sat
        local.heartRate = heartRate
        local.medName = medName
        local.medDose = medDose
        local.note = note
    }
}

private struct WireMessage: Codable {
    var kind: String
    var mac: String?
    var applied: Int?
    var events: [WireEvent]?
}

// MARK: - Merge

/// Applies remote events by syncId (LWW on modifiedAt, tombstone wins ties).
/// Returns the number of changes applied.
private func mergeRemoteEvents(_ remote: [WireEvent], context: ModelContext) -> Int {
    var applied = 0
    for wire in remote {
        let sid = wire.syncId
        var descriptor = FetchDescriptor<CareEvent>(predicate: #Predicate { $0.syncId == sid })
        descriptor.fetchLimit = 1
        let local = (try? context.fetch(descriptor))?.first
        if let local {
            let remoteModified = Date(timeIntervalSince1970: Double(wire.modifiedAt) / 1000)
            if remoteModified > local.modifiedAt ||
                (remoteModified == local.modifiedAt && wire.deleted && !local.deleted) {
                wire.apply(to: local)
                applied += 1
            }
        } else if let event = wire.toCareEvent() {
            context.insert(event)
            applied += 1
        }
    }
    try? context.save()
    return applied
}

// MARK: - Crypto

private struct SyncCrypto {
    private let aesKey: SymmetricKey
    private let confirmKey: SymmetricKey

    init(clientPub: Data, hostPub: Data, privateKey: P256.KeyAgreement.PrivateKey, peerPub: Data) throws {
        let peer = try P256.KeyAgreement.PublicKey(x963Representation: peerPub)
        let shared = try privateKey.sharedSecretFromKeyAgreement(with: peer)
        let okm = shared.hkdfDerivedSymmetricKey(
            using: SHA256.self,
            salt: hkdfSalt,
            sharedInfo: clientPub + hostPub,
            outputByteCount: 64
        )
        let okmData = okm.withUnsafeBytes { Data($0) }
        aesKey = SymmetricKey(data: okmData.prefix(32))
        confirmKey = SymmetricKey(data: okmData.suffix(32))
    }

    func seal(_ plaintext: Data) throws -> Data {
        guard let combined = try AES.GCM.seal(plaintext, using: aesKey).combined else {
            throw SyncError.badMessage
        }
        return combined
    }

    func open(_ sealed: Data) throws -> Data {
        try AES.GCM.open(AES.GCM.SealedBox(combined: sealed), using: aesKey)
    }

    func confirmMac(_ label: String, pin: String) -> String {
        let mac = HMAC<SHA256>.authenticationCode(
            for: Data("\(label):\(pin)".utf8), using: confirmKey
        )
        return mac.map { String(format: "%02x", $0) }.joined()
    }
}

// MARK: - Framing over NWConnection

private func awaitReady(_ connection: NWConnection) async throws {
    try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
        connection.stateUpdateHandler = { state in
            switch state {
            case .ready:
                connection.stateUpdateHandler = nil
                cont.resume()
            case .failed(let error):
                connection.stateUpdateHandler = nil
                cont.resume(throwing: error)
            case .cancelled:
                connection.stateUpdateHandler = nil
                cont.resume(throwing: SyncError.connectionClosed)
            default:
                break
            }
        }
        connection.start(queue: .global(qos: .userInitiated))
    }
}

private func sendFrame(_ connection: NWConnection, _ payload: Data) async throws {
    var length = UInt32(payload.count).bigEndian
    var frame = Data(bytes: &length, count: 4)
    frame.append(payload)
    try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
        connection.send(content: frame, completion: .contentProcessed { error in
            if let error { cont.resume(throwing: error) } else { cont.resume() }
        })
    }
}

private func receiveExact(_ connection: NWConnection, count: Int) async throws -> Data {
    try await withCheckedThrowingContinuation { cont in
        connection.receive(minimumIncompleteLength: count, maximumLength: count) { data, _, _, error in
            if let data, data.count == count {
                cont.resume(returning: data)
            } else {
                cont.resume(throwing: error ?? SyncError.connectionClosed)
            }
        }
    }
}

private func receiveFrame(_ connection: NWConnection) async throws -> Data {
    let header = try await receiveExact(connection, count: 4)
    let length = Int(UInt32(bigEndian: header.withUnsafeBytes { $0.load(as: UInt32.self) }))
    guard (1...16_000_000).contains(length) else { throw SyncError.badMessage }
    return try await receiveExact(connection, count: length)
}

private struct SessionIo {
    let connection: NWConnection
    let crypto: SyncCrypto

    func send(_ message: WireMessage) async throws {
        try await sendFrame(connection, crypto.seal(JSONEncoder().encode(message)))
    }

    func receive() async throws -> WireMessage {
        try JSONDecoder().decode(WireMessage.self, from: crypto.open(await receiveFrame(connection)))
    }
}

// MARK: - Host session

@MainActor
@Observable
final class SyncHostSession {
    private(set) var status = "Starting…"
    private(set) var pin: String?
    private(set) var address: String?
    private(set) var outcome: SyncOutcome?
    private(set) var errorText: String?

    private var listener: NWListener?

    func start() {
        let sessionPin = String(format: "%06d", Int.random(in: 0..<1_000_000))
        pin = sessionPin
        do {
            let listener = try NWListener(using: .tcp)
            listener.service = NWListener.Service(
                name: "TrachTrack on \(UIDevice.current.name)", type: syncServiceType
            )
            self.listener = listener
            listener.newConnectionHandler = { [weak self] connection in
                Task { @MainActor [weak self] in
                    await self?.handle(connection, pin: sessionPin)
                }
            }
            listener.stateUpdateHandler = { [weak self] state in
                Task { @MainActor [weak self] in
                    guard let self else { return }
                    switch state {
                    case .ready:
                        if let port = self.listener?.port?.rawValue {
                            self.address = localIPAddress().map { "\($0):\(port)" }
                        }
                        self.status = "Waiting for the other device…"
                    case .failed(let error):
                        self.status = "Failed"
                        self.errorText = error.localizedDescription
                    default:
                        break
                    }
                }
            }
            listener.start(queue: .global(qos: .userInitiated))
        } catch {
            status = "Failed"
            errorText = error.localizedDescription
        }
    }

    func stop() {
        listener?.cancel()
        listener = nil
    }

    private func handle(_ connection: NWConnection, pin sessionPin: String) async {
        guard outcome == nil else {
            connection.cancel()
            return
        }
        status = "Connected — confirming PIN…"
        do {
            try await awaitReady(connection)

            let privateKey = P256.KeyAgreement.PrivateKey()
            let hostPub = privateKey.publicKey.x963Representation
            let clientPub = try await receiveFrame(connection)
            try await sendFrame(connection, hostPub)
            let io = SessionIo(
                connection: connection,
                crypto: try SyncCrypto(
                    clientPub: clientPub, hostPub: hostPub,
                    privateKey: privateKey, peerPub: clientPub
                )
            )

            let confirm = try await io.receive()
            guard confirm.kind == "confirm",
                  confirm.mac == io.crypto.confirmMac("joiner", pin: sessionPin)
            else { throw SyncError.pinMismatch }
            try await io.send(WireMessage(kind: "confirm", mac: io.crypto.confirmMac("host", pin: sessionPin)))

            let request = try await io.receive()
            guard request.kind == "events", let remote = request.events else {
                throw SyncError.badMessage
            }
            let context = ModelContext(sharedModelContainer)
            let applied = mergeRemoteEvents(remote, context: context)

            let all = (try? context.fetch(FetchDescriptor<CareEvent>())) ?? []
            try await io.send(WireMessage(kind: "events", applied: applied, events: all.map(WireEvent.init)))

            let done = try await io.receive()
            guard done.kind == "done" else { throw SyncError.badMessage }

            if applied > 0 { careDataDidChange(context: context) }
            outcome = SyncOutcome(sent: done.applied ?? 0, received: applied)
            status = "Done"
            errorText = nil
            stop()
        } catch {
            // Wrong PIN or a dropped joiner: keep hosting for a retry.
            status = "Waiting for the other device…"
            errorText = error.localizedDescription
        }
        connection.cancel()
    }
}

// MARK: - Joiner

@MainActor
func joinAndSync(endpoint: NWEndpoint, pin: String) async throws -> SyncOutcome {
    let connection = NWConnection(to: endpoint, using: .tcp)
    defer { connection.cancel() }
    try await awaitReady(connection)

    let privateKey = P256.KeyAgreement.PrivateKey()
    let clientPub = privateKey.publicKey.x963Representation
    try await sendFrame(connection, clientPub)
    let hostPub = try await receiveFrame(connection)
    let io = SessionIo(
        connection: connection,
        crypto: try SyncCrypto(
            clientPub: clientPub, hostPub: hostPub,
            privateKey: privateKey, peerPub: hostPub
        )
    )

    try await io.send(WireMessage(kind: "confirm", mac: io.crypto.confirmMac("joiner", pin: pin)))
    let confirm = try await io.receive()
    guard confirm.kind == "confirm",
          confirm.mac == io.crypto.confirmMac("host", pin: pin)
    else { throw SyncError.pinMismatch }

    let context = ModelContext(sharedModelContainer)
    let mine = (try? context.fetch(FetchDescriptor<CareEvent>())) ?? []
    try await io.send(WireMessage(kind: "events", events: mine.map(WireEvent.init)))

    let reply = try await io.receive()
    guard reply.kind == "events", let remote = reply.events else { throw SyncError.badMessage }
    let applied = mergeRemoteEvents(remote, context: context)
    try await io.send(WireMessage(kind: "done", applied: applied))

    if applied > 0 { careDataDidChange(context: context) }
    return SyncOutcome(sent: reply.applied ?? 0, received: applied)
}

// MARK: - Discovery

struct DiscoveredHost: Identifiable {
    let name: String
    let endpoint: NWEndpoint
    var id: String { name }
}

@MainActor
@Observable
final class HostBrowser {
    private(set) var hosts: [DiscoveredHost] = []
    private var browser: NWBrowser?

    func start() {
        let browser = NWBrowser(
            for: .bonjour(type: syncServiceType, domain: nil), using: .tcp
        )
        self.browser = browser
        browser.browseResultsChangedHandler = { [weak self] results, _ in
            let found = results.compactMap { result -> DiscoveredHost? in
                guard case let .service(name, _, _, _) = result.endpoint,
                      name != "TrachTrack on \(UIDevice.current.name)"
                else { return nil }
                return DiscoveredHost(name: name, endpoint: result.endpoint)
            }
            Task { @MainActor [weak self] in self?.hosts = found }
        }
        browser.start(queue: .global(qos: .utility))
    }

    func stop() {
        browser?.cancel()
        browser = nil
    }
}

/// Best-guess LAN IPv4, for the manual-connect fallback shown on the host screen.
func localIPAddress() -> String? {
    var addresses: UnsafeMutablePointer<ifaddrs>?
    guard getifaddrs(&addresses) == 0, let first = addresses else { return nil }
    defer { freeifaddrs(addresses) }

    var result: String?
    for pointer in sequence(first: first, next: { $0.pointee.ifa_next }) {
        let interface = pointer.pointee
        guard interface.ifa_addr.pointee.sa_family == UInt8(AF_INET),
              (Int32(interface.ifa_flags) & IFF_LOOPBACK) == 0,
              (Int32(interface.ifa_flags) & IFF_UP) != 0
        else { continue }
        var host = [CChar](repeating: 0, count: Int(NI_MAXHOST))
        if getnameinfo(interface.ifa_addr, socklen_t(interface.ifa_addr.pointee.sa_len),
                       &host, socklen_t(host.count), nil, 0, NI_NUMERICHOST) == 0 {
            let name = String(cString: host)
            // Prefer Wi-Fi-looking private ranges; take the first private address.
            if name.hasPrefix("192.168.") || name.hasPrefix("10.") || name.hasPrefix("172.") {
                result = name
                break
            }
        }
    }
    return result
}
