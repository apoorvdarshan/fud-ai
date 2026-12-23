import Foundation

/// The smooth line over the weigh-ins in Progress, and today's sudden change that is probably
/// water. The rules and shared test cases are in shared/weight-trend; Android's `WeightTrendLine`
/// and `WeightJump` follow the same rules.
enum WeightTrendLine {
    static let smoothingDays = 7.0
    static let reachDays = 21
    static let minimumPoints = 5
    static let minimumSpanDays = 14
    static let weeklyWindowDays = 21
    static let weeklyMinimumPoints = 3
    static let weeklyMinimumSpanDays = 7

    struct Point: Equatable {
        /// The day's last weigh-in.
        let date: Date
        let kg: Double
    }

    /// The trend on every day with a weigh-in, oldest first; empty from too little data.
    static func line(_ weights: [WeightEntry], calendar: Calendar = .current) -> [Point] {
        let days = Self.days(weights, calendar: calendar)
        guard days.count >= minimumPoints, days[days.count - 1].x - days[0].x >= Double(minimumSpanDays) else { return [] }
        var first = 0
        var end = 0
        return days.map { day in
            while day.x - days[first].x > Double(reachDays) { first += 1 }
            while end < days.count, days[end].x - day.x <= Double(reachDays) { end += 1 }
            let fit = Self.fit(days[first..<end], at: day.x) { exp(-0.5 * pow(($0 - day.x) / smoothingDays, 2)) }
            return Point(date: day.last, kg: fit.value)
        }
    }

    /// What the scale did over the last three weeks, in kilograms a week.
    static func weeklyChangeKg(_ weights: [WeightEntry], now: Date = .now, calendar: Calendar = .current) -> Double? {
        let today = calendar.startOfDay(for: now)
        guard let start = calendar.date(byAdding: .day, value: -weeklyWindowDays, to: today),
              let tomorrow = calendar.date(byAdding: .day, value: 1, to: today) else { return nil }
        let days = Self.days(weights.filter { $0.date >= start && $0.date < tomorrow }, calendar: calendar)
        guard days.count >= weeklyMinimumPoints,
              days[days.count - 1].x - days[0].x >= Double(weeklyMinimumSpanDays) else { return nil }
        return fit(days[...], at: 0) { _ in 1 }.slope * 7
    }

    /// One point a day, its average, oldest first. `x` is in whole days, whatever the clocks do.
    private static func days(_ weights: [WeightEntry], calendar: Calendar) -> [(x: Double, y: Double, last: Date)] {
        let byDay = Dictionary(grouping: weights) { calendar.startOfDay(for: $0.date) }
        guard let start = byDay.keys.min() else { return [] }
        return byDay.map { day, entries in
            (x: (day.timeIntervalSince(start) / 86_400).rounded(),
             y: entries.reduce(0) { $0 + $1.weightKg } / Double(entries.count),
             last: entries.reduce(day) { max($0, $1.date) })
        }.sorted { $0.x < $1.x }
    }

    /// The weighted least-squares line's value at `at`, and its slope.
    private static func fit(
        _ points: ArraySlice<(x: Double, y: Double, last: Date)>, at: Double, weight: (Double) -> Double
    ) -> (value: Double, slope: Double) {
        var total = 0.0, sumX = 0.0, sumY = 0.0
        for point in points {
            let w = weight(point.x)
            total += w
            sumX += w * point.x
            sumY += w * point.y
        }
        let meanX = sumX / total, meanY = sumY / total
        var spread = 0.0, shared = 0.0
        for point in points {
            let w = weight(point.x)
            spread += w * (point.x - meanX) * (point.x - meanX)
            shared += w * (point.x - meanX) * (point.y - meanY)
        }
        guard spread >= 1e-9 else { return (meanY, 0) }
        return (meanY + shared / spread * (at - meanX), shared / spread)
    }
}

/// Today's weigh-in moved away from the goal, and the food since the last one explains at most
/// half of it. What is left is water, and people give up over it.
struct WeightJump: Equatable {
    static let longestGapDays = 7
    static let minimumKg = 0.5
    /// A bigger change is more likely another scale or a typo, and may be a health problem.
    static let largestShare = 0.03

    let changeKg: Double
    /// Days since the weigh-in it is compared with.
    let days: Int
    /// The food points the other way: under maintenance for a gain, over it for a loss.
    let foodOpposes: Bool

    /// - Parameter calories: what was eaten on each day from the earlier weigh-in's to yesterday,
    ///   nil for a day whose diary is not complete.
    static func check(
        fromKg: Double, toKg: Double, calories: [Int?], maintenance: Double, margin: Double, goal: WeightGoal
    ) -> WeightJump? {
        guard isSudden(fromKg: fromKg, toKg: toKg, days: calories.count, goal: goal) else { return nil }
        let eaten = calories.compactMap { $0 }
        guard eaten.count == calories.count else { return nil }
        let change = toKg - fromKg
        let perKilogram = GoalEnergyMath.kilocaloriesPerKilogram
        let food = (change > 0 ? 1 : -1) * eaten.reduce(0) { $0 + Double($1) - maintenance } / perKilogram
        guard food + margin * Double(eaten.count) / perKilogram <= abs(change) / 2 else { return nil }
        return WeightJump(changeKg: change, days: eaten.count, foodOpposes: food <= 0)
    }

    private static func isSudden(fromKg: Double, toKg: Double, days: Int, goal: WeightGoal) -> Bool {
        let change = toKg - fromKg
        guard (1...longestGapDays).contains(days),
              abs(change) >= minimumKg - 1e-9, abs(change) <= fromKg * largestShare + 1e-9 else { return false }
        return switch goal {
        case .lose: change > 0
        case .gain: change < 0
        case .maintain: true
        }
    }

    static func make(
        foods: [FoodEntry], weights: [WeightEntry], profile: UserProfile, now: Date = .now, calendar: Calendar = .current
    ) -> WeightJump? {
        let today = calendar.startOfDay(for: now)
        guard let tomorrow = calendar.date(byAdding: .day, value: 1, to: today),
              let latest = weights.filter({ $0.date >= today && $0.date < tomorrow }).max(by: { $0.date < $1.date }),
              let earlier = weights.filter({ $0.date < today }).max(by: { $0.date < $1.date }),
              let gap = calendar.dateComponents([.day], from: calendar.startOfDay(for: earlier.date), to: today).day,
              // The diary is only read when the scale has something to explain.
              isSudden(fromKg: earlier.weightKg, toKg: latest.weightKg, days: gap, goal: profile.goal) else { return nil }
        let basis = WeightPrediction.basis(foods: foods, weights: weights, profile: profile, now: now, calendar: calendar)
        let logged = Dictionary(basis.days.map { (calendar.startOfDay(for: $0.date), $0) }, uniquingKeysWith: { $1 })
        let calories = stride(from: gap, to: 0, by: -1).map { ago -> Int? in
            guard let day = calendar.date(byAdding: .day, value: -ago, to: today).flatMap({ logged[$0] }), day.isComplete else { return nil }
            return day.calories
        }
        return check(fromKg: earlier.weightKg, toKg: latest.weightKg, calories: calories,
                     maintenance: basis.maintenance, margin: basis.margin, goal: profile.goal)
    }
}
