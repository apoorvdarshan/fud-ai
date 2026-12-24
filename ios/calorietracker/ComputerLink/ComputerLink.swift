import CryptoKit
import Foundation
import Network
import Observation
import UIKit

/// Settings → Connect to Computer: lets the AI on a computer the person approved use the app over
/// the local network or the person's Tailscale network, while Fud AI is on screen. Off until it is
/// turned on, and nothing listens
/// while it is off. shared/computer-link/README.md describes the messages.
@MainActor
@Observable
final class ComputerLink {
    static let shared = ComputerLink()

    enum Status: Equatable {
        case off
        case starting
        /// Listening on this port.
        case ready(UInt16)
        /// iOS is blocking the local network for Fud AI.
        case notAllowed
        case failed
    }

    static let serviceType = "_fudai._tcp"
    static let preferredPort: NWEndpoint.Port = 47820
    private static let maximumConnections = 8
    private static let keptCalls = 300
    private static let handshakeTime: Duration = .seconds(10)

    private(set) var status = Status.off
    private(set) var computers = ComputerLinkStore.load()
    /// How many computers are connected right now.
    private(set) var connectedIDs: Set<String> = []
    /// The settings pages on screen. A new one can appear before the old one is gone.
    @ObservationIgnored private var openPages: Set<UUID> = []
    /// A new computer can ask only while the settings page is open.
    private var isPageOpen: Bool { !openPages.isEmpty }

    @ObservationIgnored var makeActions: (() -> ComputerLinkActions)?
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private let prompt: any ComputerLinkPrompting
    @ObservationIgnored private var actions: ComputerLinkActions?
    @ObservationIgnored private var listener: NWListener?
    @ObservationIgnored private var wires: [ObjectIdentifier: (wire: ComputerLinkWire, computerID: String?)] = [:]
    @ObservationIgnored private var isOnScreen = false
    @ObservationIgnored private var isPairing = false
    /// Calls run one at a time, in the order they came.
    @ObservationIgnored private var lastCall: Task<[String: Any], Never>?

    init(defaults: UserDefaults = .standard, prompt: (any ComputerLinkPrompting)? = nil) {
        self.defaults = defaults
        self.prompt = prompt ?? ComputerLinkPrompt()
    }

    var isEnabled: Bool { defaults.bool(forKey: ComputerLinkStore.enabledKey) }
    var asksFirst: Bool { defaults.object(forKey: ComputerLinkStore.asksFirstKey) as? Bool ?? true }

    /// Computers in the person's Tailscale network can connect too.
    var usesTailscale: Bool { defaults.bool(forKey: ComputerLinkStore.tailscaleKey) }

    /// A computer keeps what it logs while the phone is away, and sends it later.
    var savesForLater: Bool { defaults.bool(forKey: ComputerLinkStore.laterKey) }

    func setEnabled(_ enabled: Bool) {
        defaults.set(enabled, forKey: ComputerLinkStore.enabledKey)
        keepAwake()
        update()
    }

    func setUsesTailscale(_ uses: Bool) {
        defaults.set(uses, forKey: ComputerLinkStore.tailscaleKey)
        // The listener is made for one or the other.
        stop()
        update()
    }

    func setSavesForLater(_ saves: Bool) {
        defaults.set(saves, forKey: ComputerLinkStore.laterKey)
        // Connected computers come straight back, and `hello` tells them.
        for entry in wires.values where entry.computerID != nil { entry.wire.close() }
    }

    func setPage(_ id: UUID, isOpen: Bool) {
        if isOpen { openPages.insert(id) } else { openPages.remove(id) }
        keepAwake()
    }

    private func keepAwake() {
        UIApplication.shared.isIdleTimerDisabled = isPageOpen && isEnabled
    }

    /// iOS stops the app's connections in the background, so nothing listens there.
    func setOnScreen(_ onScreen: Bool) {
        isOnScreen = onScreen
        update()
    }

    func remove(_ computer: LinkedComputer) {
        computers.removeAll { $0.id == computer.id }
        ComputerLinkStore.save(computers)
        for entry in wires.values where entry.computerID == computer.id { entry.wire.close() }
    }

    /// Delete All Data.
    func reset() {
        computers = []
        ComputerLinkStore.save([])
        for key in [ComputerLinkStore.asksFirstKey, ComputerLinkStore.tailscaleKey, ComputerLinkStore.laterKey, ComputerLinkStore.savedCallsKey] {
            defaults.removeObject(forKey: key)
        }
        setEnabled(false)
    }

    // MARK: - Listening

    private func update() {
        let shouldListen = isEnabled && isOnScreen
        if shouldListen, listener == nil { listen(on: Self.preferredPort) }
        if !shouldListen { stop() }
    }

    private func stop() {
        listener?.cancel()
        listener = nil
        for entry in wires.values { entry.wire.close() }
        prompt.dismiss()
        actions = nil
        status = .off
    }

