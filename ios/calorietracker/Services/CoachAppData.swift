import Foundation

/// The lookups Coach and Live Voice have beyond the logs in `CoachTools`: nutrition against goals,
/// water, steps, watch workouts, measurements, saved foods, insights and the app guide.
///
/// Their names, descriptions and the guide are in the bundled `coach_app_tools.json`, which Android
/// reads too. This part turns plain values into the answers; `CoachAppDataSource` reads the stores.
/// shared/coach-data/examples.json has the answers both apps must give.
nonisolated enum CoachAppData {

    // MARK: - Catalog

    struct Catalog: Decodable, Sendable {
        enum DateRange: String, Decodable, Sendable { case none, optional, required }

        struct Tool: Decodable, Sendable {
            let name: String
            let description: String
            let range: DateRange
        }

        struct Topic: Decodable, Sendable {
            let topic: String
            let how: String?
            let ios: String?
        }

        let tools: [Tool]
        let guide: [Topic]
    }

    static let catalog: Catalog = {
        guard let url = Bundle.main.url(forResource: "coach_app_tools", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let catalog = try? JSONDecoder().decode(Catalog.self, from: data) else {
            assertionFailure("coach_app_tools.json could not be read")
            return Catalog(tools: [], guide: [])
        }
        return catalog
    }()

    static let toolNames = catalog.tools.map(\.name)
    static let descriptions = Dictionary(uniqueKeysWithValues: catalog.tools.map { ($0.name, $0.description) })

    static func parameterSchema(for name: String) -> [String: Any]? {
        guard let tool = catalog.tools.first(where: { $0.name == name }) else { return nil }
        guard tool.range != .none else { return ["type": "object", "properties": [String: Any]()] }
        let optional = tool.range == .optional ? "Optional " : ""
        var schema: [String: Any] = [
            "type": "object",
            "properties": [
                "from": ["type": "string", "description": "\(optional)ISO date yyyy-MM-dd, inclusive start"],
                "to": ["type": "string", "description": "\(optional)ISO date yyyy-MM-dd, inclusive end"],
            ],
        ]
        if tool.range == .required { schema["required"] = ["from", "to"] }
        return schema
    }

    // MARK: - Dates

    /// The days asked for, both included. Never past today, and a year at most.
    struct Days: Equatable, Sendable {
        static let maximum = 366
        static let usual = 30

        let from: RepeatingDay
        let to: RepeatingDay
        let today: RepeatingDay

        init(from: String?, to: String?, today: RepeatingDay) {
            func day(_ text: String?) -> RepeatingDay? {
                text.flatMap { RepeatingDay(isoString: String($0.trimmingCharacters(in: .whitespaces).prefix(10))) }
            }
            var last = day(to) ?? today
            var first = day(from) ?? min(last, today).adding(days: 1 - Self.usual)
            if first > last { swap(&first, &last) }
            last = min(last, today)
            first = min(first, last)
            self.today = today
            self.to = last
            self.from = max(first, last.adding(days: 1 - Self.maximum))
        }

        var count: Int { to.ordinal - from.ordinal + 1 }

        func contains(_ day: String) -> Bool { day >= from.isoString && day <= to.isoString }
    }

    // MARK: - What the answers are made from

    struct Nutrition: Codable, Equatable, Sendable {
        struct Goal: Codable, Equatable, Sendable {
            /// With its unit, as in `get_food_entries`: "fiber_g".
            var key: String
            var amount: Double
            /// A most, like sodium, instead of an aim.
            var isLimit: Bool
        }

        struct Day: Codable, Equatable, Sendable {
            var day: String
            var calories: Int
            var protein: Double
            var carbs: Double
            var fat: Double
            /// Only nutrients known for some food of the day.
            var nutrients: [String: Double]
        }

        var calories: Int
        var protein: Int
        var carbs: Int
        var fat: Int
        var goals: [Goal]
        var days: [Day]
    }

    struct Amount: Codable, Equatable, Sendable {
        var day: String
        var amount: Int
    }

    struct Water: Codable, Equatable, Sendable {
        var isTracked: Bool
        var goalMl: Int
        var days: [Amount]
    }

    struct Steps: Codable, Equatable, Sendable {
        var isConnected: Bool
        var days: [Amount]
    }

    struct HealthWorkouts: Codable, Equatable, Sendable {
        struct Workout: Codable, Equatable, Sendable {
            var day: String
            /// Empty when only the day is known.
            var time: String
            var activity: String
            var minutes: Int
            var calories: Int?
            var distanceMeters: Double?
            var source: String?
        }

        var isConnected: Bool
        var workouts: [Workout]
    }

    struct Measurement: Codable, Equatable, Sendable {
        var day: String
        /// "waist_cm" and the other sites, then the figures worked out from them.
        var values: [String: Double]
        var frame: String?
    }

    struct SavedFoods: Codable, Equatable, Sendable {
        struct Food: Codable, Equatable, Sendable {
            var name: String
            var calories: Int
            var protein: Double
            var carbs: Double
            var fat: Double
            var serving: String?
        }

        struct Repeating: Codable, Equatable, Sendable {
            var food: Food
            var meal: String
            /// 1 = Monday ... 7 = Sunday.
            var weekdays: [Int]
            var minuteOfDay: Int
            var isPaused: Bool
        }

        struct Planned: Codable, Equatable, Sendable {
            var food: Food
            var meal: String
            var day: String
        }

        var favorites: [Food]
        var repeating: [Repeating]
        var planned: [Planned]
    }

    struct Insights: Codable, Equatable, Sendable {
        struct Diet: Codable, Equatable, Sendable {
            var score: Int
            var grade: String
            var scoredDays: Int
            var weakest: String?
        }

        struct HealthAge: Codable, Equatable, Sendable {
            struct Factor: Codable, Equatable, Sendable {
                var name: String
                var years: Double
                /// False while there is nothing logged to judge it by.
                var isKnown: Bool
            }

            var years: Int
            var age: Int
            var factors: [Factor]
        }

        struct Challenge: Codable, Equatable, Sendable {
            struct Points: Codable, Equatable, Sendable {
                var workouts: Int
                var nutrition: Int
                var logging: Int
                var water: Int

                var total: Int { workouts + nutrition + logging + water }
            }

            var isJoined: Bool
            var weekStart: String
            var points: Points
            var lastWeekTotal: Int
        }

        var streakDays: Int
        var hasLoggedToday: Bool
        var maintenance: Int
        var maintenanceFromLogs: Bool
        var calorieGoal: Int
        /// Off in Settings.
        var isDietShown: Bool
        var dietLast7Days: Diet?
        var dietLast28Days: Diet?
        var isHealthAgeShown: Bool
        var healthAge: HealthAge?
        var challenge: Challenge
    }

    // MARK: - Answers

    /// Longer ranges give the averages and leave out each day's other nutrients.
    static let longestRangeWithNutrients = 31
    static let maximumRows = 200
    static let maximumSavedFoods = 60

    static func answer(_ nutrition: Nutrition, days range: Days) -> [String: Any] {
        let days = nutrition.days.filter { range.contains($0.day) }.sorted { $0.day < $1.day }
        var goals: [String: Any] = [
            "calories": nutrition.calories,
            "protein_g": nutrition.protein,
            "carbs_g": nutrition.carbs,
            "fat_g": nutrition.fat,
        ]
        let nutrients = nutrition.goals.filter { $0.amount > 0 || $0.isLimit }
        goals["nutrients"] = Dictionary(uniqueKeysWithValues: nutrients.map {
            ($0.key, ["amount": $0.amount, "type": $0.isLimit ? "limit" : "target"] as [String: Any])
        })
        var answer: [String: Any] = bounds(range)
        answer["current_goals"] = goals
        answer["days_with_food"] = days.count
        let averaged = finished(days, today: range.today) { $0.day }
        if !averaged.isEmpty {
            func average(_ value: (Nutrition.Day) -> Double) -> Double {
                averaged.reduce(0) { $0 + value($1) } / Double(averaged.count)
            }
            var averages: [String: Any] = [
                "calories": Int(average { Double($0.calories) }.rounded()),
                "protein_g": tenth(average(\.protein)),
                "carbs_g": tenth(average(\.carbs)),
                "fat_g": tenth(average(\.fat)),
            ]
            for key in Set(averaged.flatMap(\.nutrients.keys)) {
                averages[key] = rounded(average { $0.nutrients[key] ?? 0 }, of: key)
            }
            answer["average_per_day_with_food"] = averages
            answer["average_leaves_out_today"] = averaged.count < days.count
        }
        let showsNutrients = range.count <= longestRangeWithNutrients
        answer["days"] = days.map { day -> [String: Any] in
            var row: [String: Any] = [
                "date": day.day,
                "calories": day.calories,
                "protein_g": tenth(day.protein),
                "carbs_g": tenth(day.carbs),
                "fat_g": tenth(day.fat),
            ]
            if showsNutrients {
                for (key, amount) in day.nutrients where row[key] == nil { row[key] = rounded(amount, of: key) }
            }
            return row
        }
        return answer
    }

    static func answer(_ water: Water, days range: Days) -> [String: Any] {
        let days = water.days.filter { range.contains($0.day) && $0.amount > 0 }.sorted { $0.day < $1.day }
        var answer = bounds(range)
        answer["tracking_on"] = water.isTracked
        answer["goal_ml"] = water.goalMl
        answer["days_with_water"] = days.count
        answer["days_goal_reached"] = days.count { $0.amount >= water.goalMl }
        addAverage(of: days, as: "average_ml", today: range.today, to: &answer)
        answer["days"] = days.map { ["date": $0.day, "ml": $0.amount, "goal_reached": $0.amount >= water.goalMl] as [String: Any] }
        return answer
    }

    static func answer(_ steps: Steps, days range: Days) -> [String: Any] {
        let days = steps.days.filter { range.contains($0.day) && $0.amount > 0 }.sorted { $0.day < $1.day }
        var answer = bounds(range)
        answer["connected"] = steps.isConnected
        if !steps.isConnected { answer["note"] = notConnected }
        answer["days_with_steps"] = days.count
        addAverage(of: days, as: "average_steps", today: range.today, to: &answer)
        answer["days"] = days.map { ["date": $0.day, "steps": $0.amount] as [String: Any] }
        return answer
    }

    static func answer(_ health: HealthWorkouts, days range: Days) -> [String: Any] {
        let workouts = health.workouts.filter { range.contains($0.day) }
            .sorted { ($0.day, $0.time, $0.activity) < ($1.day, $1.time, $1.activity) }
        var answer = bounds(range)
        answer["connected"] = health.isConnected
        if !health.isConnected { answer["note"] = notConnected }
        answer["count"] = workouts.count
        answer["total_minutes"] = workouts.reduce(0) { $0 + $1.minutes }
        // The newest when there are too many to list.
        answer["workouts"] = workouts.suffix(maximumRows).map { workout -> [String: Any] in
            var row: [String: Any] = [
                "date": workout.day,
                "activity": workout.activity,
                "minutes": workout.minutes,
            ]
            row["time"] = workout.time.isEmpty ? nil : workout.time
            row["calories"] = workout.calories
            row["distance_km"] = workout.distanceMeters.map { ($0 / 10).rounded() / 100 }
            row["source"] = workout.source
            return row
        }
        return answer
    }

    /// `range` nil: every measurement.
    static func answer(_ measurements: [Measurement], days range: Days?) -> [String: Any] {
        let found = measurements.filter { range?.contains($0.day) ?? true }.sorted { $0.day < $1.day }
        var answer = range.map(bounds) ?? [:]
        answer["count"] = found.count
        answer["measurements"] = found.suffix(maximumRows).map { measurement -> [String: Any] in
            var row: [String: Any] = measurement.values.mapValues { ($0 * 100).rounded() / 100 }
            row["date"] = measurement.day
            row["frame"] = measurement.frame
            return row
        }
        return answer
    }

    static func answer(_ saved: SavedFoods) -> [String: Any] {
        func row(_ food: SavedFoods.Food, _ more: [String: Any] = [:]) -> [String: Any] {
            var row: [String: Any] = [
                "name": food.name,
                "calories": food.calories,
                "protein_g": tenth(food.protein),
                "carbs_g": tenth(food.carbs),
                "fat_g": tenth(food.fat),
            ]
            row["serving"] = food.serving
            return row.merging(more) { $1 }
        }
        return [
            "favorites_count": saved.favorites.count,
            "favorites": saved.favorites.prefix(maximumSavedFoods).map { row($0) },
            "repeating": saved.repeating.map {
                row($0.food, [
                    "meal": $0.meal,
                    "days": weekdayNames($0.weekdays),
                    "time": clock($0.minuteOfDay),
                    "paused": $0.isPaused,
                ])
            },
            "planned": saved.planned.sorted { $0.day < $1.day }.prefix(maximumRows).map {
                row($0.food, ["meal": $0.meal, "date": $0.day])
            },
        ]
    }

    static func answer(_ insights: Insights) -> [String: Any] {
        func diet(_ result: Insights.Diet?) -> [String: Any] {
            guard let result else { return ["not_enough_data": true] }
            var row: [String: Any] = ["score_of_100": result.score, "grade": result.grade, "days_scored": result.scoredDays]
            row["weakest_part"] = result.weakest
            return row
        }
        let off: [String: Any] = ["turned_off_in_settings": true]
        let healthAge: [String: Any]
        if !insights.isHealthAgeShown {
            healthAge = off
        } else if let age = insights.healthAge {
            healthAge = [
                "health_age": age.years,
                "real_age": age.age,
                "years_added_by": Dictionary(uniqueKeysWithValues: age.factors.filter(\.isKnown).map { ($0.name, tenth($0.years)) }),
                "not_enough_data_for": age.factors.filter { !$0.isKnown }.map(\.name),
            ]
        } else {
            healthAge = ["not_enough_data": true]
        }
        let points = insights.challenge.points
        return [
            "logging_streak_days": insights.streakDays,
            "food_logged_today": insights.hasLoggedToday,
            "energy": [
                "estimated_maintenance_calories": insights.maintenance,
                "based_on": insights.maintenanceFromLogs ? "food and weight logs" : "profile details",
                "calorie_goal": insights.calorieGoal,
                "goal_minus_maintenance": insights.calorieGoal - insights.maintenance,
            ] as [String: Any],
            "diet_quality": insights.isDietShown
                ? ["last_7_days": diet(insights.dietLast7Days), "last_28_days": diet(insights.dietLast28Days)]
                : off,
            "health_age": healthAge,
            "challenge": [
                "joined": insights.challenge.isJoined,
                "week_start": insights.challenge.weekStart,
                "points_this_week": points.total,
                "most_points_in_a_week": 700,
                "points_by_habit": [
                    "workouts": points.workouts, "calories_and_protein": points.nutrition,
                    "logging_food": points.logging, "water": points.water,
                ],
                "points_last_week": insights.challenge.lastWeekTotal,
            ] as [String: Any],
        ]
    }

    static func guide(settings: [String: Any], topics: [Catalog.Topic] = catalog.guide) -> [String: Any] {
        [
            "settings_now": settings,
            "guide": topics.compactMap { topic in
                (topic.ios ?? topic.how).map { ["topic": topic.topic, "how": $0] }
            },
        ]
    }

    // MARK: - Helpers

    private static let notConnected =
        "Health data is not connected. The user can turn it on in Settings → Health & Data."

    private static func bounds(_ range: Days) -> [String: Any] {
        ["from": range.from.isoString, "to": range.to.isoString]
    }

    /// Today is not over, so averages leave it out unless it is all there is.
    private static func finished<Value>(_ values: [Value], today: RepeatingDay, day: (Value) -> String) -> [Value] {
        let past = values.filter { day($0) != today.isoString }
        return past.isEmpty ? values : past
    }

    private static func addAverage(of days: [Amount], as key: String, today: RepeatingDay, to answer: inout [String: Any]) {
        let averaged = finished(days, today: today) { $0.day }
        guard !averaged.isEmpty else { return }
        answer[key] = Int((Double(averaged.reduce(0) { $0 + $1.amount }) / Double(averaged.count)).rounded())
        answer["average_leaves_out_today"] = averaged.count < days.count
    }

    static func tenth(_ value: Double) -> Double { (value * 10).rounded() / 10 }

    /// Foods often have only thousandths of a B vitamin or an amino acid, so those keep three decimals.
    private static func rounded(_ value: Double, of key: String) -> Double {
        keysWithTenths.contains(key) ? tenth(value) : (value * 1_000).rounded() / 1_000
    }

    private static let keysWithTenths = Set(FoodNutrient.allCases.filter { !$0.isMapped }.map(\.exportKey))

    /// Minutes after midnight as "07:30".
    static func clock(_ minuteOfDay: Int) -> String {
        String(format: "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)
    }

    static func weekdayNames(_ weekdays: [Int]) -> String {
        let days = Set(weekdays)
        guard days.count < 7 else { return "every day" }
        return zip(1..., ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"])
            .filter { days.contains($0.0) }.map(\.1).joined(separator: ", ")
    }
}
