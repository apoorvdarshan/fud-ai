import Foundation
import Testing
@testable import calorietracker

struct GoalEvidenceTests {
    /// "Other" is no longer offered, but a profile saved with it must still open unchanged.
    @Test func aProfileSavedWithOtherStillOpens() throws {
        var profile = UserProfile.default
        profile.gender = .other
        let restored = try JSONDecoder().decode(UserProfile.self, from: JSONEncoder().encode(profile))
        #expect(restored.gender == .other)
        #expect(Gender.choices == [.male, .female])
    }

    @Test func combinedPlanValidatesMaintenanceAndAllNutrients() throws {
        var profile = UserProfile.default
        profile.goal = .lose
        profile.weeklyChangeKg = 0.5
        let local = GeminiService.GoalCalculation.local(profile: profile, measured: nil, learned: 2550)
        #expect(local.calories == 2000)
        #expect(local.protein * 4 + local.carbs * 4 + local.fat * 9 == local.calories)
        #expect(local.nutrients == nil)
        let fromLogs = GeminiService.GoalCalculation.local(profile: profile, measured: 2600, learned: 2550)
        #expect(fromLogs.maintenance == 2550)
        #expect(fromLogs.fromLogs)
        let fromMeasured = GeminiService.GoalCalculation.local(profile: profile, measured: 2600, learned: nil)
        #expect(fromMeasured.maintenance == 2600)
        #expect(!fromMeasured.fromLogs)
        #expect(GeminiService.GoalCalculation.local(profile: profile, measured: nil, learned: nil).maintenance == Int(profile.tdee))
        var nutrients = Dictionary(uniqueKeysWithValues: OptionalNutrient.allCases.map { ($0.jsonKey, $0.defaultGoal) })
        nutrients["fiber"] = 35
        func parse(_ maintenance: Int) throws -> GeminiService.GoalCalculation {
            let payload: [String: Any] = ["maintenance": maintenance, "calories": local.calories,
                "protein": local.protein, "carbs": local.carbs, "fat": local.fat, "nutrients": nutrients]
            let text = String(decoding: try JSONSerialization.data(withJSONObject: payload), as: UTF8.self)
            return try GeminiService.parseGoalCalculation(from: text, profile: profile, combined: true)
        }
        let result = try parse(2550)
        #expect(result.maintenance == 2550)
        let goals = try #require(result.nutrients)
        let first = OptionalNutrientGoals.defaults.settingGoal(1200, for: .sodium).applying(goals)
        #expect(first.goal(for: .fiber) == 35)
        let second = OptionalNutrientGoals.decoded(from: first.encodedData).applying(.defaults)
        #expect(second.goal(for: .fiber) == 30)
        #expect(second.goal(for: .sodium) == 1200)
        #expect(throws: Error.self) { try parse(2000) }
        nutrients["iron"] = nil
        #expect(throws: Error.self) { try parse(2550) }
    }

    @Test func trainingOutsideTheAppOnlyLiftsALowEnergyBurnUntilThereAreLogs() {
        var profile = UserProfile.default
        let signature = profile.goalInputSignature
        let formula = Int(profile.tdee)
        #expect(profile.startingEnergyBurn(formula - 400) == formula - 400)

        profile.worksOutElsewhere = true
        #expect(profile.goalInputSignature != signature)
        #expect(profile.startingEnergyBurn(formula - 400) == nil)
        #expect(profile.startingEnergyBurn(formula + 200) == formula + 200)
        func maintenance(_ measured: Int?, _ learned: Int?) -> Int? {
            GeminiService.GoalCalculation.local(profile: profile, measured: measured, learned: learned).maintenance
        }
        #expect(maintenance(formula - 400, nil) == formula)
        #expect(maintenance(formula + 200, nil) == formula + 200)
        #expect(maintenance(formula + 200, formula - 300) == formula - 300)

        profile.worksOutElsewhere = false
        #expect(profile.goalInputSignature == signature)
    }

