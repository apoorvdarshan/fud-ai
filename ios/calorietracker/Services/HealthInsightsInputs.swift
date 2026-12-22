import Foundation

// Gathers what the health age and the diet quality score are worked out from, following the
// table "What the apps feed in" in shared/health-insights/README.md. The pure part works on
// plain dated values so tests can feed it made-up store data; `HealthInsightsSnapshot.make`
// reads the app's own models on the main actor.

/// The two Settings switches. Both are on by default; a missing value means on.
enum HealthInsightsSettings {
    nonisolated static let showHealthAgeKey = "showHealthAge"
    nonisolated static let showDietQualityScoreKey = "showDietQualityScore"

    nonisolated static func isShown(_ key: String, in defaults: UserDefaults = .standard) -> Bool {
        defaults.object(forKey: key) as? Bool ?? true
    }
}

nonisolated struct HealthInsightsDatedValue: Equatable, Sendable {
    var date: Date
    var value: Double
}

nonisolated struct HealthInsightsFood: Equatable, Sendable {
    var date: Date
    var entry: DietQualityEntry
}

/// Plain copies of everything the estimate reads, taken from the stores.
nonisolated struct HealthInsightsSnapshot: Equatable, Sendable {
    var ageYears: Int
    var sex: HealthAgeSex
    var heightCm: Double
    var profileWeightKg: Double
    var profileBodyFatFraction: Double?
    var activityLevel: HealthAgeActivityLevel
    /// Every weigh-in, kg.
    var weights: [HealthInsightsDatedValue] = []
    /// Every body fat reading, as a fraction.
    var bodyFat: [HealthInsightsDatedValue] = []
    /// Minutes of each completed workout, logged in the app or imported from Health, dated by its day.
    var workoutMinutes: [HealthInsightsDatedValue] = []
    /// False when the user has never logged or imported a workout.
    var hasLoggedWorkouts = false
    /// "I work out outside Fud AI" is on in Settings.
    var trainsOutsideApp = false
    var foods: [HealthInsightsFood] = []
    /// Daily steps; nil when Apple Health access is off.
    var stepDays: [HealthInsightsDatedValue]? = nil
    /// Water logs in ml; nil when water tracking is off.
    var water: [HealthInsightsDatedValue]? = nil
    var waterGoalMl: Double = 2_000
}

nonisolated struct HealthInsightsGathered: Equatable, Sendable {
    let input: HealthAgeInput
    /// The window's diet quality, scored with the 5 day minimum.
    let dietQuality: DietQualityPeriodResult
    let waterTrackingOn: Bool
}

/// Why a factor row reads the way it does.
nonisolated enum HealthAgeReason: Equatable, Sendable {
    case bmi(Double)
    /// A fraction.
    case bodyFat(Double)
    case workouts(minutesPerWeek: Int)
    case steps(perDay: Int)
    case activityLevel
    case dietScore(Int)
    case dietNotEnoughDays
    /// Average intake divided by the goal.
    case water(ratio: Double)
    case waterTrackingOff
    case waterNotEnoughLogs
}

nonisolated enum HealthAgeFactor: String, CaseIterable, Sendable {
    case weight
    case activity
    case diet
    case water
}

nonisolated struct HealthAgeFactorRow: Equatable, Sendable, Identifiable {
    let factor: HealthAgeFactor
    /// Rounded to one decimal.
    let years: Double
    let reason: HealthAgeReason
    var id: HealthAgeFactor { factor }
}

nonisolated enum HealthAgeComparison: Equatable, Sendable {
    case younger
    case older
    case matches

    /// Compares the headline (the whole year) with the age, so the line always agrees with it.
    init(wholeYears: Int, ageYears: Int) {
        if wholeYears < ageYears {
            self = .younger
        } else if wholeYears > ageYears {
            self = .older
        } else {
            self = .matches
        }
    }
}

/// What the Health age card shows.
nonisolated struct HealthAgeReport: Equatable, Sendable {
    let estimate: HealthAgeEstimate
    let ageYears: Int
    let rows: [HealthAgeFactorRow]

    var comparison: HealthAgeComparison {
        HealthAgeComparison(wholeYears: estimate.wholeYears, ageYears: ageYears)
    }
}

