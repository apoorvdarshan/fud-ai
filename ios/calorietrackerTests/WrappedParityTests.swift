import Foundation
import Testing
@testable import calorietracker

/// shared/wrapped/examples.json, for the rules in its README.
@MainActor
struct WrappedParityTests {
    @Test func seasonEligibilityAndBadgesMatchSharedExamples() throws {
        let shared = try SharedExample.load("wrapped")
        let calendar = Calendar.shared(zone: "Asia/Kolkata")
        for row in shared.seasonDays.list {
            let day = row[0].string!
            for time in ["T00:00", "T23:59"] {
                #expect(WrappedSeason.isInSeason(calendar.sharedDate(day + time), calendar: calendar) == row[1].bool, "\(day + time)")
            }
        }
        for row in shared.eligibility.list {
            #expect(WrappedSeason.isEligible(onboarded: row[0].bool!, loggedDays: row[1].int!) == row[2].bool)
        }
        for row in shared.badges.list {
            #expect("\(WrappedRhythmBadge.badge(forHour: row[0].int!))" == row[1].string)
        }
        for row in shared.weightTrends.list {
            #expect(WrappedStats.movedTowardsGoal(
                first: row.first.double!, last: row.last.double!,
                goal: WeightGoal(rawValue: row.goal.string!)!, goalWeightKg: row.goalKg.double
            ) == row.towardsGoal.bool, "\(row.value ?? "")")
        }
    }

    @Test func yearsMatchSharedExamples() throws {
        let years = try SharedExample.load("wrapped").years.list
        try #require(!years.isEmpty)
        for year in years {
            let name = Comment(rawValue: year.name.string!)
            let calendar = Calendar.shared(zone: year.zone.string!)
            let report = WrappedStats.report(from: input(year, calendar: calendar), now: calendar.sharedDate(year.now.string!), calendar: calendar)
            let expected = year.expected
            guard !expected.isNull else {
                #expect(report == nil, name)
                continue
            }
            let actual = try #require(report, name)
            #expect(actual.loggedDays == expected.daysLogged.int, name)
            #expect(actual.meals == expected.meals.int, name)
            #expect(actual.daysElapsed == expected.daysElapsed.int, name)
            #expect(actual.percentOfDays == expected.percent.int, name)
            #expect(actual.totalKcal == expected.kcal.int, name)
            #expect((actual.showsEnergy ? actual.pizzas : nil) == expected.pizzas.int, name)
            #expect(actual.topFoods == expected.topFoods.list.map { .init(name: $0[0].string!, count: $0[1].int!) }, name)
            #expect(actual.distinctFoods == expected.distinctFoods.int, name)
            #expect(actual.favouriteMeal.rawValue == expected.favouriteMeal.string, name)
            #expect(actual.firstLogHour == expected.firstHour.int, name)
            #expect("\(actual.rhythmBadge)" == expected.badge.string, name)
            #expect(actual.totalProteinGrams == expected.protein.int, name)
            #expect(actual.averageProteinGrams == expected.averageProtein.int, name)
            #expect(actual.streak == (expected.streak.isNull ? nil : .init(
                days: expected.streak[0].int!,
                start: calendar.sharedDate(expected.streak[1].string!), end: calendar.sharedDate(expected.streak[2].string!)
            )), name)
            #expect([actual.busiestMonth, actual.busiestMonthEntries] == expected.busiestMonth.list.map { $0.int! }, name)
            #expect(actual.water == (expected.water.isNull ? nil : .init(
                totalMilliliters: expected.water[0].int!, goalDays: expected.water[1].int!, loggedDays: expected.water[2].int!
            )), name)
            #expect(actual.weight?.weighIns == expected.weight["weighIns"].int, name)
            #expect(actual.weight?.towardsGoal == expected.weight["towardsGoal"].bool, name)
            #expect(actual.workouts == (expected.workouts.isNull ? nil : .init(
                sessions: expected.workouts[0].int!, minutes: expected.workouts[1].int!
            )), name)
            #expect("\(actual.personality)" == expected.personality.string, name)
            #expect(actual.cards.map(\.rawValue) == expected.cards.strings, name)
        }
    }

    private func input(_ year: SharedExample, calendar: Calendar) -> WrappedInput {
        var input = WrappedInput()
        input.foods = year["foods"].list.map {
            .init(name: $0[1].string!, calories: $0[2].int!, protein: $0[3].double!, timestamp: calendar.sharedDate($0[0].string!), meal: MealType(rawValue: $0[4].string!)!)
        }
        for run in year["foodRuns"].list {
            let start = calendar.sharedDate(run.start.string! + "T" + run.time.string!)
            input.foods += (0..<run.days.int!).map {
                .init(name: run.name.string!.replacingOccurrences(of: "#", with: String($0 + 1)), calories: run.kcal.int!, protein: run.protein.double!,
                      timestamp: calendar.date(byAdding: .day, value: $0, to: start)!, meal: MealType(rawValue: run.meal.string!)!)
            }
        }
        input.water = year["water"].list.map { .init(date: calendar.sharedDate($0[0].string!), milliliters: $0[1].int!) }
        input.waterTrackingOn = year["waterOn"].bool ?? false
        input.waterGoalMilliliters = year["waterGoal"].int ?? 2_000
        input.weights = year["weights"].list.map { .init(date: calendar.sharedDate($0[0].string!), kilograms: $0[1].double!) }
        input.weightGoal = year["goal"].string.flatMap(WeightGoal.init) ?? .maintain
        input.goalWeightKg = year["goalKg"].double
        input.workouts = year["workouts"].list.map { .init(date: calendar.sharedDate($0[0].string!), minutes: $0[1].int!) }
        input.proteinGoal = year["proteinGoal"].int ?? 0
        return input
    }
}
