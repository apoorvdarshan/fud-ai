import SwiftUI

/// The person's own two weeks, worked out from the diary on this phone: what the Challenge page
/// shows, and what is sent for people who joined.
struct WeeklyChallengeDiary {
    let thisWeek: WeeklyChallengeWeekSummary
    let lastWeek: WeeklyChallengeWeekSummary

    init(
        food: FoodStore, water: WaterStore, workouts: StrengthWorkoutStore,
        healthWorkouts: ImportedHealthWorkoutStore, countsHealthWorkouts: Bool,
        goals: WeeklyChallengeGoals, now: Date
    ) {
        let current = WeeklyChallengeWeek.containing(now)
        let previous = current.previous()
        // The diary can hold tens of thousands of entries; only these two weeks matter.
        let foods = food.loggedEntries.lazy.filter { $0.timestamp >= previous.start }.map {
            WeeklyChallengeFoodSample(date: $0.timestamp, calories: $0.calories, protein: $0.protein)
        }
        let drinks = water.entries.lazy.filter { $0.date >= previous.start }.map {
            WeeklyChallengeWaterSample(date: $0.date, milliliters: $0.milliliters)
        }
        let activities = workouts.completedSessions.map {
            WeeklyChallengeActivitySample(date: $0.calendarDiaryDate, calories: $0.caloriesBurned)
        }
        let healthDays = countsHealthWorkouts ? healthWorkouts.workouts.map(\.calendarDiaryDate) : []
        let samples = (foods: Array(foods), water: Array(drinks))

        func summary(_ week: WeeklyChallengeWeek) -> WeeklyChallengeWeekSummary {
            WeeklyChallengeAggregator.week(
                week, now: now, foods: samples.foods, water: samples.water,
                activities: activities, healthWorkouts: healthDays, goals: goals
            )
        }
        thisWeek = summary(current)
        lastWeek = summary(previous)
    }
}

/// The diary's two weeks for a view of the challenge.
struct WeeklyChallengeDiarySource: DynamicProperty {
    @Environment(FoodStore.self) private var foodStore
    @Environment(WaterStore.self) private var waterStore
    @Environment(ProfileStore.self) private var profileStore
    @Environment(StrengthWorkoutStore.self) private var strengthWorkoutStore
    @Environment(ImportedHealthWorkoutStore.self) private var importedHealthWorkoutStore
    @Environment(WeeklyChallengeStore.self) private var store
    @AppStorage(WaterSettings.enabledKey) private var waterTrackingEnabled = false
    @AppStorage(WaterSettings.dailyGoalKey) private var waterDailyGoal = WaterSettings.defaultDailyGoalMl

    /// Goes through the whole diary, so ask once per redraw.
    var diary: WeeklyChallengeDiary {
        WeeklyChallengeDiary(
            food: foodStore, water: waterStore, workouts: strengthWorkoutStore,
            healthWorkouts: importedHealthWorkoutStore, countsHealthWorkouts: store.countsHealthWorkouts,
            goals: WeeklyChallengeGoals(
                profile: profileStore.profile, waterTracked: waterTrackingEnabled, waterGoalMilliliters: waterDailyGoal
            ),
            now: store.now()
        )
    }
}

extension WeeklyChallengeGoals {
    /// The calorie, protein and water goals Home shows now.
    init(profile: UserProfile, waterTracked: Bool, waterGoalMilliliters: Int) {
        self.init(
            calories: profile.effectiveCalories,
            protein: profile.effectiveProtein,
            waterMilliliters: waterTracked ? waterGoalMilliliters : 0
        )
    }

    /// The same outside a view, from the saved settings.
    init(profile: UserProfile, defaults: UserDefaults = .standard) {
        self.init(
            profile: profile,
            waterTracked: defaults.bool(forKey: WaterSettings.enabledKey),
            waterGoalMilliliters: defaults.object(forKey: WaterSettings.dailyGoalKey) as? Int ?? WaterSettings.defaultDailyGoalMl
        )
    }
}
