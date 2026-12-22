import Foundation

/// Points per habit, of one day or of a whole week. shared/challenge/README.md has the rules;
/// Android and the server follow the same examples.
struct WeeklyChallengePoints: Codable, Equatable, Hashable {
    var activity = 0
    var nutrition = 0
    var consistency = 0
    var hydration = 0

    static let fullDay = WeeklyChallengePoints(activity: 25, nutrition: 40, consistency: 20, hydration: 15)

    var total: Int { activity + nutrition + consistency + hydration }

    /// The points of one habit, or all of them for Overall.
    subscript(category: WeeklyChallengeCategory) -> Int {
        switch category {
        case .overall: total
        case .activity: activity
        case .nutrition: nutrition
        case .consistency: consistency
        case .hydration: hydration
        }
    }

    static func + (a: Self, b: Self) -> Self {
        Self(activity: a.activity + b.activity, nutrition: a.nutrition + b.nutrition,
             consistency: a.consistency + b.consistency, hydration: a.hydration + b.hydration)
    }
}

/// The daily goals Home shows now.
struct WeeklyChallengeGoals: Equatable {
    var calories: Int
    var protein: Int
    /// 0 while water tracking is off.
    var waterMilliliters: Int
}

/// What was logged on one day of the week, and what it is worth.
struct WeeklyChallengeDay: Equatable, Identifiable {
    let date: Date
    var foodsLogged = 0
    var calories = 0
    var protein = 0.0
    var workedOut = false
    /// Calories of the workouts in Fud AI, which app versions with day counts still read.
    var workoutCalories = 0
    var waterMilliliters = 0

    var id: Date { date }

    /// Rounded half up, as on Android.
    var proteinGrams: Int { protein.isFinite ? Int((max(protein, 0) + 0.5).rounded(.down)) : 0 }

    /// Whole numbers only, so both apps agree.
    func points(goals: WeeklyChallengeGoals) -> WeeklyChallengePoints {
        let full = WeeklyChallengePoints.fullDay
        let logged = foodsLogged > 0
        return WeeklyChallengePoints(
            activity: workedOut ? full.activity : 0,
            nutrition: logged ? Self.caloriePoints(calories, goal: goals.calories)
                + Self.share(of: 15, amount: proteinGrams, goal: goals.protein) : 0,
            consistency: logged ? full.consistency : 0,
            hydration: Self.share(of: full.hydration, amount: waterMilliliters, goal: goals.waterMilliliters)
        )
    }

    /// 25 within 5% of the goal, falling evenly to 0 at 25% away.
    private static func caloriePoints(_ eaten: Int, goal: Int) -> Int {
        guard goal > 0, eaten > 0 else { return 0 }
        return min(max((127 * goal - 500 * abs(eaten - goal)) / (4 * goal), 0), 25)
    }

    /// All of `points` at the goal, less in proportion below it.
    private static func share(of points: Int, amount: Int, goal: Int) -> Int {
        guard goal > 0, amount > 0 else { return 0 }
        return min(points, (2 * points * amount + goal) / (2 * goal))
    }
}

/// One Monday-to-Sunday week from the diary on this phone.
struct WeeklyChallengeWeekSummary: Equatable {
    let week: WeeklyChallengeWeek
    let goals: WeeklyChallengeGoals
    /// Monday to Sunday. Days to come are empty.
    let days: [WeeklyChallengeDay]
    /// The totals that are sent when the person joined.
    let score: WeeklyChallengeScore

    var points: WeeklyChallengePoints { score.points ?? WeeklyChallengePoints() }
}

struct WeeklyChallengeFoodSample: Equatable {
    let date: Date
    let calories: Int
    var protein = 0.0
}

struct WeeklyChallengeWaterSample: Equatable {
    let date: Date
    let milliliters: Int
}

struct WeeklyChallengeActivitySample: Equatable {
    let date: Date
    let calories: Int?
}

enum WeeklyChallengeAggregator {
    /// - Parameter healthWorkouts: days with a workout from Apple Health, empty unless the person counts them.
    static func week(
        _ week: WeeklyChallengeWeek,
        now: Date = .now,
        calendar: Calendar = .current,
        foods: [WeeklyChallengeFoodSample],
        water: [WeeklyChallengeWaterSample],
        activities: [WeeklyChallengeActivitySample],
        healthWorkouts: [Date] = [],
        goals: WeeklyChallengeGoals
    ) -> WeeklyChallengeWeekSummary {
        func dayStart(_ offset: Int, from date: Date) -> Date {
            calendar.startOfDay(for: calendar.date(byAdding: .day, value: offset, to: date) ?? date)
        }
        var days = (0..<7).map { WeeklyChallengeDay(date: dayStart($0, from: week.start)) }
        // Nothing dated after today counts.
        let end = min(dayStart(7, from: week.start), dayStart(1, from: calendar.startOfDay(for: now)))
        func index(of date: Date) -> Int? {
            guard date < end else { return nil }
            return days.lastIndex { $0.date <= date }
        }

        for food in foods {
            guard let day = index(of: food.date) else { continue }
            days[day].foodsLogged += 1
            days[day].calories += food.calories
            days[day].protein += food.protein
        }
        for drink in water {
            guard let day = index(of: drink.date) else { continue }
            days[day].waterMilliliters += max(0, drink.milliliters)
        }
        for workout in activities {
            guard let calories = workout.calories, calories > 0, let day = index(of: workout.date) else { continue }
            days[day].workedOut = true
            days[day].workoutCalories += calories
        }
        for date in healthWorkouts {
            guard let day = index(of: date) else { continue }
            days[day].workedOut = true
        }

        let calorieGoal = Double(max(goals.calories, 0))
        let onCalorieGoal = calorieGoal * 0.85...calorieGoal * 1.15
        return WeeklyChallengeWeekSummary(
            week: week,
            goals: goals,
            days: days,
            score: WeeklyChallengeScore(
                weekStart: week.key,
                activityDays: days.count(where: \.workedOut),
                nutritionDays: calorieGoal > 0
                    ? days.count { $0.foodsLogged > 0 && onCalorieGoal.contains(Double($0.calories)) } : 0,
                consistencyDays: days.count { $0.foodsLogged > 0 },
                hydrationDays: goals.waterMilliliters > 0
                    ? days.count { $0.waterMilliliters >= goals.waterMilliliters } : 0,
                activityKcal: days.reduce(0) { $0 + min($1.workoutCalories, 2_000) },
                points: days.map { $0.points(goals: goals) }.reduce(WeeklyChallengePoints()) { $0 + $1 }
            )
        )
    }
}
