import Network
import SwiftUI

/// Device-to-device sync over local Wi-Fi. One side hosts (shows a PIN), the
/// other joins from the discovered list — or by typed ip:port on networks
/// where Bonjour doesn't cross. All traffic stays on the LAN (DeviceSync.swift).
struct SyncSheet: View {
    @Environment(\.dismiss) private var dismiss

    @State private var host: SyncHostSession?
    @State private var browser = HostBrowser()
    @State private var showPinPrompt = false
    @State private var pinText = ""
    @State private var pendingEndpoint: NWEndpoint?
    @State private var manualAddress = ""
    @State private var joining = false
    @State private var outcome: SyncOutcome?
    @State private var errorText: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("Merges the care log with another phone on the same Wi-Fi. Data moves directly between the two devices — never the internet.")
                        .font(.footnote)
                        .foregroundStyle(Theme.onSurfaceVariant)

                    hostSection
                    Divider()
                    joinSection
                }
                .padding()
            }
            .background(Theme.background)
            .navigationTitle("Sync devices")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .onAppear { browser.start() }
        .onDisappear {
            browser.stop()
            host?.stop()
        }
        .alert("Enter the PIN shown on the other device", isPresented: $showPinPrompt) {
            TextField("6-digit PIN", text: $pinText)
                .keyboardType(.numberPad)
            Button("Connect") { join() }
            Button("Cancel", role: .cancel) { pendingEndpoint = nil }
        }
    }

    // MARK: - Host side

    @ViewBuilder
    private var hostSection: some View {
        if let host {
            VStack(spacing: 4) {
                if let pin = host.pin {
                    Text("PIN")
                        .font(.caption)
                        .foregroundStyle(Theme.onSurfaceVariant)
                    Text(pin)
                        .font(.system(size: 34, weight: .bold))
                        .kerning(4)
                }
                if let address = host.address {
                    Text("or connect manually to \(address)")
                        .font(.footnote)
                        .foregroundStyle(Theme.onSurfaceVariant)
                }
                if let outcome = host.outcome {
                    Text("Sync complete — received \(outcome.received), sent \(outcome.sent).")
                        .font(.subheadline.weight(.semibold))
                } else {
                    Text(host.status)
                        .font(.footnote)
                }
                if let error = host.errorText {
                    Text(error)
                        .font(.footnote)
                        .foregroundStyle(Theme.error)
                }
                Button(host.outcome != nil ? "Close" : "Stop") {
                    host.stop()
                    self.host = nil
                }
                .font(.subheadline)
            }
            .frame(maxWidth: .infinity)
            .padding(12)
            .background(Theme.surfaceVariant)
            .clipShape(RoundedRectangle(cornerRadius: 12))
        } else {
            Button {
                let session = SyncHostSession()
                host = session
                session.start()
            } label: {
                Text("Make this device visible")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .tint(Theme.primary)
        }
    }

    // MARK: - Join side

    @ViewBuilder
    private var joinSection: some View {
        Text("Connect to the other device")
            .font(.footnote.weight(.medium))
            .foregroundStyle(Theme.onSurfaceVariant)

        if browser.hosts.isEmpty {
            Text("Searching… tap “Make this device visible” on the other phone.")
                .font(.footnote)
                .foregroundStyle(Theme.onSurfaceVariant)
        }
        ForEach(browser.hosts) { found in
            Button {
                pendingEndpoint = found.endpoint
                pinText = ""
                showPinPrompt = true
            } label: {
                Text(found.name).frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
            .tint(Theme.primary)
            .disabled(joining)
        }

        HStack(spacing: 8) {
            TextField("Address (192.168.1.23:8347)", text: $manualAddress)
                .textFieldStyle(.roundedBorder)
                .keyboardType(.numbersAndPunctuation)
                .autocorrectionDisabled()
            Button("Connect") {
                if let endpoint = parseManualAddress() {
                    pendingEndpoint = endpoint
                    pinText = ""
                    showPinPrompt = true
                }
            }
            .disabled(joining || parseManualAddress() == nil)
        }

        if joining {
            HStack(spacing: 8) {
                ProgressView()
                Text("Syncing…").font(.subheadline)
            }
        }
        if let outcome {
            Text("Sync complete — received \(outcome.received), sent \(outcome.sent).")
                .font(.subheadline.weight(.semibold))
        }
        if let errorText {
            Text(errorText)
                .font(.footnote)
                .foregroundStyle(Theme.error)
        }
    }

    private func parseManualAddress() -> NWEndpoint? {
        let parts = manualAddress.split(separator: ":")
        guard parts.count == 2,
              let portNumber = UInt16(parts[1]),
              let port = NWEndpoint.Port(rawValue: portNumber)
        else { return nil }
        return .hostPort(host: NWEndpoint.Host(String(parts[0])), port: port)
    }

    private func join() {
        guard let endpoint = pendingEndpoint, pinText.count == 6 else { return }
        pendingEndpoint = nil
        joining = true
        outcome = nil
        errorText = nil
        let pin = pinText
        Task {
            do {
                outcome = try await joinAndSync(endpoint: endpoint, pin: pin)
            } catch {
                errorText = error.localizedDescription
            }
            joining = false
        }
    }
}
