import Foundation

// The diet quality score and the health age estimate shown in Progress (#820, #817).
//
// The rules live in shared/health-insights/README.md and are shared with the Android app;
// scripts/health_insights_reference.py is their runnable form and writes the vectors that
// HealthInsightsVectorTests checks. Change the rules there first. Everything here is plain
// arithmetic on plain values: no UI, no storage, nothing that leaves the device.

// MARK: - Shared arithmetic

nonisolated enum HealthInsightsMath {
    static func clamp01(_ x: Double) -> Double {
        max(0, min(1, x))
    }

    /// 0 at `zero`, 1 at `full`, linear between; works whichever of the two is larger.
    static func ramp(_ x: Double, zero: Double, full: Double) -> Double {
        clamp01((x - zero) / (full - zero))
    }

    /// A whole number, halves up. Not-a-number and infinities read as 0.
    static func roundHalfUp(_ x: Double) -> Int {
        guard x.isFinite else { return 0 }
        return Int((x + 0.5).rounded(.down))
    }

    /// One decimal, halves away from zero; never returns -0.0.
    static func round1(_ x: Double) -> Double {
        let value = (abs(x) * 10 + 0.5).rounded(.down) / 10
        return x < 0 && value != 0 ? -value : value
    }

    /// Piecewise linear through `anchors` (ascending x), flat beyond both ends.
    static func interpolate(_ x: Double, through anchors: [(x: Double, y: Double)]) -> Double {
        guard let first = anchors.first, let last = anchors.last else { return 0 }
        if x <= first.x { return first.y }
        for index in 1..<anchors.count {
            let (x0, y0) = anchors[index - 1]
            let (x1, y1) = anchors[index]
            if x <= x1 {
                return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
            }
        }
        return last.y
    }
}

// MARK: - Diet quality

/// The parts of the diet quality score, in the order of the table in the README. That order
/// also breaks a tie for the part furthest from its guideline.
nonisolated enum DietQualityComponent: String, CaseIterable, Sendable {
    case fiber
    case fatQuality
    case micronutrients
    case protein
    case omega3
    case addedSugar
    case saturatedFat
    case sodium

    /// The part's share of the 100 points.
    var points: Double {
        switch self {
        case .fiber: 15
        case .fatQuality: 15
        case .micronutrients: 20
        case .protein: 10
        case .omega3: 5
        case .addedSugar: 15
        case .saturatedFat: 10
        case .sodium: 10
        }
    }
}

nonisolated enum DietQualityGrade: String, CaseIterable, Sendable {
    case excellent
    case good
    case fair
    case needsWork

    /// 80 and above Excellent, 60 to 79 Good, 40 to 59 Fair, below 40 Needs work.
    init(roundedScore: Int) {
        switch roundedScore {
        case 80...: self = .excellent
        case 60...: self = .good
        case 40...: self = .fair
        default: self = .needsWork
        }
    }
}

/// One logged food as the scorer sees it. Macros are always there; every other nutrient is
/// nil when the entry does not carry it (a manual entry has macros only).
nonisolated struct DietQualityEntry: Equatable, Sendable {
    var calories: Double
    var protein: Double
    var carbs: Double
    var fat: Double
    var fiber: Double? = nil
    var addedSugar: Double? = nil
    var saturatedFat: Double? = nil
    var monounsaturatedFat: Double? = nil
    var polyunsaturatedFat: Double? = nil
    var transFat: Double? = nil
    var sodium: Double? = nil
    var omega3: Double? = nil
    var potassium: Double? = nil
    var calcium: Double? = nil
    var iron: Double? = nil
    var magnesium: Double? = nil
    var zinc: Double? = nil
    var vitaminA: Double? = nil
    var vitaminC: Double? = nil
    var vitaminD: Double? = nil
    var vitaminE: Double? = nil
    var vitaminK: Double? = nil
    var vitaminB12: Double? = nil
    var folate: Double? = nil
}

