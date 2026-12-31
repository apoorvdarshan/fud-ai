import Foundation

/// Reads the app's stores for the lookups in `CoachAppData`. Coach chat and Live Voice share it.
/// It only reads: no new permission is asked for, and nothing about other Challenge participants,
/// API keys or server addresses is ever part of an answer.
@MainActor
struct CoachAppDataSource {
    let food: FoodStore
    let water: WaterStore
    let weight: WeightStore
    let bodyFat: BodyFatStore
    let workouts: StrengthWorkoutStore
    let measurements: BodyMeasurementStore
    let healthWorkouts: ImportedHealthWorkoutStore
    let repeating: RepeatingFoodStore?
    let challenge: WeeklyChallengeStore
    let profile: () -> UserProfile
    /// Step totals from Apple Health, for the days given.
    let dailySteps: (Date, Date) async -> [StepDay]
    var defaults: UserDefaults = .standard
    var calendar: Calendar = .current
    var now: () -> Date = Date.init

    /// The answer to one of `CoachAppData.toolNames`, or nil for another tool.
    func answer(name: String, arguments: [String: Any]) async -> [String: Any]? {
        // Food and water are on the diary's day, which can start later than the calendar's.
        let isDiary = ["get_nutrition_totals", "get_water_history"].contains(name)
        let today = RepeatingDay(isDiary ? DiaryDay.today(now: now(), calendar: calendar) : now(), calendar: calendar)
        let from = arguments["from"] as? String, to = arguments["to"] as? String
        let days = CoachAppData.Days(from: from, to: to, today: today)
        switch name {
        case "get_nutrition_totals":
            return CoachAppData.answer(nutrition(days), days: days)
        case "get_water_history":
            return CoachAppData.answer(waterDays(days), days: days)
        case "get_steps":
            return CoachAppData.answer(await steps(days), days: days)
        case "get_health_workouts":
            return CoachAppData.answer(importedWorkouts, days: days)
        case "get_body_measurements":
            let isAll = [from, to].allSatisfy { $0?.isEmpty ?? true }
            return CoachAppData.answer(bodyMeasurements, days: isAll ? nil : days)
        case "get_saved_foods":
            return CoachAppData.answer(savedFoods)
        case "get_insights":
            return CoachAppData.answer(await insights())
        case "get_app_guide":
            return CoachAppData.guide(settings: settings)
        default:
            return nil
        }
    }

    // MARK: - Logs

    private func start(of day: RepeatingDay) -> Date { day.date(atMinuteOfDay: 0, calendar: calendar) }

    private func day(_ date: Date) -> String { RepeatingDay(date, calendar: calendar).isoString }

    private func nutrition(_ days: CoachAppData.Days) -> CoachAppData.Nutrition {
        let profile = profile()
        let first = start(of: days.from), end = start(of: days.to.adding(days: 1))
        let byDay = Dictionary(grouping: food.loggedEntries.lazy.filter { $0.timestamp >= first && $0.timestamp < end }) {
            calendar.startOfDay(for: $0.timestamp)
        }
        let goals = defaults.data(forKey: OptionalNutrientGoals.storageKey).map(OptionalNutrientGoals.decoded) ?? .defaults
        return CoachAppData.Nutrition(
            calories: profile.effectiveCalories,
            protein: profile.effectiveProtein,
            carbs: profile.effectiveCarbs,
            fat: profile.effectiveFat,
            goals: OptionalNutrient.allCases.map {
                .init(key: "\($0.jsonKey)_\($0.unit)", amount: goals.goal(for: $0), isLimit: $0.goalStyle == "limit")
            },
            days: byDay.map { date, entries in
                var nutrients: [String: Double] = [:]
                for entry in entries { nutrients.merge(CoachTools.nutrients(of: entry), uniquingKeysWith: +) }
                return .init(
                    day: day(date),
                    calories: entries.reduce(0) { $0 + $1.calories },
                    protein: entries.reduce(0) { $0 + $1.protein },
                    carbs: entries.reduce(0) { $0 + $1.carbs },
                    fat: entries.reduce(0) { $0 + $1.fat },
                    nutrients: nutrients
                )
            }
        )
    }

