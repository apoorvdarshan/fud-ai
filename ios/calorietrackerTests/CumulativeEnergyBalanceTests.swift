import Foundation
import Testing
@testable import calorietracker

struct CumulativeEnergyBalanceTests {
    private let start = Date(timeIntervalSince1970: 1_796_000_000)
    private func day(_ offset: Int, _ calories: Int) -> (date: Date, calories: Int) {
        (start.addingTimeInterval(Double(offset) * 86_400), calories)
    }

    @Test func eachDayAddsItsDeficitToTheTotal() {
        let balance = CumulativeEnergyBalance.build(
            dailyCalories: [day(2, 2_600), day(0, 2_000), day(1, 2_100)],
            maintenance: 2_400, goal: .lose, currentKg: 70, goalKg: 65
        )
        #expect(balance.points.map(\.total) == [400, 700, 500], "in date order: a day over maintenance takes some back")
        #expect(balance.total == 500)
        #expect(balance.daysCounted == 3)
        #expect(abs(balance.equivalentKg - 500.0 / 7_700) < 0.0001)
        #expect(balance.remainingToGoal == 38_500, "5 kg at 7,700 kcal each")
    }

    @Test func daysWithNothingLoggedAreNotDaysOfEatingNothing() {
        let balance = CumulativeEnergyBalance.build(
            dailyCalories: [day(0, 2_000), day(1, 0), day(2, 2_000)],
            maintenance: 2_400, goal: .lose, currentKg: 70, goalKg: 65
        )
        #expect(balance.points.map(\.total) == [400, 800])
    }

    @Test func aSurplusIsNegativeAndTheGoalDecidesWhatIsLeft() {
        let gaining = CumulativeEnergyBalance.build(
            dailyCalories: [day(0, 2_900), day(1, 2_900)], maintenance: 2_400, goal: .gain, currentKg: 70, goalKg: 72
        )
        #expect(gaining.total == -1_000)
        #expect(gaining.remainingToGoal == 15_400)
        func remaining(_ goal: WeightGoal, current: Double?, target: Double?) -> Int? {
            CumulativeEnergyBalance.build(dailyCalories: [], maintenance: 2_400, goal: goal, currentKg: current, goalKg: target).remainingToGoal
        }
        #expect(remaining(.maintain, current: 70, target: 65) == nil)
        #expect(remaining(.lose, current: 70, target: nil) == nil)
        #expect(remaining(.lose, current: 64.5, target: 65) == nil, "already there")
        #expect(remaining(.lose, current: nil, target: 65) == nil)
        let empty = CumulativeEnergyBalance.build(dailyCalories: [], maintenance: 2_400, goal: .lose, currentKg: 70, goalKg: 65)
        #expect(empty.total == 0 && empty.points.isEmpty)
    }
}
