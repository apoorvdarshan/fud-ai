import Foundation

/// Maintenance calories worked out from what actually happened: what was eaten, and
/// what the scale did over the same weeks. Energy that was eaten and did not turn
/// into weight was burned, so
///
///     maintenance = average intake − (weight change per day × 7,700 kcal per kg)
///
/// Weight is noisy from day to day (water, salt, time of day), so the change is the
/// slope of a line fitted through every weigh-in in the window, not the difference
/// between two of them, and the estimate comes with how far off it may be. Nothing
/// is reported from too little data, or from data that leaves it too uncertain.
struct EmpiricalMaintenance: Equatable {
    /// The best estimate: what the data says, weighed against the profile formula by
    /// how sure each is. With weeks of steady logging the data decides it.
    let calories: Int
    /// What the data alone says, before the formula is weighed in.
    let caloriesFromDataAlone: Int
    /// About two times in three the true figure is within this of `calories`.
    let margin: Int
    /// The days the estimate looks back over.
    let windowDays: Int
    /// Days in the window whose food diary looks complete.
    let completeDays: Int
    /// Days in the window with a weigh-in.
    let weighInDays: Int
    /// Weight change over the window as the fitted line has it, per week.
    let weeklyChangeKg: Double

    struct Day: Equatable {
        let date: Date
        let calories: Int
        /// False for a day with nothing logged, or too little to be the whole day.
        let isComplete: Bool
    }

    struct WeighIn: Equatable {
        let date: Date
        let kg: Double
    }

    /// The windows tried, in days. The one that pins today's figure down best is used.
    static let windows = [28, 42, 56, 90]
    /// Older weeks say less about today: someone may have started or stopped training. A window
    /// pays this many kcal for each of its days when they are compared.
    static let driftPerDay = 1.0
    static let minimumCompleteDays = 14
    /// At least this share of a window's days has to have a complete diary.
    static let minimumCoverage = 0.6
    static let minimumWeighInDays = 5
    /// The weigh-ins have to reach across at least this share of the window.
    static let minimumWeightSpan = 0.7
    /// Beyond this the data says too little to be shown as a figure.
    static let largestMarginFromData = 300.0
    /// How far the profile formula is typically off for one person, as a share of it.
    static let formulaSpread = 0.12