    private var isWaterTracked: Bool { defaults.bool(forKey: WaterSettings.enabledKey) }
    private var waterGoalMl: Int { defaults.object(forKey: WaterSettings.dailyGoalKey) as? Int ?? WaterSettings.defaultDailyGoalMl }
    private var isHealthConnected: Bool { defaults.bool(forKey: "healthKitEnabled") }

    private func waterDays(_ days: CoachAppData.Days) -> CoachAppData.Water {
        let first = start(of: days.from), end = start(of: days.to.adding(days: 1))
        let byDay = Dictionary(grouping: water.entries.filter { $0.date >= first && $0.date < end }) { day($0.date) }
        return .init(
            isTracked: isWaterTracked,
            goalMl: waterGoalMl,
            days: byDay.map { .init(day: $0, amount: $1.reduce(0) { $0 + $1.milliliters }) }
        )
    }

    private func steps(_ days: CoachAppData.Days) async -> CoachAppData.Steps {
        guard isHealthConnected else { return .init(isConnected: false, days: []) }
        let totals = await dailySteps(start(of: days.from), start(of: days.to))
        return .init(isConnected: true, days: totals.map { .init(day: day($0.date), amount: $0.steps) })
    }

    private var importedWorkouts: CoachAppData.HealthWorkouts {
        .init(isConnected: isHealthConnected || healthWorkouts.showsCOROS, workouts: healthWorkouts.workouts.map { workout in
            let time = calendar.dateComponents([.hour, .minute], from: workout.startedAt)
            return .init(
                day: workout.diaryDateKey,
                time: workout.hasUnknownTime == true ? "" : CoachAppData.clock((time.hour ?? 0) * 60 + (time.minute ?? 0)),
                activity: workout.activityTitle,
                minutes: workout.durationMinutes,
                calories: workout.totalEnergyBurned,
                distanceMeters: workout.distance,
                source: workout.sourceName ?? workout.deviceName
            )
        })
    }

    private var bodyMeasurements: [CoachAppData.Measurement] {
        let profile = profile()
        return measurements.entries.filter(\.hasAnyValue).map { entry in
            var values: [String: Double] = [:]
            values["neck_cm"] = entry.neckCm
            values["waist_cm"] = entry.waistCm
            values["hips_cm"] = entry.hipsCm
            values["chest_cm"] = entry.chestCm
            values["upper_arm_cm"] = entry.upperArmCm
            values["thigh_cm"] = entry.thighCm
            values["calf_cm"] = entry.calfCm
            values["wrist_cm"] = entry.wristCm
            values["waist_to_hip"] = entry.waistToHipRatio
            values["waist_to_height"] = entry.waistToHeightRatio(heightCm: profile.heightCm)
            values["navy_body_fat_percent"] = entry.usNavyBodyFatPercent(gender: profile.gender, heightCm: profile.heightCm)
            let frame = entry.wristFrame(gender: profile.gender, heightCm: profile.heightCm)
            return .init(day: day(entry.date), values: values, frame: frame?.rawValue)
        }
    }

    private var savedFoods: CoachAppData.SavedFoods {
        func saved(_ entry: FoodEntry) -> CoachAppData.SavedFoods.Food {
            .init(
                name: entry.name, calories: entry.calories, protein: entry.protein, carbs: entry.carbs, fat: entry.fat,
                serving: VoiceAssistantFoodBuilder.servingText(for: entry)
            )
        }
        let tomorrow = MealPlanning.plannedStart(now: now(), calendar: calendar)
        return .init(
            favorites: food.favorites.map(saved),
            repeating: (repeating?.foods ?? []).map {
                .init(
                    food: saved($0.food), meal: $0.food.mealType.rawValue, weekdays: $0.weekdays.sorted(),
                    minuteOfDay: $0.minuteOfDay, isPaused: $0.isPaused
                )
            },
            planned: food.entries.filter { $0.timestamp >= tomorrow }.sorted { $0.timestamp < $1.timestamp }.map {
                .init(food: saved($0), meal: $0.mealType.rawValue, day: day($0.timestamp))
            }
        )
    }

    // MARK: - What the app works out

