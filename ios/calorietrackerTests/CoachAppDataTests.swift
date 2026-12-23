import Foundation
import Testing
@testable import calorietracker

/// `shared/coach-data/examples.json`: Android's `CoachAppDataTest` follows the same examples.
@MainActor
struct CoachAppDataTests {
    private let today = RepeatingDay(isoString: "2026-12-23")!

    @Test func rangesMatchTheSharedExamples() throws {
        for example in try SharedExample.load("coach-data").ranges.list {
            let days = CoachAppData.Days(from: example.from.string, to: example.to.string, today: today)
            #expect([days.from.isoString, days.to.isoString] == example.result.strings, "\(example.about.string ?? "")")
        }
    }

    @Test func answersMatchTheSharedExamples() throws {
        let examples = try SharedExample.load("coach-data").answers.list
        #expect(Set(examples.compactMap(\.tool.string)).union(["get_app_guide"]) == Set(CoachAppData.toolNames))
        for example in examples {
            func input<Value: Decodable>(_: Value.Type) throws -> Value {
                try JSONDecoder().decode(Value.self, from: JSONSerialization.data(withJSONObject: example.input.value!))
            }
            let from = example.from.string, to = example.to.string
            let days = CoachAppData.Days(from: from, to: to, today: today)
            let answer = switch example.tool.string {
            case "get_nutrition_totals": CoachAppData.answer(try input(CoachAppData.Nutrition.self), days: days)
            case "get_water_history": CoachAppData.answer(try input(CoachAppData.Water.self), days: days)
            case "get_steps": CoachAppData.answer(try input(CoachAppData.Steps.self), days: days)
            case "get_health_workouts": CoachAppData.answer(try input(CoachAppData.HealthWorkouts.self), days: days)
            case "get_body_measurements":
                CoachAppData.answer(try input([CoachAppData.Measurement].self), days: from == nil && to == nil ? nil : days)
            case "get_saved_foods": CoachAppData.answer(try input(CoachAppData.SavedFoods.self))
            case "get_insights": CoachAppData.answer(try input(CoachAppData.Insights.self))
            default: [String: Any]()
            }
            #expect(
                try canonical(answer) == canonical(example.answer.value!),
                "\(example.about.string ?? "")"
            )
        }
    }

    private func canonical(_ value: Any) throws -> String {
        // Through text and back, so 200 and 200.0 are the same number.
        let data = try JSONSerialization.data(withJSONObject: value)
        return String(
            decoding: try JSONSerialization.data(withJSONObject: JSONSerialization.jsonObject(with: data), options: .sortedKeys),
            as: UTF8.self
        )
    }

    @Test func everyToolIsDescribedAndOfferedOnlyWithItsData() throws {
        #expect(CoachAppData.toolNames.count == 8)
        #expect(Set(CoachAppData.toolNames).isDisjoint(with: CoachTools.nutritionToolNames + CoachTools.workoutToolNames))
        for name in CoachAppData.toolNames {
            #expect(CoachTools.toolDescription(for: name).count > 40, "\(name)")
            #expect(CoachTools.parameterSchema(for: name)["type"] as? String == "object", "\(name)")
        }
        #expect(CoachTools.parameterSchema(for: "get_steps")["required"] as? [String] == ["from", "to"])
        #expect(CoachTools.parameterSchema(for: "get_body_measurements")["required"] == nil)
        #expect((CoachTools.parameterSchema(for: "get_insights")["properties"] as? [String: Any])?.isEmpty == true)

        let without = CoachTools(weights: [], bodyFats: [], foods: [])
        #expect(!without.availableToolNames.contains("get_steps"))
        var with = without
        with.appData = try CoachAppDataFixture().source
        #expect(with.availableToolNames == CoachTools.nutritionToolNames + CoachAppData.toolNames)
        with.workoutAccessEnabled = true
        // The hosted proxy takes 32 functions from Coach; two more are its proposal cards.
        #expect(with.availableToolNames.count + CoachTools.proposalToolNames.count <= 32)
    }

    @Test func theGuideHasDirectionsForEveryTopicAndTheSettings() async throws {
        let fixture = try CoachAppDataFixture()
        fixture.defaults.set(true, forKey: WaterSettings.enabledKey)
        fixture.defaults.set(true, forKey: "lunchReminderEnabled")
        fixture.defaults.set(13, forKey: "lunchReminderHour")
        fixture.defaults.set(5, forKey: "lunchReminderMinute")
        fixture.defaults.set(false, forKey: "dinnerReminderEnabled")
        let guide = try #require(await fixture.source.answer(name: "get_app_guide", arguments: [:]))
        let topics = try #require(guide["guide"] as? [[String: String]])
        #expect(topics.count == CoachAppData.catalog.guide.count)
        #expect(topics.contains { $0["how"]?.contains("Apple Health") == true })
        #expect(!topics.contains { $0["how"]?.contains("Health Connect") == true })
        let settings = try #require(guide["settings_now"] as? [String: Any])
        #expect(settings["water_tracking"] as? Bool == true)
        let reminders = try #require(settings["reminders"] as? [String: String])
        #expect(reminders["lunch"] == "13:05")
        #expect(reminders["dinner"] == "off")
        #expect(JSONSerialization.isValidJSONObject(guide))
    }

    @Test func theAppsOwnLogsAreRead() async throws {
        let fixture = try CoachAppDataFixture()
        fixture.log("Oats", calories: 400, protein: 20, fiber: 8, daysAgo: 1)
        fixture.log("Rice", calories: 600, protein: 10, fiber: nil, daysAgo: 1)
        fixture.log("Tomorrow's soup", calories: 300, protein: 9, fiber: nil, daysAgo: -1)
        fixture.water.add(milliliters: 500, on: fixture.day(-1))
        fixture.source.defaults.set(true, forKey: "healthKitEnabled")

        let nutrition = try #require(await fixture.source.answer(name: "get_nutrition_totals", arguments: [:]))
        let days = try #require(nutrition["days"] as? [[String: Any]])
        #expect(days.count == 1)
        #expect(days.first?["calories"] as? Int == 1_000)
        #expect(days.first?["fiber_g"] as? Double == 8)

        let water = try #require(await fixture.source.answer(name: "get_water_history", arguments: [:]))
        #expect(water["days_with_water"] as? Int == 1)

        let steps = try #require(await fixture.source.answer(name: "get_steps", arguments: [:]))
        #expect(steps["connected"] as? Bool == true)
        #expect(steps["average_steps"] as? Int == 7_000)

        let saved = try #require(await fixture.source.answer(name: "get_saved_foods", arguments: [:]))
        #expect((saved["planned"] as? [[String: Any]])?.compactMap { $0["name"] as? String } == ["Tomorrow's soup"])

        let insights = try #require(await fixture.source.answer(name: "get_insights", arguments: [:]))
        #expect(JSONSerialization.isValidJSONObject(insights))
        // Nothing logged today yet, so the run up to yesterday still stands.
        #expect(insights["logging_streak_days"] as? Int == 1)
        #expect(insights["food_logged_today"] as? Bool == false)
        #expect(await fixture.source.answer(name: "get_weight_history", arguments: [:]) == nil)
    }

    /// The server refuses a longer answer, which failed the whole reply.
    @Test func longAnswersAreTrimmedToWhatTheServerTakes() throws {
        func answer(_ count: Int) throws -> String {
            let foods = (1...count).map { ["name": "Meal \($0) with a long descriptive name", "kcal": $0, "fiber_g": 9.8] as [String: Any] }
            let data = try JSONSerialization.data(withJSONObject: ["count": count, "foods": foods, "from": "2026-12-01"])
            return String(decoding: data, as: UTF8.self)
        }
        let short = try answer(3)
        #expect(CoachToolResultLimiter.fit(short) == short)

        let fitted = CoachToolResultLimiter.fit(try answer(2_000))
        #expect(fitted.utf16.count <= 60_000)
        let object = try #require(try JSONSerialization.jsonObject(with: Data(fitted.utf8)) as? [String: Any])
        let kept = try #require(object["foods"] as? [[String: Any]])
        #expect(kept.count > 100)
        #expect(kept.first?["kcal"] as? Int == 1)
        #expect(object["truncated"] as? Bool == true)
        #expect(object["omitted_items"] as? Int == 2_000 - kept.count)
        #expect(object["count"] as? Int == 2_000)

        let noList = CoachToolResultLimiter.fit(#"{"text":"\#(String(repeating: "x", count: 70_000))"}"#)
        #expect(noList.contains("result_too_large"))
    }

    @Test func coachIsToldTheMaintenanceTheAppShows() {
        var profile = UserProfile.default
        profile.planMaintenance = 2_345
        profile.planMaintenanceFromLogs = true
        let summary = ChatService.profileSummaryLines(
            profile: profile, weights: [], bodyFats: [], foods: [], heightMetric: true, weightMetric: true
        ).joined(separator: "\n")
        #expect(summary.contains("Maintenance the app shows: 2345 kcal/day, from their food and weight logs"))
        profile.planMaintenance = nil
        #expect(CoachAppDataSource.maintenance(profile: profile, foods: [], weights: []).calories
            == profile.maintenanceBreakdown.maintenanceCalories)
    }
}