nonisolated enum HealthInsightsInputs {
    /// All windows are the last 28 days, today included.
    static let windowDays = 28
    /// The earliest weigh-in is a starting weight only this many days before the latest.
    static let minimumStartingWeightSpanDays = 14
    static let minimumStepDays = 7
    static let minimumWaterDays = 7
    static let minimumDietDays = 5

    /// The window's days, as day starts: 27 days before today through today.
    static func window(endingAt now: Date, calendar: Calendar) -> ClosedRange<Date> {
        let today = calendar.startOfDay(for: now)
        let start = calendar.date(byAdding: .day, value: -(windowDays - 1), to: today) ?? today
        return start...today
    }

    /// The latest weigh-in, else the profile weight.
    static func currentWeight(_ weights: [HealthInsightsDatedValue], profileWeightKg: Double) -> Double {
        valid(weights).max { $0.date < $1.date }?.value ?? profileWeightKg
    }

    /// The earliest weigh-in, when there are at least two and it is at least 14 days older than the latest.
    static func startingWeight(_ weights: [HealthInsightsDatedValue], calendar: Calendar) -> Double? {
        let entries = valid(weights)
        guard entries.count >= 2,
              let earliest = entries.min(by: { $0.date < $1.date }),
              let latest = entries.max(by: { $0.date < $1.date })
        else { return nil }
        let days = calendar.dateComponents(
            [.day],
            from: calendar.startOfDay(for: earliest.date),
            to: calendar.startOfDay(for: latest.date)
        ).day ?? 0
        return days >= minimumStartingWeightSpanDays ? earliest.value : nil
    }

    /// The latest body fat reading, else the profile value.
    static func bodyFat(_ readings: [HealthInsightsDatedValue], profileFraction: Double?) -> Double? {
        if let latest = valid(readings).max(by: { $0.date < $1.date }) { return latest.value }
        guard let profileFraction, profileFraction.isFinite, profileFraction > 0 else { return nil }
        return profileFraction
    }

    /// Workout minutes in the window divided by 4; unknown when no workout was ever logged.
    static func workoutMinutesPerWeek(
        _ workouts: [HealthInsightsDatedValue],
        hasLoggedWorkouts: Bool,
        window: ClosedRange<Date>,
        calendar: Calendar
    ) -> Double? {
        guard hasLoggedWorkouts else { return nil }
        let minutes = workouts
            .filter { $0.value.isFinite && $0.value > 0 && window.contains(calendar.startOfDay(for: $0.date)) }
            .reduce(0) { $0 + $1.value }
        return minutes / Double(windowDays / 7)
    }

    /// Mean of the days with steps, when at least 7 days in the window have them.
    static func stepsPerDay(_ days: [HealthInsightsDatedValue]?, window: ClosedRange<Date>, calendar: Calendar) -> Double? {
        guard let days else { return nil }
        let totals = dailyTotals(days, in: window, calendar: calendar)
        guard totals.count >= minimumStepDays else { return nil }
        return totals.values.reduce(0, +) / Double(totals.count)
    }

    /// Mean intake of the days with water divided by the goal, when tracking is on and at
    /// least 7 days in the window have water.
    static func waterGoalRatio(
        _ logs: [HealthInsightsDatedValue]?,
        goalMl: Double,
        window: ClosedRange<Date>,
        calendar: Calendar
    ) -> Double? {
        guard let logs, goalMl.isFinite, goalMl > 0 else { return nil }
        let totals = dailyTotals(logs, in: window, calendar: calendar)
        guard totals.count >= minimumWaterDays else { return nil }
        return totals.values.reduce(0, +) / Double(totals.count) / goalMl
    }

    /// The logged food of each day in `range` (day starts), oldest first; days without food are left out.
    static func dietDays(_ foods: [HealthInsightsFood], in range: ClosedRange<Date>, calendar: Calendar) -> [[DietQualityEntry]] {
        var byDay: [Date: [DietQualityEntry]] = [:]
        for food in foods {
            let day = calendar.startOfDay(for: food.date)
            guard range.contains(day) else { continue }
            byDay[day, default: []].append(food.entry)
        }
        return byDay.keys.sorted().compactMap { byDay[$0] }
    }

    static func gather(_ snapshot: HealthInsightsSnapshot, now: Date, calendar: Calendar) -> HealthInsightsGathered {
        let window = window(endingAt: now, calendar: calendar)
        let diet = DietQualityScorer.scorePeriod(
            dietDays(snapshot.foods, in: window, calendar: calendar),
            minimumScoredDays: minimumDietDays
        )
        let input = HealthAgeInput(
            ageYears: snapshot.ageYears,
            sex: snapshot.sex,
            heightCm: snapshot.heightCm,
            weightKg: currentWeight(snapshot.weights, profileWeightKg: snapshot.profileWeightKg),
            activityLevel: snapshot.activityLevel,
            bodyFatFraction: bodyFat(snapshot.bodyFat, profileFraction: snapshot.profileBodyFatFraction),
            workoutMinutesPerWeek: workoutMinutesPerWeek(
                snapshot.workoutMinutes, hasLoggedWorkouts: snapshot.hasLoggedWorkouts, window: window, calendar: calendar
            ),
            stepsPerDay: stepsPerDay(snapshot.stepDays, window: window, calendar: calendar),
            dietQualityScore: diet.summary?.score,
            waterGoalRatio: waterGoalRatio(snapshot.water, goalMl: snapshot.waterGoalMl, window: window, calendar: calendar),
            startWeightKg: startingWeight(snapshot.weights, calendar: calendar),
            trainsOutsideApp: snapshot.trainsOutsideApp
        )
        return HealthInsightsGathered(input: input, dietQuality: diet, waterTrackingOn: snapshot.water != nil)
    }

    /// The card's content; nil when there is no estimate (under 18, no height or weight).
    static func report(_ gathered: HealthInsightsGathered) -> HealthAgeReport? {
        guard let estimate = HealthAgeCalculator.estimate(gathered.input).estimate else { return nil }
        let input = gathered.input
        let weightReason: HealthAgeReason
        if estimate.weightSource == .bodyFat, let fat = input.bodyFatFraction {
            weightReason = .bodyFat(fat)
        } else {
            weightReason = .bmi(estimate.bmi)
        }
        let activityReason: HealthAgeReason
        switch estimate.activitySource {
        case .workouts:
            activityReason = .workouts(minutesPerWeek: HealthInsightsMath.roundHalfUp(input.workoutMinutesPerWeek ?? 0))
        case .steps:
            activityReason = .steps(perDay: HealthInsightsMath.roundHalfUp(input.stepsPerDay ?? 0))
        case .activityLevel:
            activityReason = .activityLevel
        }
        let dietReason: HealthAgeReason = estimate.dietUsed
            ? .dietScore(HealthInsightsMath.roundHalfUp(min(100, input.dietQualityScore ?? 0)))
            : .dietNotEnoughDays
        let waterReason: HealthAgeReason
        if estimate.waterUsed, let ratio = input.waterGoalRatio {
            waterReason = .water(ratio: ratio)
        } else {
            waterReason = gathered.waterTrackingOn ? .waterNotEnoughLogs : .waterTrackingOff
        }
        return HealthAgeReport(
            estimate: estimate,
            ageYears: input.ageYears,
            rows: [
                HealthAgeFactorRow(factor: .weight, years: estimate.weightYears, reason: weightReason),
                HealthAgeFactorRow(factor: .activity, years: estimate.activityYears, reason: activityReason),
                HealthAgeFactorRow(factor: .diet, years: estimate.dietYears, reason: dietReason),
                HealthAgeFactorRow(factor: .water, years: estimate.waterYears, reason: waterReason),
            ]
        )
    }

    private static func valid(_ values: [HealthInsightsDatedValue]) -> [HealthInsightsDatedValue] {
        values.filter { $0.value.isFinite && $0.value > 0 }
    }

    /// Totals per day in the window, keeping only days with something above zero.
    private static func dailyTotals(
        _ values: [HealthInsightsDatedValue],
        in window: ClosedRange<Date>,
        calendar: Calendar
    ) -> [Date: Double] {
        var totals: [Date: Double] = [:]
        for item in values where item.value.isFinite && item.value > 0 {
            let day = calendar.startOfDay(for: item.date)
            guard window.contains(day) else { continue }
            totals[day, default: 0] += item.value
        }
        return totals
    }
}

