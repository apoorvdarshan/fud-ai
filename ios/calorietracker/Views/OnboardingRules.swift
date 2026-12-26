import Foundation

/// The onboarding pages, in order. The raw value drives the progress bar.
enum OnboardingStep: Int, CaseIterable {
    case welcome, sex, birthday, heightWeight, bodyFat, activity, goal
    case targetWeight, pace, notifications, health, homeDeficit, weightStudy, ai, building, plan
}

/// The onboarding rules that need no screen. Android follows the same ones.
enum OnboardingRules {
    // MARK: - Page order

    /// Maintaining has no target to reach, so it has no target weight and no pace.
    /// The weight study is shown only while it takes people, and to adults (`WeightStudy`).
    static func isSkipped(_ step: OnboardingStep, goal: WeightGoal, offersStudy: Bool = false) -> Bool {
        if step == .weightStudy { return !offersStudy }
        return goal == .maintain && (step == .targetWeight || step == .pace)
    }

    static func next(after step: OnboardingStep, goal: WeightGoal, offersStudy: Bool = false) -> OnboardingStep? {
        OnboardingStep.allCases.first { $0.rawValue > step.rawValue && !isSkipped($0, goal: goal, offersStudy: offersStudy) }
    }

    /// Nil where there is no way back. The plan goes back to the AI page, not to the building page.
    static func previous(before step: OnboardingStep, goal: WeightGoal, offersStudy: Bool = false) -> OnboardingStep? {
        switch step {
        case .welcome, .building: nil
        case .plan: .ai
        default: OnboardingStep.allCases.last { $0.rawValue < step.rawValue && !isSkipped($0, goal: goal, offersStudy: offersStudy) }
        }
    }

    static func progress(at step: OnboardingStep) -> Double {
        Double(step.rawValue) / Double(OnboardingStep.allCases.count - 1)
    }

    // MARK: - Birthday

    static let minimumAge = 13

    static func latestBirthday(now: Date = Date()) -> Date {
        Calendar(identifier: .gregorian).date(byAdding: .year, value: -minimumAge, to: now) ?? now
    }

    /// An imported date that the wheel can show.
    static func birthdayWheel(_ date: Date, now: Date = Date()) -> Date {
        min(date, latestBirthday(now: now))
    }

    // MARK: - Target weight

    enum TargetProblem: Equatable {
        case loseNeedsLower, gainNeedsHigher
    }

    static func targetProblem(goal: WeightGoal, currentKg: Double, targetKg: Double) -> TargetProblem? {
        switch goal {
        case .lose: targetKg < currentKg ? nil : .loseNeedsLower
        case .gain: targetKg > currentKg ? nil : .gainNeedsHigher
        case .maintain: nil
        }
    }

    /// WHO's lower limit of the healthy range for adults.
    static let lowestHealthyBMI = 18.5

    static func isBelowHealthyWeight(targetKg: Double, heightCm: Double) -> Bool {
        guard targetKg > 0, heightCm > 0 else { return false }
        let meters = heightCm / 100
        return targetKg / (meters * meters) < lowestHealthyBMI
    }

    // MARK: - Pace

    static func daysToGoal(currentKg: Double, targetKg: Double, weeklyKg: Double) -> Int {
        guard weeklyKg > 0 else { return 0 }
        return Int(abs(targetKg - currentKg) / weeklyKg * 7)
    }

    static func goalDate(days: Int, from now: Date = Date(), calendar: Calendar = .current) -> Date {
        calendar.date(byAdding: .day, value: days, to: now) ?? now
    }

    // MARK: - Plan

    struct PlanValues: Equatable {
        var calories: Int
        var protein: Int
        var carbs: Int
        var fat: Int

        /// Carbs take what the calories leave after protein and fat.
        init(calories: Int, protein: Int, fat: Int) {
            self.calories = calories
            self.protein = protein
            self.fat = fat
            carbs = Self.carbs(calories: calories, protein: protein, fat: fat)
        }

