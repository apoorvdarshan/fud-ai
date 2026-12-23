import Foundation

/// Fud AI Wrapped 2026 (shared/wrapped/README.md): when it shows, and the numbers on its cards.
/// Pure: the diary, dates and calendar come in, a report comes out. The views live in Views/Wrapped/.
enum WrappedSeason {
    static let year = 2026
    static let minimumLoggedDays = 7

    /// Set only by Close on the summary card, so a killed app shows Wrapped again.
    static let completedKey = "wrapped.2026.completed"
    /// Set by Hide on the banner or the Settings switch: no banner, automatic showing or notification.
    static let hiddenKey = "wrapped.2026.hidden"

    static var isHidden: Bool { UserDefaults.standard.bool(forKey: hiddenKey) }

    /// The four pop-ups after Close, each marked done when the person moves past it.
    enum FollowUp: String, CaseIterable, Identifiable {
        case follow, support, plans, rate
        var id: Self { self }
        var doneKey: String { "wrapped.2026.followUp.\(rawValue)" }
        /// The ask shared with the update popups, if this is one.
        var ask: UpdateAsk? {
            switch self {
            case .follow: .follow
            case .support: .support
            case .plans, .rate: nil
            }
        }
    }

    /// Gregorian, whatever calendar the phone uses (Buddhist, Islamic, …), with the person's
    /// time zone and locale: "2026", the season and the months are Gregorian ones.
    static func gregorian(_ base: Calendar = .current) -> Calendar {
        if base.identifier == .gregorian { return base }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = base.timeZone
        calendar.locale = base.locale
        calendar.firstWeekday = base.firstWeekday
        calendar.minimumDaysInFirstWeek = base.minimumDaysInFirstWeek
        return calendar
    }

    /// The calendar for everything date-based in Wrapped.
    static var calendar: Calendar { gregorian(.current) }

    /// 2026-12-01 00:00 up to (not including) 2027-02-01 00:00, local time.
    static func season(calendar: Calendar) -> Range<Date> {
        let calendar = gregorian(calendar)
        let start = calendar.date(from: DateComponents(year: year, month: 12, day: 1))!
        let end = calendar.date(from: DateComponents(year: year + 1, month: 2, day: 1))!
        return start..<end
    }

    static func isInSeason(_ now: Date, calendar: Calendar) -> Bool {
        season(calendar: calendar).contains(now)
    }

    /// 2026-01-01 00:00 to the moment it is opened, or 2026-12-31 23:59:59 if that is earlier.
    static func countedYear(now: Date, calendar: Calendar) -> ClosedRange<Date> {
        let calendar = gregorian(calendar)
        let start = calendar.date(from: DateComponents(year: year, month: 1, day: 1))!
        let nextYear = calendar.date(from: DateComponents(year: year + 1, month: 1, day: 1))!
        let lastSecond = nextYear.addingTimeInterval(-1)
        let end = max(start, min(now, lastSecond))
        return start...end
    }

    static func isEligible(onboarded: Bool, loggedDays: Int) -> Bool {
        onboarded && loggedDays >= minimumLoggedDays
    }

    /// The automatic showing at launch: in season, eligible, and Close not tapped yet.
    static func shouldShowAutomatically(
        now: Date, calendar: Calendar, onboarded: Bool, loggedDays: Int, completed: Bool, hidden: Bool = false
    ) -> Bool {
        !hidden && !completed && isInSeason(now, calendar: calendar) && isEligible(onboarded: onboarded, loggedDays: loggedDays)
    }

    /// The banner in Progress: any time in the season for someone who can see Wrapped.
    static func showsBanner(now: Date, calendar: Calendar, onboarded: Bool, loggedDays: Int, hidden: Bool = false) -> Bool {
        !hidden && isInSeason(now, calendar: calendar) && isEligible(onboarded: onboarded, loggedDays: loggedDays)
    }

    /// The follow-ups still to show after Close. Plus and Pro is left out for someone who
    /// already has a plan or while the plans can't be bought.
    /// Whether Plus & Pro can still be offered when deciding at launch. Offerings load
    /// after launch, so unknown offerings count as maybe: the follow-ups open, wait for
    /// the store (up to 4 s), and skip Plus & Pro without consuming it if it can't be checked.
    static func plansMayBeOffered(eligible: Bool, hasEntitlement: Bool, offeringsKnown: Bool) -> Bool {
        eligible || (!hasEntitlement && !offeringsKnown)
    }

