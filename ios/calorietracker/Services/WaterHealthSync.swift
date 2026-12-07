import Foundation

/// Where water samples are written: HealthKitManager in the app, a stand-in in tests.
/// Both calls act only on Fud AI's own sample for a water log, never on another app's.
protocol WaterHealthWriter: AnyObject {
    var canWriteWater: Bool { get }
    /// Replaces Fud AI's sample for this log with one for its current amount and time.
    func replaceWaterSample(for entry: WaterEntry) async -> Bool
    /// Removes Fud AI's sample for this log. Succeeds when there was none.
    func deleteWaterSample(entryID: UUID) async -> Bool
}

/// Writes water logs to Apple Health while its switch is on, the way Android writes them
/// to Health Connect: every log added, changed by a diary import, or deleted while the
/// switch is on is queued by ID, and the queue is drained into Health. The queue is kept
/// in UserDefaults, so a write that fails or is cut short is retried the next time the
/// app comes to the front.
/// Logs from before the switch was turned on are not written; turning it off leaves what
/// is already in Health there.
@Observable
final class WaterHealthSync {
    /// Both keys start with "healthKit", which keeps them out of iCloud backups: Health
    /// permission belongs to this phone.
    static let enabledKey = "healthKitWaterSyncEnabled"
    static let pendingKey = "healthKitWaterPending"

    enum Operation: Equatable {
        case write(WaterEntry)
        case delete(UUID)
    }

    private let defaults: UserDefaults
    private let writer: WaterHealthWriter
    private let currentEntries: () -> [WaterEntry]
    /// Every Health operation waits for the one before it, so two writes for the same log
    /// can never race each other into two samples, and a delete never overtakes a write.
    private var operationTail: Task<Void, Never>?

    init(defaults: UserDefaults = .standard, writer: WaterHealthWriter, entries: @escaping () -> [WaterEntry]) {
        self.defaults = defaults
        self.writer = writer
        self.currentEntries = entries
    }

    /// The switch, and what Settings shows it under: turning Apple Health or water
    /// tracking off hides the switch, so it stops water writes too.
    var isActive: Bool {
        defaults.bool(forKey: "healthKitEnabled")
            && defaults.bool(forKey: WaterSettings.enabledKey)
            && defaults.bool(forKey: Self.enabledKey)
    }

    var pendingIDs: Set<UUID> {
        Set((defaults.stringArray(forKey: Self.pendingKey) ?? []).compactMap(UUID.init(uuidString:)))
    }

    /// Turning the switch off drops what was still queued, as Android does.
    func setEnabled(_ enabled: Bool) {
        defaults.set(enabled, forKey: Self.enabledKey)
        if !enabled { savePending([]) }
    }

    /// Called with the water diary before and after each add, delete or import.
    func diaryChanged(from before: [WaterEntry], to after: [WaterEntry]) {
        let changed = Self.changedIDs(before: before, after: after)
        guard !changed.isEmpty else { return }
        if isActive {
            savePending(pendingIDs.union(changed))
            enqueue { await self.drainOnce() }
        } else if writer.canWriteWater {
            // Like weight, body fat and meals, a log deleted after sharing was turned off
            // still takes its own sample out of Health with it.
            let removed = Self.removedIDs(before: before, after: after)
            enqueue {
                for id in removed { _ = await self.writer.deleteWaterSample(entryID: id) }
            }
        }
    }

    /// Writes what is queued, returning once this and every earlier operation are done.
    func drain() async {
        await enqueue { await self.drainOnce() }.value
    }

    @discardableResult
    private func enqueue(_ operation: @escaping () async -> Void) -> Task<Void, Never> {
        let previous = operationTail
        let task = Task {
            _ = await previous?.value
            await operation()
        }
        operationTail = task
        return task
    }

    private func drainOnce() async {
        guard isActive, writer.canWriteWater else { return }
        var consecutiveFailures = 0
        for operation in Self.operations(pending: pendingIDs, entries: currentEntries()) {
            // The switch may be turned off while a long queue is written.
            guard isActive else { return }
            let succeeded: Bool
            switch operation {
            case .write(let entry): succeeded = await writer.replaceWaterSample(for: entry)
            case .delete(let id): succeeded = await writer.deleteWaterSample(entryID: id)
            }
            if succeeded {
                consecutiveFailures = 0
                savePending(Self.pending(pendingIDs, afterCompleting: operation, entries: currentEntries()))
            } else {
                consecutiveFailures += 1
                // One failure may be that log alone; two in a row look like Health itself,
                // so the rest waits for the next drain.
                if consecutiveFailures >= 2 { return }
            }
        }
    }

    private func savePending(_ ids: Set<UUID>) {
        if ids.isEmpty {
            defaults.removeObject(forKey: Self.pendingKey)
        } else {
            defaults.set(ids.map(\.uuidString).sorted(), forKey: Self.pendingKey)
        }
    }

    // MARK: - Decisions

    /// Logs that were added, removed, or changed between two versions of the water diary.
    static func changedIDs(before: [WaterEntry], after: [WaterEntry]) -> Set<UUID> {
        let old = Dictionary(before.map { ($0.id, $0) }, uniquingKeysWith: { _, last in last })
        let new = Dictionary(after.map { ($0.id, $0) }, uniquingKeysWith: { _, last in last })
        return Set(old.keys).union(new.keys).filter { old[$0] != new[$0] }
    }

    static func removedIDs(before: [WaterEntry], after: [WaterEntry]) -> Set<UUID> {
        Set(before.map(\.id)).subtracting(after.map(\.id))
    }

    /// One operation per queued log, oldest log first: write it as it is now, or remove
    /// Fud AI's sample once the log is gone. A write replaces the earlier sample, so
    /// writing the same log again never leaves two.
    static func operations(pending: Set<UUID>, entries: [WaterEntry]) -> [Operation] {
        let byID = Dictionary(entries.map { ($0.id, $0) }, uniquingKeysWith: { _, last in last })
        let writes = pending.compactMap { byID[$0] }
            .sorted { ($0.date, $0.id.uuidString) < ($1.date, $1.id.uuidString) }
            .map(Operation.write)
        let deletes = pending.filter { byID[$0] == nil }
            .sorted { $0.uuidString < $1.uuidString }
            .map(Operation.delete)
        return writes + deletes
    }

    /// The queue after an operation succeeded. The log stays queued when it changed (or
    /// came back) while the operation ran, so its newest version is still written.
    static func pending(_ pending: Set<UUID>, afterCompleting operation: Operation, entries: [WaterEntry]) -> Set<UUID> {
        let current = { (id: UUID) in entries.first { $0.id == id } }
        switch operation {
        case .write(let written):
            return current(written.id) == written ? pending.subtracting([written.id]) : pending
        case .delete(let id):
            return current(id) == nil ? pending.subtracting([id]) : pending
        }
    }
}
