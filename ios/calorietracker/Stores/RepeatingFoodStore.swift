import Foundation

/// Foods that log themselves on a schedule (#805). They live in their own blob, apart
/// from the diary, and are part of an iCloud backup like the rest of UserDefaults.
///
/// The app cannot run in the background for this, so `logDueFoods` adds what is due
/// each time the app becomes active, and after a food is added, rescheduled or resumed,
/// or a skip is undone.
@Observable
final class RepeatingFoodStore {
    static let storageKey = "repeatingFoods"

    private(set) var foods: [RepeatingFood] = []
    private let defaults: UserDefaults
    private let foodsBlob: PersistedBlobGuard
    /// The bytes this store last read or wrote. A difference means a restore or a reset
    /// replaced them, and the copy in memory must not be logged from or saved back.
    @ObservationIgnored private var lastSeenBlob: Data?

    /// True while an unreadable blob is on disk without a backup copy.
    var isPersistenceBlocked: Bool { foodsBlob.isWriteBlocked }

    init(defaults: UserDefaults = .standard, corruptBackupDirectory: URL? = nil) {
        self.defaults = defaults
        self.foodsBlob = PersistedBlobGuard(
            defaults: defaults,
            key: Self.storageKey,
            backupDirectory: corruptBackupDirectory
        )
        load(isInitialLoad: true)
    }

    /// Reads the foods again after an iCloud restore or Delete All Data replaced them.
    func reloadFromDefaults() {
        load(isInitialLoad: false)
    }

    // MARK: - Changes

    /// Starts repeating `entry`. Nothing is logged for the part of today that has passed,
    /// so repeating a food logged this morning does not log it a second time today.
    @discardableResult
    func add(
        _ entry: FoodEntry,
        weekdays: Set<Int>,
        minuteOfDay: Int,
        mealType: MealType,
        loggingInto foodStore: FoodStore,
        now: Date = .now,
        calendar: Calendar = .current
    ) -> RepeatingFood? {
        reloadIfChangedElsewhere()
        guard !RepeatingFoodRules.validWeekdays(weekdays).isEmpty else { return nil }
        let id = UUID()
        var template = RepeatingFoodRules.template(from: entry, id: id, mealType: mealType)
        // A photo just added on the edit page has no file yet.
        let newPhotos = foodStore.movePhotosToFiles(&template)
        guard let food = RepeatingFood(
            id: id,
            food: template,
            weekdays: weekdays,
            minuteOfDay: minuteOfDay,
            lastLoggedDay: RepeatingFoodRules.startingLastLoggedDay(minuteOfDay: minuteOfDay, now: now, calendar: calendar),
            sourceEntryID: entry.id
        ) else { return nil }
        guard change({ $0.append(food) }) else {
            foodStore.deleteUnusedPhotos(newPhotos)
            return nil
        }
        logDueFoods(into: foodStore, now: now, calendar: calendar)
        return food
    }

    /// Changes the days, time or meal. New days or a new time start counting again from
    /// now, so no earlier day is filled in under the new schedule.
    @discardableResult
    func updateSchedule(
        id: UUID,
        weekdays: Set<Int>,
        minuteOfDay: Int,
        mealType: MealType,
        loggingInto foodStore: FoodStore,
        now: Date = .now,
        calendar: Calendar = .current
    ) -> Bool {
        reloadIfChangedElsewhere()
        guard var food = foods.first(where: { $0.id == id }) else { return false }
        let previousDays = food.weekdays
        let previousMinute = food.minuteOfDay
        guard food.setSchedule(weekdays: weekdays, minuteOfDay: minuteOfDay) else { return false }
        food.food.mealType = mealType
        if food.weekdays != previousDays || food.minuteOfDay != previousMinute {
            restart(&food, now: now, calendar: calendar)
        }
        guard change({ $0.replace(food) }) else { return false }
        logDueFoods(into: foodStore, now: now, calendar: calendar)
        return true
    }

