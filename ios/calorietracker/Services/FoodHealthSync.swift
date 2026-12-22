import Foundation

/// Where food is written: HealthKitManager in the app, a stand-in in tests. Each call takes its
/// turn among the changes to the same entry, and acts only on Fud AI's own samples.
protocol FoodHealthWriter: AnyObject {
    @discardableResult
    func writeNutrition(for entry: FoodEntry) -> Task<Void, Never>
    func updateNutrition(for entry: FoodEntry)
    func deleteNutrition(entryID: UUID)
    /// Removes the entry's samples and writes them again, for a caller already in the entry's turn.
    func replaceNutrition(for entry: FoodEntry) async -> Bool
}

/// Keeps Apple Health in step with the food diary, and holds planned food (#840) back from it
/// until its day comes.
///
/// Every entry that lies on a later day is remembered by id, however it got into the diary:
/// added by hand, moved, imported or restored. Once its day has come it is written and forgotten.
/// The write replaces whatever Health has for the entry, so a second try never leaves two copies.
/// An entry that was deleted or moved further ahead before then is not written.
final class FoodHealthSync {
    /// Starts with "healthKit", which keeps it out of iCloud backups: what is in Health belongs
    /// to this phone. A restored diary's planned food is remembered again from the diary itself.
    static let awaitingKey = "healthKitPlannedFood"

    private let store: FoodStore
    private let writer: FoodHealthWriter
    private let defaults: UserDefaults
    private let now: () -> Date

    init(
        store: FoodStore,
        writer: FoodHealthWriter,
        defaults: UserDefaults = .standard,
        now: @escaping () -> Date = Date.init
    ) {
        self.store = store
        self.writer = writer
        self.defaults = defaults
        self.now = now
    }

    /// Food whose day had not come when it was last looked at, and that Health does not have yet.
    var awaitingIDs: Set<UUID> {
        Set((defaults.stringArray(forKey: Self.awaitingKey) ?? []).compactMap(UUID.init(uuidString:)))
    }

    private func setAwaiting(_ ids: Set<UUID>) {
        guard ids != awaitingIDs else { return }
        if ids.isEmpty {
            defaults.removeObject(forKey: Self.awaitingKey)
        } else {
            defaults.set(ids.map(\.uuidString).sorted(), forKey: Self.awaitingKey)
        }
    }

    private func isPlanned(_ entry: FoodEntry) -> Bool {
        MealPlanning.isPlanned(entry.timestamp, now: now())
    }

    // MARK: - Changes to the diary

    /// Called after every change to the diary, a restore included, so no planned food is missed.
    func diaryChanged() {
        // An unreadable diary would make every remembered entry look deleted.
        guard !store.isPersistenceBlocked else { return }
        let planned = Set(store.plannedEntries.map(\.id))
        let awaiting = awaitingIDs
        guard !planned.isEmpty || !awaiting.isEmpty else { return }
        let gone = awaiting.isEmpty ? [] : awaiting.subtracting(store.entries.map(\.id))
        setAwaiting(awaiting.union(planned).subtracting(gone))
    }

    func entryAdded(_ entry: FoodEntry) {
        guard !isPlanned(entry) else { return }
        writer.writeNutrition(for: entry)
    }

    /// Food moved from today to a later day comes out of Health again.
    func entryUpdated(_ entry: FoodEntry) {
        if isPlanned(entry) {
            writer.deleteNutrition(entryID: entry.id)
        } else {
            setAwaiting(awaitingIDs.subtracting([entry.id]))
            writer.updateNutrition(for: entry)
        }
    }

    func entryDeleted(_ id: UUID) {
        writer.deleteNutrition(entryID: id)
    }

    // MARK: - When the day comes

    /// Food that Health may get from the one-time copy of the whole diary: eaten, and not about
    /// to be written by `writeDueFood` as well.
    var entriesToCopy: [FoodEntry] {
        let awaiting = awaitingIDs
        guard !awaiting.isEmpty else { return store.loggedEntries }
        return store.loggedEntries.filter { !awaiting.contains($0.id) }
    }

    /// Writes the planned food whose day has come. Run when the app starts or comes to the front
    /// and when the day changes. A write Health refuses is tried again the next time.
    func writeDueFood() async {
        guard !store.isPersistenceBlocked else { return }
        diaryChanged()
        let awaiting = awaitingIDs
        guard !awaiting.isEmpty else { return }
        let due = store.entries.filter { awaiting.contains($0.id) && !isPlanned($0) }
        guard !due.isEmpty else { return }
        // Nothing is written with Health off, and it is not made up for later, as for other food.
        guard defaults.bool(forKey: "healthKitEnabled") else {
            setAwaiting(awaiting.subtracting(due.map(\.id)))
            return
        }
        for id in Set(due.map(\.id)) {
            await HealthKitManager.enqueueNutritionOperation(for: id) { [self] in
                // Looked at again when its turn comes: it can have been written, edited, moved
                // or deleted while earlier changes to it ran.
                guard awaitingIDs.contains(id),
                      let entry = store.entries.last(where: { $0.id == id }), !isPlanned(entry),
                      await writer.replaceNutrition(for: entry) else { return }
                setAwaiting(awaitingIDs.subtracting([id]))
            }.value
        }
    }
}
