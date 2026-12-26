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
/// to Health Connect: every log added or changed by a diary import while the switch is on
/// is queued for writing by ID, and every log the user deletes is queued for removal; the
/// queues are drained into Health. They are kept in UserDefaults, so an operation that
/// fails or is cut short is retried the next time the app comes to the front.
/// The two are kept apart on purpose: a queued write whose log has gone without being
/// deleted (an iCloud restore replaced the diary) is dropped, never turned into a removal,
/// because a restore leaves Health as it is.
/// Logs from before the switch was turned on are not written; turning it off leaves what
/// is already in Health there.
@Observable
final class WaterHealthSync {
    /// Both keys start with "healthKit", which keeps them out of iCloud backups: Health
    /// permission belongs to this phone.
    static let enabledKey = "healthKitWaterSyncEnabled"
    static let pendingKey = "healthKitWaterPending"
    /// Logs the user deleted whose sample still has to come out of Health. Kept, and
    /// retried, even while the switch is off.
    static let pendingDeletesKey = "healthKitWaterPendingDeletes"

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

    /// Logs queued to be written.
    var pendingIDs: Set<UUID> { ids(forKey: Self.pendingKey) }

    /// Logs the user deleted, queued to have Fud AI's sample removed.
    var pendingDeleteIDs: Set<UUID> { ids(forKey: Self.pendingDeletesKey) }

    /// Turning the switch off drops the writes still queued, as Android does. Removals
    /// stay: they take out samples Fud AI has already written.
    func setEnabled(_ enabled: Bool) {
        defaults.set(enabled, forKey: Self.enabledKey)
        if !enabled { save([], forKey: Self.pendingKey) }
    }

    /// Called with the water diary before and after each add, delete or import made in the
    /// app. An iCloud restore does not come through here, so it never removes anything.
    /// Drinks counted from other apps are left out: they are already in Health.
    func diaryChanged(from before: [WaterEntry], to after: [WaterEntry]) {
        let before = before.filter { $0.source == nil }
        let after = after.filter { $0.source == nil }
        let removed = Self.removedIDs(before: before, after: after)
        let changed = Self.changedIDs(before: before, after: after).subtracting(removed)
        guard !removed.isEmpty || !changed.isEmpty else { return }
        // Like weight, body fat and meals, a deleted log takes its own sample out of Health
        // with it, also when sharing was turned off since.
        if !removed.isEmpty, isActive || writer.canWriteWater {
            save(pendingDeleteIDs.union(removed), forKey: Self.pendingDeletesKey)
        }
        if isActive, !changed.isEmpty {
            save(pendingIDs.union(changed), forKey: Self.pendingKey)
        }
        enqueue { await self.drainOnce() }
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
        guard writer.canWriteWater else { return }
        let entries = currentEntries()
        // Writes whose log is gone without having been deleted (a restore) are dropped, and
        // removals whose log came back are too: neither should touch Health.
        save(Self.liveWrites(pendingIDs, entries: entries), forKey: Self.pendingKey)
        save(Self.liveDeletes(pendingDeleteIDs, entries: entries), forKey: Self.pendingDeletesKey)
        var consecutiveFailures = 0
        let writes = isActive ? pendingIDs : []
        for operation in Self.operations(writes: writes, deletes: pendingDeleteIDs, entries: entries) {
            let succeeded: Bool
            switch operation {
            case .write(let entry):
                // The switch may be turned off while a long queue is written.
                guard isActive else { continue }
                succeeded = await writer.replaceWaterSample(for: entry)
                if succeeded {
                    save(Self.pending(pendingIDs, afterCompleting: operation, entries: currentEntries()), forKey: Self.pendingKey)
                }
            case .delete:
                succeeded = await writer.deleteWaterSample(entryID: operationID(operation))
                if succeeded {
                    save(Self.pending(pendingDeleteIDs, afterCompleting: operation, entries: currentEntries()), forKey: Self.pendingDeletesKey)
                }
            }
            if succeeded {
                consecutiveFailures = 0
            } else {
                consecutiveFailures += 1
                // One failure may be that log alone; two in a row look like Health itself,
                // so the rest waits for the next drain.
                if consecutiveFailures >= 2 { return }
            }
        }
    }

    private func operationID(_ operation: Operation) -> UUID {
        switch operation {
        case .write(let entry): entry.id
        case .delete(let id): id
        }
    }

    private func ids(forKey key: String) -> Set<UUID> {
        Set((defaults.stringArray(forKey: key) ?? []).compactMap(UUID.init(uuidString:)))
    }

    private func save(_ ids: Set<UUID>, forKey key: String) {
        if ids.isEmpty {
            defaults.removeObject(forKey: key)
        } else {
            defaults.set(ids.map(\.uuidString).sorted(), forKey: key)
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

    /// Queued writes whose log is still in the diary. One whose log has gone without being
    /// deleted (an iCloud restore replaced the diary) is dropped, not removed from Health.
    static func liveWrites(_ writes: Set<UUID>, entries: [WaterEntry]) -> Set<UUID> {
        writes.intersection(entries.map(\.id))
    }

    /// Queued removals whose log is still gone. One that came back is written instead.
    static func liveDeletes(_ deletes: Set<UUID>, entries: [WaterEntry]) -> Set<UUID> {
        deletes.subtracting(entries.map(\.id))
    }

    /// The queued writes, oldest log first, then the queued removals. A write replaces the
    /// earlier sample, so writing the same log again never leaves two.
    static func operations(writes: Set<UUID>, deletes: Set<UUID>, entries: [WaterEntry]) -> [Operation] {
        let byID = Dictionary(entries.map { ($0.id, $0) }, uniquingKeysWith: { _, last in last })
        let writeOperations = writes.compactMap { byID[$0] }
            .sorted { ($0.date, $0.id.uuidString) < ($1.date, $1.id.uuidString) }
            .map(Operation.write)
        let deleteOperations = deletes.filter { byID[$0] == nil }
            .sorted { $0.uuidString < $1.uuidString }
            .map(Operation.delete)
        return writeOperations + deleteOperations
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
