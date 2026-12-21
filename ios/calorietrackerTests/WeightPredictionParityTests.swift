import Foundation
import Testing
@testable import calorietracker

/// shared/weight-forecast/examples.json, worked out by its reference script.
struct WeightPredictionParityTests {
    private struct Example: Decodable {
        struct Target: Decodable {
            let kg: Double
            let isGoal: Bool
            let days: Int?
            let earliest: Int?
            let latest: Int?
        }
        struct Goal: Decodable {
            let status: String
            let days: Int?
            let earliest: Int?
            let latest: Int?
        }
        struct Expected: Decodable {
            let status: String
            let completeDays: Int
            let weighInDays: Int
            let startKg: Double?
            let todayKg: Double?
            let dailyBalance: Double?
            let margin: Double?
            let levelOffKg: Double?
            let direction: Int?
            let next: Target?
            let goal: Goal?
        }
        let name: String
        let intake: [Int?]
        let weighIns: [[Double]]
        let maintenance: Double
        let margin: Double
        let activityFactor: Double
        let goal: WeightGoal
        let goalKg: Double?
        let unit: String
        let expected: Expected
    }

    private static var calendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        return calendar
    }

    private static func examples() throws -> [Example] {
        let url = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("shared/weight-forecast/examples.json")
        return try JSONDecoder().decode([Example].self, from: Data(contentsOf: url))
    }

    @Test func forecastsMatchSharedExamples() throws {
        let calendar = Self.calendar
        let now = try #require(calendar.date(from: DateComponents(year: 2026, month: 12, day: 21, hour: 13)))
        let today = calendar.startOfDay(for: now)
        let examples = try Self.examples()
        try #require(!examples.isEmpty)

        for example in examples {
            let days = example.intake.enumerated().map { index, calories in
                EmpiricalMaintenance.Day(
                    date: calendar.date(byAdding: .day, value: -(example.intake.count - index), to: today)!,
                    calories: calories ?? 0,
                    isComplete: calories != nil
                )
            }
            let weighIns = example.weighIns.map {
                EmpiricalMaintenance.WeighIn(
                    date: calendar.date(byAdding: .hour, value: 8, to: calendar.date(byAdding: .day, value: -Int($0[0]), to: today)!)!,
                    kg: $0[1]
                )
            }
            let result = WeightPrediction.compute(.init(
                days: days, weighIns: weighIns,
                maintenance: example.maintenance, maintenanceMargin: example.margin,
                activityFactor: example.activityFactor, goal: example.goal, goalKg: example.goalKg,
                usesPounds: example.unit == "lb"
            ), now: now, calendar: calendar)
            let expected = example.expected

            guard expected.status == "ready" else {
                #expect(result == .locked(completeDays: expected.completeDays, weighInDays: expected.weighInDays), "\(example.name)")
                continue
            }
            let forecast = try #require(result.forecast, "\(example.name)")
            #expect(forecast.completeDays == expected.completeDays, "\(example.name)")
            #expect(forecast.weighInDays == expected.weighInDays, "\(example.name)")
            #expect(abs(forecast.startKg - expected.startKg!) < 1e-5, "\(example.name)")
            #expect(abs(forecast.todayKg - expected.todayKg!) < 1e-5, "\(example.name)")
            #expect(abs(forecast.dailyBalance - expected.dailyBalance!) < 1e-5, "\(example.name)")
            #expect(abs(forecast.margin - expected.margin!) < 1e-5, "\(example.name)")
            #expect(abs(forecast.levelOffKg - expected.levelOffKg!) < 1e-5, "\(example.name)")
            #expect(forecast.direction == expected.direction, "\(example.name)")
            #expect(abs(forecast.weight(daysFromToday: 0) - forecast.todayKg) < 1e-9, "\(example.name)")

            if let next = expected.next {
                let actual = try #require(forecast.next, "\(example.name)")
                #expect(abs(actual.kg - next.kg) < 1e-5, "\(example.name)")
                #expect(actual.isGoal == next.isGoal, "\(example.name)")
                #expect(actual.days == next.days, "\(example.name)")
                #expect(actual.earliest == next.earliest, "\(example.name)")
                #expect(actual.latest == next.latest, "\(example.name)")
            } else {
                #expect(forecast.next == nil, "\(example.name)")
            }

            let goal = try #require(expected.goal)
            let expectedGoal: WeightPrediction.GoalStatus = switch goal.status {
            case "reached": .reached
            case "away": .away
            case "levelsOff": .levelsOff
            case "beyondHorizon": .beyondHorizon
            case "onTrack": .onTrack(days: goal.days!, earliest: goal.earliest, latest: goal.latest)
            default: .none
            }
            #expect(forecast.goal == expectedGoal, "\(example.name)")
        }
    }

    @Test func storeForecastUsesCompleteDaysAndReportsTheWeeksShift() throws {
        let calendar = Self.calendar
        let now = try #require(calendar.date(from: DateComponents(year: 2026, month: 12, day: 21, hour: 13)))
        let today = calendar.startOfDay(for: now)
        var profile = UserProfile.default
        profile.weightKg = 84
        profile.goal = .lose
        profile.goalWeightKg = 78
        profile.customCalories = nil

        // Three 500 kcal meals a day for three weeks, 650 kcal meals in the last week, and a
        // scale falling half a kilo a week.
        var foods: [FoodEntry] = []
        for ago in 1...28 {
            let day = calendar.date(byAdding: .day, value: -ago, to: today)!
            for hour in [8, 13, 19] {
                foods.append(FoodEntry(
                    name: "Meal", calories: ago <= 7 ? 650 : 500,
                    protein: 30, carbs: 60, fat: 20,
                    timestamp: calendar.date(byAdding: .hour, value: hour, to: day)!, source: .manual
                ))
            }
        }
        let weights = stride(from: 28, through: 0, by: -4).map { ago in
            WeightEntry(date: calendar.date(byAdding: .hour, value: 7, to: calendar.date(byAdding: .day, value: -ago, to: today)!)!,
                        weightKg: 84 - Double(28 - ago) * 0.5 / 7)
        }

        let summary = WeightPrediction.summary(foods: foods, weights: weights, profile: profile, usesPounds: false, now: now, calendar: calendar)
        let forecast = try #require(summary.result.forecast)
        #expect(forecast.completeDays >= 7)
        #expect(forecast.direction == -1)
        // Eating more this week than the week before moves the goal later.
        let shift = try #require(summary.goalShiftDays)
        #expect(shift > 0)

        let locked = WeightPrediction.make(foods: [], weights: weights, profile: profile, usesPounds: false, now: now, calendar: calendar)
        #expect(locked == .locked(completeDays: 0, weighInDays: 8))
    }
}