    @Test func theAIStaysWithinTheMarginOfTheLogs() throws {
        let profile = UserProfile.default
        let learned = EmpiricalMaintenance(
            calories: 2400, caloriesFromDataAlone: 2390, margin: 100, windowDays: 42,
            completeDays: 40, weighInDays: 12, weeklyChangeKg: 0
        )
        var nutrients = Dictionary(uniqueKeysWithValues: OptionalNutrient.allCases.map { ($0.jsonKey, $0.defaultGoal) })
        nutrients["fiber"] = 30
        func settled(_ stated: Int) throws -> GeminiService.GoalCalculation {
            let local = GeminiService.GoalCalculation.local(profile: profile, measured: nil, learned: stated)
            let payload: [String: Any] = ["maintenance": stated, "calories": local.calories,
                "protein": local.protein, "carbs": local.carbs, "fat": local.fat, "nutrients": nutrients]
            let text = String(decoding: try JSONSerialization.data(withJSONObject: payload), as: UTF8.self)
            return try GeminiService.parseGoalCalculation(from: text, profile: profile, combined: true, learned: learned)
        }
        #expect(try settled(2450).maintenance == 2450)
        let high = try settled(2600)
        #expect(high.maintenance == 2500)
        #expect(high.calories == 2500 + profile.calorieAdjustment)
        #expect(high.protein * 4 + high.carbs * 4 + high.fat * 9 == high.calories)
        var planned = profile
        high.apply(to: &planned)
        #expect(planned.planMaintenanceFromLogs == true)
    }