    /// `asked` is what the popups had already asked when Wrapped opened: follow and support are
    /// asked once across all of them.
    static func pendingFollowUps(done: Set<FollowUp>, plansOffered: Bool, asked: Set<UpdateAsk> = []) -> [FollowUp] {
        FollowUp.allCases.filter { followUp in
            guard !done.contains(followUp) else { return false }
            if let ask = followUp.ask, asked.contains(ask) { return false }
            return followUp != .plans || plansOffered
        }
    }
}

/// What Wrapped reads from the app's stores, already reduced to the fields it needs.
/// When Wrapped may open by itself and what may take it off screen. Pure, for tests.
enum WrappedLaunchRules {
    enum Blocker: Equatable {
        case none
        /// Not now and not later this launch (tests, onboarding, a shortcut or shared item first).
        case notThisLaunch
        /// The Mascot Cafe invite is up; asked again when it closes.
        case mascotIntro
        /// The voice assistant has the screen; asked again when it closes.
        case voiceAssistant
    }

    static func blocker(
        runningTests: Bool, onboarded: Bool, shortcutHasPriority: Bool, mascotIntroShowing: Bool, assistantShowing: Bool
    ) -> Blocker {
        if runningTests || !onboarded || shortcutHasPriority { return .notThisLaunch }
        if mascotIntroShowing { return .mascotIntro }
        if assistantShowing { return .voiceAssistant }
        return .none
    }

    /// The launch showing for the diary as loaded: the whole story until Close, then only
    /// the follow-ups a killed app left unfinished.
    static func automaticMode(
        inSeason: Bool, eligible: Bool, hidden: Bool, completed: Bool, hasPendingFollowUps: Bool
    ) -> WrappedPresentation.Mode? {
        guard inSeason, eligible, !hidden else { return nil }
        if !completed { return .automatic }
        return hasPendingFollowUps ? .followUpsOnly : nil
    }

    /// A shortcut or shared item may cancel a showing that has not reached the screen yet,
    /// never a story someone is in the middle of: that stays until Close.
    static func yieldsToShortcut(onScreen: Bool) -> Bool { !onScreen }

    /// Close completes Wrapped only on the first, automatic showing.
    static func closeCompletes(_ mode: WrappedPresentation.Mode) -> Bool { mode == .automatic }

    /// A tap's local x runs from the left edge even in right-to-left layouts (checked on
    /// the simulator in Arabic), so it is flipped there.
    static let localXRunsFromLeadingEdge = false

    /// The tap's distance from the leading edge (left in LTR, right in RTL).
    static func leadingX(_ x: Double, width: Double, rightToLeft: Bool) -> Double {
        rightToLeft && !localXRunsFromLeadingEdge ? width - x : x
    }

    /// A tap in the leading third goes back; anywhere else goes forward, so "Tap to begin"
    /// in the middle of the intro works.
    static func tapStep(leadingX: Double, width: Double) -> Int {
        leadingX < width / 3 ? -1 : 1
    }
}

struct WrappedInput {
    struct Food {
        var name: String
        var calories: Int
        var protein: Double
        var timestamp: Date
        var meal: MealType
    }

    struct Water {
        var date: Date
        var milliliters: Int
    }

    struct Weight {
        var date: Date
        var kilograms: Double
    }

    struct Workout {
        var date: Date
        var minutes: Int
    }

    var foods: [Food] = []
    var water: [Water] = []
    var waterTrackingOn = false
    var waterGoalMilliliters = 2_000
    var weights: [Weight] = []
    var weightGoal: WeightGoal = .maintain
    var goalWeightKg: Double?
    var workouts: [Workout] = []
    var proteinGoal = 0
}

/// At most eight cards, in this order. See `WrappedReport.cards` for which are left out.
enum WrappedCard: String, CaseIterable, Identifiable {
    case intro, logs, ate, topFoods, rhythm, beyond, personality, summary
    var id: Self { self }
}

enum WrappedRhythmBadge: Equatable {
    case earlyBird, onTime, lateStarter

    static func badge(forHour hour: Int) -> Self {
        switch hour {
        case ..<9: .earlyBird
        case 9..<12: .onTime
        default: .lateStarter
        }
    }
}

