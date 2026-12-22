import Foundation
import Testing
@testable import calorietracker

/// Every rule in shared/wrapped/README.md for Fud AI Wrapped 2026.
@MainActor
struct WrappedStatsTests {
    static let calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Berlin")!
        calendar.locale = Locale(identifier: "en_US_POSIX")
        return calendar
    }()

    static func date(_ year: Int = 2026, _ month: Int, _ day: Int, _ hour: Int = 12, _ minute: Int = 0, _ second: Int = 0) -> Date {
        calendar.date(from: DateComponents(year: year, month: month, day: day, hour: hour, minute: minute, second: second))!
    }

    static let now = date(2026, 12, 16, 10)

    static func food(
        _ month: Int, _ day: Int, _ hour: Int = 12, _ minute: Int = 0,
        calories: Int = 100, protein: Double = 10, meal: MealType = .lunch, year: Int = 2026
    ) -> WrappedInput.Food {
        food("Apple", month, day, hour, minute, calories: calories, protein: protein, meal: meal, year: year)
    }

    static func food(
        _ name: String, _ month: Int, _ day: Int, _ hour: Int = 12, _ minute: Int = 0,
        calories: Int = 100, protein: Double = 10, meal: MealType = .lunch, year: Int = 2026
    ) -> WrappedInput.Food {
        WrappedInput.Food(name: name, calories: calories, protein: protein, timestamp: date(year, month, day, hour, minute), meal: meal)
    }

    static func report(_ input: WrappedInput, now: Date = now) throws -> WrappedReport {
        try #require(WrappedStats.report(from: input, now: now, calendar: calendar))
    }

    static func input(_ foods: [WrappedInput.Food]) -> WrappedInput {
        var input = WrappedInput()
        input.foods = foods
        return input
    }

    // MARK: - Season and eligibility

    @Test func seasonRunsFromDecemberFirstThroughJanuary() {
        let c = Self.calendar
        #expect(!WrappedSeason.isInSeason(Self.date(2026, 11, 30, 23, 59, 59), calendar: c))
        #expect(WrappedSeason.isInSeason(Self.date(2026, 12, 1, 0, 0, 0), calendar: c))
        #expect(WrappedSeason.isInSeason(Self.date(2027, 1, 31, 23, 59, 59), calendar: c))
        #expect(!WrappedSeason.isInSeason(Self.date(2027, 2, 1, 0, 0, 0), calendar: c))
        #expect(!WrappedSeason.isInSeason(Self.date(2025, 12, 15), calendar: c))
    }

    @Test func countedYearEndsNowOrOnNewYearsEve() {
        let c = Self.calendar
        let december = WrappedSeason.countedYear(now: Self.now, calendar: c)
        #expect(december.lowerBound == Self.date(2026, 1, 1, 0, 0, 0))
        #expect(december.upperBound == Self.now)
        let january = WrappedSeason.countedYear(now: Self.date(2027, 1, 10), calendar: c)
        #expect(january.upperBound == Self.date(2026, 12, 31, 23, 59, 59))
    }

    @Test func eligibilityNeedsOnboardingAndSevenLoggedDays() {
        #expect(!WrappedSeason.isEligible(onboarded: true, loggedDays: 6))
        #expect(WrappedSeason.isEligible(onboarded: true, loggedDays: 7))
        #expect(!WrappedSeason.isEligible(onboarded: false, loggedDays: 300))
    }

    @Test func showsAutomaticallyOnlyUntilClosedAndInSeason() {
        let c = Self.calendar
        #expect(WrappedSeason.shouldShowAutomatically(now: Self.now, calendar: c, onboarded: true, loggedDays: 7, completed: false))
        #expect(!WrappedSeason.shouldShowAutomatically(now: Self.now, calendar: c, onboarded: true, loggedDays: 7, completed: true))
        #expect(!WrappedSeason.shouldShowAutomatically(now: Self.date(2026, 11, 20), calendar: c, onboarded: true, loggedDays: 50, completed: false))
        #expect(!WrappedSeason.shouldShowAutomatically(now: Self.now, calendar: c, onboarded: true, loggedDays: 6, completed: false))
        #expect(WrappedSeason.showsBanner(now: Self.date(2027, 1, 20), calendar: c, onboarded: true, loggedDays: 30))
        #expect(!WrappedSeason.showsBanner(now: Self.date(2027, 2, 2), calendar: c, onboarded: true, loggedDays: 30))
    }

    @Test func launchShowingWaitsForTheMascotInviteAndTheAssistantInsteadOfSkipping() {
        func blocker(tests: Bool = false, onboarded: Bool = true, shortcut: Bool = false, mascot: Bool = false, assistant: Bool = false) -> WrappedLaunchRules.Blocker {
            WrappedLaunchRules.blocker(runningTests: tests, onboarded: onboarded, shortcutHasPriority: shortcut,
                                       mascotIntroShowing: mascot, assistantShowing: assistant)
        }
        #expect(blocker() == .none)
        #expect(blocker(mascot: true) == .mascotIntro)
        #expect(blocker(assistant: true) == .voiceAssistant)
        #expect(blocker(mascot: true, assistant: true) == .mascotIntro)
        #expect(blocker(shortcut: true) == .notThisLaunch)
        #expect(blocker(onboarded: false) == .notThisLaunch)
        #expect(blocker(tests: true) == .notThisLaunch)
    }

    @Test func launchModeFollowsTheLoadedDiary() {
        func mode(season: Bool = true, eligible: Bool = true, hidden: Bool = false, completed: Bool = false, pending: Bool = false) -> WrappedPresentation.Mode? {
            WrappedLaunchRules.automaticMode(inSeason: season, eligible: eligible, hidden: hidden, completed: completed, hasPendingFollowUps: pending)
        }
        #expect(mode() == .automatic)
        #expect(mode(completed: true, pending: true) == .followUpsOnly)
        #expect(mode(completed: true, pending: false) == nil)
        #expect(mode(eligible: false) == nil)
        #expect(mode(season: false) == nil)
        #expect(mode(hidden: true) == nil)
        #expect(mode(hidden: true, completed: true, pending: true) == nil)
    }

    @Test func aStoryOnScreenNeverYieldsToAShortcut() {
        #expect(!WrappedLaunchRules.yieldsToShortcut(onScreen: true))
        #expect(WrappedLaunchRules.yieldsToShortcut(onScreen: false))
    }

    @Test func presenterFinishClearsTheStory() {
        let presenter = WrappedPresenter()
        presenter.isOnScreen = true
        presenter.finish()
        #expect(presenter.presentation == nil)
        #expect(!presenter.isOnScreen)
    }

    @Test func hiddenStopsTheBannerAndTheAutomaticShowing() {
        let c = Self.calendar
        #expect(!WrappedSeason.showsBanner(now: Self.now, calendar: c, onboarded: true, loggedDays: 30, hidden: true))
        #expect(!WrappedSeason.shouldShowAutomatically(now: Self.now, calendar: c, onboarded: true, loggedDays: 30, completed: false, hidden: true))
        // Turned back on: the banner returns, the automatic showing only if not completed.
        #expect(WrappedSeason.showsBanner(now: Self.now, calendar: c, onboarded: true, loggedDays: 30, hidden: false))
        #expect(!WrappedSeason.shouldShowAutomatically(now: Self.now, calendar: c, onboarded: true, loggedDays: 30, completed: true, hidden: false))
        #expect(WrappedSeason.hiddenKey == "wrapped.2026.hidden")
    }

    @Test func loggedDaysCountOnlyDistinctDaysOf2026UpToNow() {
        let dates = [
            Self.date(2025, 12, 31, 23), Self.date(2026, 1, 1, 0, 0, 1), Self.date(2026, 1, 1, 22),
            Self.date(2026, 3, 4), Self.date(2026, 12, 20),
        ]
        #expect(WrappedStats.loggedDays(foods: dates, now: Self.now, calendar: Self.calendar) == 2)
    }

    @Test func followUpsSkipDoneOnesAndPlansWhenNotOffered() {
        #expect(WrappedSeason.pendingFollowUps(done: [], plansOffered: true) == [.follow, .support, .plans, .rate])
        #expect(WrappedSeason.pendingFollowUps(done: [], plansOffered: false) == [.follow, .support, .rate])
        #expect(WrappedSeason.pendingFollowUps(done: [.follow, .support], plansOffered: true) == [.plans, .rate])
        #expect(WrappedSeason.pendingFollowUps(done: Set(WrappedSeason.FollowUp.allCases), plansOffered: true).isEmpty)
        #expect(WrappedSeason.FollowUp.rate.doneKey == "wrapped.2026.followUp.rate")
        #expect(WrappedSeason.completedKey == "wrapped.2026.completed")
    }

    @Test func followUpsLeaveOutWhatOtherPopupsAsked() {
        typealias FollowUp = WrappedSeason.FollowUp
        func pending(_ done: Set<FollowUp> = [], plans: Bool = true, asked: Set<UpdateAsk>) -> [FollowUp] {
            WrappedSeason.pendingFollowUps(done: done, plansOffered: plans, asked: asked)
        }
        #expect(pending(asked: []) == [.follow, .support, .plans, .rate])
        #expect(pending(asked: [.follow]) == [.support, .plans, .rate])
        #expect(pending(asked: [.support]) == [.follow, .plans, .rate])
        #expect(pending(asked: [.follow, .support]) == [.plans, .rate])
        #expect(pending(plans: false, asked: [.follow, .support]) == [.rate])
        // A killed app left only follow and support, both asked elsewhere: nothing opens.
        let left = pending([.plans, .rate], asked: [.follow, .support])
        #expect(left.isEmpty)
        #expect(WrappedLaunchRules.automaticMode(
            inSeason: true, eligible: true, hidden: false, completed: true, hasPendingFollowUps: !left.isEmpty
        ) == nil)
    }

    // MARK: - Days, meals, energy

    @Test func daysMealsAndShareOfTheYear() throws {
        let input = Self.input([
            Self.food(1, 1, 8), Self.food(1, 1, 13), Self.food(1, 2), Self.food(1, 3),
            Self.food(12, 31, 12, year: 2025),
        ])
        let report = try Self.report(input, now: Self.date(2026, 1, 10, 9))
        #expect(report.loggedDays == 3)
        #expect(report.meals == 4)
        #expect(report.daysElapsed == 10)
        #expect(report.percentOfDays == 30)
        #expect(report.loggedDayIndexes == [0, 1, 2])
    }

    @Test func entriesAfterNowAreNotCounted() throws {
        let report = try Self.report(Self.input([Self.food(12, 1), Self.food(12, 20)]))
        #expect(report.meals == 1)
    }

    @Test func percentRoundsToTheNearestWholeNumber() throws {
        // 2 of 3 days elapsed: 66.7 %.
        let report = try Self.report(Self.input([Self.food(1, 1), Self.food(1, 3)]), now: Self.date(2026, 1, 3, 20))
        #expect(report.percentOfDays == 67)
    }

    @Test func energyAndWholePizzas() throws {
        #expect(try Self.report(Self.input([Self.food(1, 1, calories: 4_999)])).pizzas == 2)
        #expect(try Self.report(Self.input([Self.food(1, 1, calories: 5_000)])).pizzas == 3)
        let small = try Self.report(Self.input([Self.food(1, 1, calories: 300)]))
        #expect(small.pizzas == 1)
        #expect(small.totalKcal == 300)
        let units = WrappedUnits(energy: .kj, water: .milliliters, weight: .kg)
        #expect(Int(units.energyValue(kcal: 1_000).rounded()) == 4_184)
    }

    // MARK: - Top foods

    @Test func topFoodsMergeSpellingsAndShowTheMostRecentOne() throws {
        let report = try Self.report(Self.input([
            Self.food("greek yogurt", 1, 1), Self.food("  Greek Yogurt ", 1, 2), Self.food("Greek yogurt", 1, 3, 7),
            Self.food("Banana", 1, 1), Self.food("banana", 1, 2),
            Self.food("Toast", 1, 4), Self.food("   ", 1, 5),
        ]))
        #expect(report.topFoods == [
            .init(name: "Greek yogurt", count: 3),
            .init(name: "banana", count: 2),
            .init(name: "Toast", count: 1),
        ])
        #expect(report.distinctFoods == 3)
    }

    @Test func topFoodTiesGoToTheMostRecentlyLoggedAndStopAtFive() throws {
        let names = ["A", "B", "C", "D", "E", "F"]
        let foods = names.enumerated().map { index, name in Self.food(name, 2, 1 + index) }
        let report = try Self.report(Self.input(foods))
        #expect(report.topFoods.map(\.name) == ["F", "E", "D", "C", "B"])
    }

    @Test func topFoodsCardNeedsThreeDistinctFoods() throws {
        let two = try Self.report(Self.input([Self.food("A", 1, 1), Self.food("a", 1, 2), Self.food("B", 1, 3)]))
        #expect(!two.cards.contains(.topFoods))
        let three = try Self.report(Self.input([Self.food("A", 1, 1), Self.food("B", 1, 2), Self.food("C", 1, 3)]))
        #expect(three.cards.contains(.topFoods))
    }

    // MARK: - Rhythm

    @Test func favouriteMealIsTheMostLoggedMealType() throws {
        let report = try Self.report(Self.input([
            Self.food(1, 1, meal: .dinner), Self.food(1, 2, meal: .dinner), Self.food(1, 3, meal: .snack),
        ]))
        #expect(report.favouriteMeal == .dinner)
        let tie = try Self.report(Self.input([Self.food(1, 1, meal: .other), Self.food(1, 2, meal: .lunch)]))
        #expect(tie.favouriteMeal == .lunch)
    }

    @Test func firstLogHourIsTheModeOfEachDaysFirstEntry() throws {
        let report = try Self.report(Self.input([
            Self.food(1, 1, 7, 50), Self.food(1, 1, 6, 30), // first: 6
            Self.food(1, 2, 10), Self.food(1, 2, 18),        // first: 10
            Self.food(1, 3, 10, 15),                         // first: 10
        ]))
        #expect(report.firstLogHour == 10)
        #expect(report.rhythmBadge == .onTime)
    }

    @Test func firstLogHourTiesGoToTheEarlierHour() throws {
        let report = try Self.report(Self.input([Self.food(1, 1, 13), Self.food(1, 2, 8)]))
        #expect(report.firstLogHour == 8)
        #expect(report.rhythmBadge == .earlyBird)
    }

    @Test func rhythmBadgeBoundaries() {
        #expect(WrappedRhythmBadge.badge(forHour: 0) == .earlyBird)
        #expect(WrappedRhythmBadge.badge(forHour: 8) == .earlyBird)
        #expect(WrappedRhythmBadge.badge(forHour: 9) == .onTime)
        #expect(WrappedRhythmBadge.badge(forHour: 11) == .onTime)
        #expect(WrappedRhythmBadge.badge(forHour: 12) == .lateStarter)
        #expect(WrappedRhythmBadge.badge(forHour: 23) == .lateStarter)
    }

    // MARK: - Protein

    @Test func proteinTotalAndAveragePerLoggedDay() throws {
        let report = try Self.report(Self.input([
            Self.food(3, 1, protein: 40.4), Self.food(3, 1, protein: 60),
            Self.food(3, 2, protein: 120.6),
            Self.food(3, 3, protein: 20),
        ]))
        #expect(report.totalProteinGrams == 241)
        #expect(report.averageProteinGrams == 80)
    }

    // MARK: - Streak

    @Test func longestStreakAndItsDates() throws {
        let report = try Self.report(Self.input([
            Self.food(1, 30), Self.food(1, 31), Self.food(2, 1), Self.food(2, 2), // 4, across a month
            Self.food(3, 10), Self.food(3, 11),
        ]))
        let streak = try #require(report.streak)
        #expect(streak.days == 4)
        #expect(streak.start == Self.calendar.startOfDay(for: Self.date(2026, 1, 30)))
        #expect(streak.end == Self.calendar.startOfDay(for: Self.date(2026, 2, 2)))
    }

    @Test func streakTiesGoToTheMostRecentRun() throws {
        let report = try Self.report(Self.input([Self.food(1, 1), Self.food(1, 2), Self.food(6, 1), Self.food(6, 2)]))
        #expect(report.streak?.start == Self.calendar.startOfDay(for: Self.date(2026, 6, 1)))
    }

    @Test func noStreakCardWithoutTwoDaysInARow() throws {
        let report = try Self.report(Self.input([Self.food(1, 1), Self.food(1, 3), Self.food(1, 5)]))
        #expect(report.streak == nil)
        // The line is left out; the card stays.
        #expect(report.cards.contains(.logs))
    }

    // MARK: - Busiest month and weekday

    @Test func busiestMonthTiesGoToTheLaterMonth() throws {
        let report = try Self.report(Self.input([
            Self.food(2, 1), Self.food(2, 2), Self.food(7, 1), Self.food(7, 2), Self.food(4, 1),
        ]))
        #expect(report.busiestMonth == 7)
        #expect(report.busiestMonthEntries == 2)
        #expect(report.monthEntries == [0, 2, 0, 1, 0, 0, 2, 0, 0, 0, 0, 0])
    }

    // MARK: - Water

    @Test func waterTotalsAndGoalDays() throws {
        var input = Self.input([Self.food(1, 1)])
        input.waterTrackingOn = true
        input.waterGoalMilliliters = 2_000
        input.water = [
            .init(date: Self.date(2026, 1, 1, 9), milliliters: 1_500), .init(date: Self.date(2026, 1, 1, 15), milliliters: 500),
            .init(date: Self.date(2026, 1, 2), milliliters: 1_999),
            .init(date: Self.date(2025, 12, 31), milliliters: 4_000),
        ]
        let water = try #require(try Self.report(input).water)
        #expect(water.totalMilliliters == 3_999)
        #expect(water.goalDays == 1)
        #expect(water.loggedDays == 2)
        let metric = WrappedUnits(energy: .kcal, water: .milliliters, weight: .kg)
        #expect(metric.formattedWater(metric.waterValue(milliliters: 3_999)) == 4.0.formatted(.number.precision(.fractionLength(1))))
        let imperial = WrappedUnits(energy: .kcal, water: .fluidOunces, weight: .lbs)
        #expect(imperial.formattedWater(imperial.waterValue(milliliters: 2_957)) == "100")
    }

    @Test func waterCardNeedsTrackingOnAndWaterIn2026() throws {
        var input = Self.input([Self.food(1, 1)])
        input.water = [.init(date: Self.date(2026, 1, 1), milliliters: 500)]
        #expect(try Self.report(input).water == nil)
        input.waterTrackingOn = true
        #expect(try Self.report(input).water != nil)
        #expect(try Self.report(input).cards.contains(.beyond))
        input.water = [.init(date: Self.date(2025, 6, 1), milliliters: 500)]
        #expect(try Self.report(input).water == nil)
        #expect(try !Self.report(input).cards.contains(.beyond))
    }

    // MARK: - Weight

    @Test func weightNeedsTwoWeighInsIn2026() throws {
        var input = Self.input([Self.food(1, 1)])
        input.weights = [.init(date: Self.date(2025, 12, 1), kilograms: 90), .init(date: Self.date(2026, 2, 1), kilograms: 88)]
        #expect(try Self.report(input).weight == nil)
        #expect(try !Self.report(input).cards.contains(.beyond))
        input.weights.append(.init(date: Self.date(2026, 6, 1), kilograms: 85))
        let weight = try #require(try Self.report(input).weight)
        #expect(weight.firstKg == 88)
        #expect(weight.lastKg == 85)
        #expect(weight.weighIns == 2)
    }

    @Test func weightWordingFollowsTheGoalDirection() {
        #expect(WrappedStats.movedTowardsGoal(first: 90, last: 85, goal: .lose, goalWeightKg: nil))
        #expect(!WrappedStats.movedTowardsGoal(first: 85, last: 90, goal: .lose, goalWeightKg: nil))
        #expect(WrappedStats.movedTowardsGoal(first: 60, last: 63, goal: .gain, goalWeightKg: nil))
        #expect(!WrappedStats.movedTowardsGoal(first: 63, last: 60, goal: .gain, goalWeightKg: nil))
        #expect(WrappedStats.movedTowardsGoal(first: 75, last: 72, goal: .maintain, goalWeightKg: 70))
        #expect(!WrappedStats.movedTowardsGoal(first: 72, last: 75, goal: .maintain, goalWeightKg: 70))
        #expect(!WrappedStats.movedTowardsGoal(first: 72, last: 70, goal: .maintain, goalWeightKg: nil))
        #expect(!WrappedStats.movedTowardsGoal(first: 80, last: 79.97, goal: .lose, goalWeightKg: nil))
    }

    @Test(arguments: [
        (80.0, 75.0, WeightGoal.maintain, Optional(78.0), false),
        (70.0, 49.0, WeightGoal.lose, Optional(60.0), false),
        (80.0, 76.0, WeightGoal.lose, Optional(70.0), true),
        (80.0, 65.0, WeightGoal.lose, Optional(70.0), true),
        (80.0, 79.98, WeightGoal.lose, nil, false),
        (60.0, 63.0, WeightGoal.gain, nil, true),
        (80.0, 78.0, WeightGoal.lose, Optional(80.0), true),
        (75.0, 77.0, WeightGoal.maintain, Optional(75.0), false),
    ])
    func weightRuleMatchesAndroid(first: Double, last: Double, goal: WeightGoal, target: Double?, towards: Bool) {
        #expect(WrappedStats.movedTowardsGoal(first: first, last: last, goal: goal, goalWeightKg: target) == towards)
    }

    @Test func foodCardHidesWhatWasNotLogged() throws {
        // Calories but no protein: energy only.
        let noProtein = try Self.report(Self.input([Self.food(1, 1, calories: 800, protein: 0)]))
        #expect(noProtein.showsEnergy)
        #expect(!noProtein.showsProtein)
        #expect(noProtein.cards.contains(.ate))
        // Protein but no energy: no pizzas, protein only.
        let noEnergy = try Self.report(Self.input([Self.food(1, 1, calories: 0, protein: 30)]))
        #expect(noEnergy.pizzas == 0)
        #expect(!noEnergy.showsEnergy)
        #expect(noEnergy.showsProtein)
        // Neither: the card is left out.
        let neither = try Self.report(Self.input([Self.food(1, 1, calories: 0, protein: 0)]))
        #expect(!neither.cards.contains(.ate))
    }

    @Test func deferredPlansStayPendingUntilTheStoreAnswers() {
        // Cold launch: offerings not loaded yet, so a deferred Plus & Pro still opens the follow-ups.
        #expect(WrappedSeason.plansMayBeOffered(eligible: false, hasEntitlement: false, offeringsKnown: false))
        #expect(WrappedSeason.pendingFollowUps(done: Set(WrappedSeason.FollowUp.allCases).subtracting([.plans]), plansOffered: true) == [.plans])
        // Already subscribed, or the store answered with nothing to buy: nothing pending.
        #expect(!WrappedSeason.plansMayBeOffered(eligible: false, hasEntitlement: true, offeringsKnown: false))
        #expect(!WrappedSeason.plansMayBeOffered(eligible: false, hasEntitlement: false, offeringsKnown: true))
        #expect(WrappedSeason.plansMayBeOffered(eligible: true, hasEntitlement: false, offeringsKnown: true))
    }

    @Test func onlyTheAutomaticShowingIsCompletedByClose() {
        #expect(WrappedLaunchRules.closeCompletes(.automatic))
        #expect(!WrappedLaunchRules.closeCompletes(.reopened))
        #expect(!WrappedLaunchRules.closeCompletes(.followUpsOnly))
    }

    @Test func tapsGoBackOnlyInTheLeadingThird() {
        let width = 300.0
        #expect(WrappedLaunchRules.tapStep(leadingX: 50, width: width) == -1)
        #expect(WrappedLaunchRules.tapStep(leadingX: 150, width: width) == 1)
        #expect(WrappedLaunchRules.tapStep(leadingX: 280, width: width) == 1)
        // Local x runs from the left; in right-to-left layouts the right third goes back.
        #expect(WrappedLaunchRules.leadingX(260, width: width, rightToLeft: true) == 40)
        #expect(WrappedLaunchRules.tapStep(leadingX: WrappedLaunchRules.leadingX(260, width: width, rightToLeft: true), width: width) == -1)
        #expect(WrappedLaunchRules.tapStep(leadingX: WrappedLaunchRules.leadingX(40, width: width, rightToLeft: true), width: width) == 1)
        #expect(WrappedLaunchRules.leadingX(40, width: width, rightToLeft: false) == 40)
    }

    static func otherCalendar(_ identifier: Calendar.Identifier) -> Calendar {
        var calendar = Calendar(identifier: identifier)
        calendar.timeZone = Self.calendar.timeZone
        return calendar
    }

    @Test(arguments: [Calendar.Identifier.buddhist, .islamicUmmAlQura, .japanese, .persian])
    func otherCalendarsStillUseGregorian2026(_ identifier: Calendar.Identifier) throws {
        let other = Self.otherCalendar(identifier)
        #expect(WrappedSeason.isInSeason(Self.now, calendar: other))
        #expect(!WrappedSeason.isInSeason(Self.date(2026, 11, 30), calendar: other))
        #expect(WrappedSeason.season(calendar: other) == WrappedSeason.season(calendar: Self.calendar))
        #expect(WrappedSeason.countedYear(now: Self.now, calendar: other) == WrappedSeason.countedYear(now: Self.now, calendar: Self.calendar))
        let foods = [Self.food(1, 5), Self.food(3, 3), Self.food(3, 4), Self.food(10, 9)]
        #expect(WrappedStats.loggedDays(foods: foods.map(\.timestamp), now: Self.now, calendar: other) == 4)
        let report = try #require(WrappedStats.report(from: Self.input(foods), now: Self.now, calendar: other))
        #expect(report.busiestMonth == 3)
        #expect(report.monthEntries[2] == 2)
        #expect(report.streak?.days == 2)
        #expect(WrappedSeason.showsBanner(now: Self.now, calendar: other, onboarded: true, loggedDays: 30))
    }

    @Test func weightIsShownInTheChosenUnit() {
        let kg = WrappedUnits(energy: .kcal, water: .milliliters, weight: .kg)
        #expect(kg.formattedWeight(kg: 4.2) == 4.2.formatted(.number.precision(.fractionLength(1))) + " kg")
        let lbs = WrappedUnits(energy: .kcal, water: .milliliters, weight: .lbs)
        #expect(lbs.formattedWeight(kg: 10) == 22.0.formatted(.number.precision(.fractionLength(1))) + " lbs")
    }

    // MARK: - Workouts

    @Test func workoutsCountSessionsAndMinutesIn2026() throws {
        var input = Self.input([Self.food(1, 1)])
        #expect(try Self.report(input).workouts == nil)
        input.workouts = [
            .init(date: Self.date(2026, 2, 1), minutes: 45), .init(date: Self.date(2026, 2, 3), minutes: 30),
            .init(date: Self.date(2025, 12, 30), minutes: 60),
        ]
        let workouts = try #require(try Self.report(input).workouts)
        #expect(workouts == .init(sessions: 2, minutes: 75))
    }

    // MARK: - Personality

    @Test func personalityTakesTheFirstMatchingRule() {
        let water = WrappedReport.WaterSummary(totalMilliliters: 10_000, goalDays: 5, loggedDays: 10)
        func personality(streak: Int = 0, protein: Double = 0, goal: Int = 150, water: WrappedReport.WaterSummary? = nil,
                         badge: WrappedRhythmBadge = .lateStarter, distinct: Int = 10) -> WrappedPersonality {
            WrappedStats.personality(streakDays: streak, averageProtein: protein, proteinGoal: goal, water: water, badge: badge, distinctFoods: distinct)
        }
        #expect(personality(streak: 30, protein: 200, water: water, badge: .earlyBird, distinct: 200) == .streakMaster)
        #expect(personality(streak: 29, protein: 150, water: water, badge: .earlyBird, distinct: 200) == .proteinPro)
        #expect(personality(protein: 149.9, water: water, badge: .earlyBird, distinct: 200) == .hydrationHero)
        #expect(personality(water: .init(totalMilliliters: 1, goalDays: 4, loggedDays: 10), badge: .earlyBird, distinct: 200) == .earlyBird)
        #expect(personality(badge: .onTime, distinct: 100) == .explorer)
        #expect(personality(badge: .onTime, distinct: 99) == .curiousFoodie)
        #expect(personality(protein: 10, goal: 0) == .curiousFoodie)
    }

    @Test func reportPicksStreakMasterForAThirtyDayStreak() throws {
        let foods = (1...30).map { Self.food(4, $0, 13) }
        #expect(try Self.report(Self.input(foods)).personality == .streakMaster)
    }

    // MARK: - Cards

    @Test func cardsKeepTheirOrderAndSkipMissingData() throws {
        let minimal = try Self.report(Self.input([Self.food("A", 1, 1), Self.food("B", 1, 3)]))
        #expect(minimal.cards == [.intro, .logs, .ate, .rhythm, .personality, .summary])

        var input = Self.input([Self.food("A", 1, 1), Self.food("B", 1, 2), Self.food("C", 1, 3)])
        #expect(try Self.report(input).cards == [.intro, .logs, .ate, .topFoods, .rhythm, .personality, .summary])
        input.workouts = [.init(date: Self.date(2026, 1, 1), minutes: 20)]
        let all = try Self.report(input)
        #expect(all.cards == WrappedCard.allCases)
        #expect(all.cards.count == 8)
        #expect(all.water == nil && all.weight == nil)
    }

    @Test func beyondFoodShowsOnlyWhatIsUsed() throws {
        var input = Self.input([Self.food(1, 1)])
        #expect(try !Self.report(input).usesBeyondFood)
        input.weights = [.init(date: Self.date(2026, 1, 1), kilograms: 80), .init(date: Self.date(2026, 2, 1), kilograms: 81)]
        var report = try Self.report(input)
        #expect(report.usesBeyondFood)
        #expect(report.weight?.towardsGoal == false)
        #expect(report.water == nil && report.workouts == nil)
        // Water logged but tracking off now: still no water tile.
        input.water = [.init(date: Self.date(2026, 1, 1), milliliters: 3_000)]
        report = try Self.report(input)
        #expect(report.water == nil)
    }

    @Test func hydrationHeroNeedsWaterTrackingOn() throws {
        var input = Self.input([Self.food(1, 1, 13), Self.food(1, 3, 13)])
        input.water = [.init(date: Self.date(2026, 1, 1), milliliters: 3_000)]
        #expect(try Self.report(input).personality == .curiousFoodie)
        input.waterTrackingOn = true
        #expect(try Self.report(input).personality == .hydrationHero)
    }

    @Test func nothingLoggedIn2026GivesNoReport() {
        let input = Self.input([Self.food(5, 5, year: 2025)])
        #expect(WrappedStats.report(from: input, now: Self.now, calendar: Self.calendar) == nil)
    }

    // MARK: - Strings

    @Test func wrappedTextIsTranslatedInEveryLanguage() throws {
        let keys = [
            "Your 2026 on Fud AI", "Days logged", "and %lld meals", "About %lld pizzas' worth",
            "Your day usually starts at %@", "The Curious Foodie", "Close", "Not now", "Your 2026 Wrapped",
        ]
        let missing = "\u{0}missing"
        for language in LocalizationCatalogTests.appLanguages {
            let bundle = try LocalizationCatalogTests.languageBundle(language, in: .main)
            for key in keys {
                let translation = bundle.localizedString(forKey: key, value: missing, table: WrappedText.table)
                #expect(translation != missing, "\(language) is missing \(key)")
            }
            let format = bundle.localizedString(forKey: "Your day usually starts at %@", value: nil, table: WrappedText.table)
            #expect(String(format: format, "8 AM").contains("8 AM"), "\(language): \(format)")
        }
    }

    @Test func wrappedCountsFollowPluralRules() throws {
        func format(_ key: String, _ language: String, _ value: Int) throws -> String {
            let bundle = try LocalizationCatalogTests.languageBundle(language, in: .main)
            let format = bundle.localizedString(forKey: key, value: nil, table: WrappedText.table)
            return String(format: format, locale: Locale(identifier: language), Int64(value))
        }
        #expect(try format("and %lld meals", "en", 1) == "and 1 meal")
        #expect(try format("and %lld meals", "en", 640) == "and 640 meals")
        #expect(try format("%lld days in a row", "ru", 1) == "1 день подряд")
        #expect(try format("%lld days in a row", "ru", 3) == "3 дня подряд")
        #expect(try format("%lld days in a row", "ru", 5) == "5 дней подряд")
        #expect(try format("%lld weigh-ins logged", "de", 1) == "1 Wiegung erfasst")
        #expect(try format("%lld weigh-ins logged", "de", 12) == "12 Wiegungen erfasst")
        #expect(try format("and %lld meals", "pl", 2) == "i 2 posiłki")
        #expect(try format("and %lld meals", "pl", 5) == "i 5 posiłków")
    }

    @Test func wrappedCatalogCoversEveryAppLanguage() throws {
        guard LocalizationCatalogTests.sourceCatalogsAvailable else { return }
        let strings = try LocalizationCatalogTests.sourceStrings("calorietracker/Wrapped.xcstrings")
        #expect(strings.count > 60)
        for (key, entry) in strings {
            let localizations = entry["localizations"] as? [String: Any] ?? [:]
            for language in LocalizationCatalogTests.appLanguages {
                let forms = LocalizationCatalogTests.translatedForms(localizations[language])
                #expect(!forms.isEmpty, "\(language) is missing \(key)")
                for form in forms {
                    #expect(
                        LocalizationCatalogTests.formatArguments(form) == LocalizationCatalogTests.formatArguments(key),
                        "\(language) \(form) does not match the arguments of \(key)"
                    )
                }
            }
        }
    }
}