/// Numbers as the cards show them, in the user's locale.
nonisolated enum HealthInsightsFormat {
    /// Signed years to one decimal: "+1.0", "-1.5", "0.0".
    static func signedYears(_ years: Double, locale: Locale = .current) -> String {
        HealthInsightsMath.round1(years).formatted(
            .number.precision(.fractionLength(1)).sign(strategy: .always(includingZero: false)).locale(locale)
        )
    }

    static func oneDecimal(_ value: Double, locale: Locale = .current) -> String {
        value.formatted(.number.precision(.fractionLength(1)).locale(locale))
    }

    /// A fraction as a percentage: 0.18 → "18%", 0.065 → "6.5%".
    static func percent(_ fraction: Double, locale: Locale = .current) -> String {
        fraction.formatted(.percent.precision(.fractionLength(0...1)).locale(locale))
    }

    static func wholePercent(_ fraction: Double, locale: Locale = .current) -> String {
        fraction.formatted(.percent.precision(.fractionLength(0)).locale(locale))
    }
}

// MARK: - Reading the app's stores

extension DietQualityEntry {
    @MainActor init(food: FoodEntry) {
        self.init(
            calories: Double(food.calories),
            protein: food.protein,
            carbs: food.carbs,
            fat: food.fat,
            fiber: food.fiber,
            addedSugar: food.addedSugar,
            saturatedFat: food.saturatedFat,
            monounsaturatedFat: food.monounsaturatedFat,
            polyunsaturatedFat: food.polyunsaturatedFat,
            transFat: food.transFat,
            sodium: food.sodium,
            omega3: food.omega3,
            potassium: food.potassium,
            calcium: food.calcium,
            iron: food.iron,
            magnesium: food.magnesium,
            zinc: food.zinc,
            vitaminA: food.vitaminA,
            vitaminC: food.vitaminC,
            vitaminD: food.vitaminD,
            vitaminE: food.vitaminE,
            vitaminK: food.vitaminK,
            vitaminB12: food.vitaminB12,
            folate: food.folate
        )
    }
}

