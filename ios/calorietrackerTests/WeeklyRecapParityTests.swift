import Foundation
import Testing
@testable import calorietracker

/// shared/weekly-recap/examples.json, for the rules in its README.
@MainActor
struct WeeklyRecapParityTests {
    private func calendar(zone: String = "UTC", weekStartsOn: String) -> Calendar {
        // Saturday first, so only the setting can give the expected weeks.
        var base = Calendar.shared(zone: zone)
        base.firstWeekday = 7
        return WeeklyRecap.calendar(weekStartsOnMonday: weekStartsOn == "monday", base: base)
    }

    @Test func weekStartsMatchSharedExamples() throws {
        let rows = try SharedExample.load("weekly-recap").weekStarts.list
        try #require(!rows.isEmpty)
        for row in rows {
            let calendar = calendar(weekStartsOn: row[2].string!)
            let start = WeeklyRecap.weekStart(offset: row[1].int!, now: calendar.sharedDate(row[0].string! + "T23:30"), calendar: calendar)
            #expect(calendar.sharedDay(start) == row[3].string, "\(row.value ?? "")")
        }
    }

    @Test func burnChangesInKilojoulesMatchSharedExamples() throws {
        for row in try SharedExample.load("weekly-recap").burnChanges.list {
            var current = WeeklyRecapWeekStats(), previous = WeeklyRecapWeekStats()
            current.activeBurnCalories = row[0].int!
            previous.activeBurnCalories = row[1].int!
            #expect(WeeklyRecap.energyFigures(current: current, previous: previous, calorieGoal: 2_000, unit: .kj).activeBurnChange == row[2].int)
        }
    }

    @Test func recapsMatchSharedExamples() throws {
        let examples = try SharedExample.load("weekly-recap").recaps.list
        try #require(!examples.isEmpty)
        for example in examples {
            let name = Comment(rawValue: example.name.string!)
            let calendar = calendar(zone: example.zone.string!, weekStartsOn: example.weekStartsOn.string!)
            let recap = WeeklyRecap.compute(
                now: calendar.sharedDate(example.now.string!), calendar: calendar,
                foods: example["foods"].list.map {
                    FoodEntry(name: "Food", calories: $0[1].int!, protein: $0[2].double!, carbs: 0, fat: 0, timestamp: calendar.sharedDate($0[0].string!), source: .manual)
                },
                workouts: example["workouts"].list.map { .init(date: calendar.sharedDate($0[0].string!), calories: $0[1].int) },
                weights: example["weights"].list.map { WeightEntry(date: calendar.sharedDate($0[0].string!), weightKg: $0[1].double!) },
                calorieGoal: example.calorieGoal.int!, proteinGoal: example.proteinGoal.int!
            )
            let expected = example.expected
            #expect(calendar.sharedDay(recap.weekStart) == expected.weekStart.string, name)
            #expect(calendar.sharedDay(recap.weekEnd) == expected.weekEnd.string, name)
            for (stats, week) in [(recap.current, expected.current), (recap.previous, expected.previous)] {
                #expect(stats.loggedDays == week.loggedDays.int, name)
                #expect(stats.calorieTargetDays == week.calorieTargetDays.int, name)
                #expect(stats.proteinGoalDays == week.proteinGoalDays.int, name)
                #expect(stats.averageCalories == week.averageCalories.int, name)
                #expect(stats.workouts == week.workouts.int, name)
                #expect(stats.activeBurnCalories == week.burn.int, name)
                #expect(stats.weighIns == week.weighIns.int, name)
                #expect(isClose(stats.weightChangeKg, week.weightChangeKg.double), name)
                #expect(stats.longestLoggingStreak == week.streak.int, name)
            }
            #expect(recap.highlights.map(text) == expected.highlights.strings, name)
        }
    }

    private func text(_ highlight: WeeklyRecapHighlight) -> String {
        switch highlight {
        case .loggedEveryDay: "loggedEveryDay"
        case .loggingStreak(let days): "loggingStreak \(days)"
        case .moreWorkouts(let count): "moreWorkouts \(count)"
        case .moreCalorieTargetDays(let count): "moreCalorieTargetDays \(count)"
        case .moreProteinGoalDays(let count): "moreProteinGoalDays \(count)"
        case .averageCaloriesOnTarget: "averageCaloriesOnTarget"
        case .moreLoggedDays(let count): "moreLoggedDays \(count)"
        }
    }
}
