import Foundation

/// What Home's deficit is worked out from, picked in Settings → Goals & Nutrition (#854).
/// Android stores the same values under the same key.
nonisolated enum HomeDeficitSource: String, CaseIterable, Sendable {
    /// Estimated maintenance, from the profile and then the person's own logs. The default.
    case estimated
    /// What Apple Health has counted on that day, as Home did before 9.3.
    case burned
    case hidden

    static let storageKey = "homeDeficitSource"
}

/// The energy figures beside Home's calorie dial for one day.
struct HomeDeficit: Equatable {
    /// Zero when the row is left out.
    var maintenance = 0
    /// What the day burned when the deficit comes from it. Nil leaves the row as Health gives it.
    var burned: Int?
    var balance: DailyCalorieBalance?

    init(source: HomeDeficitSource, eaten: Int, maintenance: Int, energy: HealthDailyEnergy?, bmr: Int) {
        let reference: Int?
        switch source {
        case .estimated:
            self.maintenance = maintenance
            reference = maintenance > 0 ? maintenance : nil
        case .burned:
            burned = energy.flatMap {
                DailySummaryPolicy.resolveBurnedCalories(
                    measuredTotalCalories: $0.totalCalories, externalActiveCalories: $0.activeCalories, profileBmrCalories: bmr
                )
            }
            reference = burned
        case .hidden:
            reference = nil
        }
        if let reference, eaten > 0 {
            balance = DailySummaryPolicy.balance(eatenCalories: eaten, burnedCalories: reference)
        }
    }
}
