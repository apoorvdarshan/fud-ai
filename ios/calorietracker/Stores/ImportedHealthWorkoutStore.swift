import Foundation

@Observable
final class ImportedHealthWorkoutStore {
    struct PersistedState: Codable, Equatable {
        var version = 1
        var workouts: [ImportedHealthWorkout] = []
    }

    /// The time is saved with the workouts, so a restored backup asks again from where it left off.
    struct COROSState: Codable, Equatable {
        var workouts: [ImportedHealthWorkout] = []
        /// When everything up to then had come in.
        var syncedAt: Date?
    }

    static let defaultStorageKey = "fudai.health.workouts.imported.v1"
    static let corosStorageKey = "fudai.coros.workouts.v1"

    /// Every imported workout once: Apple Health's, and COROS's that aren't among them.
    private(set) var workouts: [ImportedHealthWorkout] = []

    /// Apart from COROS's, because a sync with Health removes what Health no longer has.
    private var healthWorkouts: [ImportedHealthWorkout] = [] { didSet { merge() } }
    private(set) var coros = COROSState() { didSet { merge() } }

    var showsCOROS: Bool { workouts.contains { $0.corosID != nil } }

    private let defaults: UserDefaults
    private let storageKey: String

    init(defaults: UserDefaults = .standard, storageKey: String = ImportedHealthWorkoutStore.defaultStorageKey) {
        self.defaults = defaults
        self.storageKey = storageKey
        load()
    }

    var sortedWorkouts: [ImportedHealthWorkout] {
        workouts.sorted {
            if $0.diaryDateKey == $1.diaryDateKey {
                return $0.startedAt > $1.startedAt
            }
            return $0.diaryDateKey > $1.diaryDateKey
        }
    }

    func workouts(on date: Date, calendar: Calendar = .current) -> [ImportedHealthWorkout] {
        let key = StrengthWorkoutDate.key(for: calendar.startOfDay(for: date), calendar: calendar)
        return workouts
            .filter { $0.diaryDateKey == key }
            .sorted { $0.startedAt < $1.startedAt }
    }

    func workouts(from start: Date, through end: Date, calendar: Calendar = .current) -> [ImportedHealthWorkout] {
        workouts.filter {
            let day = calendar.startOfDay(for: $0.calendarDiaryDate)
            return day >= calendar.startOfDay(for: start) && day <= calendar.startOfDay(for: end)
        }
        .sorted {
            if $0.diaryDateKey == $1.diaryDateKey {
                return $0.startedAt < $1.startedAt
            }
            return $0.diaryDateKey < $1.diaryDateKey
        }
    }

    func importWorkouts(_ imported: [ImportedHealthWorkout]) {
        guard !imported.isEmpty else { return }
        upsert(imported, changed: false)
    }

    /// Upserts HealthKit rows and removes local workouts in the queried window
    /// whose UUIDs no longer exist in Health (deletions / permission expansion).
    /// Of the copies two apps recorded of one workout, only one is kept.
    func synchronize(with fetched: [ImportedHealthWorkout], queryStart: Date, calendar: Calendar = .current) {
        let imported = Self.withoutDuplicates(fetched, stored: Set(healthWorkouts.map(\.id)))
        let fetchedIDs = Set(imported.map(\.id))
        let removedStale = healthWorkouts.contains {
            $0.startedAt >= queryStart && !fetchedIDs.contains($0.id)
        }
        if removedStale {
            healthWorkouts.removeAll { $0.startedAt >= queryStart && !fetchedIDs.contains($0.id) }
        }
        guard !imported.isEmpty || removedStale else { return }
        upsert(imported, changed: removedStale)
    }

    /// Share of the longer workout two workouts must have in common to be one recorded twice.
    static let duplicateSharedFraction = 0.8

    /// Whether `a` and `b` are one workout recorded twice, typically by the watch's app and an app
    /// that copies from it (Garmin Connect and Strava). One person cannot do two workouts at once,
    /// so the app and the activity do not matter. Same rule as Android's `isSameWorkout`.
    static func isSameWorkout(_ a: ImportedHealthWorkout, _ b: ImportedHealthWorkout) -> Bool {
        let shared = min(a.endedAt, b.endedAt).timeIntervalSince(max(a.startedAt, b.startedAt))
        guard shared > 0 else { return false }
        let longer = max(a.endedAt.timeIntervalSince(a.startedAt), b.endedAt.timeIntervalSince(b.startedAt))
        return shared >= duplicateSharedFraction * longer
    }

