import CoreBluetooth
import Foundation
import Observation
import UIKit

/// Reads the user's weight from their Bluetooth scale while the app is open, and
/// logs it.
///
/// It only ever listens. Scales that broadcast are read from their advertisements;
/// the others are connected to and their notifications subscribed to. Nothing is
/// written to a scale, so its settings, the weigh-ins it stores and its own app
/// keep working as before.
@MainActor
@Observable
final class BluetoothScaleManager: NSObject {
    static let enabledKey = "bluetoothScaleEnabled"
    /// The scale chosen on this phone. Its identifier means nothing on another
    /// device, so the key is left out of iCloud backups (`CloudBackupPolicy`).
    static let pairedScaleKey = "bluetoothScalePairedScale"

    struct PairedScale: Codable, Equatable {
        let id: UUID
        var name: String
        var family: ScaleFamily
    }

    /// A scale heard during a search.
    struct Candidate: Identifiable, Equatable {
        let id: UUID
        var name: String
        var family: ScaleFamily
        /// The weight it is broadcasting right now; nil for scales that have to be
        /// connected to before they report one.
        var weightKg: Double?
        var signal: Int
    }

    enum Availability: Equatable {
        /// Bluetooth has not been asked for yet, or has not answered.
        case unknown
        case ready
        case poweredOff
        case unauthorized
        case unsupported
    }

    /// What the app shows after a weigh-in.
    enum Notice: Equatable {
        case logged(entryID: UUID, weightKg: Double)
        /// Too far from the last known weight to log without asking.
        case needsConfirmation(weightKg: Double)
    }

    private(set) var availability: Availability = .unknown
    private(set) var isEnabled: Bool
    private(set) var pairedScale: PairedScale?
    private(set) var isSearching = false
    private(set) var candidates: [Candidate] = []
    /// The weight the paired scale is showing while someone stands on it.
    private(set) var liveWeightKg: Double?
    private(set) var notice: Notice?

    /// How long the "Logged" notice and its Undo stay up.
    static let loggedNoticeDuration: TimeInterval = 8
    static let confirmationNoticeDuration: TimeInterval = 90
    /// After a weigh-in from a connected scale the link is dropped, and not
    /// reopened for a while, so the scale's own app can reach it.
    static let disconnectAfterReading: TimeInterval = 5
    static let reconnectCooldown: TimeInterval = 60
    static let connectionTimeout: TimeInterval = 12

    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private weak var weightStore: WeightStore?
    @ObservationIgnored private var central: CBCentralManager?
    @ObservationIgnored private var isSceneActive = false
    @ObservationIgnored private var isScanning = false
    @ObservationIgnored private var link: CBPeripheral?
    @ObservationIgnored private var linkOpenedAt: Date?
    @ObservationIgnored private var reconnectAllowedAt = Date.distantPast
    @ObservationIgnored private var notifications = ScaleDecoder.Notifications()
    @ObservationIgnored private var detector = ScaleWeighInDetector()
    @ObservationIgnored private var heard: [UUID: HeardDevice] = [:]
    /// What the last connection to the chosen scale found and received, for the
    /// details a user can copy when the scale connects but no weight is read.
    @ObservationIgnored private var linkNotes = LinkNotes()
    @ObservationIgnored private var noticeExpiry: Task<Void, Never>?
    @ObservationIgnored private var liveWeightExpiry: Task<Void, Never>?
    @ObservationIgnored private var profileWeightBeforeLog: Double?

    /// What one device sent during a search, kept for the candidate list and for
    /// the details a user can copy when their scale is not recognised.
    struct HeardDevice: Equatable {
        var name: String
        var services: [String]
        var manufacturerData: String
        var serviceData: String
        var signal: Int
        var connectable: Bool
        var count = 0
        var decoded = 0
    }