/// Stores with nothing in them, away from the app's own.
@MainActor
final class CoachAppDataFixture {
    private let suite = "CoachAppDataTests.\(UUID().uuidString)"
    let defaults: UserDefaults
    let food: FoodStore
    let water: WaterStore
    let source: CoachAppDataSource
    private let now: Date

    init(now: Date = .now) throws {
        self.now = now
        let defaults = try #require(UserDefaults(suiteName: suite))
        self.defaults = defaults
        let food = FoodStore(observesExternalChanges: false, defaults: defaults)
        let water = WaterStore(defaults: defaults)
        self.food = food
        self.water = water
        source = CoachAppDataSource(
            food: food,
            water: water,
            weight: WeightStore(observesExternalChanges: false, defaults: defaults),
            bodyFat: BodyFatStore(),
            workouts: StrengthWorkoutStore(defaults: defaults, storageKey: "coachAppData.workouts"),
            measurements: BodyMeasurementStore(),
            healthWorkouts: ImportedHealthWorkoutStore(defaults: defaults),
            repeating: RepeatingFoodStore(defaults: defaults),
            challenge: WeeklyChallengeStore(defaults: defaults),
            profile: { .default },
            dailySteps: { _, end in
                [StepDay(date: Calendar.current.date(byAdding: .day, value: -1, to: end) ?? end, steps: 7_000)]
            },
            defaults: defaults,
            now: { now }
        )
    }

    deinit { UserDefaults.standard.removePersistentDomain(forName: suite) }

    func day(_ offset: Int) -> Date { Calendar.current.date(byAdding: .day, value: offset, to: now) ?? now }

    func log(_ name: String, calories: Int, protein: Double, fiber: Double?, daysAgo: Int) {
        food.addEntry(FoodEntry(
            name: name, calories: calories, protein: protein, carbs: 10, fat: 5, timestamp: day(-daysAgo),
            source: .manual, mealType: .lunch, fiber: fiber
        ))
    }
}
