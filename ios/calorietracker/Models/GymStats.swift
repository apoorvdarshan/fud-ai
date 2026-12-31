import Foundation

nonisolated struct GymSet: Equatable, Sendable {
    /// Nil for a set without added weight.
    let weightKg: Double?
    let reps: Int

    var volumeKg: Double { (weightKg ?? 0) * Double(reps) }

    /// Epley, only up to 12 reps: above that it is a poor guess.
    var estimatedMaxKg: Double? {
        guard let weightKg, (1...12).contains(reps) else { return nil }
        return reps == 1 ? weightKg : weightKg * (1 + Double(reps) / 30)
    }
}

/// One exercise of a day's workout, with only the sets that count.
nonisolated struct GymExercise: Equatable, Sendable {
    let itemID: String
    let name: String
    /// How the lift history compares names.
    let normalizedName: String
    let muscles: [String]
    let sets: [GymSet]

    /// `StrengthExerciseLiftHistory.matches` with the name already normalized.
    func matches(itemID: String, normalizedName: String) -> Bool {
        itemID.isEmpty ? !normalizedName.isEmpty && normalizedName == self.normalizedName : itemID == self.itemID
    }
}

nonisolated struct GymDay: Equatable, Sendable {
    let date: Date
    let exercises: [GymExercise]
}

nonisolated struct GymWeek: Identifiable, Equatable, Sendable {
    let start: Date
    var workouts = 0
    var sets = 0
    var volumeKg = 0.0

    var id: Date { start }

    mutating func add(_ day: GymDay) {
        workouts += 1
        for set in day.exercises.lazy.flatMap(\.sets) {
            sets += 1
            volumeKg += set.volumeKg
        }
    }
}

nonisolated struct GymExerciseStats: Equatable, Sendable {
    enum ChartKind: String { case estimatedMax, reps }

    struct Point: Identifiable, Equatable, Sendable {
        let date: Date
        /// Kilograms, or reps when the exercise was never logged with a weight.
        let value: Double
        var id: Date { date }
    }

    struct SetRecord: Equatable, Sendable {
        let set: GymSet
        let date: Date
    }

    struct WeightRecord: Equatable, Sendable {
        let kg: Double
        let date: Date
    }

    var chart = ChartKind.reps
    var points: [Point] = []
    var heaviest: SetRecord?
    var bestEstimated: WeightRecord?
    var mostReps: SetRecord?
    var bestVolume: WeightRecord?
}

/// Stats of strength training over time, by the rules in shared/gym-stats/README.md.
/// Mirrors Android's GymStats.
nonisolated enum GymStats {
    static let table = "GymStats"
    static let poundsPerKilogram = 2.204_622_621_8

    static func set(weight: String, unit: String, reps: String) -> GymSet? {
        guard let reps = Int(reps.trimmingCharacters(in: .whitespaces)), reps > 0 else { return nil }
        let weight = Double(weight.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ",", with: "."))
            .flatMap { $0.isFinite && $0 > 0 ? $0 : nil }
        return GymSet(weightKg: weight.map { unit == WeightUnit.lbs.rawValue ? $0 / poundsPerKilogram : $0 }, reps: reps)
    }

    // MARK: - Weeks

    /// Every week `range` touches, whole, from the first one with a workout on. Weeks without one are there with 0.
    static func weeks(_ days: [GymDay], in range: ClosedRange<Date>, calendar: Calendar) -> [GymWeek] {
        let first = weekStart(range.lowerBound, calendar), last = weekStart(range.upperBound, calendar)
        guard let end = calendar.date(byAdding: .weekOfYear, value: 1, to: last) else { return [] }
        var byWeek: [Date: GymWeek] = [:]
        for day in days where day.date >= first && day.date < end {
            let start = weekStart(day.date, calendar)
            byWeek[start, default: GymWeek(start: start)].add(day)
        }
        guard var start = byWeek.keys.min() else { return [] }
        var weeks: [GymWeek] = []
        while start <= last {
            weeks.append(byWeek[start] ?? GymWeek(start: start))
            guard let next = calendar.date(byAdding: .weekOfYear, value: 1, to: start) else { break }
            start = weekStart(next, calendar)
        }
        return weeks
    }

    /// This week and the four before it, oldest first.
    static func comparison(_ days: [GymDay], now: Date = .now, calendar: Calendar) -> (thisWeek: GymWeek, before: [GymWeek]) {
        let current = weekStart(now, calendar)
        var weeks = (0...4).map { back in
            GymWeek(start: calendar.date(byAdding: .weekOfYear, value: -back, to: current).map { weekStart($0, calendar) } ?? current)
        }
        for day in days {
            let start = weekStart(day.date, calendar)
            if let index = weeks.firstIndex(where: { $0.start == start }) { weeks[index].add(day) }
        }
        return (weeks[0], weeks.dropFirst().reversed())
    }

    // MARK: - Muscles and exercises

    /// Sets of each main muscle in `range`.
    static func muscleSets(_ days: [GymDay], in range: ClosedRange<Date>) -> [String: Int] {
        var sets: [String: Int] = [:]
        for exercise in days.lazy.filter({ range.contains($0.date) }).flatMap(\.exercises) {
            for muscle in Set(exercise.muscles) { sets[muscle, default: 0] += exercise.sets.count }
        }
        return sets
    }

    /// The weeks `range` counts for: its days ÷ 7, at least one, from the first day ever logged and up to today,
    /// so someone who just started isn't averaged over weeks before that.
    static func weekCount(_ days: [GymDay], in range: ClosedRange<Date>, now: Date = .now, calendar: Calendar) -> Double {
        let start = max(range.lowerBound, days.first?.date ?? range.lowerBound)
        let end = min(range.upperBound, calendar.startOfDay(for: now))
        let count = calendar.dateComponents([.day], from: start, to: end).day ?? 0
        return max(1, Double(count + 1) / 7)
    }

    /// The exercises trained in `range`, the latest first, each as it was logged last.
    static func exercises(_ days: [GymDay], in range: ClosedRange<Date>) -> [(exercise: GymExercise, date: Date)] {
        var seen: Set<String> = []
        var found: [(exercise: GymExercise, date: Date)] = []
        for day in days.reversed() where range.contains(day.date) {
            for exercise in day.exercises {
                let key = exercise.itemID.isEmpty ? "name:\(exercise.normalizedName)" : "id:\(exercise.itemID)"
                guard key != "name:", seen.insert(key).inserted else { continue }
                found.append((exercise, day.date))
            }
        }
        return found
    }

    /// The chart and records of one exercise over everything in `days`, which are oldest first.
    static func exercise(itemID: String, normalizedName: String, in days: [GymDay]) -> GymExerciseStats {
        var stats = GymExerciseStats()
        var maxPoints: [GymExerciseStats.Point] = [], repPoints: [GymExerciseStats.Point] = []
        for day in days {
            let sets = day.exercises.lazy.filter { $0.matches(itemID: itemID, normalizedName: normalizedName) }.flatMap(\.sets)
            guard !sets.isEmpty else { continue }
            var bestMax: Double?, mostReps = 0, volume = 0.0
            // Only a better set replaces a record, so the earliest day keeps it on a tie.
            for set in sets {
                volume += set.volumeKg
                mostReps = max(mostReps, set.reps)
                if let estimate = set.estimatedMaxKg { bestMax = max(bestMax ?? 0, estimate) }
                if let kg = set.weightKg {
                    stats.chart = .estimatedMax
                    if (kg, set.reps) > (stats.heaviest?.set.weightKg ?? 0, stats.heaviest?.set.reps ?? 0) {
                        stats.heaviest = .init(set: set, date: day.date)
                    }
                }
                if stats.mostReps.map({ (set.reps, set.weightKg ?? 0) > ($0.set.reps, $0.set.weightKg ?? 0) }) ?? true {
                    stats.mostReps = .init(set: set, date: day.date)
                }
            }
            if let bestMax {
                maxPoints.append(.init(date: day.date, value: bestMax))
                if bestMax > stats.bestEstimated?.kg ?? 0 { stats.bestEstimated = .init(kg: bestMax, date: day.date) }
            }
            if volume > stats.bestVolume?.kg ?? 0 { stats.bestVolume = .init(kg: volume, date: day.date) }
            repPoints.append(.init(date: day.date, value: Double(mostReps)))
        }
        stats.points = stats.chart == .estimatedMax ? maxPoints : repPoints
        return stats
    }

    private static func weekStart(_ date: Date, _ calendar: Calendar) -> Date {
        calendar.dateInterval(of: .weekOfYear, for: date)?.start ?? calendar.startOfDay(for: date)
    }
}