/// The optional nutrients the scorer reads from an entry.
nonisolated enum DietQualityNutrient: Int, CaseIterable, Sendable {
    case fiber
    case addedSugar
    case saturatedFat
    case monounsaturatedFat
    case polyunsaturatedFat
    case transFat
    case sodium
    case omega3
    case potassium
    case calcium
    case iron
    case magnesium
    case zinc
    case vitaminA
    case vitaminC
    case vitaminD
    case vitaminE
    case vitaminK
    case vitaminB12
    case folate

    /// The vitamins and minerals, in the README's order.
    static let micronutrients: [DietQualityNutrient] = [
        .potassium, .calcium, .iron, .magnesium, .zinc, .vitaminA,
        .vitaminC, .vitaminD, .vitaminE, .vitaminK, .vitaminB12, .folate,
    ]

    /// FDA Daily Value for adults (21 CFR 101.9), per 2,000 kcal; nil for the other nutrients.
    var dailyValue: Double? {
        switch self {
        case .potassium: 4_700
        case .calcium: 1_300
        case .iron: 18
        case .magnesium: 420
        case .zinc: 11
        case .vitaminA: 900
        case .vitaminC: 90
        case .vitaminD: 20
        case .vitaminE: 15
        case .vitaminK: 120
        case .vitaminB12: 2.4
        case .folate: 400
        default: nil
        }
    }

    /// The entry's amount, or nil when the entry does not carry the nutrient. A value that is
    /// not a number, or below zero, cannot be a logged amount and counts as not carried.
    func amount(in entry: DietQualityEntry) -> Double? {
        let value: Double?
        switch self {
        case .fiber: value = entry.fiber
        case .addedSugar: value = entry.addedSugar
        case .saturatedFat: value = entry.saturatedFat
        case .monounsaturatedFat: value = entry.monounsaturatedFat
        case .polyunsaturatedFat: value = entry.polyunsaturatedFat
        case .transFat: value = entry.transFat
        case .sodium: value = entry.sodium
        case .omega3: value = entry.omega3
        case .potassium: value = entry.potassium
        case .calcium: value = entry.calcium
        case .iron: value = entry.iron
        case .magnesium: value = entry.magnesium
        case .zinc: value = entry.zinc
        case .vitaminA: value = entry.vitaminA
        case .vitaminC: value = entry.vitaminC
        case .vitaminD: value = entry.vitaminD
        case .vitaminE: value = entry.vitaminE
        case .vitaminK: value = entry.vitaminK
        case .vitaminB12: value = entry.vitaminB12
        case .folate: value = entry.folate
        }
        guard let value, value.isFinite, value >= 0 else { return nil }
        return value
    }
}

/// A scored day: the unrounded score and the 0 to 1 score of each part that could be judged.
nonisolated struct DietQualityDayScore: Equatable, Sendable {
    let score: Double
    let components: [DietQualityComponent: Double]

    /// The score as it is shown: a whole number, halves up.
    var rounded: Int { HealthInsightsMath.roundHalfUp(score) }
}

nonisolated enum DietQualityDayResult: Equatable, Sendable {
    /// Why a day got no score. The raw values are the reasons in the shared vectors.
    enum Reason: String, Sendable {
        /// Less than 500 kcal logged.
        case tooFewCalories
        /// Fewer than 50 of the 100 points could be judged.
        case notEnoughDetail
    }

    case scored(DietQualityDayScore)
    case notScored(Reason)

    var dayScore: DietQualityDayScore? {
        if case .scored(let score) = self { return score }
        return nil
    }
}

/// The score of a week, a month or any other run of days.
nonisolated struct DietQualityPeriodResult: Equatable, Sendable {
    struct Summary: Equatable, Sendable {
        /// The mean of the unrounded day scores.
        let score: Double
        let rounded: Int
        let grade: DietQualityGrade
        /// Each part's mean over the scored days that had it.
        let components: [DietQualityComponent: Double]
        /// The part costing the most points; nil when every part is at its guideline.
        let lowest: DietQualityComponent?
    }

    let scoredDays: Int
    /// Nil until enough days are scored.
    let summary: Summary?

    var isAvailable: Bool { summary != nil }
}