        private static func carbs(calories: Int, protein: Int, fat: Int) -> Int {
            max(0, (calories - protein * 4 - fat * 9) / 4)
        }

        mutating func setCalories(_ value: Int) {
            calories = value
            carbs = Self.carbs(calories: calories, protein: protein, fat: fat)
        }

        mutating func setProtein(_ value: Int) {
            protein = value
            carbs = Self.carbs(calories: calories, protein: protein, fat: fat)
        }

        mutating func setFat(_ value: Int) {
            fat = value
            carbs = Self.carbs(calories: calories, protein: protein, fat: fat)
        }

        /// The one macro that moves the total.
        mutating func setCarbs(_ value: Int) {
            carbs = value
            calories = protein * 4 + carbs * 4 + fat * 9
        }

        /// Each macro's part of the calories in whole percents that add up to 100.
        var shares: (protein: Int, carbs: Int, fat: Int) {
            let energy = [protein * 4, carbs * 4, fat * 9]
            let total = energy.reduce(0, +)
            guard total > 0 else { return (0, 0, 0) }
            var percents = energy.map { $0 * 100 / total }
            // Rounding down leaves up to two points; they go to the largest remainders.
            let byRemainder = energy.indices.sorted { energy[$0] * 100 % total > energy[$1] * 100 % total }
            for index in byRemainder.prefix(100 - percents.reduce(0, +)) { percents[index] += 1 }
            return (percents[0], percents[1], percents[2])
        }
    }

    enum PlanField: String, CaseIterable {
        case calories, protein, carbs, fat
    }

    /// The rows of a value's wheel. The value itself is always one of them, so a wheel opens on the
    /// plan's number, such as 1,902 between 1,900 and 1,910, and saves nothing until it is moved.
    static func wheelValues(for field: PlanField, current: Int) -> [Int] {
        let rows: [Int] = switch field {
        case .calories: Array(stride(from: 800, through: 5_000, by: 10))
        case .protein: Array(20...300)
        case .carbs: Array(0...500)
        case .fat: Array(10...200)
        }
        guard !rows.contains(current) else { return rows }
        return (rows + [current]).sorted()
    }

    /// Below this the plan asks people to talk to a doctor.
    static let lowestAdvisedCalories = 1_200
}

/// What the pages asked, in the units the plan uses.
struct OnboardingAnswers {
    /// Nil until chosen.
    var gender: Gender?
    var birthday: Date
    var heightCm: Double
    var weightKg: Double
    var bodyFat: Double?
    var goalBodyFat: Double?
    var activityLevel: ActivityLevel
    var trainsOutsideApp: Bool
    var goal: WeightGoal
    var targetWeightKg: Double
    var weeklyChangeKg: Double

    var targetProblem: OnboardingRules.TargetProblem? {
        OnboardingRules.targetProblem(goal: goal, currentKg: weightKg, targetKg: targetWeightKg)
    }

    /// Whether the page has the answer it needs.
    func canLeave(_ step: OnboardingStep) -> Bool {
        switch step {
        case .sex: gender != nil
        case .targetWeight: targetProblem == nil
        default: true
        }
    }

    /// What the plan is worked out from and what is saved.
    var profile: UserProfile {
        UserProfile(
            // The sex page can't be left without a choice, so this fallback is never saved.
            gender: gender ?? UserProfile.default.gender,
            birthday: birthday,
            heightCm: heightCm,
            weightKg: weightKg,
            activityLevel: activityLevel,
            goal: goal,
            bodyFatPercentage: bodyFat,
            goalBodyFatPercentage: bodyFat == nil ? nil : goalBodyFat,
            weeklyChangeKg: goal == .maintain ? nil : weeklyChangeKg,
            goalWeightKg: goal == .maintain ? nil : targetWeightKg,
            worksOutElsewhere: trainsOutsideApp ? true : nil
        )
    }
}
