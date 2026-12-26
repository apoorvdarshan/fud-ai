import Foundation
import Testing
@testable import calorietracker

/// The onboarding rules that work without a screen.
@MainActor
struct OnboardingRulesTests {
    // MARK: - Page order

    private func pages(for goal: WeightGoal, offersStudy: Bool = true) -> [OnboardingStep] {
        var pages: [OnboardingStep] = [.welcome]
        while let next = OnboardingRules.next(after: pages[pages.count - 1], goal: goal, offersStudy: offersStudy) { pages.append(next) }
        return pages
    }

    @Test func losingAndGainingShowEveryPageInOrder() {
        #expect(pages(for: .lose) == OnboardingStep.allCases)
        #expect(pages(for: .gain) == OnboardingStep.allCases)
    }

    @Test func maintainingSkipsTargetWeightAndPaceBothWays() {
        #expect(pages(for: .maintain) == OnboardingStep.allCases.filter { $0 != .targetWeight && $0 != .pace })
        #expect(OnboardingRules.next(after: .goal, goal: .maintain) == .notifications)
        #expect(OnboardingRules.previous(before: .notifications, goal: .maintain) == .goal)
        #expect(OnboardingRules.previous(before: .notifications, goal: .lose) == .pace)
    }

    @Test func theDeficitIsAskedRightAfterHealth() {
        for goal in [WeightGoal.lose, .gain, .maintain] {
            #expect(OnboardingRules.next(after: .health, goal: goal) == .homeDeficit)
            #expect(OnboardingRules.previous(before: .homeDeficit, goal: goal) == .health)
        }
    }

    @Test func theWeightStudyIsSkippedUnlessItTakesPeople() {
        #expect(!pages(for: .lose, offersStudy: false).contains(.weightStudy))
        #expect(OnboardingRules.next(after: .homeDeficit, goal: .lose) == .ai)
        #expect(OnboardingRules.previous(before: .ai, goal: .lose) == .homeDeficit)
        #expect(OnboardingRules.previous(before: .ai, goal: .lose, offersStudy: true) == .weightStudy)
    }

    @Test func thereIsNoWayBackWhileThePlanIsWorkedOut() {
        #expect(OnboardingRules.previous(before: .welcome, goal: .lose) == nil)
        #expect(OnboardingRules.previous(before: .building, goal: .lose) == nil)
        // The plan goes back to the AI page, so building starts again from there.
        #expect(OnboardingRules.previous(before: .plan, goal: .lose) == .ai)
        #expect(OnboardingRules.previous(before: .sex, goal: .lose) == .welcome)
    }

    @Test func progressOnlyMovesForward() {
        for goal in WeightGoal.allCases {
            let progress = pages(for: goal).map { OnboardingRules.progress(at: $0) }
            #expect(progress.first == 0)
            #expect(progress.last == 1)
            #expect(zip(progress, progress.dropFirst()).allSatisfy { $0 < $1 })
        }
    }

    // MARK: - Answers

    private func answers(gender: Gender? = .female, goal: WeightGoal = .lose, targetKg: Double = 65) -> OnboardingAnswers {
        OnboardingAnswers(
            gender: gender, birthday: Date(timeIntervalSince1970: 0), heightCm: 170, weightKg: 70,
            bodyFat: nil, goalBodyFat: nil, activityLevel: .moderate, trainsOutsideApp: false,
            goal: goal, targetWeightKg: targetKg, weeklyChangeKg: 0.5
        )
    }

    @Test func sexHasToBeChosen() {
        #expect(!answers(gender: nil).canLeave(.sex))
        #expect(answers(gender: .male).canLeave(.sex))
        #expect(answers(gender: .female).profile.gender == .female)
    }

    @Test func aTargetOnTheWrongSideStopsThePage() {
        #expect(answers(goal: .lose, targetKg: 65).canLeave(.targetWeight))
        #expect(!answers(goal: .lose, targetKg: 70).canLeave(.targetWeight))
        #expect(!answers(goal: .gain, targetKg: 65).canLeave(.targetWeight))
    }

