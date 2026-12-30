import CoreBluetooth
import Foundation
import Observation

/// Reads a kitchen scale while the kitchen scale sheet is open, and lets go of it when it closes.
///
/// It only listens: apart from subscribing to the weight, nothing is sent to a scale. Every scale
/// it can read has to be connected to, one app at a time.
@MainActor
@Observable
final class KitchenScaleManager: NSObject {
    /// The last scale used on this phone. Its identifier means nothing on another device, so the
    /// key is left out of iCloud backups (`CloudBackupPolicy`).
    static let rememberedKey = "kitchenScaleRemembered"

    struct Scale: Codable, Equatable, Identifiable {
        let id: UUID
        var name: String
        var model: KitchenScaleModel
    }

    enum Phase: Equatable {
        case searching
        case connecting
        /// Connected. The weight follows, unless the scale sends something Fud AI can't read.
        case connected
        /// The connection ended by itself. The scale is connected to again once it is heard.
        case lost
    }

    private(set) var availability: BluetoothScaleManager.Availability = .unknown
    private(set) var phase: Phase = .searching
    /// The scale in use, or the one to look for.
    private(set) var scale: Scale?
    /// The scales found while none is chosen.
    private(set) var found: [Scale] = []
    /// A scale nearby that Fud AI knows but can't read.
    private(set) var unreadableName: String?
    /// True once a search has gone on for a while without the scale.
    private(set) var searchIsLong = false
    /// True when the scale is connected and has sent nothing that could be read.
    private(set) var isUnreadable = false
    private(set) var weight = KitchenScaleWeight()
    private(set) var isSettled = false

    static let longSearch: TimeInterval = 12
    static let connectionTimeout: TimeInterval = 12
    static let silence: TimeInterval = 10
    /// A scale that drops the connection isn't connected to again right away.
    static let retryPause: TimeInterval = 3

    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var central: CBCentralManager?
    @ObservationIgnored private var isRunning = false
    @ObservationIgnored private var link: CBPeripheral?
    @ObservationIgnored private var peripherals: [UUID: CBPeripheral] = [:]
    @ObservationIgnored private var retryAt = Date.distantPast
    @ObservationIgnored private var searchWatch: Task<Void, Never>?
    @ObservationIgnored private var linkWatch: Task<Void, Never>?
    @ObservationIgnored private var settleWatch: Task<Void, Never>?

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        scale = defaults.data(forKey: Self.rememberedKey).flatMap { try? JSONDecoder().decode(Scale.self, from: $0) }
        super.init()
    }

    // MARK: - What the sheet asks for

    func start() {
        guard !isRunning else { return }
        isRunning = true
        search()
        guard !SimulatorTestEnvironment.isRunningTests else { return }
        // Creating this is what makes iOS ask for Bluetooth access, so it waits for the sheet.
        central = central ?? CBCentralManager(delegate: self, queue: .main, options: [CBCentralManagerOptionShowPowerAlertKey: false])
        refresh()
    }

    func stop() {
        isRunning = false
        closeLink()
        searchWatch?.cancel()
        refresh()
    }

    func use(_ scale: Scale) {
        self.scale = scale
        if let data = try? JSONEncoder().encode(scale) { defaults.set(data, forKey: Self.rememberedKey) }
        search()
        if let peripheral = peripherals[scale.id] { open(peripheral) }
    }

    func useAnotherScale() {
        closeLink()
        scale = nil
        found = []
        defaults.removeObject(forKey: Self.rememberedKey)
        search()
    }

    func tare() {
        weight.tare()
        updateSettled()
    }

    // MARK: - What the scale does. Not private, so tests can stand in for the radio.

    private func search() {
        phase = .searching
        retryAt = .distantPast
        unreadableName = nil
        clearWeight()
        watchSearch()
    }

    private func watchSearch() {
        searchIsLong = false
        searchWatch?.cancel()
        searchWatch = Task { [weak self] in
            try? await Task.sleep(for: .seconds(Self.longSearch))
            guard !Task.isCancelled else { return }
            self?.searchIsLong = true
        }
    }

    private func clearWeight() {
        weight = KitchenScaleWeight()
        isSettled = false
        isUnreadable = false
        settleWatch?.cancel()
    }

    /// True when this is the scale to connect to.
    func heard(name: String?, from id: UUID, at now: Date = .now) -> Bool {
        if let scale { return scale.id == id && phase != .connecting && phase != .connected && now >= retryAt }
        if let model = KitchenScaleDecoder.model(named: name) {
            if !found.contains(where: { $0.id == id }) {
                found.append(Scale(id: id, name: (name ?? "").trimmingCharacters(in: .whitespacesAndNewlines), model: model))
            }
        } else if KitchenScaleDecoder.isKnownButUnreadable(name) {
            unreadableName = name
        }
        return false
    }

    func connecting() {
        phase = .connecting
        clearWeight()
    }

    func connected() {
        phase = .connected
        searchWatch?.cancel()
    }

    func disconnected(at now: Date = .now) {
        clearWeight()
        retryAt = now.addingTimeInterval(Self.retryPause)
        phase = .lost
        watchSearch()
    }

    func nothingReadable() {
        guard weight.scaleGrams == nil else { return }
        isUnreadable = true
    }

    func received(_ data: Data, at now: Date = .now) {
        guard let scale, let reading = KitchenScaleDecoder.decode(data, from: scale.model) else { return }
        isUnreadable = false
        weight.take(reading, at: now)
        updateSettled(at: now)
    }

    private func updateSettled(at now: Date = .now) {
        let settled = weight.isSettled(at: now)
        if isSettled != settled { isSettled = settled }
        settleWatch?.cancel()
        guard !settled, weight.scaleGrams != nil else { return }
        // Some scales send nothing more once the weight stops changing.
        settleWatch = Task { [weak self] in
            try? await Task.sleep(for: .seconds(KitchenScaleWeight.steadySeconds))
            guard !Task.isCancelled else { return }
            self?.updateSettled()
        }
    }

    // MARK: - Bluetooth

    private func refresh() {
        guard let central else { return }
        availability = BluetoothScaleManager.availability(for: central.state)
        guard central.state == .poweredOn else { return }
        if isRunning, link == nil {
            // Repeats are wanted, so that a lost scale is connected to again once it is heard.
            central.scanForPeripherals(withServices: nil, options: [CBCentralManagerScanOptionAllowDuplicatesKey: true])
        } else {
            central.stopScan()
        }
    }

    private func open(_ peripheral: CBPeripheral) {
        guard let central, link == nil else { return }
        link = peripheral
        refresh()
        peripheral.delegate = self
        connecting()
        central.connect(peripheral)
        linkWatch?.cancel()
        linkWatch = Task { [weak self] in
            try? await Task.sleep(for: .seconds(Self.connectionTimeout))
            guard !Task.isCancelled, let self, self.link === peripheral, self.phase == .connecting else { return }
            self.closeLink()
            self.disconnected()
        }
    }

    private func closeLink() {
        linkWatch?.cancel()
        settleWatch?.cancel()
        guard let peripheral = link else { return }
        link = nil
        central?.cancelPeripheralConnection(peripheral)
        refresh()
    }

    private func linkClosed(_ peripheral: CBPeripheral) {
        guard link === peripheral else { return }
        linkWatch?.cancel()
        link = nil
        disconnected()
        refresh()
    }
}