    /// A short running record of one connection: the services found and the frames
    /// received. A frame that repeats is counted instead of listed again. A long
    /// connection keeps its start (what the scale offers and says first) and its
    /// latest frames (where the settled weight is), and drops the middle.
    nonisolated struct LinkNotes: Equatable, Sendable {
        static let startLimit = 60
        static let latestLimit = 30
        private var start: [String] = []
        private var latest: [String] = []
        private var dropped = 0
        private var lastLine = ""
        private var repeats = 1

        var lines: [String] {
            dropped > 0 ? start + ["(\(dropped) more)"] + latest : start + latest
        }

        mutating func add(_ line: String) {
            if line == lastLine, !start.isEmpty {
                repeats += 1
                let counted = "\(line) x\(repeats)"
                if latest.isEmpty {
                    start[start.count - 1] = counted
                } else {
                    latest[latest.count - 1] = counted
                }
                return
            }
            lastLine = line
            repeats = 1
            if start.count < Self.startLimit {
                start.append(line)
            } else {
                latest.append(line)
                if latest.count > Self.latestLimit {
                    latest.removeFirst()
                    dropped += 1
                }
            }
        }
    }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        isEnabled = defaults.bool(forKey: Self.enabledKey)
        pairedScale = defaults.data(forKey: Self.pairedScaleKey).flatMap { try? JSONDecoder().decode(PairedScale.self, from: $0) }
        super.init()
    }

    // MARK: - Wiring

    func attach(weightStore: WeightStore) {
        self.weightStore = weightStore
    }

    /// The scale is only listened to while the app is in front. The caller counts
    /// "inactive" as in front: the Bluetooth permission prompt makes the app inactive,
    /// and a search must survive it.
    func setSceneActive(_ active: Bool) {
        guard isSceneActive != active else { return }
        isSceneActive = active
        if !active {
            endSearch()
            liveWeightKg = nil
        }
        refresh()
    }

    // MARK: - Settings

    func setEnabled(_ enabled: Bool) {
        guard isEnabled != enabled else { return }
        isEnabled = enabled
        defaults.set(enabled, forKey: Self.enabledKey)
        if !enabled {
            endSearch()
            liveWeightKg = nil
        }
        refresh()
    }

    func beginSearch() {
        guard !isSearching else { return }
        heard = [:]
        candidates = []
        isSearching = true
        refresh()
    }

    func endSearch() {
        guard isSearching else { return }
        isSearching = false
        refresh()
    }

    private func remember(_ scale: PairedScale) {
        pairedScale = scale
        if let data = try? JSONEncoder().encode(scale) {
            defaults.set(data, forKey: Self.pairedScaleKey)
        }
    }

    func pair(_ candidate: Candidate) {
        remember(PairedScale(id: candidate.id, name: candidate.name, family: candidate.family))
        detector = ScaleWeighInDetector()
        reconnectAllowedAt = .distantPast
        endSearch()
        refresh()
    }

    func forgetScale() {
        pairedScale = nil
        defaults.removeObject(forKey: Self.pairedScaleKey)
        liveWeightKg = nil
        refresh()
    }

    /// "Delete All Data" wipes the defaults; this clears what is held in memory.
    func resetAfterDeleteAllData() {
        isEnabled = false
        pairedScale = nil
        isSearching = false
        candidates = []
        heard = [:]
        liveWeightKg = nil
        clearNotice()
        refresh()
    }

    // MARK: - Notices

    /// Logs the reading the user was asked about.
    func confirmPendingReading() {
        guard case .needsConfirmation(let weightKg) = notice else { return }
        clearNotice()
        log(weightKg)
    }

    func dismissNotice() {
        clearNotice()
    }

    func undoLoggedReading() {
        guard case .logged(let entryID, let weightKg) = notice else { return }
        clearNotice()
        guard let store = weightStore, let entry = store.entries.first(where: { $0.id == entryID }) else { return }
        store.deleteEntry(entry)
        // The store leaves the profile alone when its last reading is deleted.
        if store.entries.isEmpty, let previous = profileWeightBeforeLog,
           var profile = UserProfile.load(), abs(profile.weightKg - weightKg) < 0.01 {
            profile.weightKg = previous
            profile.save()
        }
    }

    private func clearNotice() {
        noticeExpiry?.cancel()
        noticeExpiry = nil
        notice = nil
    }

    private func show(_ newNotice: Notice, for duration: TimeInterval) {
        noticeExpiry?.cancel()
        notice = newNotice
        noticeExpiry = Task { [weak self] in
            try? await Task.sleep(for: .seconds(duration))
            guard !Task.isCancelled, let self, self.notice == newNotice else { return }
            self.notice = nil
        }
    }

    // MARK: - Readings

    /// The chosen scale reported a weight. Everything the Bluetooth callbacks hear
    /// from it ends up here; it is not private so tests can stand in for a scale.
    func receive(_ frame: ScaleFrame, at now: Date = .now) {
        liveWeightKg = frame.weightKg
        liveWeightExpiry?.cancel()
        liveWeightExpiry = Task { [weak self] in
            try? await Task.sleep(for: .seconds(6))
            guard !Task.isCancelled else { return }
            self?.liveWeightKg = nil
        }
        guard let reading = detector.take(frame, at: now) else { return }
        finished(reading, at: now)
    }

    private func finished(_ reading: ScaleWeighInDetector.Reading, at now: Date) {
        if link != nil {
            reconnectAllowedAt = now.addingTimeInterval(Self.reconnectCooldown)
            let peripheral = link
            Task { [weak self] in
                try? await Task.sleep(for: .seconds(Self.disconnectAfterReading))
                guard let self, let peripheral, self.link === peripheral else { return }
                self.central?.cancelPeripheralConnection(peripheral)
            }
        }
        guard let store = weightStore else { return }
        let weightKg = (reading.weightKg * 100).rounded() / 100
        let decision = ScaleLogDecision.decide(
            readingKg: weightKg,
            at: now,
            entries: store.entries.map { (date: $0.date, kg: $0.weightKg) },
            profileKg: UserProfile.load()?.weightKg
        )
        switch decision {
        case .alreadyLogged:
            break
        case .log:
            log(weightKg, at: now)
        case .ask:
            show(.needsConfirmation(weightKg: weightKg), for: Self.confirmationNoticeDuration)
        }
    }

    private func log(_ weightKg: Double, at date: Date = .now) {
        guard let store = weightStore, !store.isPersistenceBlocked else { return }
        profileWeightBeforeLog = UserProfile.load()?.weightKg
        let entry = WeightEntry(date: date, weightKg: weightKg, source: WeightEntry.bluetoothScaleSource)
        store.addEntry(entry)
        guard store.entries.contains(where: { $0.id == entry.id }) else { return }
        AppHaptics.impact(.medium)
        show(.logged(entryID: entry.id, weightKg: weightKg), for: Self.loggedNoticeDuration)
    }

    // MARK: - Bluetooth

    /// Starts or stops listening to match what is wanted right now.
    private func refresh() {
        let wanted = isSceneActive && (isSearching || (isEnabled && pairedScale != nil))
        if wanted, central == nil, !SimulatorTestEnvironment.isRunningTests {
            // Creating the manager is what makes iOS ask for Bluetooth access, so it
            // waits until a scale is being searched for or one has been chosen.
            central = CBCentralManager(delegate: self, queue: .main, options: [CBCentralManagerOptionShowPowerAlertKey: false])
        }
        guard let central else { return }
        availability = Self.availability(for: central.state)
        if wanted, central.state == .poweredOn {
            if !isScanning {
                // Duplicates are wanted: a broadcast scale repeats its advertisement with a
                // new weight each time.
                central.scanForPeripherals(withServices: nil, options: [CBCentralManagerScanOptionAllowDuplicatesKey: true])
                isScanning = true
            }
        } else {
            if isScanning, central.state == .poweredOn {
                central.stopScan()
            }
            isScanning = false
            if let link {
                central.cancelPeripheralConnection(link)
                self.link = nil
            }
        }
    }

    nonisolated static func availability(for state: CBManagerState) -> Availability {
        switch state {
        case .poweredOn: return .ready
        case .poweredOff: return .poweredOff
        case .unauthorized: return .unauthorized
        case .unsupported: return .unsupported
        default: return .unknown
        }
    }

    private func heardAdvertisement(from peripheral: CBPeripheral, _ advertisement: ScaleAdvertisement, connectable: Bool, signal: Int) {
        let frame = ScaleDecoder.decode(advertisement: advertisement)
        let connectedFamily = connectable
            ? ScaleDecoder.connectedFamily(serviceUUIDs: advertisement.serviceUUIDs, localName: advertisement.localName)
            : nil
        if isSearching {
            note(peripheral.identifier, advertisement, frame: frame, connectedFamily: connectedFamily, connectable: connectable, signal: signal)
        }
        guard isEnabled, let paired = pairedScale, peripheral.identifier == paired.id else { return }
        if let frame {
            // Some boards advertise a connectable service and still only broadcast. Once
            // a broadcast has been read, the scale is remembered as one, and is never
            // connected to.
            if paired.family != frame.family {
                remember(PairedScale(id: paired.id, name: paired.name, family: frame.family))
            }
            receive(frame)
        } else if connectable, paired.family.needsConnection, link == nil, Date.now >= reconnectAllowedAt {
            open(peripheral)
        }
    }

    private func note(
        _ id: UUID,
        _ advertisement: ScaleAdvertisement,
        frame: ScaleFrame?,
        connectedFamily: ScaleFamily?,
        connectable: Bool,
        signal: Int
    ) {
        var device = heard[id] ?? HeardDevice(name: "", services: [], manufacturerData: "", serviceData: "", signal: signal, connectable: connectable)
        if let name = advertisement.localName, !name.isEmpty { device.name = name }
        if !advertisement.serviceUUIDs.isEmpty { device.services = advertisement.serviceUUIDs }
        if let data = advertisement.manufacturerData { device.manufacturerData = Self.hex(data) }
        if !advertisement.serviceData.isEmpty {
            device.serviceData = advertisement.serviceData.sorted { $0.key < $1.key }.map { "\($0.key)=\(Self.hex($0.value))" }.joined(separator: " ")
        }
        device.signal = signal
        device.connectable = device.connectable || connectable
        device.count += 1
        if frame != nil { device.decoded += 1 }
        // Bound what a long search in a busy place can hold on to.
        guard heard[id] != nil || heard.count < 80 else { return }
        heard[id] = device

        // A broadcast has to decode twice before it is offered: one frame from some
        // other device can look like a scale by chance, two in a row do not.
        let family: ScaleFamily
        if let frame, device.decoded >= 2 {
            family = frame.family
        } else if let connectedFamily {
            family = connectedFamily
        } else {
            return
        }
        let candidate = Candidate(id: id, name: device.name, family: family, weightKg: frame?.weightKg, signal: signal)
        if let index = candidates.firstIndex(where: { $0.id == id }) {
            // Keep the last weight on screen between frames that carry none.
            var updated = candidate
            if updated.weightKg == nil { updated.weightKg = candidates[index].weightKg }
            if candidates[index] != updated { candidates[index] = updated }
        } else {
            candidates.append(candidate)
        }
    }

    private func open(_ peripheral: CBPeripheral) {
        guard let central else { return }
        link = peripheral
        linkOpenedAt = .now
        notifications = ScaleDecoder.Notifications()
        linkNotes = LinkNotes()
        linkNotes.add("connecting to \(peripheral.name ?? "-")")
        peripheral.delegate = self
        central.connect(peripheral, options: nil)
        Task { [weak self] in
            try? await Task.sleep(for: .seconds(Self.connectionTimeout))
            guard let self, self.link === peripheral, peripheral.state != .connected else { return }
            self.central?.cancelPeripheralConnection(peripheral)
            self.linkClosed(peripheral, "gave up connecting after \(Int(Self.connectionTimeout)) s")
        }
    }

    private func linkClosed(_ peripheral: CBPeripheral, _ reason: String) {
        guard link === peripheral else { return }
        linkNotes.add(reason)
        link = nil
    }

    // MARK: - Details for an unrecognised scale

    /// What was heard during the last search, as text a user can send when their
    /// scale is not recognised. Apple's own devices are left out.
    func searchDetails(now: Date = .now) -> String {
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "?"
        let build = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "?"
        var chosen: [String] = []
        if let scale = pairedScale {
            chosen.append("Chosen scale: name=\(scale.name.isEmpty ? "-" : scale.name) format=\(scale.family.rawValue)")
            chosen += linkNotes.lines
        }
        return Self.searchDetails(
            heard: Array(heard.values),
            header: "Fud AI \(version) (\(build)) · \(ISO8601DateFormatter().string(from: now))",
            chosen: chosen
        )
    }

    nonisolated static func searchDetails(heard: [HeardDevice], header: String, chosen: [String] = []) -> String {
        let devices = heard
            .filter { !$0.manufacturerData.hasPrefix("4c00") }
            .sorted { $0.signal > $1.signal }
            .prefix(40)
        var lines = ["Bluetooth scale details", header, "Devices heard: \(devices.count)"]
        for (index, device) in devices.enumerated() {
            lines.append(
                "\(index + 1). name=\(device.name.isEmpty ? "-" : device.name) signal=\(device.signal) heard=\(device.count) "
                    + "read=\(device.decoded) connectable=\(device.connectable) services=\(device.services.joined(separator: ","))"
                    + " maker=\(device.manufacturerData) serviceData=\(device.serviceData)"
            )
        }
        return (lines + chosen).joined(separator: "\n")
    }

    // MARK: - Helpers

    nonisolated static func hex(_ data: Data) -> String {
        data.map { String(format: "%02x", $0) }.joined()
    }

    /// What a characteristic can do, as letters: r(ead), w(rite), n(otify), i(ndicate).
    nonisolated static func propertyLetters(_ properties: CBCharacteristicProperties) -> String {
        var letters = ""
        if properties.contains(.read) { letters += "r" }
        if properties.contains(.write) || properties.contains(.writeWithoutResponse) { letters += "w" }
        if properties.contains(.notify) { letters += "n" }
        if properties.contains(.indicate) { letters += "i" }
        return letters
    }

    /// "FFB0" for a short Bluetooth UUID however CoreBluetooth spells it; the
    /// uppercased full string for any other.
    nonisolated static func shortUUID(_ uuid: CBUUID) -> String {
        let text = uuid.uuidString.uppercased()
        if text.count == 36, text.hasPrefix("0000"), text.hasSuffix("-0000-1000-8000-00805F9B34FB") {
            return String(text.dropFirst(4).prefix(4))
        }
        return text
    }

    /// The parts of an advertisement the decoders read.
    nonisolated static func advertisement(from data: [String: Any], peripheralName: String?) -> ScaleAdvertisement {
        var advertisement = ScaleAdvertisement()
        advertisement.localName = (data[CBAdvertisementDataLocalNameKey] as? String) ?? peripheralName
        advertisement.manufacturerData = data[CBAdvertisementDataManufacturerDataKey] as? Data
        if let serviceData = data[CBAdvertisementDataServiceDataKey] as? [CBUUID: Data] {
            for (uuid, value) in serviceData {
                advertisement.serviceData[shortUUID(uuid)] = value
            }
        }
        let services = (data[CBAdvertisementDataServiceUUIDsKey] as? [CBUUID] ?? [])
            + (data[CBAdvertisementDataOverflowServiceUUIDsKey] as? [CBUUID] ?? [])
        advertisement.serviceUUIDs = services.map(shortUUID)
        return advertisement
    }
}