nonisolated enum DietQualityScorer {
    /// A day with less logged energy is not scored.
    static let minimumDayCalories = 500.0
    /// Share of the day's energy that must carry a nutrient before it is used.
    static let minimumCoverage = 0.6
    /// Points that must be scoreable before a day gets a score.
    static let minimumAvailablePoints = 50.0
    /// Scored days a period needs.
    static let minimumScoredDays = 3
    /// Usable vitamins and minerals their part needs.
    static let minimumMicronutrients = 4

    /// Scores one day's logged food.
    static func scoreDay(_ entries: [DietQualityEntry]) -> DietQualityDayResult {
        let nutrientCount = DietQualityNutrient.allCases.count
        var kcal = 0.0, protein = 0.0, carbs = 0.0, fat = 0.0
        // Per nutrient: the energy of the entries that carry it, and their summed amount.
        var known = [Double](repeating: 0, count: nutrientCount)
        var total = [Double](repeating: 0, count: nutrientCount)
        // Over the entries that carry saturated fat, for when mono and poly are not usable.
        var carriedSaturated = 0.0, estimatedUnsaturated = 0.0

        for entry in entries {
            let calories = amount(entry.calories)
            let entryFat = amount(entry.fat)
            kcal += calories
            protein += amount(entry.protein)
            carbs += amount(entry.carbs)
            fat += entryFat
            for nutrient in DietQualityNutrient.allCases {
                guard let value = nutrient.amount(in: entry) else { continue }
                known[nutrient.rawValue] += calories
                total[nutrient.rawValue] += value
            }
            if let saturated = DietQualityNutrient.saturatedFat.amount(in: entry) {
                let trans = DietQualityNutrient.transFat.amount(in: entry) ?? 0
                carriedSaturated += saturated
                estimatedUnsaturated += max(0, entryFat - saturated - trans)
            }
        }
        guard kcal >= minimumDayCalories else { return .notScored(.tooFewCalories) }

        func usable(_ nutrient: DietQualityNutrient) -> Bool {
            known[nutrient.rawValue] / kcal >= minimumCoverage
        }
        /// Per 1,000 kcal of the food that carries the nutrient. Only for a usable nutrient.
        func density(_ nutrient: DietQualityNutrient) -> Double {
            total[nutrient.rawValue] / known[nutrient.rawValue] * 1000
        }

        var parts: [DietQualityComponent: Double] = [:]
        if usable(.fiber) {
            parts[.fiber] = HealthInsightsMath.clamp01(density(.fiber) / 14.0)
        }
        if usable(.saturatedFat) {
            let saturated: Double
            let unsaturated: Double
            if usable(.monounsaturatedFat) && usable(.polyunsaturatedFat) {
                saturated = density(.saturatedFat)
                unsaturated = density(.monounsaturatedFat) + density(.polyunsaturatedFat)
            } else {
                // Unsaturated fat estimated as what is left of total fat.
                saturated = carriedSaturated
                unsaturated = estimatedUnsaturated
            }
            if saturated > 0 {
                parts[.fatQuality] = HealthInsightsMath.ramp(unsaturated / saturated, zero: 1.2, full: 2.5)
            } else if unsaturated > 0 {
                parts[.fatQuality] = 1
            }
            parts[.saturatedFat] = HealthInsightsMath.ramp(density(.saturatedFat) * 9 / 1000, zero: 0.16, full: 0.08)
        }
        var adequacySum = 0.0
        var adequacyCount = 0
        for nutrient in DietQualityNutrient.micronutrients {
            guard let dailyValue = nutrient.dailyValue else { continue }
            if total[nutrient.rawValue] >= dailyValue {
                // The full Daily Value is already reached, whatever the rest of the day holds
                // (this is how a supplement counts).
                adequacySum += 1
                adequacyCount += 1
            } else if usable(nutrient) {
                adequacySum += min(1, density(nutrient) * 2 / dailyValue)
                adequacyCount += 1
            }
        }
        if adequacyCount >= minimumMicronutrients {
            parts[.micronutrients] = adequacySum / Double(adequacyCount)
        }
        var energy = 4 * protein + 4 * carbs + 9 * fat
        if energy <= 0 { energy = kcal }
        parts[.protein] = HealthInsightsMath.clamp01((4 * protein / energy) / 0.15)
        if usable(.omega3) {
            parts[.omega3] = HealthInsightsMath.clamp01(density(.omega3) / 0.8)
        }
        if usable(.addedSugar) {
            parts[.addedSugar] = HealthInsightsMath.ramp(density(.addedSugar) * 4 / 1000, zero: 0.26, full: 0.065)
        }
        if usable(.sodium) {
            parts[.sodium] = HealthInsightsMath.ramp(density(.sodium), zero: 2000, full: 1100)
        }

        var available = 0.0
        var weighted = 0.0
        for component in DietQualityComponent.allCases {
            guard let score = parts[component] else { continue }
            available += component.points
            weighted += component.points * score
        }
        guard available >= minimumAvailablePoints else { return .notScored(.notEnoughDetail) }
        return .scored(DietQualityDayScore(score: 100.0 * weighted / available, components: parts))
    }

    /// Scores a period from its days, each a day's logged food. Days that cannot be scored are
    /// left out.
    static func scorePeriod(
        _ days: [[DietQualityEntry]],
        minimumScoredDays: Int = DietQualityScorer.minimumScoredDays
    ) -> DietQualityPeriodResult {
        scorePeriod(dayScores: days.compactMap { scoreDay($0).dayScore }, minimumScoredDays: minimumScoredDays)
    }

    /// The period score of days that are already scored.
    static func scorePeriod(
        dayScores: [DietQualityDayScore],
        minimumScoredDays: Int = DietQualityScorer.minimumScoredDays
    ) -> DietQualityPeriodResult {
        guard !dayScores.isEmpty, dayScores.count >= minimumScoredDays else {
            return DietQualityPeriodResult(scoredDays: dayScores.count, summary: nil)
        }
        let score = dayScores.reduce(0) { $0 + $1.score } / Double(dayScores.count)
        var components: [DietQualityComponent: Double] = [:]
        for component in DietQualityComponent.allCases {
            let values = dayScores.compactMap { $0.components[component] }
            guard !values.isEmpty else { continue }
            components[component] = values.reduce(0, +) / Double(values.count)
        }
        // The part costing the most points; the first one wins a tie.
        var lowest: DietQualityComponent?
        var gap = 1e-9
        for component in DietQualityComponent.allCases {
            guard let mean = components[component] else { continue }
            let cost = component.points * (1 - mean)
            if cost > gap {
                lowest = component
                gap = cost
            }
        }
        let rounded = HealthInsightsMath.roundHalfUp(score)
        return DietQualityPeriodResult(
            scoredDays: dayScores.count,
            summary: .init(
                score: score,
                rounded: rounded,
                grade: DietQualityGrade(roundedScore: rounded),
                components: components,
                lowest: lowest
            )
        )
    }

    /// A logged amount: anything that is not a number, or below zero, counts as nothing.
    private static func amount(_ value: Double) -> Double {
        value.isFinite && value > 0 ? value : 0
    }
}