enum WrappedPersonality: Equatable {
    case streakMaster, proteinPro, hydrationHero, earlyBird, explorer, curiousFoodie
}

struct WrappedReport {
    struct TopFood: Equatable {
        var name: String
        var count: Int
    }

    struct Streak: Equatable {
        var days: Int
        var start: Date
        var end: Date
    }

    struct WaterSummary: Equatable {
        var totalMilliliters: Int
        var goalDays: Int
        var loggedDays: Int
    }

    struct WeightSummary: Equatable {
        var firstKg: Double
        var lastKg: Double
        var weighIns: Int
        /// True when the change went the way of the goal. Otherwise only the count is shown.
        var towardsGoal: Bool
        var changeKg: Double { lastKg - firstKg }
    }

    struct WorkoutSummary: Equatable {
        var sessions: Int
        var minutes: Int
    }

    var loggedDays: Int
    var meals: Int
    var daysElapsed: Int
    /// Days logged over days elapsed in 2026, 0...1.
    var shareOfDays: Double
    var percentOfDays: Int
    var totalKcal: Int
    var pizzas: Int
    var topFoods: [TopFood]
    var distinctFoods: Int
    var favouriteMeal: MealType
    var firstLogHour: Int
    var rhythmBadge: WrappedRhythmBadge
    var totalProteinGrams: Int
    var averageProteinGrams: Int
    var streak: Streak?
    /// 1...12
    var busiestMonth: Int
    var busiestMonthEntries: Int
    /// Food entries in each month, January first.
    var monthEntries: [Int]
    /// The logged days as days since 1 January (0-based), for the year grid.
    var loggedDayIndexes: [Int]
    var water: WaterSummary?
    var weight: WeightSummary?
    var workouts: WorkoutSummary?
    var personality: WrappedPersonality

    /// Energy and protein are shown only when something was logged.
    var showsEnergy: Bool { totalKcal > 0 }
    var showsProtein: Bool { totalProteinGrams > 0 }

    /// Beyond food shows only what the person uses; with none of the three it is left out.
    var usesBeyondFood: Bool { water != nil || weight != nil || workouts != nil }

    /// The cards in their fixed order, without those whose data is missing or whose
    /// feature the person doesn't use.
    var cards: [WrappedCard] {
        WrappedCard.allCases.filter { card in
            switch card {
            case .ate: showsEnergy || showsProtein
            case .topFoods: topFoods.count >= 3
            case .beyond: usesBeyondFood
            default: true
            }
        }
    }
}

enum WrappedStats {
    static let kcalPerPizza = 2_000.0
    static let topFoodLimit = 5

    /// Distinct days with food in the counted part of 2026: the eligibility check.
    static func loggedDays(foods: [Date], now: Date, calendar: Calendar) -> Int {
        let calendar = WrappedSeason.gregorian(calendar)
        let year = WrappedSeason.countedYear(now: now, calendar: calendar)
        return Set(foods.filter(year.contains).map { calendar.startOfDay(for: $0) }).count
    }