    @Test func maintainingSavesNoTargetAndNoPace() {
        let maintain = answers(goal: .maintain).profile
        #expect(maintain.goalWeightKg == nil)
        #expect(maintain.weeklyChangeKg == nil)
        let lose = answers(goal: .lose).profile
        #expect(lose.goalWeightKg == 65)
        #expect(lose.weeklyChangeKg == 0.5)
    }

    @Test func workingOutElsewhereReachesThePlan() {
        var answers = answers()
        #expect(!answers.profile.trainsOutsideApp)
        #expect(answers.profile.worksOutElsewhere == nil)
        answers.trainsOutsideApp = true
        #expect(answers.profile.trainsOutsideApp)
    }

    @Test func aTargetBodyFatNeedsACurrentOne() {
        var answers = answers()
        answers.goalBodyFat = 0.15
        #expect(answers.profile.goalBodyFatPercentage == nil)
        answers.bodyFat = 0.2
        #expect(answers.profile.goalBodyFatPercentage == 0.15)
        #expect(answers.profile.bodyFatPercentage == 0.2)
    }

    // MARK: - Texts

    @Test func textsWithLineBreaksJoinIntoOneLine() {
        #expect("Do you know your\nbody fat %?".onOneLine == "Do you know your body fat %?")
        #expect("Schritte und Körper-\nmaße synchron.".onOneLine == "Schritte und Körpermaße synchron.")
        #expect("設定しています\nお待ちください".onOneLine == "設定していますお待ちください")
    }

    // MARK: - Birthday

    private func day(_ date: Date, in calendar: Calendar) -> [Int] {
        [calendar.component(.year, from: date), calendar.component(.month, from: date), calendar.component(.day, from: date)]
    }

    @Test func theBirthdayWheelStopsThirteenYearsAgo() throws {
        let calendar = Calendar(identifier: .gregorian)
        let now = try #require(calendar.date(from: DateComponents(year: 2026, month: 12, day: 23, hour: 12)))
        let latest = OnboardingRules.latestBirthday(now: now)
        #expect(day(latest, in: calendar) == [2013, 12, 23])
        // Health can hold a later date, or one in the future.
        #expect(OnboardingRules.birthdayWheel(now, now: now) == latest)
        #expect(OnboardingRules.birthdayWheel(now.addingTimeInterval(86_400), now: now) == latest)
        let past = try #require(calendar.date(from: DateComponents(year: 1990, month: 5, day: 1)))
        #expect(OnboardingRules.birthdayWheel(past, now: now) == past)
    }

    // MARK: - Target weight

    @Test func theTargetHasToMatchTheGoal() {
        #expect(OnboardingRules.targetProblem(goal: .lose, currentKg: 70, targetKg: 69.9) == nil)
        #expect(OnboardingRules.targetProblem(goal: .lose, currentKg: 70, targetKg: 70) == .loseNeedsLower)
        #expect(OnboardingRules.targetProblem(goal: .lose, currentKg: 70, targetKg: 75) == .loseNeedsLower)
        #expect(OnboardingRules.targetProblem(goal: .gain, currentKg: 70, targetKg: 70.1) == nil)
        #expect(OnboardingRules.targetProblem(goal: .gain, currentKg: 70, targetKg: 70) == .gainNeedsHigher)
        #expect(OnboardingRules.targetProblem(goal: .gain, currentKg: 70, targetKg: 65) == .gainNeedsHigher)
        #expect(OnboardingRules.targetProblem(goal: .maintain, currentKg: 70, targetKg: 70) == nil)
    }