// CoreBluetooth calls back on the main queue this manager was created with.
extension KitchenScaleManager: CBCentralManagerDelegate {
    nonisolated func centralManagerDidUpdateState(_ central: CBCentralManager) {
        MainActor.assumeIsolated {
            if central.state != .poweredOn, let link { linkClosed(link) }
            refresh()
        }
    }

    nonisolated func centralManager(
        _ central: CBCentralManager, didDiscover peripheral: CBPeripheral, advertisementData: [String: Any], rssi RSSI: NSNumber
    ) {
        let name = (advertisementData[CBAdvertisementDataLocalNameKey] as? String) ?? peripheral.name
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated {
            let shouldConnect = heard(name: name, from: peripheral.identifier)
            if shouldConnect || found.contains(where: { $0.id == peripheral.identifier }) { peripherals[peripheral.identifier] = peripheral }
            if shouldConnect { open(peripheral) }
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated {
            guard link === peripheral else { return }
            connected()
            peripheral.discoverServices(KitchenScaleDecoder.notifyCharacteristics.keys.map { CBUUID(string: $0) })
            linkWatch?.cancel()
            linkWatch = Task { [weak self] in
                try? await Task.sleep(for: .seconds(Self.silence))
                guard !Task.isCancelled, let self, self.link === peripheral else { return }
                self.nothingReadable()
            }
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated { linkClosed(peripheral) }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated { linkClosed(peripheral) }
    }
}

extension KitchenScaleManager: CBPeripheralDelegate {
    nonisolated func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        for service in peripheral.services ?? [] {
            peripheral.discoverCharacteristics(nil, for: service)
        }
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        let wanted = KitchenScaleDecoder.notifyCharacteristics[BluetoothScaleManager.shortUUID(service.uuid)] ?? []
        for characteristic in service.characteristics ?? []
        where wanted.contains(BluetoothScaleManager.shortUUID(characteristic.uuid))
            && (characteristic.properties.contains(.notify) || characteristic.properties.contains(.indicate)) {
            peripheral.setNotifyValue(true, for: characteristic)
        }
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard let value = characteristic.value else { return }
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated {
            guard link === peripheral else { return }
            received(value)
        }
    }
}
