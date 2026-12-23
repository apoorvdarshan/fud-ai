import Foundation
import Testing
@testable import calorietracker

struct DailySummaryPolicyTests {
    @Test func resolveBurnedPrefersMeasuredTotal() {
        let burned = DailySummaryPolicy.resolveBurnedCalories(
            measuredTotalCalories: 2_400,
            externalActiveCalories: 500,
            profileBmrCalories: 1_600
        )
        #expect(burned == 2_400)
    }

    @Test func resolveBurnedFallsBackToBmrPlusActive() {
        let burned = DailySummaryPolicy.resolveBurnedCalories(
            measuredTotalCalories: nil,
            externalActiveCalories: 600,
            profileBmrCalories: 1_600
        )
        #expect(burned == 2_200)
    }

    @Test func resolveBurnedReturnsNilWithoutActiveSignal() {
        let burned = DailySummaryPolicy.resolveBurnedCalories(
            measuredTotalCalories: nil,
            externalActiveCalories: 0,
            profileBmrCalories: 1_600
        )
        #expect(burned == nil)
    }

    @Test func balanceComputesDeficitSurplusAndBalanced() {
        let deficit = DailySummaryPolicy.balance(eatenCalories: 2_000, burnedCalories: 2_400)
        #expect(deficit.direction == .deficit)
        #expect(deficit.differenceCalories == 400)

        let surplus = DailySummaryPolicy.balance(eatenCalories: 2_600, burnedCalories: 2_400)
        #expect(surplus.direction == .surplus)
        #expect(surplus.differenceCalories == 200)

        let balanced = DailySummaryPolicy.balance(eatenCalories: 2_400, burnedCalories: 2_400)
        #expect(balanced.direction == .balanced)
        #expect(balanced.differenceCalories == 0)
    }

    private func left(
        eatenCalories: Int = 1_500,
        eatenProtein: Double = 90,
        proteinGoal: Int = 150,
        energyUnit: EnergyUnit = .kcal
    ) -> DailySummaryLeft {
        DailySummaryPolicy.left(
            eatenCalories: eatenCalories, calorieGoal: 2_000,
            eatenProtein: eatenProtein, proteinGoal: proteinGoal, energyUnit: energyUnit
        )
    }

    @Test func caloriesAndProteinLeftAreBothShown() {
        #expect(left() == DailySummaryLeft(eatenEnergy: 1_500, energyGoal: 2_000, energyLeft: 500, proteinLeft: 60))
        // Eaten protein is rounded before it is taken off the goal.
        #expect(left(eatenProtein: 149.4).proteinLeft == 1)
        #expect(NotificationManager.dailySummaryBody(left(), energyUnit: .kcal)
            == "You ate 1,500 of 2,000 kcal today. 500 kcal and 60 g protein left.")
    }

    @Test(arguments: [149.5, 150, 180])
    func proteinIsLeftOutOnceItsGoalIsReached(eaten: Double) {
        let left = left(eatenProtein: eaten)
        #expect(left == DailySummaryLeft(eatenEnergy: 1_500, energyGoal: 2_000, energyLeft: 500, proteinLeft: nil))
        #expect(NotificationManager.dailySummaryBody(left, energyUnit: .kcal)
            == "You ate 1,500 of 2,000 kcal today. 500 remaining!")
    }

    @Test func proteinIsLeftOutWithoutAProteinGoal() {
        #expect(left(eatenProtein: 0, proteinGoal: 0).proteinLeft == nil)
    }

    @Test(arguments: [2_000, 2_300])
    func proteinIsLeftOutOnceTheCaloriesAreUsedUp(eaten: Int) {
        let left = left(eatenCalories: eaten)
        #expect(left == DailySummaryLeft(eatenEnergy: eaten, energyGoal: 2_000, energyLeft: 0, proteinLeft: nil))
        #expect(NotificationManager.dailySummaryBody(left, energyUnit: .kcal).hasSuffix("today. 0 remaining!"))
    }

    @Test func kilojoulesConvertTheEnergyAndKeepProteinInGrams() {
        let left = left(energyUnit: .kj)
        #expect(left == DailySummaryLeft(eatenEnergy: 6_276, energyGoal: 8_368, energyLeft: 2_092, proteinLeft: 60))
        #expect(NotificationManager.dailySummaryBody(left, energyUnit: .kj)
            == "You ate 6,276 of 8,368 kJ today. 2,092 kJ and 60 g protein left.")
    }
}
