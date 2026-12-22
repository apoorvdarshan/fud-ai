import Foundation
import Testing
@testable import calorietracker

/// shared/maintenance/examples.json, worked out by its reference script.
@MainActor
struct MaintenanceParityTests {
    /// New York's clocks went forward on 8 March, inside every window that ends on the 20th.
    @Test(arguments: ["UTC", "America/New_York"])
    func estimatesMatchSharedExamples(zone: String) throws {
        let calendar = Calendar.shared(zone: zone)
        let now = calendar.sharedDate("2026-03-20T13:00")
        func day(_ ago: Int, hour: Int = 0) -> Date {
            calendar.date(byAdding: .hour, value: hour, to: calendar.date(byAdding: .day, value: -ago, to: calendar.startOfDay(for: now))!)!
        }
        let examples = try SharedExample.load("maintenance").estimates.list
        try #require(!examples.isEmpty)
        for example in examples {
            let name = Comment(rawValue: example.name.string!)
            let result = EmpiricalMaintenance.estimate(
                days: example.intake.list.map { .init(date: day($0[0].int!), calories: $0[1].int ?? 0, isComplete: !$0[1].isNull) },
                weighIns: example.weighIns.list.map { .init(date: day($0[0].int!, hour: 7), kg: $0[1].double!) },
                formulaCalories: example.formula.double!, now: now, calendar: calendar
            )
            let expected = example.expected
            guard !expected.isNull else {
                #expect(result == nil, name)
                continue
            }
            #expect(result?.calories == expected.calories.int, name)
            #expect(result?.caloriesFromDataAlone == expected.fromDataAlone.int, name)
            #expect(result?.margin == expected.margin.int, name)
            #expect(result?.windowDays == expected.windowDays.int, name)
            #expect(result?.completeDays == expected.completeDays.int, name)
            #expect(result?.weighInDays == expected.weighInDays.int, name)
            #expect(isClose(result?.weeklyChangeKg, expected.weeklyChangeKg.double), name)
        }
    }

    @Test func balancesMatchSharedExamples() throws {
        let calendar = Calendar.shared()
        let examples = try SharedExample.load("maintenance").balances.list
        try #require(!examples.isEmpty)
        for example in examples {
            let name = Comment(rawValue: example.name.string!)
            let balance = CumulativeEnergyBalance.build(
                dailyCalories: example.logged.list.map { (date: calendar.sharedDate($0[0].string!), calories: $0[1].int!) },
                maintenance: example.maintenance.int!,
                goal: WeightGoal(rawValue: example.goal.string!)!,
                currentKg: example.currentKg.double, goalKg: example.goalKg.double,
                maintenanceByDay: Dictionary(uniqueKeysWithValues: example.maintenanceByDay.fields.map { (calendar.sharedDate($0), $1.int!) })
            )
            let expected = example.expected
            #expect(balance.points.map { calendar.sharedDay($0.date) } == expected.points.list.map { $0[0].string! }, name)
            #expect(balance.points.map(\.total) == expected.points.list.map { $0[1].int! }, name)
            #expect(balance.total == expected.total.int, name)
            #expect(isClose(balance.equivalentKg, expected.equivalentKg.double), name)
            #expect(balance.maintenance == expected.maintenance.int, name)
            #expect(balance.remainingToGoal == expected.remainingToGoal.int, name)
            for asked in example.nearest.list {
                let nearest = balance.point(nearest: calendar.sharedDate(asked[0].string!))
                #expect(nearest.map { calendar.sharedDay($0.date) } == asked[1].string, name)
            }
        }
    }
}