extension GymStats {
    /// The counted sets of each day's workout up to today, oldest day first.
    /// `workouts` are the ones the lift history uses, by day key.
    static func days(
        workouts: [String: StrengthWorkoutSession], isCardio: (String) -> Bool, now: Date = .now, calendar: Calendar = .current
    ) -> [GymDay] {
        let today = calendar.startOfDay(for: now)
        var names: [String: String] = [:]
        return workouts.compactMap { key, workout -> GymDay? in
            let exercises = workout.exercises.compactMap { exercise -> GymExercise? in
                let sets = exercise.sets.compactMap { set(weight: $0.weight, unit: $0.weightUnit, reps: $0.reps) }
                guard !sets.isEmpty, !isCardio(exercise.itemID) else { return nil }
                let normalized = names[exercise.name] ?? StrengthExerciseLiftHistory.normalizedName(exercise.name)
                names[exercise.name] = normalized
                return GymExercise(
                    itemID: exercise.itemID, name: exercise.name, normalizedName: normalized,
                    muscles: exercise.targetMuscles, sets: sets
                )
            }
            guard !exercises.isEmpty, let date = StrengthWorkoutDate.date(for: key, calendar: calendar), date <= today else { return nil }
            return GymDay(date: date, exercises: exercises)
        }
        .sorted { $0.date < $1.date }
    }

    /// Whether there is a counted set in the last year.
    static func isAvailable(_ days: [GymDay], now: Date = .now, calendar: Calendar = .current) -> Bool {
        guard let last = days.last?.date,
              let start = calendar.date(byAdding: .year, value: -1, to: calendar.startOfDay(for: now))
        else { return false }
        return last >= start
    }

    // MARK: - Showing

    /// "82.5 kg"
    static func weight(_ kg: Double, unit: WeightUnit, decimals: Int = 1, locale: Locale = .current) -> String {
        let value = displayValue(kg, unit: unit)
        let number = value.formatted(.number.precision(.fractionLength(0...decimals)).rounded(rule: .toNearestOrAwayFromZero).locale(locale))
        return "\(number) \(unitName(unit))"
    }

    static func volume(_ kg: Double, unit: WeightUnit, locale: Locale = .current) -> String {
        weight(kg, unit: unit, decimals: 0, locale: locale)
    }

    static func displayValue(_ kg: Double, unit: WeightUnit) -> Double {
        unit == .kg ? kg : kg * poundsPerKilogram
    }

    private static func unitName(_ unit: WeightUnit) -> String {
        unit == .kg ? String(localized: "kg") : String(localized: "lbs")
    }
}