    /// `workouts` with one row per workout, in their original order. A row already in the app
    /// stays, so it does not switch apps when a copy arrives; then one with calories, then the
    /// earlier start.
    static func withoutDuplicates(_ workouts: [ImportedHealthWorkout], stored: Set<UUID> = []) -> [ImportedHealthWorkout] {
        var kept: [ImportedHealthWorkout] = []
        for candidate in workouts.sorted(by: { a, b in
            let aStored = stored.contains(a.id), bStored = stored.contains(b.id)
            if aStored != bStored { return aStored }
            if (a.totalEnergyBurned == nil) != (b.totalEnergyBurned == nil) { return a.totalEnergyBurned != nil }
            if a.startedAt != b.startedAt { return a.startedAt < b.startedAt }
            return a.id.uuidString < b.id.uuidString
        }) where !kept.contains(where: { isSameWorkout($0, candidate) }) {
            kept.append(candidate)
        }
        let keptIDs = Set(kept.map(\.id))
        return workouts.filter { keptIDs.contains($0.id) }
    }

    // MARK: - COROS

    /// Saves what COROS has for the days `first` through `last` (yyyy-MM-dd). With `replacing`, a
    /// workout of those days that isn't there any more is removed.
    func saveCOROS(_ imported: [ImportedHealthWorkout], from first: String, through last: String, replacing: Bool) {
        var ids = Set<UUID>()
        // One row each, also when a reply lists a workout twice.
        let imported = imported.filter { ids.insert($0.id).inserted }
        var state = coros
        state.workouts.removeAll { ids.contains($0.id) || (replacing && (first...last).contains($0.diaryDateKey)) }
        state.workouts += imported
        setCOROS(state)
    }

    func markCOROSSynced(at date: Date?) {
        var state = coros
        state.syncedAt = date
        setCOROS(state)
    }

    func removeCOROSWorkouts() { setCOROS(COROSState()) }

    private func setCOROS(_ state: COROSState) {
        guard state != coros else { return }
        coros = state
        if state == COROSState() {
            defaults.removeObject(forKey: Self.corosStorageKey)
        } else if let data = try? JSONEncoder().encode(state) {
            defaults.set(data, forKey: Self.corosStorageKey)
        }
    }

    private func merge() {
        workouts = Self.merged(health: healthWorkouts, coros: coros.workouts)
    }

    /// One row per workout. Where both have it Health's stays, and takes the distance and calories
    /// it lacks from COROS.
    static func merged(health: [ImportedHealthWorkout], coros: [ImportedHealthWorkout]) -> [ImportedHealthWorkout] {
        guard !coros.isEmpty else { return health }
        var all = health
        var taken = Set<Int>()
        // Those with a time first: they are certain, a match by day and length isn't.
        for workout in coros.filter({ $0.hasUnknownTime != true }) + coros.filter({ $0.hasUnknownTime == true }) {
            guard let index = health.indices.first(where: { !taken.contains($0) && isSameCOROSWorkout(workout, health[$0]) }) else {
                all.append(workout)
                continue
            }
            taken.insert(index)
            if all[index].distance == nil { all[index].distanceMeters = workout.distanceMeters }
            if all[index].totalEnergyBurned == nil { all[index].totalEnergyBurned = workout.totalEnergyBurned }
        }
        return all
    }

    private static func isSameCOROSWorkout(_ coros: ImportedHealthWorkout, _ health: ImportedHealthWorkout) -> Bool {
        guard coros.hasUnknownTime == true else { return isSameWorkout(coros, health) }
        guard coros.diaryDateKey == health.diaryDateKey else { return false }
        let isSameKind = coros.activityTypeRaw == health.activityTypeRaw
            || (coros.cardioSport != nil && coros.cardioSport != .other && coros.cardioSport == health.cardioSport)
        let lengths = (Double(coros.durationSeconds), Double(health.durationSeconds))
        return isSameKind && abs(lengths.0 - lengths.1) <= 0.1 * max(lengths.0, lengths.1)
    }

    private func upsert(_ imported: [ImportedHealthWorkout], changed alreadyChanged: Bool) {
        var changed = alreadyChanged
        var stored = healthWorkouts
        for workout in imported {
            if let index = stored.firstIndex(where: { $0.id == workout.id }) {
                if stored[index] != workout {
                    stored[index] = workout
                    changed = true
                }
            } else {
                stored.append(workout)
                changed = true
            }
        }
        guard changed else { return }
        healthWorkouts = stored
        save()
    }

    func reloadFromDefaults() {
        healthWorkouts = []
        coros = COROSState()
        load()
    }

    func clearAll() {
        healthWorkouts = []
        defaults.removeObject(forKey: storageKey)
        removeCOROSWorkouts()
    }

    private func load() {
        if let data = defaults.data(forKey: Self.corosStorageKey),
           let state = try? JSONDecoder().decode(COROSState.self, from: data) {
            coros = state
        }
        guard let data = defaults.data(forKey: storageKey),
              let state = try? JSONDecoder().decode(PersistedState.self, from: data),
              state.version == 1
        else { return }
        // Copies saved before duplicates were removed, including ones older than the sync window.
        healthWorkouts = Self.withoutDuplicates(state.workouts)
    }

    private func save() {
        let state = PersistedState(workouts: healthWorkouts)
        guard let data = try? JSONEncoder().encode(state) else { return }
        defaults.set(data, forKey: storageKey)
    }
}
