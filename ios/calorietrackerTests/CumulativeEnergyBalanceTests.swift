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

    @Test func weeklyChangesOnlyAffectTheDaysTheyApplyTo() {
        let balance = CumulativeEnergyBalance.build(
            dailyCalories: [day(0, 2100), day(1, 0), day(2, 2100)],
            maintenance: 2700, goal: .maintain, currentKg: nil, goalKg: nil,
            maintenanceByDay: [start: 2000, day(2, 0).date: 2400]
        )
        #expect(balance.points.map(\.total) == [-100, 200])
        #expect(balance.maintenance == 2200)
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

    @Test func aLineDraggedAcrossTheChartReadsTheNearestCountedDay() {
        // Nothing is logged on days 2 and 3.
        let balance = CumulativeEnergyBalance.build(
            dailyCalories: [day(0, 2_000), day(1, 2_900), day(4, 2_100)],
            maintenance: 2_400, goal: .lose, currentKg: 70, goalKg: 65
        )
        func total(atDay offset: Double) -> Int? {
            balance.point(nearest: start.addingTimeInterval(offset * 86_400))?.total
        }
        #expect(total(atDay: 0) == 400)
        #expect(total(atDay: 0.4) == 400)
        #expect(total(atDay: 0.6) == -100, "the running total up to that day, not the period's")
        #expect(total(atDay: 2) == -100, "a day with nothing logged reads its nearer neighbour")
        #expect(total(atDay: 3) == 200)
        #expect(total(atDay: 2.5) == -100, "exactly between two counted days: the earlier one")
        #expect(total(atDay: -30) == 400, "left of the first day")
        #expect(total(atDay: 90) == 200, "right of the last day")
        #expect(balance.point(nearest: start.addingTimeInterval(0.6 * 86_400))?.date == start.addingTimeInterval(86_400))

        let empty = CumulativeEnergyBalance.build(dailyCalories: [], maintenance: 2_400, goal: .lose, currentKg: 70, goalKg: 65)
        #expect(empty.point(nearest: start) == nil)
    }

    @Test func eachDayCarriesTheBodyFatOfItsOwnRunningTotal() throws {
        let balance = CumulativeEnergyBalance.build(
            dailyCalories: [day(0, 2_000), day(1, 3_200), day(2, 1_400)],
            maintenance: 2_400, goal: .lose, currentKg: 70, goalKg: 65
        )
        #expect(balance.points.map(\.total) == [400, -400, 600])
        let surplusDay = try #require(balance.point(nearest: start.addingTimeInterval(86_400)))
        #expect(abs(surplusDay.equivalentKg - -400.0 / 7_700) < 0.0001, "signed like the total: a surplus that day, a deficit over the period")
        #expect(abs(balance.equivalentKg - 600.0 / 7_700) < 0.0001)
        #expect(balance.points.last?.equivalentKg == balance.equivalentKg)
    }
}