// MARK: - Health age

nonisolated enum HealthAgeSex: String, Sendable {
    case male
    case female
    case other
}

nonisolated enum HealthAgeActivityLevel: String, CaseIterable, Sendable {
    case sedentary
    case light
    case moderate
    case active
    case veryActive
    case extraActive

    /// Years the stated activity level stands for.
    var years: Double {
        switch self {
        case .sedentary: 1.5
        case .light: 0
        case .moderate: -1.0
        case .active: -2.0
        case .veryActive: -2.5
        case .extraActive: -2.5
        }
    }
}

/// What the health age is worked out from. Optional values are nil when unknown.
nonisolated struct HealthAgeInput: Equatable, Sendable {
    /// The whole number of years the app already uses.
    var ageYears: Int
    var sex: HealthAgeSex
    var heightCm: Double
    var weightKg: Double
    var activityLevel: HealthAgeActivityLevel
    /// 0 to 1.
    var bodyFatFraction: Double? = nil
    var workoutMinutesPerWeek: Double? = nil
    var stepsPerDay: Double? = nil
    /// 0 to 100, unrounded.
    var dietQualityScore: Double? = nil
    /// Average water intake divided by the daily goal.
    var waterGoalRatio: Double? = nil
    var startWeightKg: Double? = nil
    /// They train without logging it here, so few workouts or steps say nothing against the
    /// stated activity level.
    var trainsOutsideApp = false
}