// CoreBluetooth calls back on the main queue this manager was created with, so each
// callback steps straight onto the main actor.
extension BluetoothScaleManager: CBCentralManagerDelegate {
    nonisolated func centralManagerDidUpdateState(_ central: CBCentralManager) {
        MainActor.assumeIsolated {
            isScanning = false
            if central.state != .poweredOn { link = nil }
            refresh()
        }
    }

    nonisolated func centralManager(
        _ central: CBCentralManager,
        didDiscover peripheral: CBPeripheral,
        advertisementData: [String: Any],
        rssi RSSI: NSNumber
    ) {
        let advertisement = Self.advertisement(from: advertisementData, peripheralName: peripheral.name)
        let connectable = (advertisementData[CBAdvertisementDataIsConnectable] as? NSNumber)?.boolValue ?? false
        let signal = RSSI.intValue
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated {
            heardAdvertisement(from: peripheral, advertisement, connectable: connectable, signal: signal)
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated {
            guard link === peripheral else { return }
            linkNotes.add("connected")
            // Every service is looked at, so the copied details show what the scale
            // offers; only the characteristics that are read get subscribed to.
            peripheral.discoverServices(nil)
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        let reason = "could not connect: \(error?.localizedDescription ?? "no reason given")"
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated { linkClosed(peripheral, reason) }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        let reason = "disconnected: \(error?.localizedDescription ?? "by request")"
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated { linkClosed(peripheral, reason) }
    }
}

extension BluetoothScaleManager: CBPeripheralDelegate {
    nonisolated func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        let services = peripheral.services ?? []
        let found = "services: " + services.map { Self.shortUUID($0.uuid) }.joined(separator: ",")
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated {
            guard link === peripheral else { return }
            linkNotes.add(found)
        }
        for service in services {
            peripheral.discoverCharacteristics(nil, for: service)
        }
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        let serviceUUID = Self.shortUUID(service.uuid)
        let characteristics = service.characteristics ?? []
        let found = "\(serviceUUID): " + characteristics.map { "\(Self.shortUUID($0.uuid))[\(Self.propertyLetters($0.properties))]" }.joined(separator: " ")
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated {
            guard link === peripheral else { return }
            linkNotes.add(found)
        }
        // Subscribing is the only thing ever sent to a scale, and only for the
        // characteristics whose format is known.
        let wanted = ScaleDecoder.notifyCharacteristics[serviceUUID] ?? []
        for characteristic in characteristics
        where wanted.contains(Self.shortUUID(characteristic.uuid))
            && (characteristic.properties.contains(.notify) || characteristic.properties.contains(.indicate)) {
            peripheral.setNotifyValue(true, for: characteristic)
        }
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard let value = characteristic.value else { return }
        let uuid = Self.shortUUID(characteristic.uuid)
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated {
            guard link === peripheral else { return }
            linkNotes.add("\(uuid) \(Self.hex(value))")
            guard let frame = notifications.decode(value, characteristic: uuid) else { return }
            receive(frame)
        }
    }
}