    private func listen(on port: NWEndpoint.Port, isAnnounced: Bool = true) {
        status = .starting
        let parameters = NWParameters.tcp
        parameters.allowLocalEndpointReuse = true
        // Tailscale also runs over mobile data. `serve` then turns away the mobile network itself.
        if !usesTailscale { parameters.prohibitedInterfaceTypes = [.cellular] }
        guard let listener = try? NWListener(using: parameters, on: port) else {
            status = .failed
            return
        }
        if isAnnounced { listener.service = NWListener.Service(name: "Fud AI on \(Self.phoneName)", type: Self.serviceType) }
        listener.stateUpdateHandler = { [weak self, weak listener] state in
            MainActor.assumeIsolated {
                guard let self, let listener, listener === self.listener else { return }
                switch state {
                case .ready:
                    self.status = .ready(listener.port?.rawValue ?? port.rawValue)
                case .waiting(let error), .failed(let error):
                    if case .posix(.EADDRINUSE) = error, port != .any {
                        listener.cancel()
                        self.listener = nil
                        self.listen(on: .any, isAnnounced: isAnnounced)
                    } else if case .dns = error, isAnnounced, self.usesTailscale {
                        // Tailscale doesn't need the local network permission.
                        listener.cancel()
                        self.listener = nil
                        self.listen(on: port, isAnnounced: false)
                    } else if case .dns = error {
                        self.status = .notAllowed
                    } else {
                        self.status = .failed
                    }
                default: break
                }
            }
        }
        listener.newConnectionHandler = { [weak self] connection in
            MainActor.assumeIsolated { self?.accept(connection) }
        }
        self.listener = listener
        listener.start(queue: .main)
    }

    private func accept(_ connection: NWConnection) {
        guard wires.count < Self.maximumConnections, usesTailscale || !Self.isFromTailscale(connection) else {
            connection.cancel()
            return
        }
        let wire = ComputerLinkWire(connection)
        let key = ObjectIdentifier(wire)
        wires[key] = (wire, nil)
        wire.onClose = { [weak self] in
            self?.wires.removeValue(forKey: key)
            self?.refreshConnected()
        }
        wire.start()
        Task {
            do {
                try await serve(wire, key: key)
                wire.finish()
            } catch {
                wire.close()
            }
        }
    }

    private static func isFromTailscale(_ connection: NWConnection) -> Bool {
        guard case .hostPort(let host, _) = connection.endpoint else { return false }
        return ComputerLinkAddress.isTailscale(host)
    }

    private func refreshConnected() {
        connectedIDs = Set(wires.values.compactMap(\.computerID))
    }

    // MARK: - Messages

    private func serve(_ wire: ComputerLinkWire, key: ObjectIdentifier) async throws {
        let tooSlow = Task {
            try await Task.sleep(for: Self.handshakeTime)
            wire.close()
        }
        defer { tooSlow.cancel() }
        let first = try await wire.receive()
        if usesTailscale {
            guard let host = wire.localHost, !ComputerLinkAddress.isCellular(host) else { return wire.close() }
        }
        guard first["v"] as? Int == ComputerLinkCrypto.version else {
            return try wire.send(["error": "version"])
        }
        switch first["mode"] as? String {
        case "pair":
            try await pair(wire, key: key, first, handshake: tooSlow)
        case "session":
            guard let computer = computers.first(where: { $0.id == first["id"] as? String }) else {
                return try wire.send(["error": "unknown_computer"])
            }
            let privateKey = P256.KeyAgreement.PrivateKey()
            let shared = try ComputerLinkCrypto.sharedSecret(privateKey, with: try Self.bytes(first["key"], 65))
            try wire.send([
                "v": ComputerLinkCrypto.version,
                "key": privateKey.publicKey.x963Representation.base64EncodedString(),
                "nonce": ComputerLinkCrypto.randomBytes().base64EncodedString(),
            ])
            wire.secure(ComputerLinkCrypto.keys(input: shared + computer.secret, plainMessages: wire.plainMessages, info: "fudai session"))
            // Only the computer that knows the secret can send a message that opens.
            var request = try await wire.receive()
            tooSlow.cancel()
            wires[key]?.computerID = computer.id
            refreshConnected()
            markUsed(computer.id)
            while true {
                try wire.send(["id": request["id"] ?? NSNull(), "result": await answer(request, from: computer)])
                request = try await wire.receive()
            }
        default:
            try wire.send(["error": "version"])
        }
    }

