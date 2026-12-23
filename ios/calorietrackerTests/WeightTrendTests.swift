import Foundation
import Testing
@testable import calorietracker

/// shared/weight-trend/examples.json, worked out by its reference script, and what Coach is told.
struct WeightTrendTests {
    private struct Examples: Decodable {
        struct Trend: Decodable {
            let name: String
            /// Days ago and kilograms, oldest first.
            let weighIns: [[Double]]
            let line: [[Double]]
            let weeklyChangeKg: Double?
        }
        struct Jump: Decodable {
            struct Expected: Decodable {
                let changeKg: Double
                let days: Int
                let foodOpposes: Bool
            }
            let name: String
            let weighIns: [[Double]]
            /// Ends yesterday; nil where the diary is not complete.
            let intake: [Int?]
            let maintenance: Double
            let margin: Double
            let goal: WeightGoal
            let expected: Expected?
        }
        let trends: [Trend]
        let jumps: [Jump]
    }

    private static let calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Berlin")!
        return calendar
    }()
    private static let now = calendar.date(from: DateComponents(year: 2026, month: 11, day: 9, hour: 13))!

    private static func day(_ ago: Int, hour: Int = 8, minute: Int = 0) -> Date {
        let day = calendar.date(byAdding: .day, value: -ago, to: calendar.startOfDay(for: now))!
        return calendar.date(bySettingHour: hour, minute: minute, second: 0, of: day)!
    }

    private static func examples() throws -> Examples {
        let url = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("shared/weight-trend/examples.json")
        return try JSONDecoder().decode(Examples.self, from: Data(contentsOf: url))
    }

    /// Readings of one day a minute apart, in their order.
    private static func entries(_ weighIns: [[Double]]) -> [WeightEntry] {
        weighIns.enumerated().map { WeightEntry(date: day(Int($1[0]), minute: $0 % 60), weightKg: $1[1]) }
    }

    @Test func trendMatchesSharedExamples() throws {
        for example in try Self.examples().trends {
            let weights = Self.entries(example.weighIns)
            let line = WeightTrendLine.line(weights.shuffled(), calendar: Self.calendar)
            try #require(line.count == example.line.count, "\(example.name)")
            for (point, expected) in zip(line, example.line) {
                #expect(Self.calendar.isDate(point.date, inSameDayAs: Self.day(Int(expected[0]))), "\(example.name)")
                #expect(abs(point.kg - expected[1]) < 1e-5, "\(example.name)")
            }
            let weekly = WeightTrendLine.weeklyChangeKg(weights, now: Self.now, calendar: Self.calendar)
            #expect((weekly == nil) == (example.weeklyChangeKg == nil), "\(example.name)")
            if let weekly, let expected = example.weeklyChangeKg { #expect(abs(weekly - expected) < 1e-5, "\(example.name)") }
        }
    }

    @Test func jumpsMatchSharedExamples() throws {
        for example in try Self.examples().jumps {
            let today = example.weighIns.last { $0[0] == 0 }
            let earlier = example.weighIns.last { $0[0] > 0 }
            var jump: WeightJump?
            if let today, let earlier, Int(earlier[0]) <= example.intake.count {
                jump = WeightJump.check(
                    fromKg: earlier[1], toKg: today[1], calories: Array(example.intake.suffix(Int(earlier[0]))),
                    maintenance: example.maintenance, margin: example.margin, goal: example.goal
                )
            }
            #expect(jump?.days == example.expected?.days, "\(example.name)")
            #expect(jump?.foodOpposes == example.expected?.foodOpposes, "\(example.name)")
            if let jump, let expected = example.expected { #expect(abs(jump.changeKg - expected.changeKg) < 1e-5, "\(example.name)") }
        }
    }

    // MARK: From the diary

    private static var profile: UserProfile {
        var profile = UserProfile.default
        profile.goal = .lose
        profile.goalWeightKg = 75
        profile.customCalories = 1_900
        return profile
    }

    private static func diary(days: Int, calories: Int = 1_900) -> [FoodEntry] {
        (1...days).flatMap { ago in
            [(MealType.breakfast, 8), (.lunch, 13), (.dinner, 19)].map { meal, hour in
                FoodEntry(name: "Meal", calories: calories / 3, protein: 30, carbs: 60, fat: 20,
                          timestamp: day(ago, hour: hour), source: .manual, mealType: meal)
            }
        }
    }

    @Test func aJumpIsReadFromTheDiaryAndCoachIsTold() throws {
        let weights = Self.entries([[12, 81.4], [8, 81.0], [4, 80.6], [1, 80.2], [0, 81.0]])
        let jump = try #require(WeightJump.make(
            foods: Self.diary(days: 14), weights: weights, profile: Self.profile, now: Self.now, calendar: Self.calendar
        ))
        #expect(jump.days == 1)
        #expect(jump.foodOpposes)
        #expect(abs(jump.changeKg - 0.8) < 1e-9)
        let lines = CoachForecast.lines(
            foods: Self.diary(days: 14), weights: weights, profile: Self.profile, weightMetric: true, now: Self.now, calendar: Self.calendar
        ).joined(separator: "\n")
        #expect(lines.contains("Today's weigh-in is +0.8 kg from the last one"))
        // Nothing logged yesterday: the food can't be judged.
        let gap = Self.diary(days: 14).filter { !Self.calendar.isDate($0.timestamp, inSameDayAs: Self.day(1)) }
        #expect(WeightJump.make(foods: gap, weights: weights, profile: Self.profile, now: Self.now, calendar: Self.calendar) == nil)
    }

    @Test func coachGivesTheDatesOfTheProgressCard() throws {
        let foods = Self.diary(days: 14)
        let weights = Self.entries([[12, 81.4], [8, 81.0], [4, 80.6], [0, 80.2]])
        let summary = WeightPrediction.summary(
            foods: foods, weights: weights, profile: Self.profile, usesPounds: false, now: Self.now, calendar: Self.calendar
        )
        let forecast = try #require(summary.result.forecast)
        guard case let .onTrack(days, earliest, _) = forecast.goal, let next = forecast.next, let nextDays = next.days else {
            Issue.record("expected a goal date, got \(forecast.goal)")
            return
        }
        func date(_ days: Int) -> String { CoachForecast.date(daysFromToday: days, now: Self.now, calendar: Self.calendar) }
        #expect(date(0) == "2026-11-09")
        let lines = CoachForecast.lines(
            foods: foods, weights: weights, profile: Self.profile, weightMetric: true, now: Self.now, calendar: Self.calendar
        ).joined(separator: "\n")
        #expect(lines.contains("goal weight 75.0 kg around \(date(days)) (in \(days) days"))
        #expect(lines.contains("\(String(format: "%.1f", next.kg)) kg around \(date(nextDays))"))
        if let earliest { #expect(lines.contains("\(date(earliest)) at the earliest")) }
        #expect(!lines.contains("{{"))
        #expect(!lines.contains("probably water"))
    }

    @Test func coachGivesNoDateWithoutEnoughLogs() {
        let lines = CoachForecast.lines(
            foods: Self.diary(days: 3), weights: Self.entries([[2, 80.4]]), profile: Self.profile, weightMetric: true,
            now: Self.now, calendar: Self.calendar
        ).joined(separator: "\n")
        #expect(lines.contains("3 of 7 fully logged days"))
        #expect(lines.contains("1 of 2 days with a weigh-in"))
        #expect(!lines.contains("around"))
    }
}