    @Test func aTargetUnderBMI18AndAHalfGetsACaution() {
        // 18.5 at 200 cm is exactly 74 kg.
        #expect(!OnboardingRules.isBelowHealthyWeight(targetKg: 74, heightCm: 200))
        #expect(OnboardingRules.isBelowHealthyWeight(targetKg: 73.9, heightCm: 200))
        #expect(!OnboardingRules.isBelowHealthyWeight(targetKg: 65, heightCm: 175))
        #expect(!OnboardingRules.isBelowHealthyWeight(targetKg: 50, heightCm: 0))
    }

    // MARK: - Pace

    @Test func thePaceGivesTheDaysAndTheDate() throws {
        #expect(OnboardingRules.daysToGoal(currentKg: 70, targetKg: 65, weeklyKg: 0.5) == 70)
        #expect(OnboardingRules.daysToGoal(currentKg: 65, targetKg: 70, weeklyKg: 1) == 35)
        #expect(OnboardingRules.daysToGoal(currentKg: 70, targetKg: 70, weeklyKg: 0.5) == 0)
        #expect(OnboardingRules.daysToGoal(currentKg: 70, targetKg: 65, weeklyKg: 0) == 0)

        let calendar = Calendar(identifier: .gregorian)
        let start = try #require(calendar.date(from: DateComponents(year: 2026, month: 12, day: 23)))
        let date = OnboardingRules.goalDate(days: 70, from: start, calendar: calendar)
        #expect(day(date, in: calendar) == [2027, 3, 3])
    }

    // MARK: - Plan

    @Test func caloriesProteinAndFatMoveTheCarbs() {
        var plan = OnboardingRules.PlanValues(calories: 2_000, protein: 120, fat: 60)
        #expect(plan.carbs == 245)
        plan.setCalories(2_200)
        #expect(plan.carbs == 295)
        plan.setProtein(140)
        #expect(plan.carbs == 275)
        plan.setFat(80)
        #expect(plan.carbs == 230)
        #expect(plan.calories == 2_200)
        #expect(plan.protein * 4 + plan.carbs * 4 + plan.fat * 9 == 2_200)
    }

    @Test func carbsMoveTheCalories() {
        var plan = OnboardingRules.PlanValues(calories: 2_000, protein: 120, fat: 60)
        plan.setCarbs(200)
        #expect(plan.calories == 120 * 4 + 200 * 4 + 60 * 9)
        #expect(plan.protein == 120)
        #expect(plan.fat == 60)
    }

    @Test func carbsNeverGoBelowZero() {
        #expect(OnboardingRules.PlanValues(calories: 800, protein: 200, fat: 80).carbs == 0)
    }

    @Test func everyWheelOpensOnThePlansOwnNumber() {
        // The calorie wheel moves in tens; it used to open on 800 for a plan of 1,902.
        let calories = OnboardingRules.wheelValues(for: .calories, current: 1_902)
        #expect(calories.contains(1_902))
        #expect(calories.contains(1_900) && calories.contains(1_910))
        #expect(calories == calories.sorted())
        #expect(OnboardingRules.wheelValues(for: .calories, current: 1_900).count == calories.count - 1)
        for field in OnboardingRules.PlanField.allCases {
            for value in [0, 5, 123, 1_902, 6_000] {
                let rows = OnboardingRules.wheelValues(for: field, current: value)
                #expect(rows.filter { $0 == value }.count == 1, "\(field) \(value)")
            }
        }
    }

    @Test func macroSharesAddUpToAHundred() {
        for (calories, protein, fat) in [(2_000, 120, 60), (1_333, 77, 41), (3_111, 201, 99), (800, 200, 80), (1_801, 1, 1)] {
            let shares = OnboardingRules.PlanValues(calories: calories, protein: protein, fat: fat).shares
            #expect(shares.protein + shares.carbs + shares.fat == 100)
            #expect(min(shares.protein, shares.carbs, shares.fat) >= 0)
        }
        let empty = OnboardingRules.PlanValues(calories: 0, protein: 0, fat: 0).shares
        #expect(empty.protein == 0 && empty.carbs == 0 && empty.fat == 0)
    }
}