    /// Nil when nothing was logged in 2026.
    static func report(from input: WrappedInput, now: Date, calendar: Calendar) -> WrappedReport? {
        let calendar = WrappedSeason.gregorian(calendar)
        let year = WrappedSeason.countedYear(now: now, calendar: calendar)
        let foods = input.foods.filter { year.contains($0.timestamp) }
        guard !foods.isEmpty else { return nil }

        let byDay = Dictionary(grouping: foods) { calendar.startOfDay(for: $0.timestamp) }
        let days = byDay.keys.sorted()
        let firstDay = calendar.startOfDay(for: year.lowerBound)
        let lastDay = calendar.startOfDay(for: year.upperBound)
        let daysElapsed = (calendar.dateComponents([.day], from: firstDay, to: lastDay).day ?? 0) + 1
        let share = min(1, Double(days.count) / Double(max(1, daysElapsed)))

        let totalKcal = foods.reduce(0) { $0 + max(0, $1.calories) }
        let firstHour = firstLogHour(byDay: byDay, calendar: calendar)
        let badge = WrappedRhythmBadge.badge(forHour: firstHour)

        let totalProtein = foods.reduce(0.0) { $0 + max(0, $1.protein) }
        let averageProtein = totalProtein / Double(days.count)

        let streak = longestStreak(days: days, calendar: calendar)
        let month = busiestMonth(foods, calendar: calendar)
        let water = waterSummary(input, year: year, calendar: calendar)
        let distinct = Set(foods.compactMap { foodKey($0.name) }).count

        let personality = personality(
            streakDays: streak?.days ?? 0,
            averageProtein: averageProtein,
            proteinGoal: input.proteinGoal,
            water: water,
            badge: badge,
            distinctFoods: distinct
        )

        return WrappedReport(
            loggedDays: days.count,
            meals: foods.count,
            daysElapsed: daysElapsed,
            shareOfDays: share,
            // Multiplied before dividing: 207 of 360 days is 57.5%, but 207 / 360 * 100 falls just short of it.
            percentOfDays: min(100, Int((Double(days.count) * 100 / Double(max(1, daysElapsed))).rounded())),
            totalKcal: totalKcal,
            pizzas: totalKcal > 0 ? max(1, Int((Double(totalKcal) / kcalPerPizza).rounded())) : 0,
            topFoods: topFoods(foods),
            distinctFoods: distinct,
            favouriteMeal: favouriteMeal(foods),
            firstLogHour: firstHour,
            rhythmBadge: badge,
            totalProteinGrams: Int(totalProtein.rounded()),
            averageProteinGrams: Int(averageProtein.rounded()),
            streak: streak,
            busiestMonth: month.month,
            busiestMonthEntries: month.entries,
            monthEntries: (1...12).map { month in foods.filter { calendar.component(.month, from: $0.timestamp) == month }.count },
            loggedDayIndexes: days.map { calendar.dateComponents([.day], from: firstDay, to: $0).day ?? 0 },
            water: water,
            weight: weightSummary(input, year: year),
            workouts: workoutSummary(input, year: year),
            personality: personality
        )
    }

    /// The first rule that matches. A rule needing a feature the person doesn't use is skipped:
    /// Protein Pro needs a protein goal, Hydration Hero needs water tracking on with water logged.
    static func personality(
        streakDays: Int,
        averageProtein: Double,
        proteinGoal: Int,
        water: WrappedReport.WaterSummary?,
        badge: WrappedRhythmBadge,
        distinctFoods: Int
    ) -> WrappedPersonality {
        if streakDays >= 30 { return .streakMaster }
        if proteinGoal > 0, averageProtein >= Double(proteinGoal) { return .proteinPro }
        if let water, water.loggedDays > 0, water.goalDays * 2 >= water.loggedDays { return .hydrationHero }
        if badge == .earlyBird { return .earlyBird }
        if distinctFoods >= 100 { return .explorer }
        return .curiousFoodie
    }

    /// Trimmed and lowercased; nil for a blank name.
    static func foodKey(_ name: String) -> String? {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed.lowercased()
    }

    /// The most logged foods, shown with their most recent spelling. Ties: the most recently logged.
    static func topFoods(_ foods: [WrappedInput.Food]) -> [WrappedReport.TopFood] {
        struct Tally { var count = 0; var latest = Date.distantPast; var name = "" }
        var tallies: [String: Tally] = [:]
        for food in foods {
            guard let key = foodKey(food.name) else { continue }
            var tally = tallies[key] ?? Tally()
            tally.count += 1
            if food.timestamp >= tally.latest {
                tally.latest = food.timestamp
                tally.name = food.name.trimmingCharacters(in: .whitespacesAndNewlines)
            }
            tallies[key] = tally
        }
        return tallies.values
            .sorted { $0.count == $1.count ? $0.latest > $1.latest : $0.count > $1.count }
            .prefix(topFoodLimit)
            .map { WrappedReport.TopFood(name: $0.name, count: $0.count) }
    }

    /// The meal type with the most entries. Ties: the earlier one in the diary's order.
    static func favouriteMeal(_ foods: [WrappedInput.Food]) -> MealType {
        var counts = [MealType: Int]()
        for food in foods { counts[food.meal, default: 0] += 1 }
        var best = MealType.allCases[0]
        for meal in MealType.allCases where (counts[meal] ?? 0) > (counts[best] ?? 0) {
            best = meal
        }
        return best
    }