    /// Pauses or resumes. Resuming starts counting again from now, so the paused days
    /// are not filled in afterwards.
    @discardableResult
    func setPaused(
        _ paused: Bool,
        id: UUID,
        loggingInto foodStore: FoodStore,
        now: Date = .now,
        calendar: Calendar = .current
    ) -> Bool {
        reloadIfChangedElsewhere()
        guard var food = foods.first(where: { $0.id == id }) else { return false }
        guard food.isPaused != paused else { return true }
        food.isPaused = paused
        if !paused { restart(&food, now: now, calendar: calendar) }
        guard change({ $0.replace(food) }) else { return false }
        if !paused { logDueFoods(into: foodStore, now: now, calendar: calendar) }
        return true
    }

    /// Leaves out the next day the food would be logged on, and returns that day.
    @discardableResult
    func skipNext(id: UUID, now: Date = .now, calendar: Calendar = .current) -> RepeatingDay? {
        reloadIfChangedElsewhere()
        guard var food = foods.first(where: { $0.id == id }), !food.isPaused,
              let day = RepeatingFoodRules.nextOccurrence(for: food, now: now, calendar: calendar)
        else { return nil }
        food.skippedDays.insert(day)
        return change({ $0.replace(food) }) ? day : nil
    }

    /// Takes back a skip, and logs that day at once if its time has already passed, as Android does.
    @discardableResult
    func undoSkip(
        id: UUID,
        day: RepeatingDay,
        loggingInto foodStore: FoodStore,
        now: Date = .now,
        calendar: Calendar = .current
    ) -> Bool {
        reloadIfChangedElsewhere()
        guard var food = foods.first(where: { $0.id == id }), food.skippedDays.contains(day) else { return false }
        food.skippedDays.remove(day)
        guard change({ $0.replace(food) }) else { return false }
        logDueFoods(into: foodStore, now: now, calendar: calendar)
        return true
    }

    /// Stops repeating. Entries already in the diary stay there, with their photos.
    @discardableResult
    func remove(id: UUID, sharingPhotosWith foodStore: FoodStore) -> Bool {
        reloadIfChangedElsewhere()
        guard let food = foods.first(where: { $0.id == id }) else { return false }
        guard change({ foods in foods.removeAll { $0.id == id } }) else { return false }
        foodStore.deleteUnusedPhotos(food.food.allImageFilenames)
        return true
    }

    // MARK: - Photos

    /// The photo files the repeating foods saved in `defaults` use. Nil when they cannot all
    /// be read: any photo may then still be in use.
    static func photoFilenames(in defaults: UserDefaults) -> Set<String>? {
        guard let stored = defaults.object(forKey: storageKey) else { return [] }
        guard let data = stored as? Data,
              let foods = try? JSONDecoder().decode([RepeatingFood].self, from: data) else { return nil }
        return Set(foods.flatMap(\.food.allImageFilenames))
    }

    /// Foods made before photos were kept take them from the entry they were made from, if it
    /// is still in the diary. Each food looks once.
    private func takeMissingPhotos(from foodStore: FoodStore) {
        guard foods.contains(where: { !$0.photosTaken }), !foodStore.isPersistenceBlocked else { return }
        _ = change { foods in
            for index in foods.indices where !foods[index].photosTaken {
                let sourceID = foods[index].sourceEntryID
                foods[index].takePhotos(from: foodStore.entries.first {
                    $0.id == sourceID && !$0.allImageFilenames.isEmpty
                })
            }
        }
    }

    // MARK: - Logging

