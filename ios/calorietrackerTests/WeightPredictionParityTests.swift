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
        struct Extra: Decodable {
            let kcal: Double
            let days: Int
            let isGoal: Bool
        }
        struct Habit: Decodable {
            let intake: Double
            let balance: Double
            let todayBalance: Double
            let levelOffKg: Double
            let worse: Bool
            let nextDays: Int?
            let goal: Goal
            let next: Target?
        }
        struct Expected: Decodable {
            let status: String
            let completeDays: Int
            let weighInDays: Int
            let startKg: Double?
            let todayKg: Double?
            let dailyBalance: Double?
            let todayBalance: Double?
            let margin: Double?
            let levelOffKg: Double?
            let direction: Int?
            let next: Target?
            let goal: Goal?
            let todayExtra: Extra?
            let habit: Habit?
            let home: String?
        }
        let name: String
        let intake: [Int?]
        let weighIns: [[Double]]
        let maintenance: Double
        let margin: Double
        let activityFactor: Double
        let plan: Double
        let today: Double
        let partial: [String: Int]?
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

    private static func status(_ goal: Example.Goal) -> WeightPrediction.GoalStatus {
        switch goal.status {
        case "reached": .reached
        case "away": .away
        case "levelsOff": .levelsOff
        case "beyondHorizon": .beyondHorizon
        case "onTrack": .onTrack(days: goal.days!, earliest: goal.earliest, latest: goal.latest)
        default: .none
        }
    }

    @Test func forecastsMatchSharedExamples() throws {
        let calendar = Self.calendar
        let now = try #require(calendar.date(from: DateComponents(year: 2026, month: 12, day: 21, hour: 13)))
        let today = calendar.startOfDay(for: now)
        let examples = try Self.examples()
        try #require(!examples.isEmpty)

        for example in examples {
            let days = example.intake.enumerated().map { index, calories in
                let ago = example.intake.count - index
                return EmpiricalMaintenance.Day(
                    date: calendar.date(byAdding: .day, value: -ago, to: today)!,
                    calories: calories ?? example.partial?[String(ago)] ?? 0,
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
                activityFactor: example.activityFactor,
                plannedCalories: example.plan, todayCalories: example.today,
                goal: example.goal, goalKg: example.goalKg,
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
            #expect(abs(forecast.todayBalance - expected.todayBalance!) < 1e-5, "\(example.name)")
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

            let expectedGoal = Self.status(try #require(expected.goal))
            #expect(forecast.goal == expectedGoal, "\(example.name)")

            if let extra = expected.todayExtra {
                let actual = try #require(forecast.todayExtra, "\(example.name)")
                #expect(abs(actual.kilocalories - extra.kcal) < 1e-5, "\(example.name)")
                #expect(actual.days == extra.days, "\(example.name)")
                #expect(actual.isGoal == extra.isGoal, "\(example.name)")
            } else {
                #expect(forecast.todayExtra == nil, "\(example.name)")
            }

            let habit = try #require(expected.habit, "\(example.name)")
            let actual = forecast.habit
            #expect(abs(actual.intake - habit.intake) < 1e-5, "\(example.name)")
            #expect(abs(actual.dailyBalance - habit.balance) < 1e-5, "\(example.name)")
            #expect(abs(actual.todayBalance - habit.todayBalance) < 1e-5, "\(example.name)")
            #expect(abs(actual.levelOffKg - habit.levelOffKg) < 1e-5, "\(example.name)")
            #expect(actual.worse == habit.worse, "\(example.name)")
            #expect(actual.nextDays == habit.nextDays, "\(example.name)")
            #expect(actual.goal == Self.status(habit.goal), "\(example.name)")
            #expect((actual.next == nil) == (habit.next == nil), "\(example.name)")
            if let next = actual.next, let expectedNext = habit.next {
                #expect(abs(next.kg - expectedNext.kg) < 1e-5, "\(example.name)")
                #expect(next.isGoal == expectedNext.isGoal, "\(example.name)")
                #expect(next.days == expectedNext.days, "\(example.name)")
            }
            let home = switch forecast.homeLine {
            case .plan: "plan"
            case .habit: "habit"
            case .steady: "steady"
            }
            #expect(home == expected.home, "\(example.name)")

            // The curve before today joins the weigh-in, and the chart's first point is on it.
            #expect(abs(forecast.weight(daysFromToday: Double(-forecast.todayOffset)) - forecast.startKg) < 1e-9, "\(example.name)")
        }
    }

    @Test func storeForecastFollowsThePlanAndWarnsAboutTodayAndTheHabit() throws {
        let calendar = Self.calendar
        let now = try #require(calendar.date(from: DateComponents(year: 2026, month: 12, day: 21, hour: 13)))
        let today = calendar.startOfDay(for: now)
        var profile = UserProfile.default
        profile.weightKg = 84
        profile.goal = .lose
        profile.goalWeightKg = 78
        profile.customCalories = 1500

        // Three 500 kcal meals a day for three weeks, 650 kcal meals in the last week, a
        // 2,400 kcal lunch today, and a scale falling half a kilo a week.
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
        foods.append(FoodEntry(
            name: "Lunch", calories: 2400, protein: 80, carbs: 250, fat: 110,
            timestamp: calendar.date(byAdding: .hour, value: 12, to: today)!, source: .manual
        ))
        let weights = stride(from: 28, through: 0, by: -4).map { ago in
            WeightEntry(date: calendar.date(byAdding: .hour, value: 7, to: calendar.date(byAdding: .day, value: -ago, to: today)!)!,
                        weightKg: 84 - Double(28 - ago) * 0.5 / 7)
        }

        let summary = WeightPrediction.summary(foods: foods, weights: weights, profile: profile, usesPounds: false, now: now, calendar: calendar)
        let forecast = try #require(summary.result.forecast)
        #expect(forecast.completeDays >= 7)
        #expect(forecast.direction == -1)
        // From tomorrow the plan applies; today counts what was eaten.
        #expect(abs(forecast.todayBalance - forecast.dailyBalance - 900) < 1e-9)
        let extra = try #require(forecast.todayExtra)
        #expect(extra.kilocalories == 900)
        #expect(extra.days >= 1)
        #expect(extra.isGoal)
        // The last three weeks averaged 1,650 kcal, over the 1,500 plan, so the goal comes later at that pace.
        let habit = forecast.habit
        #expect(habit.worse)
        #expect(abs(habit.intake - 1650) < 1e-9)
        guard case let .onTrack(planDays, _, _) = forecast.goal, case let .onTrack(habitDays, _, _) = habit.goal else {
            Issue.record("expected goal dates, got \(forecast.goal) and \(habit.goal)")
            return
        }
        #expect(habitDays > planDays)
        #expect(summary.goalShiftDays != nil)

        let locked = WeightPrediction.make(foods: [], weights: weights, profile: profile, usesPounds: false, now: now, calendar: calendar)
        #expect(locked == .locked(completeDays: 0, weighInDays: 8))
    }
}
