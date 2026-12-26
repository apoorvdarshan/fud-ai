import Foundation

/// What changed in Apple Health since the last look.
struct WaterHealthChanges {
    /// Drinks other apps added. Never Fud AI's own.
    var added: [WaterEntry]
    /// Samples any app deleted.
    var deleted: Set<UUID>
    /// Where the next look starts.
    var anchor: Data?
}

/// Where other apps' water is read: HealthKitManager in the app, a stand-in in tests.
protocol WaterHealthReader: AnyObject {
    /// Nil when Health could not be read.
    func waterChanges(since anchor: Data?, from start: Date) async -> WaterHealthChanges?
}

/// Counts water other apps save to Apple Health while its switch is on (#852), the way
/// Android does with Health Connect. Each drink becomes a log in the water diary with the
/// app's name as its source, so every total includes it, and WaterHealthSync never writes
/// it back to Health.
/// Counting starts on the day the switch is turned on: someone who logged the same glasses
/// in both apps until then would otherwise see their past days doubled. Turning it off keeps
/// what was counted.
@Observable
final class WaterHealthImport {
    /// All keys start with "healthKit", which keeps them out of iCloud backups: Health
    /// permission and the anchor belong to this phone.
    static let enabledKey = "healthKitWaterImportEnabled"
    static let startKey = "healthKitWaterImportStart"
    static let anchorKey = "healthKitWaterImportAnchor"
    /// Drinks the user removed in Fud AI. They stay in Health, so a new scan must skip them.
    static let removedKey = "healthKitWaterImportRemoved"

    private let defaults: UserDefaults
    private let reader: WaterHealthReader
    private let store: WaterStore
    private var running: Task<Void, Never>?
    private var needsAnotherRun = false
    /// Changes when the scan starts over, so an answer to an older question is dropped.
    private var scan = 0

    init(defaults: UserDefaults = .standard, reader: WaterHealthReader, store: WaterStore) {
        self.defaults = defaults
        self.reader = reader
        self.store = store
    }

    /// The switch, and what Settings shows it under.
    var isActive: Bool {
        defaults.bool(forKey: "healthKitEnabled")
            && defaults.bool(forKey: WaterSettings.enabledKey)
            && defaults.bool(forKey: Self.enabledKey)
    }

    func setEnabled(_ enabled: Bool, now: Date = .now) {
        defaults.set(enabled, forKey: Self.enabledKey)
        if enabled { defaults.set(Calendar.current.startOfDay(for: now), forKey: Self.startKey) }
        startOver()
    }

    /// Looks at every drink since the start again, after a restore replaced the diary.
    /// Drinks the diary still has are recognised by their id.
    func startOver() {
        scan += 1
        defaults.removeObject(forKey: Self.anchorKey)
    }

    /// Called with the water diary before and after each change the user makes.
    func diaryChanged(from before: [WaterEntry], to after: [WaterEntry]) {
        let removed = Set(before.filter { $0.source != nil }.map(\.id)).subtracting(after.map(\.id))
        if !removed.isEmpty { save(removedIDs.union(removed)) }
    }

    /// Returns once the diary matches Health. Calls during a run share one follow-up run.
    func sync() async {
        if let running {
            needsAnotherRun = true
            return await running.value
        }
        let task = Task {
            repeat {
                needsAnotherRun = false
                await syncOnce()
            } while needsAnotherRun
            running = nil
        }
        running = task
        await task.value
    }

    private func syncOnce() async {
        guard isActive, let start = defaults.object(forKey: Self.startKey) as? Date else { return }
        let asked = scan
        guard let changes = await reader.waterChanges(since: defaults.data(forKey: Self.anchorKey), from: start),
              asked == scan, isActive else { return }
        let removed = removedIDs
        // Moving the anchor past drinks the diary could not save would lose them.
        guard store.applyHealthImport(
            adding: changes.added.filter { !removed.contains($0.id) }, deleting: changes.deleted
        ) else { return }
        defaults.set(changes.anchor, forKey: Self.anchorKey)
        if !removed.isDisjoint(with: changes.deleted) { save(removed.subtracting(changes.deleted)) }
    }

    private var removedIDs: Set<UUID> {
        Set((defaults.stringArray(forKey: Self.removedKey) ?? []).compactMap(UUID.init(uuidString:)))
    }

    private func save(_ removed: Set<UUID>) {
        defaults.set(removed.map(\.uuidString).sorted(), forKey: Self.removedKey)
    }
}