    private func insights() async -> CoachAppData.Insights {
        let profile = profile(), now = now()
        let isHealthAgeShown = HealthInsightsSettings.isShown(HealthInsightsSettings.showHealthAgeKey, in: defaults)
        let isDietShown = HealthInsightsSettings.isShown(HealthInsightsSettings.showDietQualityScoreKey, in: defaults)
        let maintenance = Self.maintenance(profile: profile, foods: food.loggedEntries, weights: weight.entries, now: now)
        let diary = WeeklyChallengeDiary(
            food: food, water: water, workouts: workouts, healthWorkouts: healthWorkouts,
            countsHealthWorkouts: challenge.countsHealthWorkouts,
            goals: WeeklyChallengeGoals(profile: profile, defaults: defaults), now: now
        )
        let points = diary.thisWeek.score.points ?? WeeklyChallengePoints()
        // Before the first food of the day the run up to yesterday still stands.
        let loggedAt = food.loggedEntries.map(\.timestamp)
        let diaryToday = DiaryDay.today(now: now, calendar: calendar)
        let streakToday = NotificationManager.currentStreak(loggedAt: loggedAt, now: diaryToday, calendar: calendar)
        let yesterday = calendar.date(byAdding: .day, value: -1, to: diaryToday) ?? diaryToday
        let streak = streakToday > 0
            ? streakToday
            : NotificationManager.currentStreak(loggedAt: loggedAt, now: yesterday, calendar: calendar)
        return .init(
            streakDays: streak,
            hasLoggedToday: streakToday > 0,
            maintenance: maintenance.calories,
            maintenanceFromLogs: maintenance.isFromLogs,
            calorieGoal: profile.effectiveCalories,
            isDietShown: isDietShown,
            dietLast7Days: isDietShown ? diet(lastDays: 7, now: now) : nil,
            dietLast28Days: isDietShown ? diet(lastDays: 28, now: now) : nil,
            isHealthAgeShown: isHealthAgeShown,
            healthAge: isHealthAgeShown ? await healthAge(profile: profile, now: now) : nil,
            challenge: .init(
                isJoined: challenge.isJoined,
                weekStart: diary.thisWeek.week.key,
                points: .init(
                    workouts: points.activity, nutrition: points.nutrition, logging: points.consistency, water: points.hydration
                ),
                lastWeekTotal: diary.lastWeek.score.points?.total ?? 0
            )
        )
    }

    /// The maintenance figure Home and Settings show, and whether it comes from the user's logs yet.
    static func maintenance(
        profile: UserProfile, foods: [FoodEntry], weights: [WeightEntry], now: Date = .now
    ) -> (calories: Int, isFromLogs: Bool) {
        if let planned = profile.planMaintenance { return (planned, profile.planMaintenanceFromLogs ?? false) }
        if let learned = EmpiricalMaintenance.estimate(foods: foods, weights: weights, profile: profile, now: now) {
            return (learned.calories, true)
        }
        return (profile.maintenanceBreakdown.maintenanceCalories, false)
    }

    private func diet(lastDays count: Int, now: Date) -> CoachAppData.Insights.Diet? {
        let today = calendar.startOfDay(for: now)
        let range = (calendar.date(byAdding: .day, value: 1 - count, to: today) ?? today)...today
        let foods = HealthInsightsSnapshot.foods(food.loggedEntries, in: range, calendar: calendar)
        let result = DietQualityScorer.scorePeriod(HealthInsightsInputs.dietDays(foods, in: range, calendar: calendar))
        return result.summary.map {
            .init(
                score: $0.rounded, grade: $0.grade.englishName, scoredDays: result.scoredDays,
                weakest: $0.lowest?.englishName
            )
        }
    }

    private func healthAge(profile: UserProfile, now: Date) async -> CoachAppData.Insights.HealthAge? {
        let window = HealthInsightsInputs.window(endingAt: now, calendar: calendar)
        let steps = isHealthConnected ? await dailySteps(window.lowerBound, window.upperBound) : nil
        let snapshot = HealthInsightsSnapshot.make(
            profile: profile, weights: weight.entries, bodyFat: bodyFat.entries, sessions: workouts.completedSessions,
            importedWorkouts: healthWorkouts.workouts, foods: food.loggedEntries, stepDays: steps,
            water: isWaterTracked ? water.entries : nil, waterGoalMl: waterGoalMl, window: window, calendar: calendar
        )
        let gathered = HealthInsightsInputs.gather(snapshot, now: now, calendar: calendar)
        return HealthInsightsInputs.report(gathered).map { report in
            .init(
                years: report.estimate.wholeYears, age: report.ageYears,
                factors: report.rows.map {
                    .init(name: $0.factor.rawValue, years: $0.years, isKnown: !$0.reason.isMissingData)
                }
            )
        }
    }

