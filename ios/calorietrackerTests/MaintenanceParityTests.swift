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

    @Test func aiAnswersMatchSharedExamples() throws {
        let nutrients = Dictionary(uniqueKeysWithValues: OptionalNutrient.allCases.map { ($0.jsonKey, $0.defaultGoal) })
        let examples = try SharedExample.load("maintenance").aiAnswers.list
        try #require(!examples.isEmpty)
        for example in examples {
            let name = Comment(rawValue: example.name.string!)
            let person = example.person
            var profile = UserProfile.default
            profile.birthday = Calendar.current.date(byAdding: DateComponents(year: -person.age.int!, month: -1), to: Date())!
            profile.gender = Gender(rawValue: person.gender.string!)!
            profile.heightCm = person.heightCm.double!
            profile.weightKg = person.weightKg.double!
            profile.activityLevel = ActivityLevel(rawValue: person.activityLevel.string!)!
            profile.goal = WeightGoal(rawValue: person.goal.string!)!
            profile.weeklyChangeKg = person.weeklyChangeKg.double
            profile.worksOutElsewhere = person.trainsOutsideApp.bool
            let burn = example.energyBurn.int
            let learned = example.logs.isNull ? nil : EmpiricalMaintenance(
                calories: example.logs.calories.int!, caloriesFromDataAlone: example.logs.calories.int!,
                margin: example.logs.margin.int!, windowDays: 42, completeDays: 40, weighInDays: 12, weeklyChangeKg: 0
            )

            // What a refused answer ends up as.
            let local = GeminiService.GoalCalculation.local(profile: profile, measured: burn, learned: learned?.calories)
            #expect(local.maintenance == example.appMaintenance.int, name)
            #expect(local.protein * 4 + local.carbs * 4 + local.fat * 9 == local.calories, name)

            var answer: [String: Any] = example.answer.fields.mapValues { $0.int! }
            answer["nutrients"] = nutrients
            answer["reason"] = "Because"
            let text = String(decoding: try JSONSerialization.data(withJSONObject: answer), as: UTF8.self)
            let result = try? GeminiService.parseGoalCalculation(
                from: text, profile: profile, combined: true, learned: learned, measuredTdee: burn
            )
            let expected = example.expected
            guard !expected.isNull else {
                #expect(result == nil, name)
                continue
            }
            #expect(result?.maintenance == expected.maintenance.int, name)
            #expect(result?.calories == expected.calories.int, name)
            #expect(result?.protein == expected.protein.int, name)
            #expect(result?.carbs == expected.carbs.int, name)
            #expect(result?.fat == expected.fat.int, name)
            #expect((result?.reason != nil) == expected.keepsReason.bool, name)
            #expect(result?.fromLogs == (learned != nil), name)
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
