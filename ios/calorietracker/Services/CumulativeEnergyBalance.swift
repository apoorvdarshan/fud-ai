import Foundation

/// The calorie deficit (or surplus) of a period, added up day by day. Fat loss
/// follows the total, not any one day: about 7,700 kcal for a kilogram. Only days
/// with something logged count; a day with nothing in the diary is not a day of
/// eating nothing.
struct CumulativeEnergyBalance: Equatable {
    struct Point: Equatable {
        let date: Date
        /// Maintenance minus intake, summed up to and including this day. Positive is a deficit.
        let total: Int
        /// What the total up to this day amounts to in body fat. Signed like `total`.
        var equivalentKg: Double { Double(total) / GoalEnergyMath.kilocaloriesPerKilogram }
    }

    let points: [Point]
    /// Average maintenance across the logged days.
    let maintenance: Int
    /// Deficit still needed to get from the current weight to the goal weight, by the
    /// same arithmetic; nil without a goal weight, when maintaining, or once it is reached.
    let remainingToGoal: Int?

    /// Positive is a deficit, negative a surplus.
    var total: Int { points.last?.total ?? 0 }
    /// What the total amounts to in body fat. Signed like `total`.
    var equivalentKg: Double { points.last?.equivalentKg ?? 0 }
    var daysCounted: Int { points.count }

    /// The counted day closest to `date`, for the line dragged across the chart. Days
    /// with nothing logged have no point, so a finger over one reads its nearest
    /// neighbour, the earlier one when it is exactly between two. Nil when nothing is plotted.
    func point(nearest date: Date) -> Point? {
        points.min { abs($0.date.timeIntervalSince(date)) < abs($1.date.timeIntervalSince(date)) }
    }

    static func build(
        dailyCalories: [(date: Date, calories: Int)],
        maintenance: Int,
        goal: WeightGoal,
        currentKg: Double?,
        goalKg: Double?,
        maintenanceByDay: [Date: Int] = [:]
    ) -> CumulativeEnergyBalance {
        var running = 0
        var sum = 0
        let points = dailyCalories
            .filter { $0.calories > 0 }
            .sorted { $0.date < $1.date }
            .map { day -> Point in
                let estimate = maintenanceByDay[day.date] ?? maintenance
                sum += estimate
                running += estimate - day.calories
                return Point(date: day.date, total: running)
            }
        var remaining: Int?
        if let currentKg, let goalKg, goal != .maintain {
            let kgToGo = goal == .lose ? currentKg - goalKg : goalKg - currentKg
            if kgToGo > 0 { remaining = Int((kgToGo * GoalEnergyMath.kilocaloriesPerKilogram).rounded()) }
        }
        return CumulativeEnergyBalance(points: points, maintenance: points.isEmpty ? maintenance : sum / points.count, remainingToGoal: remaining)
    }
}