    // MARK: - Settings

    /// Android gives the same names, with one reminder for food instead of one for each meal.
    private var settings: [String: Any] {
        let profile = profile()
        func isOn(_ key: String, default fallback: Bool = true) -> Bool { defaults.object(forKey: key) as? Bool ?? fallback }
        /// "07:30", or "off".
        func reminder(_ name: String, on: Bool = true, hour: Int, minute: Int = 0) -> String {
            guard isOn("\(name)Enabled", default: on) else { return "off" }
            return CoachAppData.clock(
                (defaults.object(forKey: "\(name)Hour") as? Int ?? hour) * 60
                    + (defaults.object(forKey: "\(name)Minute") as? Int ?? minute)
            )
        }
        let schedule = WaterReminderSchedule(defaults: defaults)
        let waterReminder = !isOn(WaterSettings.reminderEnabledKey, default: false) || !isWaterTracked
            ? "off"
            : schedule.repeats
                ? "every \(schedule.intervalHours) h from \(CoachAppData.clock(schedule.startMinute)) to \(CoachAppData.clock(schedule.endMinute))"
                : reminder("waterReminder", hour: 14)
        let meals = MealScheduleSettings.current
        return [
            "notifications_allowed_in_app": isOn("notificationsEnabled", default: false),
            "reminders": [
                "breakfast": reminder("breakfastReminder", hour: 8),
                "lunch": reminder("lunchReminder", hour: 12),
                "dinner": reminder("dinnerReminder", hour: 19),
                "logging_streak": reminder("streakReminder", hour: 21),
                "daily_summary": reminder("dailySummary", hour: 20),
                "log_weight": reminder("weightLogReminder", hour: 8),
                "log_body_fat": reminder("bodyFatLogReminder", on: false, hour: 8),
                "water": waterReminder,
            ],
            "meals_start_at": [
                "breakfast": CoachAppData.clock(meals.breakfastStartMinutes),
                "lunch": CoachAppData.clock(meals.lunchStartMinutes),
                "dinner": CoachAppData.clock(meals.dinnerStartMinutes),
                "snack": CoachAppData.clock(meals.snackStartMinutes),
            ],
            "day_starts_at": CoachAppData.clock(DiaryDay.startMinutes(in: defaults)),
            "weight_unit": defaults.string(forKey: "weightUnit") ?? "lbs",
            "height_unit": defaults.string(forKey: "heightUnit") ?? "ftin",
            "energy_unit": defaults.string(forKey: EnergyUnit.storageKey) ?? EnergyUnit.defaultUnit.rawValue,
            "week_starts_on": isOn("weekStartsOnMonday") ? "Monday" : "Sunday",
            "water_tracking": isWaterTracked,
            "water_goal_ml": waterGoalMl,
            "fasting_tracking": isOn(FastingSettings.enabledKey, default: false),
            "adaptive_goals": isOn(AdaptiveGoalSettings.enabledKey),
            "energy_burn_goals": isOn(EnergyBurnSettings.enabledKey, default: false),
            "works_out_outside_app": profile.trainsOutsideApp,
            "health_data_connected": isHealthConnected,
            "cloud_backup": isOn(CloudBackupService.enabledKey, default: false),
            "ai_access": AIModeSettings.isHosted ? "Fud AI plan or free scans" : "own API key",
            "allergen_sensitivities": profile.allergenSensitivities ?? [],
            "hidden_tabs": TabBarSettings.hiddenTabs(in: defaults).map(\.rawValue).sorted(),
        ]
    }
}

// MARK: - English names for the model

private extension DietQualityGrade {
    var englishName: String {
        switch self {
        case .excellent: "excellent"
        case .good: "good"
        case .fair: "fair"
        case .needsWork: "needs work"
        }
    }
}

private extension DietQualityComponent {
    var englishName: String {
        switch self {
        case .fiber: "fiber"
        case .fatQuality: "fat quality"
        case .micronutrients: "vitamins and minerals"
        case .protein: "protein"
        case .omega3: "omega-3"
        case .addedSugar: "added sugar"
        case .saturatedFat: "saturated fat"
        case .sodium: "sodium"
        }
    }
}