    @Test func logsCorrectAnActivityLevelThatIsFarTooHigh() throws {
        let calendar = utcCalendar
        let now = try #require(calendar.date(from: DateComponents(year: 2026, month: 8, day: 31, hour: 12)))
        var profile = UserProfile.default
        profile.activityLevel = .extraActive
        profile.goal = .gain
        profile.weeklyChangeKg = 0.5
        let eaten = Int(profile.bmr * 1.25)
        #expect(Double(eaten) < Double(profile.effectiveCalories) * 0.65)
        // Two missed days and one half-logged day a fortnight, and a steady weight.
        let foods = (1...56).filter { $0 % 14 > 1 }.flatMap { offset -> [FoodEntry] in
            let day = calendar.date(byAdding: .day, value: -offset, to: now)!
            let halves = [eaten / 2, eaten - eaten / 2]
            return (offset % 14 == 2 ? Array(halves.prefix(1)) : halves).map {
                food(name: "Meal", note: nil, calories: $0, fiber: nil, at: day)
            }
        }
        let weights = stride(from: 0, through: 56, by: 4).map {
            WeightEntry(date: calendar.date(byAdding: .day, value: -$0, to: now)!, weightKg: profile.weightKg)
        }
        let learned = try #require(EmpiricalMaintenance.estimate(
            foods: foods, weights: weights, profile: profile, now: now, calendar: calendar
        ))
        #expect(abs(learned.caloriesFromDataAlone - eaten) < 25)
        #expect(Double(learned.calories) < profile.tdee * 0.75)
    }

    @Test func aFullDayFollowsTheUsualDayOnlyWhenTheTargetIsFarOff() {
        func full(_ calories: Int, days: Int = 20, logs: Int = 3, goal: Int = 3600) -> Int {
            GoalEvidence.fullDayCalories(
                loggedDays: Array(repeating: (logs, calories), count: days), calorieGoal: goal, bmr: 1600
            )
        }
        #expect(full(2100) == 2100)
        #expect(full(2500) == 3600)
        #expect(full(2100, days: 13) == 3600)
        #expect(full(2100, logs: 1) == 3600)
        // Under the resting burn is under-logging, not a full day.
        #expect(full(1200) == 3600)
        #expect(full(2100, goal: 2200) == 2200)
    }

    @Test func profilesSavedBeforeTheSettingStillDecode() throws {
        var json = try #require(JSONSerialization.jsonObject(with: JSONEncoder().encode(UserProfile.default)) as? [String: Any])
        json["worksOutElsewhere"] = nil
        json["planMaintenanceFromLogs"] = nil
        let decoded = try JSONDecoder().decode(UserProfile.self, from: JSONSerialization.data(withJSONObject: json))
        #expect(!decoded.trainsOutsideApp)
        #expect(decoded.planMaintenanceFromLogs == nil)
    }

    @Test func evidenceUsesNinetyCompletedCalendarDaysAndExcludesToday() throws {
        let calendar = utcCalendar
        let now = try #require(calendar.date(from: DateComponents(year: 2026, month: 8, day: 31, hour: 12)))
        let yesterday = try #require(calendar.date(byAdding: .day, value: -1, to: now))
        let oldDate = try #require(calendar.date(byAdding: .day, value: -100, to: now))
        var profile = UserProfile.default
        profile.customCalories = 2_000

        let foods = [
            food(name: "Private breakfast name", note: "private note", calories: 700, fiber: 8, at: yesterday),
            food(name: "Private dinner name", note: "another secret", calories: 650, fiber: nil, at: yesterday),
            food(name: "Today's unfinished log", note: nil, calories: 1_900, fiber: 12, at: now),
            food(name: "Ancient private meal", note: nil, calories: 900, fiber: 3, at: oldDate),
        ]

        let evidence = GoalEvidence.build(
            foods: foods,
            weights: [],
            bodyFatEntries: [],
            workoutSessions: [],
            bodyMeasurements: [],
            healthEnergy: [],
            profile: profile,
            now: now,
            calendar: calendar
        )

        #expect(evidence.dailyNutrition.count == 90)
        #expect(evidence.dailyNutrition.filter { $0.coverage == .missing }.count == 89)
        #expect(evidence.dailyNutrition.last?.coverage == .likelyComplete)
        #expect(evidence.dailyNutrition.last?.fiberGrams == 8)
        #expect(evidence.dailyNutrition.last?.fiberLogCount == 1)
        #expect(evidence.dailyNutrition.allSatisfy { $0.date < calendar.startOfDay(for: now) })
        #expect(evidence.summaries.first { $0.days == 7 }?.loggedDays == 1)
        #expect(evidence.summaries.first { $0.days == 7 }?.likelyCompleteDays == 1)
    }

    @Test func promptContainsOnlyAggregatesAndExcludesPrivateFoodAndWorkoutDetails() throws {
        let calendar = utcCalendar
        let now = try #require(calendar.date(from: DateComponents(year: 2026, month: 8, day: 31, hour: 12)))
        let historyDate = try #require(calendar.date(byAdding: .day, value: -1, to: now))
        let foodEntry = food(
            name: "Sensitive family recipe",
            note: "Contains a private medication note",
            calories: 1_400,
            fiber: 20,
            at: historyDate
        )
        let workout = StrengthWorkoutSession(
            diaryDate: try #require(calendar.date(byAdding: .day, value: -2, to: now)),
            startedAt: now,
            completedAt: now,
            durationSeconds: 1_800,
            exercises: [],
            caloriesBurned: 4_321
        )
        let evidence = GoalEvidence.build(
            foods: [foodEntry],
            weights: [WeightEntry(date: historyDate, weightKg: 70.2)],
            bodyFatEntries: [BodyFatEntry(date: historyDate, bodyFatFraction: 0.18)],
            workoutSessions: [workout],
            bodyMeasurements: [BodyMeasurement(date: historyDate, waistCm: 80)],
            healthEnergy: [HealthEnergyDay(date: historyDate, activeCalories: 500, basalCalories: 1_600)],
            profile: .default,
            now: now,
            calendar: calendar
        )
        let prompt = evidence.promptSection(profile: .default)

        #expect(prompt.contains("logged kcal 1400"))
        #expect(prompt.contains("unknown intake, NOT zero intake"))
        #expect(prompt.contains("sessions 1"))
        #expect(prompt.contains("active 500, basal 1600, total 2100"))
        #expect(!prompt.contains("Sensitive family recipe"))
        #expect(!prompt.contains("private medication"))
        #expect(!prompt.contains("4321"))
        #expect(!prompt.contains(foodEntry.id.uuidString))
        #expect(prompt.contains("unchanged sites may be carried forward"))
        #expect(prompt.contains("weight span"))
    }

    @Test func genuineTimerRowsTakePrecedenceAndTodayIsIncluded() throws {
        let calendar = utcCalendar
        let now = try #require(calendar.date(from: DateComponents(year: 2026, month: 8, day: 31, hour: 12)))
        let diaryDate = calendar.startOfDay(for: now)
        let timerRow = StrengthWorkoutSession(
            diaryDate: diaryDate,
            startedAt: now,
            completedAt: now.addingTimeInterval(600),
            durationSeconds: 600,
            exercises: []
        )
        var calculatedSnapshot = StrengthWorkoutSession(
            diaryDate: diaryDate,
            startedAt: now,
            completedAt: now.addingTimeInterval(1_800),
            durationSeconds: 0,
            exercises: [],
            caloriesBurned: 500
        )
        calculatedSnapshot.healthSyncVersion = 2

        let evidence = GoalEvidence.build(
            foods: [],
            weights: [WeightEntry(date: now, weightKg: 70)],
            bodyFatEntries: [BodyFatEntry(date: now, bodyFatFraction: 0.18)],
            workoutSessions: [timerRow, calculatedSnapshot],
            bodyMeasurements: [],
            healthEnergy: [],
            profile: .default,
            now: now,
            calendar: calendar
        )

        #expect(evidence.workouts.count == 1)
        #expect(evidence.workouts.first?.sessionCount == 1)
        #expect(evidence.workouts.first?.durationMinutes == 10)
        #expect(evidence.weights.count == 1)
        #expect(evidence.bodyFat.count == 1)
    }

    @Test func knownBodyFatAutomaticallyUsesKatchAndProteinUsesFullBodyweightRates() {
        var profile = UserProfile.default
        profile.weightKg = 70
        profile.heightCm = 175
        profile.bodyFatPercentage = 0.50
        profile.useBodyFatInBMR = false
        profile.activityLevel = .moderate
        profile.goal = .maintain

        #expect(profile.usesBodyFatForBMR)
        #expect(abs(profile.bmr - (370 + 21.6 * 0.50 * 70)) < 0.001)
        #expect(profile.proteinGoal == 112)

        profile.bodyFatPercentage = nil
        #expect(!profile.usesBodyFatForBMR)
        #expect(profile.proteinGoal == 112)
    }

    @Test func totalEnergySignalNeedsThreeTotalDays() throws {
        let calendar = utcCalendar
        let now = try #require(calendar.date(from: DateComponents(year: 2026, month: 8, day: 31, hour: 12)))
        let energy = try (1...3).map { offset in
            let date = try #require(calendar.date(byAdding: .day, value: -offset, to: now))
            return HealthEnergyDay(
                date: date,
                activeCalories: 400 + offset * 10,
                basalCalories: offset == 1 ? 1_600 : nil
            )
        }
        let evidence = GoalEvidence.build(
            foods: [],
            weights: [],
            bodyFatEntries: [],
            workoutSessions: [],
            bodyMeasurements: [],
            healthEnergy: energy,
            profile: .default,
            now: now,
            calendar: calendar
        )

        let week = try #require(evidence.signalSummaries.first { $0.days == 7 })
        #expect(week.healthEnergyDays == 3)
        #expect(week.averageActiveCalories == 420)
        #expect(week.averageTotalCalories == nil)
    }

    @Test func empiricalForecastExcludesTodaysIncompleteDiary() throws {
        let calendar = utcCalendar
        let now = try #require(calendar.date(from: DateComponents(year: 2026, month: 8, day: 31, hour: 12)))
        let yesterday = try #require(calendar.date(byAdding: .day, value: -1, to: now))
        let twoDaysAgo = try #require(calendar.date(byAdding: .day, value: -2, to: now))
        var profile = UserProfile.default
        profile.customCalories = 2_000
        let forecast = WeightAnalysisService.compute(
            weights: [
                WeightEntry(date: twoDaysAgo, weightKg: 70.5),
                WeightEntry(date: yesterday, weightKg: 70.4),
                WeightEntry(date: now, weightKg: 70.3),
            ],
            foods: [
                food(name: "day one", note: nil, calories: 1_400, fiber: nil, at: twoDaysAgo),
                food(name: "day two", note: nil, calories: 1_600, fiber: nil, at: yesterday),
                food(name: "today partial", note: nil, calories: 300, fiber: nil, at: now),
            ],
            profile: profile,
            now: now,
            calendar: calendar
        )

        #expect(forecast.avgDailyCalories == 1_500)
        #expect(forecast.daysOfFoodData == 2)
        #expect(forecast.weightEntriesUsed == 3)
        #expect(forecast.hasEnoughData)
    }

    @Test func formulaAndHealthEnergyAggregationStayConsistent() {
        var profile = UserProfile.default
        profile.goal = .lose
        profile.weeklyChangeKg = 0.5
        #expect(profile.calorieAdjustment == -550)

        let history = [
            HealthEnergyDay(date: .now, activeCalories: 400, basalCalories: 1_600),
            HealthEnergyDay(date: .now, activeCalories: 500, basalCalories: 1_600),
            HealthEnergyDay(date: .now, activeCalories: 600, basalCalories: 1_600),
        ]
        let summary = HealthKitManager.energySummary(from: history, requestedDays: 14)
        #expect(summary?.activeAverageCalories == 500)
        #expect(summary?.basalAverageCalories == 1_600)
        #expect(summary?.totalAverageCalories == 2_100)

        let basalOnly = [
            HealthEnergyDay(date: .now, activeCalories: 0, basalCalories: 1_600),
            HealthEnergyDay(date: .now, activeCalories: 0, basalCalories: 1_650),
            HealthEnergyDay(date: .now, activeCalories: 0, basalCalories: 1_700),
        ]
        #expect(HealthKitManager.energySummary(from: basalOnly, requestedDays: 14) == nil)
    }

    @Test func goalParserRequiresEveryMacroAndNormalizesExactEnergy() throws {
        var missingMacroThrew = false
        do {
            _ = try GeminiService.parseGoalCalculation(
                from: #"{"calories":2000,"protein":150,"carbs":200}"#
            )
        } catch {
            missingMacroThrew = true
        }
        #expect(missingMacroThrew)

        let normalized = try GeminiService.parseGoalCalculation(
            from: #"{"calories":2000,"protein":150,"carbs":215,"fat":61,"reason":"test"}"#
        )
        #expect(normalized.calories == 2_000)
        #expect(normalized.protein == 150)
        #expect(normalized.fat == 60)
        #expect(normalized.carbs == 215)
        #expect(normalized.protein * 4 + normalized.carbs * 4 + normalized.fat * 9 == normalized.calories)

        #expect(throws: (any Error).self) {
            try GeminiService.parseGoalCalculation(
                from: #"{"calories":800,"protein":500,"carbs":1200,"fat":400}"#
            )
        }
        #expect(throws: (any Error).self) {
            try GeminiService.parseGoalCalculation(
                from: #"{"calories":2000,"protein":0,"carbs":500,"fat":0}"#
            )
        }
        #expect(throws: (any Error).self) {
            try GeminiService.parseGoalCalculation(
                from: #"{"calories":800,"protein":200,"carbs":0,"fat":10}"#
            )
        }
        #expect(throws: (any Error).self) {
            try GeminiService.parseGoalCalculation(
                from: #"{"calories":2000,"protein":300,"carbs":110,"fat":40}"#,
                profile: .default
            )
        }
        #expect(throws: (any Error).self) {
            try GeminiService.parseGoalCalculation(
                from: #"{"calories":6000,"protein":112,"carbs":1289,"fat":44}"#,
                profile: .default
            )
        }

        let oddCalories = try GeminiService.parseGoalCalculation(
            from: #"{"calories":801,"protein":70,"carbs":29,"fat":45}"#
        )
        #expect(oddCalories.protein * 4 + oddCalories.carbs * 4 + oddCalories.fat * 9 == 801)
    }

    private var utcCalendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        return calendar
    }

    private func food(
        name: String,
        note: String?,
        calories: Int,
        fiber: Double?,
        at timestamp: Date
    ) -> FoodEntry {
        FoodEntry(
            name: name,
            calories: calories,
            protein: 40,
            carbs: 80,
            fat: 30,
            timestamp: timestamp,
            source: .manual,
            fiber: fiber,
            customNote: note,
            ingredients: [MealIngredient(name: "Secret ingredient", grams: 10, calories: 20, protein: 1, carbs: 2, fat: 1)]
        )
    }
}
