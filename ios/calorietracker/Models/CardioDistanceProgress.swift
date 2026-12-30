import Foundation

/// One workout with a distance, logged by hand or imported.
struct CardioDistanceEntry: Equatable {
    let sport: CardioSport
    let day: Date
    let meters: Double
    /// Nil when only the distance is known; it then counts for the week's distance, not its pace.
    let seconds: Double?
}

struct CardioDistanceWeek: Identifiable, Equatable {
    let start: Date
    var meters = 0.0
    /// Distance and time of the workouts that have both.
    var timedMeters = 0.0
    var timedSeconds = 0.0

    var id: Date { start }

    func rate(_ rate: CardioRate, metric: Bool) -> Double? {
        CardioDistance.rateValue(rate, meters: timedMeters, seconds: timedSeconds, metric: metric)
    }
}

/// The numbers of Progress's Distance section, by the rules in shared/cardio/README.md.
enum CardioDistanceProgress {
    /// Whether there is a workout with a distance in the last year.
    static func isAvailable(
        plans: [String: StrengthWorkoutDayPlan], sessions: [StrengthWorkoutSession], imported: [ImportedHealthWorkout],
        now: Date = .now, calendar: Calendar = .current
    ) -> Bool {
        // Most people have none: look for any distance before working out the days.
        guard plans.values.contains(where: { $0.exercises.contains { $0.distanceMeters != nil } })
            || sessions.contains(where: { $0.exercises.contains { $0.distanceMeters != nil } })
            || imported.contains(where: { $0.distanceMeters != nil })
        else { return false }
        return !lastYear(entries(plans: plans, sessions: sessions, imported: imported, now: now, calendar: calendar), now: now, calendar: calendar).isEmpty
    }

    /// Every workout with a distance up to today, one that was also imported only once.
    static func entries(
        plans: [String: StrengthWorkoutDayPlan], sessions: [StrengthWorkoutSession], imported: [ImportedHealthWorkout],
        now: Date = .now, calendar: Calendar = .current
    ) -> [CardioDistanceEntry] {
        let today = calendar.startOfDay(for: now)
        func day(_ key: String) -> Date? {
            StrengthWorkoutDate.date(for: key, calendar: calendar).flatMap { $0 <= today ? $0 : nil }
        }

        var logged: [CardioDistanceEntry] = []
        for (key, plan) in plans {
            guard let day = day(key) else { continue }
            logged += plan.exercises.compactMap { exercise in
                guard let sport = exercise.cardioSport, let meters = exercise.distance else { return nil }
                return CardioDistanceEntry(sport: sport, day: day, meters: meters, seconds: exercise.savedSeconds)
            }
        }
        // The diary is what is edited; a completed workout only speaks for a day the diary no longer has.
        let completed = Dictionary(grouping: sessions.filter { plans[$0.stableDiaryDateKey] == nil }, by: \.stableDiaryDateKey)
        for (key, sessions) in completed {
            guard let day = day(key), let session = sessions.max(by: {
                ($0.healthSyncVersion ?? 0, $0.completedAt) < ($1.healthSyncVersion ?? 0, $1.completedAt)
            }) else { continue }
            logged += session.exercises.compactMap { exercise in
                guard let sport = exercise.cardioSport, let meters = exercise.distance else { return nil }
                return CardioDistanceEntry(sport: sport, day: day, meters: meters, seconds: exercise.durationSeconds)
            }
        }

        let recorded = imported.compactMap { workout -> CardioDistanceEntry? in
            guard let sport = workout.cardioSport, let meters = workout.distance, let day = day(workout.diaryDateKey) else { return nil }
            return CardioDistanceEntry(sport: sport, day: day, meters: meters, seconds: Double(workout.durationSeconds))
        }
        // An imported workout stands for one logged by hand, so a second run of the same length stays.
        for workout in recorded {
            let match = logged.indices
                .filter {
                    logged[$0].sport == workout.sport && logged[$0].day == workout.day
                        && abs(logged[$0].meters - workout.meters) <= workout.meters * 0.1
                }
                .min { abs(logged[$0].meters - workout.meters) < abs(logged[$1].meters - workout.meters) }
            if let match { logged.remove(at: match) }
        }
        return (logged + recorded).sorted { $0.day < $1.day }
    }

    static func lastYear(_ entries: [CardioDistanceEntry], now: Date = .now, calendar: Calendar = .current) -> [CardioDistanceEntry] {
        let start = calendar.date(byAdding: .year, value: -1, to: calendar.startOfDay(for: now)) ?? .distantPast
        return entries.filter { $0.day >= start }
    }

    /// The sports of the last year, the one with the most workouts first.
    static func sports(_ entries: [CardioDistanceEntry], now: Date = .now, calendar: Calendar = .current) -> [CardioSport] {
        let counts = Dictionary(grouping: lastYear(entries, now: now, calendar: calendar), by: \.sport).mapValues(\.count)
        // `allCases` order breaks ties.
        return CardioSport.allCases.enumerated().filter { counts[$0.element] != nil }
            .sorted { (-(counts[$0.element] ?? 0), $0.offset) < (-(counts[$1.element] ?? 0), $1.offset) }
            .map(\.element)
    }

    /// Every week `range` touches, whole, from the first one with a workout on. Weeks without one are there with 0.
    static func weeks(
        _ entries: [CardioDistanceEntry], sport: CardioSport, in range: ClosedRange<Date>, calendar: Calendar
    ) -> [CardioDistanceWeek] {
        var byWeek: [Date: CardioDistanceWeek] = [:]
        let first = weekStart(range.lowerBound, calendar), last = weekStart(range.upperBound, calendar)
        for entry in entries where entry.sport == sport {
            let start = weekStart(entry.day, calendar)
            guard start >= first, start <= last else { continue }
            var week = byWeek[start] ?? CardioDistanceWeek(start: start)
            week.meters += entry.meters
            if let seconds = entry.seconds, seconds.isFinite, seconds > 0 {
                week.timedMeters += entry.meters
                week.timedSeconds += seconds
            }
            byWeek[start] = week
        }
        guard var start = byWeek.keys.min() else { return [] }
        var weeks: [CardioDistanceWeek] = []
        while start <= last {
            weeks.append(byWeek[start] ?? CardioDistanceWeek(start: start))
            guard let next = calendar.date(byAdding: .weekOfYear, value: 1, to: start) else { break }
            start = weekStart(next, calendar)
        }
        return weeks
    }

    /// This week's meters, and the average of the four weeks before with empty weeks as 0.
    static func comparison(
        _ entries: [CardioDistanceEntry], sport: CardioSport, now: Date = .now, calendar: Calendar
    ) -> (thisWeek: Double, average: Double) {
        let thisWeek = weekStart(now, calendar)
        let earliest = calendar.date(byAdding: .weekOfYear, value: -4, to: thisWeek).map { weekStart($0, calendar) } ?? thisWeek
        let ofSport = entries.filter { $0.sport == sport }
        return (
            ofSport.filter { $0.day >= thisWeek }.reduce(0) { $0 + $1.meters },
            ofSport.filter { $0.day >= earliest && $0.day < thisWeek }.reduce(0) { $0 + $1.meters } / 4
        )
    }

    private static func weekStart(_ date: Date, _ calendar: Calendar) -> Date {
        calendar.dateInterval(of: .weekOfYear, for: date)?.start ?? calendar.startOfDay(for: date)
    }
}