    /// Adds every entry that is due to the diary through `FoodStore.addEntry`, the same
    /// path as a food logged by hand, and returns how many were added. Each entry's id
    /// comes from its food and day, a day whose id is already in the diary is left
    /// alone, and the last-logged days are saved in the same pass, so calling this
    /// twice adds nothing the second time.
    @discardableResult
    func logDueFoods(into foodStore: FoodStore, now: Date = .now, calendar: Calendar = .current) -> Int {
        reloadIfChangedElsewhere()
        guard !foods.isEmpty, !isPersistenceBlocked else { return 0 }
        takeMissingPhotos(from: foodStore)
        var updated = foods
        let result = RepeatingFoodRules.logDue(
            &updated,
            existingEntryIDs: Set(foodStore.entries.map(\.id)),
            now: now,
            calendar: calendar,
            add: { foodStore.addEntry($0) }
        )
        if result.changed {
            foods = updated
            save()
        }
        return result.added
    }

    /// The repeating food behind a diary entry: the one that logged it, or the one that
    /// was made from it. An entry moved to another day keeps its repeating food; a copy
    /// of it is a new entry with a new id and has none.
    func repeatingFood(for entry: FoodEntry, calendar: Calendar = .current) -> RepeatingFood? {
        guard !foods.isEmpty else { return nil }
        if let linkedID = entry.repeatingFoodID, let linked = foods.first(where: { $0.id == linkedID }) {
            return linked
        }
        if let source = foods.first(where: { $0.sourceEntryID == entry.id }) { return source }
        guard RepeatingFoodRules.mayBeLegacyEntry(entry) else { return nil }
        let day = RepeatingDay(entry.timestamp, calendar: calendar)
        if let exact = foods.first(where: { RepeatingFoodRules.entryID(foodID: $0.id, day: day) == entry.id }) {
            return exact
        }
        // A time-zone change or an edit in an older build may have shifted the date.
        // Bound the work for entries whose original schedule has since been deleted.
        for distance in 1...RepeatingFoodRules.catchUpLimitDays {
            for candidate in [day.adding(days: -distance), day.adding(days: distance)] {
                if let match = foods.first(where: {
                    candidate <= $0.lastLoggedDay && RepeatingFoodRules.entryID(foodID: $0.id, day: candidate) == entry.id
                }) { return match }
            }
        }
        return nil
    }

    // MARK: - Internals

    /// Counts from now, as for a new food, but never back over a day already logged, so an
    /// entry deleted from that day stays deleted.
    private func restart(_ food: inout RepeatingFood, now: Date, calendar: Calendar) {
        let start = RepeatingFoodRules.startingLastLoggedDay(minuteOfDay: food.minuteOfDay, now: now, calendar: calendar)
        let day = max(food.lastLoggedDay, start)
        food.lastLoggedDay = day
        food.skippedDays = food.skippedDays.filter { $0 > day && food.weekdays.contains($0.isoWeekday) }
    }

    /// Applies `edit` and saves it. A refused save puts the previous foods back.
    private func change(_ edit: (inout [RepeatingFood]) -> Void) -> Bool {
        guard !isPersistenceBlocked else { return false }
        let previous = foods
        var edited = foods
        edit(&edited)
        foods = edited
        guard save() else {
            foods = previous
            return false
        }
        return true
    }

    @discardableResult
    private func save() -> Bool {
        guard foodsBlob.save(foods) else { return false }
        lastSeenBlob = defaults.data(forKey: Self.storageKey)
        return true
    }

    private func reloadIfChangedElsewhere() {
        guard defaults.data(forKey: Self.storageKey) != lastSeenBlob else { return }
        load(isInitialLoad: false)
    }

    private func load(isInitialLoad: Bool) {
        lastSeenBlob = defaults.data(forKey: Self.storageKey)
        switch foodsBlob.loadList(RepeatingFood.self) {
        case .missing:
            foods = []
        case .decoded(let decoded, _):
            foods = decoded
        case .corrupt:
            // The unreadable bytes are backed up, or writes stay blocked until they are.
            if isInitialLoad { foods = [] }
        }
    }
}
private extension Array where Element == RepeatingFood {
    /// Puts `food` in the place of the one with its id.
    mutating func replace(_ food: RepeatingFood) {
        guard let index = firstIndex(where: { $0.id == food.id }) else { return }
        self[index] = food
    }
}