extension HealthInsightsSnapshot {
    /// Food logged on the days of `range` (day starts).
    @MainActor static func foods(_ entries: [FoodEntry], in range: ClosedRange<Date>, calendar: Calendar) -> [HealthInsightsFood] {
        entries.compactMap { entry in
            range.contains(calendar.startOfDay(for: entry.timestamp))
                ? HealthInsightsFood(date: entry.timestamp, entry: DietQualityEntry(food: entry))
                : nil
        }
    }

    /// Minutes of the in-app workouts. A day's calculated-burn record is a snapshot of the
    /// day's plan, not another workout: it counts only on a day with no completed session,
    /// the same rule the adaptive goal evidence follows.
    @MainActor static func inAppWorkoutMinutes(_ sessions: [StrengthWorkoutSession]) -> [HealthInsightsDatedValue] {
        Dictionary(grouping: sessions, by: \.stableDiaryDateKey).values.flatMap { day -> [HealthInsightsDatedValue] in
            let completed = day.filter { $0.caloriesBurned == nil }
            let counted: [StrengthWorkoutSession]
            if completed.isEmpty {
                let latest = day.max {
                    let left = $0.healthSyncVersion ?? 0, right = $1.healthSyncVersion ?? 0
                    return left == right ? $0.completedAt < $1.completedAt : left < right
                }
                counted = latest.map { [$0] } ?? []
            } else {
                counted = completed
            }
            return counted.map { session in
                let seconds: Double
                if session.durationSeconds > 0 {
                    seconds = Double(session.durationSeconds)
                } else {
                    seconds = session.exercises.compactMap(\.durationSeconds)
                        .filter { $0.isFinite && $0 > 0 }
                        .reduce(0, +)
                }
                return HealthInsightsDatedValue(date: session.calendarDiaryDate, value: seconds / 60)
            }
        }
    }

    /// Minutes of every workout the estimate reads, in the app and from Health, in date order.
    /// The Health age card refreshes when this changes, as when a recalculated burn snapshot
    /// keeps its zero duration but saves different exercise times.
    @MainActor static func workoutMinutes(
        sessions: [StrengthWorkoutSession],
        importedWorkouts: [ImportedHealthWorkout]
    ) -> [HealthInsightsDatedValue] {
        let imported = importedWorkouts.map {
            HealthInsightsDatedValue(date: $0.calendarDiaryDate, value: Double($0.durationSeconds) / 60)
        }
        return (inAppWorkoutMinutes(sessions) + imported).sorted {
            $0.date == $1.date ? $0.value < $1.value : $0.date < $1.date
        }
    }

    @MainActor static func make(
        profile: UserProfile,
        weights: [WeightEntry],
        bodyFat: [BodyFatEntry],
        sessions: [StrengthWorkoutSession],
        importedWorkouts: [ImportedHealthWorkout],
        foods: [FoodEntry],
        stepDays: [StepDay]?,
        water: [WaterEntry]?,
        waterGoalMl: Int,
        window: ClosedRange<Date>,
        calendar: Calendar
    ) -> HealthInsightsSnapshot {
        HealthInsightsSnapshot(
            ageYears: profile.age,
            sex: HealthAgeSex(rawValue: profile.gender.rawValue) ?? .other,
            heightCm: profile.heightCm,
            profileWeightKg: profile.weightKg,
            profileBodyFatFraction: profile.bodyFatPercentage,
            activityLevel: HealthAgeActivityLevel(rawValue: profile.activityLevel.rawValue) ?? .moderate,
            weights: weights.map { HealthInsightsDatedValue(date: $0.date, value: $0.weightKg) },
            bodyFat: bodyFat.map { HealthInsightsDatedValue(date: $0.date, value: $0.bodyFatFraction) },
            workoutMinutes: workoutMinutes(sessions: sessions, importedWorkouts: importedWorkouts),
            hasLoggedWorkouts: !sessions.isEmpty || !importedWorkouts.isEmpty,
            trainsOutsideApp: profile.trainsOutsideApp,
            foods: Self.foods(foods, in: window, calendar: calendar),
            stepDays: stepDays?.map { HealthInsightsDatedValue(date: $0.date, value: Double($0.steps)) },
            water: water?.map { HealthInsightsDatedValue(date: $0.date, value: Double($0.milliliters)) },
            waterGoalMl: Double(waterGoalMl)
        )
    }
}