/// A health age with its four terms. Every number is rounded as it is shown: one decimal,
/// halves away from zero.
nonisolated struct HealthAgeEstimate: Equatable, Sendable {
    enum WeightSource: String, Sendable {
        case bmi
        case bodyFat
    }

    enum ActivitySource: String, Sendable {
        case activityLevel
        case workouts
        case steps
    }

    let healthAge: Double
    /// The headline: the whole year, halves up.
    let wholeYears: Int
    /// Health age minus age. Differs from `totalYears` only when the floor of 18 applies.
    let difference: Double
    let bmi: Double
    /// The four terms together, limited to between -8 and +12.
    let totalYears: Double
    let weightYears: Double
    let weightSource: WeightSource
    let activityYears: Double
    let activitySource: ActivitySource
    let dietYears: Double
    let dietUsed: Bool
    let waterYears: Double
    let waterUsed: Bool
    /// The part of the estimate the weight change since the first weigh-in explains; nil
    /// without a starting weight.
    let sinceStartYears: Double?
}

nonisolated enum HealthAgeResult: Equatable, Sendable {
    /// Why there is no estimate. The raw values are the reasons in the shared vectors.
    enum Reason: String, Sendable {
        case under18
        /// No height or no weight.
        case missingBody
    }

    case estimate(HealthAgeEstimate)
    case unavailable(Reason)

    var estimate: HealthAgeEstimate? {
        if case .estimate(let estimate) = self { return estimate }
        return nil
    }
}