    /// The most common hour of each day's first entry. Ties: the earlier hour.
    static func firstLogHour(byDay: [Date: [WrappedInput.Food]], calendar: Calendar) -> Int {
        var counts = [Int: Int]()
        for entries in byDay.values {
            guard let first = entries.min(by: { $0.timestamp < $1.timestamp }) else { continue }
            counts[calendar.component(.hour, from: first.timestamp), default: 0] += 1
        }
        return counts.max { a, b in a.value == b.value ? a.key > b.key : a.value < b.value }?.key ?? 0
    }

    /// The longest run of consecutive logged days (sorted start-of-day dates), at least 2.
    /// Ties: the most recent run.
    static func longestStreak(days: [Date], calendar: Calendar) -> WrappedReport.Streak? {
        guard let first = days.first else { return nil }
        var best = WrappedReport.Streak(days: 1, start: first, end: first)
        var current = best
        for day in days.dropFirst() {
            let gap = calendar.dateComponents([.day], from: current.end, to: day).day ?? 0
            if gap == 1 {
                current.days += 1
                current.end = day
            } else {
                current = WrappedReport.Streak(days: 1, start: day, end: day)
            }
            if current.days >= best.days { best = current }
        }
        return best.days >= 2 ? best : nil
    }

    /// Ties: the later month.
    static func busiestMonth(_ foods: [WrappedInput.Food], calendar: Calendar) -> (month: Int, entries: Int) {
        var counts = [Int: Int]()
        for food in foods { counts[calendar.component(.month, from: food.timestamp), default: 0] += 1 }
        let best = counts.max { a, b in a.value == b.value ? a.key < b.key : a.value < b.value }!
        return (best.key, best.value)
    }

    static func waterSummary(_ input: WrappedInput, year: ClosedRange<Date>, calendar: Calendar) -> WrappedReport.WaterSummary? {
        guard input.waterTrackingOn else { return nil }
        let entries = input.water.filter { year.contains($0.date) && $0.milliliters > 0 }
        guard !entries.isEmpty else { return nil }
        var byDay = [Date: Int]()
        for entry in entries { byDay[calendar.startOfDay(for: entry.date), default: 0] += entry.milliliters }
        let goal = max(1, input.waterGoalMilliliters)
        return WrappedReport.WaterSummary(
            totalMilliliters: byDay.values.reduce(0, +),
            goalDays: byDay.values.filter { $0 >= goal }.count,
            loggedDays: byDay.count
        )
    }

    static func weightSummary(_ input: WrappedInput, year: ClosedRange<Date>) -> WrappedReport.WeightSummary? {
        let weights = input.weights
            .filter { year.contains($0.date) && $0.kilograms.isFinite && $0.kilograms > 0 }
            .sorted { $0.date < $1.date }
        guard weights.count >= 2, let first = weights.first, let last = weights.last else { return nil }
        return WrappedReport.WeightSummary(
            firstKg: first.kilograms,
            lastKg: last.kilograms,
            weighIns: weights.count,
            towardsGoal: movedTowardsGoal(
                first: first.kilograms, last: last.kilograms, goal: input.weightGoal, goalWeightKg: input.goalWeightKg
            )
        )
    }

    /// With a goal weight at least 0.05 kg from the first weigh-in: ended at least 0.05 kg
    /// closer to it (an overshoot that ends farther away does not count). Otherwise losing:
    /// down by 0.05 kg or more, gaining: up by 0.05 kg or more, maintaining: never.
    static func movedTowardsGoal(first: Double, last: Double, goal: WeightGoal, goalWeightKg: Double?) -> Bool {
        let step = 0.05
        if let target = goalWeightKg, target.isFinite, abs(target - first) >= step {
            return abs(last - target) <= abs(first - target) - step
        }
        switch goal {
        case .lose: return last <= first - step
        case .gain: return last >= first + step
        case .maintain: return false
        }
    }

    static func workoutSummary(_ input: WrappedInput, year: ClosedRange<Date>) -> WrappedReport.WorkoutSummary? {
        let sessions = input.workouts.filter { year.contains($0.date) }
        guard !sessions.isEmpty else { return nil }
        return WrappedReport.WorkoutSummary(sessions: sessions.count, minutes: sessions.reduce(0) { $0 + max(0, $1.minutes) })
    }
}