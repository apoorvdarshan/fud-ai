import Foundation

enum CalorieBalanceDirection: Equatable {
    case deficit
    case surplus
    case balanced
}

struct DailyCalorieBalance: Equatable {
    let eatenCalories: Int
    let burnedCalories: Int
    let differenceCalories: Int
    let direction: CalorieBalanceDirection
}

/// Today's food against the goals, as the Daily Summary shows it. Energy is in the person's unit.
nonisolated struct DailySummaryLeft: Equatable {
    let eatenEnergy: Int
    let energyGoal: Int
    let energyLeft: Int
    /// Nil when the summary shouldn't mention protein.
    let proteinLeft: Int?
}

/// Pure home burn / nightly-summary math, separated from HealthKit for unit tests.
enum DailySummaryPolicy {
    static func resolveBurnedCalories(
        measuredTotalCalories: Int?,
        externalActiveCalories: Int,
        profileBmrCalories: Int?
    ) -> Int? {
        if let total = measuredTotalCalories, total > 0 { return total }
        guard let bmr = profileBmrCalories, bmr > 0 else { return nil }
        guard externalActiveCalories > 0 else { return nil }
        return bmr + externalActiveCalories
    }

    static func balance(eatenCalories: Int, burnedCalories: Int) -> DailyCalorieBalance {
        let eaten = max(eatenCalories, 0)
        let burned = max(burnedCalories, 0)
        let signedDifference = burned - eaten
        let direction: CalorieBalanceDirection
        if signedDifference > 0 {
            direction = .deficit
        } else if signedDifference < 0 {
            direction = .surplus
        } else {
            direction = .balanced
        }
        return DailyCalorieBalance(
            eatenCalories: eaten,
            burnedCalories: burned,
            differenceCalories: abs(signedDifference),
            direction: direction
        )
    }

    /// Protein is only mentioned while calories are left too, so nobody is pushed to eat past
    /// their calorie goal. Same rule as Android.
    nonisolated static func left(
        eatenCalories: Int,
        calorieGoal: Int,
        eatenProtein: Double,
        proteinGoal: Int,
        energyUnit: EnergyUnit
    ) -> DailySummaryLeft {
        let eaten = energyUnit.displayValue(kcal: eatenCalories)
        let goal = energyUnit.displayValue(kcal: calorieGoal)
        let energyLeft = max(0, goal - eaten)
        let proteinLeft = proteinGoal - Int(eatenProtein.rounded())
        return DailySummaryLeft(
            eatenEnergy: eaten,
            energyGoal: goal,
            energyLeft: energyLeft,
            proteinLeft: energyLeft > 0 && proteinLeft > 0 ? proteinLeft : nil
        )
    }
}
