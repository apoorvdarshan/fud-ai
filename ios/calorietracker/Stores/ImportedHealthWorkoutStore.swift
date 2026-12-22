import Foundation

@Observable
final class ImportedHealthWorkoutStore {
    struct PersistedState: Codable, Equatable {
        var version = 1
        var workouts: [ImportedHealthWorkout] = []
    }

    static let defaultStorageKey = "fudai.health.workouts.imported.v1"

    private(set) var workouts: [ImportedHealthWorkout] = []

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
        let imported = Self.withoutDuplicates(fetched, stored: Set(workouts.map(\.id)))
        let fetchedIDs = Set(imported.map(\.id))
        let removedStale = workouts.contains {
            $0.startedAt >= queryStart && !fetchedIDs.contains($0.id)
        }
        if removedStale {
            workouts.removeAll { $0.startedAt >= queryStart && !fetchedIDs.contains($0.id) }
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

    private func upsert(_ imported: [ImportedHealthWorkout], changed alreadyChanged: Bool) {
        var changed = alreadyChanged
        for workout in imported {
            if let index = workouts.firstIndex(where: { $0.id == workout.id }) {
                if workouts[index] != workout {
                    workouts[index] = workout
                    changed = true
                }
            } else {
                workouts.append(workout)
                changed = true
            }
        }
        if changed { save() }
    }

    func reloadFromDefaults() {
        workouts = []
        load()
    }

    func clearAll() {
        workouts = []
        defaults.removeObject(forKey: storageKey)
    }

    private func load() {
        guard let data = defaults.data(forKey: storageKey),
              let state = try? JSONDecoder().decode(PersistedState.self, from: data),
              state.version == 1
        else { return }
        // Copies saved before duplicates were removed, including ones older than the sync window.
        workouts = Self.withoutDuplicates(state.workouts)
    }

    private func save() {
        let state = PersistedState(workouts: workouts)
        guard let data = try? JSONEncoder().encode(state) else { return }
        defaults.set(data, forKey: storageKey)
    }
}