    /// - Parameters:
    ///   - days: one entry per completed calendar day, in any order. Today is left out
    ///     by the caller: its diary is still being written.
    ///   - weighIns: every weigh-in, today's included.
    ///   - formulaCalories: maintenance from the profile (BMR × activity).
    static func estimate(
        days: [Day],
        weighIns: [WeighIn],
        formulaCalories: Double,
        now: Date = .now,
        calendar: Calendar = .current
    ) -> EmpiricalMaintenance? {
        guard formulaCalories > 0 else { return nil }
        let today = calendar.startOfDay(for: now)
        let tomorrow = calendar.date(byAdding: .day, value: 1, to: today) ?? now
        var best: (tdee: Double, error: Double, window: Int, complete: Int, weighed: Int, slope: Double)?
        var bestScore = Double.infinity
        // Rounded to whole days: the clocks changing makes a day 23 or 25 hours long.
        func dayNumber(_ day: Date, since start: Date) -> Double { (day.timeIntervalSince(start) / 86_400).rounded() }

        for window in windows {
            guard let start = calendar.date(byAdding: .day, value: -window, to: today) else { continue }
            let inWindow = days.filter { $0.isComplete && $0.date >= start && $0.date < today }
            guard inWindow.count >= minimumCompleteDays else { continue }

            // One point a day: several weigh-ins on a day are one measurement of it.
            let byDay = Dictionary(grouping: weighIns.filter { $0.date >= start && $0.date < tomorrow }) {
                calendar.startOfDay(for: $0.date)
            }
            let points = byDay.map { day, readings in
                (x: dayNumber(day, since: start), y: readings.reduce(0) { $0 + $1.kg } / Double(readings.count))
            }.sorted { $0.x < $1.x }
            guard points.count >= minimumWeighInDays, let first = points.first, let last = points.last,
                  last.x - first.x >= max(14, Double(window) * minimumWeightSpan) else { continue }

            // Intake and weight have to be about the same days: only the diary between
            // the first weigh-in and the last counts, and it has to cover those days.
            let complete = inWindow.filter {
                let x = dayNumber(calendar.startOfDay(for: $0.date), since: start)
                return x >= first.x && x <= last.x
            }
            guard complete.count >= minimumCompleteDays,
                  Double(complete.count) >= (last.x - first.x + 1) * minimumCoverage else { continue }

            let n = Double(points.count)
            let meanX = points.reduce(0) { $0 + $1.x } / n
            let meanY = points.reduce(0) { $0 + $1.y } / n
            let spreadX = points.reduce(0) { $0 + ($1.x - meanX) * ($1.x - meanX) }
            guard spreadX > 0 else { continue }
            let slope = points.reduce(0) { $0 + ($1.x - meanX) * ($1.y - meanY) } / spreadX
            let residual = points.reduce(0) { sum, point in
                let off = point.y - (meanY + slope * (point.x - meanX))
                return sum + off * off
            }
            // With too few points to see the scatter, a day-to-day swing of half a kilo is assumed.
            let scatter = points.count > 2 ? max(residual / (n - 2), 0.15 * 0.15) : 0.5 * 0.5
            let slopeError = (scatter / spreadX).squareRoot()

            let intakes = complete.map { Double($0.calories) }
            let intake = intakes.reduce(0, +) / Double(intakes.count)
            let intakeSpread = intakes.reduce(0) { $0 + ($1 - intake) * ($1 - intake) } / Double(max(1, intakes.count - 1))
            let intakeError = (intakeSpread / Double(intakes.count)).squareRoot()

            let tdee = intake - slope * GoalEnergyMath.kilocaloriesPerKilogram
            let slopeKcal = slopeError * GoalEnergyMath.kilocaloriesPerKilogram
            let error = (intakeError * intakeError + slopeKcal * slopeKcal).squareRoot()
            let drift = Double(window) * driftPerDay
            let score = (error * error + drift * drift).squareRoot()
            if score < bestScore {
                bestScore = score
                best = (tdee, error, window, complete.count, points.count, slope)
            }
        }

        guard let best, best.error <= largestMarginFromData,
              // A figure this far from the formula means the diary or the scale is off, not the person.
              (0.6...1.7).contains(best.tdee / formulaCalories) else { return nil }

        // Two estimates of one thing, each weighed by how sure it is.
        let formulaError = formulaCalories * formulaSpread
        let dataWeight = 1 / (best.error * best.error)
        let formulaWeight = 1 / (formulaError * formulaError)
        let combined = (best.tdee * dataWeight + formulaCalories * formulaWeight) / (dataWeight + formulaWeight)
        let margin = (1 / (dataWeight + formulaWeight)).squareRoot()

        func toTens(_ value: Double) -> Int { Int((value / 10).rounded()) * 10 }
        return EmpiricalMaintenance(
            calories: toTens(combined),
            caloriesFromDataAlone: toTens(best.tdee),
            margin: max(10, toTens(margin)),
            windowDays: best.window,
            completeDays: best.complete,
            weighInDays: best.weighed,
            weeklyChangeKg: (best.slope * 7 * 100).rounded() / 100
        )
    }

    /// Changes when a weigh-in is added, removed or corrected, for views that work the
    /// estimate out again when what it is built from changes.
    static func signature(of weights: [WeightEntry]) -> Int {
        var hasher = Hasher()
        for entry in weights {
            hasher.combine(entry.id)
            hasher.combine(entry.date)
            hasher.combine(entry.weightKg)
        }
        return hasher.finalize()
    }

    /// From an evidence pack already built for a goal calculation.
    static func estimate(evidence: GoalEvidence, formulaCalories: Double, now: Date = .now) -> EmpiricalMaintenance? {
        var calendar = Calendar.current
        calendar.timeZone = evidence.timeZone
        return estimate(
            days: evidence.dailyNutrition.map { Day(date: $0.date, calories: $0.calories, isComplete: $0.coverage == .likelyComplete) },
            weighIns: evidence.weights.map { WeighIn(date: $0.date, kg: $0.value) },
            formulaCalories: formulaCalories, now: now, calendar: calendar
        )
    }

    /// From the stores, with the same idea of a complete diary day as the goal evidence.
    static func estimate(
        foods: [FoodEntry],
        weights: [WeightEntry],
        profile: UserProfile,
        now: Date = .now,
        calendar: Calendar = .current
    ) -> EmpiricalMaintenance? {
        let evidence = GoalEvidence.build(
            foods: foods, weights: weights, bodyFatEntries: [], workoutSessions: [], bodyMeasurements: [],
            healthEnergy: [], profile: profile, now: now, calendar: calendar
        )
        return estimate(
            days: evidence.dailyNutrition.map { Day(date: $0.date, calories: $0.calories, isComplete: $0.coverage == .likelyComplete) },
            weighIns: weights.map { WeighIn(date: $0.date, kg: $0.weightKg) },
            formulaCalories: profile.tdee,
            now: now, calendar: calendar
        )
    }
}