    private func pair(_ wire: ComputerLinkWire, key: ObjectIdentifier, _ first: [String: Any], handshake: Task<Void, any Error>) async throws {
        guard isPageOpen else { return try wire.send(["error": "not_pairing"]) }
        guard !isPairing else { return try wire.send(["error": "busy"]) }
        isPairing = true
        defer { isPairing = false }

        let computerKey = try Self.bytes(first["key"], 65)
        let name = Self.cleanName(first["name"] as? String)
        let privateKey = P256.KeyAgreement.PrivateKey()
        let phoneKey = privateKey.publicKey.x963Representation
        let shared = try ComputerLinkCrypto.sharedSecret(privateKey, with: computerKey)
        let phoneNonce = ComputerLinkCrypto.randomBytes()
        try wire.send([
            "v": ComputerLinkCrypto.version, "key": phoneKey.base64EncodedString(),
            "commit": ComputerLinkCrypto.commitment(phoneKey: phoneKey, computerKey: computerKey, phoneNonce: phoneNonce).base64EncodedString(),
        ])
        let computerNonce = try Self.bytes(try await wire.receive()["nonce"], ComputerLinkCrypto.nonceLength)
        try wire.send(["nonce": phoneNonce.base64EncodedString()])
        wire.secure(ComputerLinkCrypto.keys(input: shared, plainMessages: wire.plainMessages, info: "fudai pair"))
        handshake.cancel()

        let code = ComputerLinkCrypto.code(computerKey: computerKey, phoneKey: phoneKey, computerNonce: computerNonce, phoneNonce: phoneNonce)
        guard await prompt.askToConnect(computer: name, code: code) == .allowed else {
            return try wire.send(["error": "declined"])
        }
        // The computer gave up while the question was on screen.
        guard wires[key] != nil else { return }
        let computer = LinkedComputer(id: UUID().uuidString, name: name, secret: ComputerLinkCrypto.randomBytes(), lastUsed: .now)
        let updated = computers + [computer]
        guard ComputerLinkStore.save(updated) else { return try wire.send(["error": "declined"]) }
        computers = updated
        try wire.send(["paired": ["id": computer.id, "secret": computer.secret.base64EncodedString(), "phone": Self.phoneName]])
    }

    private func answer(_ request: [String: Any], from computer: LinkedComputer) async -> [String: Any] {
        switch request["method"] as? String {
        case "hello":
            var hello: [String: Any] = [
                "app": Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "",
                "platform": "ios", "phone": Self.phoneName, "later": savesForLater,
                "tools": currentActions()?.availableTools.map(\.mcp) ?? [],
            ]
            if usesTailscale, case .ready(let port) = status, let address = ComputerLinkAddress.tailscale {
                hello["tailscale"] = "\(address):\(port)"
            }
            return hello
        case "call":
            let params = request["params"] as? [String: Any] ?? [:]
            let previous = lastCall
            let task = Task { () -> [String: Any] in
                _ = await previous?.value
                // The person may have removed the computer or turned this off while it waited.
                guard isEnabled, computers.contains(where: { $0.id == computer.id }), let actions = currentActions() else {
                    return VoiceAssistantToolExecutor.failure(.cancelled, "Connect to Computer was turned off.")
                }
                let key = params["key"] as? String
                if let key, isSaved(key) { return ["ok": true, "already_saved": true] }
                let result = await actions.run(
                    params["name"] as? String ?? "", params["arguments"] as? [String: Any] ?? [:]
                ) { [prompt, asksFirst] text, isDelete in
                    asksFirst ? await prompt.askToChange(computer: computer.name, change: text, isDelete: isDelete) : .allowed
                }
                if let key, result["ok"] as? Bool == true { markSaved(key) }
                return result
            }
            lastCall = task
            let result = await task.value
            markUsed(computer.id)
            return result
        default:
            return [:]
        }
    }

    /// A computer that didn't hear back sends the same thing again, with the same key.
    private func isSaved(_ key: String) -> Bool {
        defaults.stringArray(forKey: ComputerLinkStore.savedCallsKey)?.contains(key) == true
    }

    private func markSaved(_ key: String) {
        let keys = (defaults.stringArray(forKey: ComputerLinkStore.savedCallsKey) ?? []) + [String(key.prefix(64))]
        defaults.set(Array(keys.suffix(Self.keptCalls)), forKey: ComputerLinkStore.savedCallsKey)
    }

    private func currentActions() -> ComputerLinkActions? {
        if actions == nil { actions = makeActions?() }
        return actions
    }

    private func markUsed(_ id: String) {
        guard let index = computers.firstIndex(where: { $0.id == id }),
              Date.now.timeIntervalSince(computers[index].lastUsed) > 60 else { return }
        computers[index].lastUsed = .now
        ComputerLinkStore.save(computers)
    }

    // MARK: - Values

    private static func bytes(_ value: Any?, _ count: Int) throws -> Data {
        guard let text = value as? String, let data = Data(base64Encoded: text), data.count == count else {
            throw ComputerLinkWire.WireError.badMessage
        }
        return data
    }

    /// The computer chose this text, so it is one short line before a person sees it.
    static func cleanName(_ name: String?) -> String {
        let line = (name ?? "").components(separatedBy: .controlCharacters.union(.newlines)).joined()
        let visible = String(line.unicodeScalars.filter { !$0.properties.isBidiControl && $0.properties.generalCategory != .format })
        let short = String(visible.trimmingCharacters(in: .whitespaces).prefix(40))
        return short.isEmpty ? String(localized: "Computer", table: "ComputerLink") : short
    }

    /// Bonjour separates names with dots.
    static var phoneName: String { UIDevice.current.name.replacingOccurrences(of: ".", with: " ") }
}