nonisolated enum HealthAgeCalculator {
    static let minimumAdultAge = 18
    /// The four terms together stay inside this range.
    static let totalRange = -8.0...12.0
    /// A logged signal can be at most this much worse than the stated activity level.
    static let activityLevelCredit = 1.0
    static let dietYearsPerPoint = 0.06
    /// Body fat outside this range is not a usable reading.
    static let bodyFatRange = 0.02...0.70

    static let bmiAnchors: [(x: Double, y: Double)] = [
        (15, 4.0), (17, 2.0), (18.5, 0.5), (20, 0.0), (25, 0.0),
        (27.5, 1.0), (30, 2.5), (35, 5.0), (40, 8.0), (45, 10.0),
    ]
    static let bodyFatMaleAnchors: [(x: Double, y: Double)] = [
        (5, 0.0), (20, 0.0), (25, 1.0), (30, 2.5), (35, 5.0), (40, 8.0),
    ]
    static let bodyFatFemaleAnchors: [(x: Double, y: Double)] = [
        (12, 0.0), (30, 0.0), (35, 1.0), (40, 2.5), (45, 5.0), (50, 8.0),
    ]
    static let workoutMinuteAnchors: [(x: Double, y: Double)] = [
        (0, 2.0), (60, 0.5), (150, -1.5), (300, -3.0), (450, -3.5),
    ]
    static let stepAnchors: [(x: Double, y: Double)] = [
        (2_000, 2.0), (4_000, 0.5), (7_000, -1.5), (10_000, -3.0), (12_500, -3.5),
    ]
    static let waterAnchors: [(x: Double, y: Double)] = [
        (0.25, 0.5), (0.5, 0.0), (1.0, -0.5),
    ]

    /// Whether there is anything to estimate from: an adult with a height and a weight.
    static func unavailableReason(ageYears: Int, heightCm: Double, weightKg: Double) -> HealthAgeResult.Reason? {
        if ageYears < minimumAdultAge { return .under18 }
        guard heightCm.isFinite, weightKg.isFinite, heightCm > 0, weightKg > 0 else { return .missingBody }
        return nil
    }

    static func estimate(_ input: HealthAgeInput) -> HealthAgeResult {
        if let reason = unavailableReason(ageYears: input.ageYears, heightCm: input.heightCm, weightKg: input.weightKg) {
            return .unavailable(reason)
        }
        let age = Double(input.ageYears)
        let heightSquared = (input.heightCm / 100.0) * (input.heightCm / 100.0)
        let bmi = input.weightKg / heightSquared

        var weightYears = HealthInsightsMath.interpolate(bmi, through: bmiAnchors)
        var weightSource = HealthAgeEstimate.WeightSource.bmi
        if let fat = input.bodyFatFraction, fat.isFinite, bmi >= 25, bodyFatRange.contains(fat) {
            // A lean build lifts the penalty a high BMI would give.
            let male = HealthInsightsMath.interpolate(fat * 100, through: bodyFatMaleAnchors)
            let female = HealthInsightsMath.interpolate(fat * 100, through: bodyFatFemaleAnchors)
            let fatYears: Double
            switch input.sex {
            case .male: fatYears = male
            case .female: fatYears = female
            case .other: fatYears = (male + female) / 2
            }
            if fatYears < weightYears {
                weightYears = fatYears
                weightSource = .bodyFat
            }
        }

        let stated = input.activityLevel.years
        var activityYears = stated
        var activitySource = HealthAgeEstimate.ActivitySource.activityLevel
        var logged: [(years: Double, source: HealthAgeEstimate.ActivitySource)] = []
        if let minutes = known(input.workoutMinutesPerWeek) {
            logged.append((HealthInsightsMath.interpolate(minutes, through: workoutMinuteAnchors), .workouts))
        }
        if let steps = known(input.stepsPerDay) {
            logged.append((HealthInsightsMath.interpolate(steps, through: stepAnchors), .steps))
        }
        // The better signal; workouts win a tie.
        if let best = logged.min(by: { $0.years < $1.years }) {
            let credit = input.trainsOutsideApp ? 0 : activityLevelCredit
            if best.years <= stated + credit {
                activityYears = best.years
                activitySource = best.source
            } else {
                activityYears = stated + credit
            }
        }

        let diet = known(input.dietQualityScore).map { min(100, $0) }
        let dietYears = diet.map { (50.0 - $0) * dietYearsPerPoint } ?? 0
        let water = known(input.waterGoalRatio)
        let waterYears = water.map { HealthInsightsMath.interpolate($0, through: waterAnchors) } ?? 0

        let total = max(totalRange.lowerBound, min(totalRange.upperBound, weightYears + activityYears + dietYears + waterYears))
        let value = max(Double(minimumAdultAge), age + total)

        var sinceStart: Double?
        if let start = input.startWeightKg, start.isFinite, start > 0 {
            sinceStart = HealthInsightsMath.round1(
                HealthInsightsMath.interpolate(bmi, through: bmiAnchors)
                    - HealthInsightsMath.interpolate(start / heightSquared, through: bmiAnchors)
            )
        }
        return .estimate(HealthAgeEstimate(
            healthAge: HealthInsightsMath.round1(value),
            wholeYears: HealthInsightsMath.roundHalfUp(value),
            difference: HealthInsightsMath.round1(value - age),
            bmi: HealthInsightsMath.round1(bmi),
            totalYears: HealthInsightsMath.round1(total),
            weightYears: HealthInsightsMath.round1(weightYears),
            weightSource: weightSource,
            activityYears: HealthInsightsMath.round1(activityYears),
            activitySource: activitySource,
            dietYears: HealthInsightsMath.round1(dietYears),
            dietUsed: diet != nil,
            waterYears: HealthInsightsMath.round1(waterYears),
            waterUsed: water != nil,
            sinceStartYears: sinceStart
        ))
    }

    /// A logged signal: nil when unknown, and also when it is not a number or below zero,
    /// which no log can produce.
    private static func known(_ value: Double?) -> Double? {
        guard let value, value.isFinite, value >= 0 else { return nil }
        return value
    }
}