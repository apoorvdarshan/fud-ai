import Foundation

/// The sums behind a day's calories, for the sheet that explains them. It only explains numbers
/// that already exist and never sets one. The rules are in shared/calorie-breakdown.
struct CalorieBreakdown: Equatable {
    /// Where the maintenance a goal starts from comes from.
    enum Source: String {
        /// The plan's, learned from food and weight logs.
        case logs
        /// The plan's, before there were enough logs.
        case starting
        /// The plan's, saved before the app kept which of the two it was.
        case plan
        /// BMR × activity level.
        case profile
        /// Home's estimate, which a goal set by hand was not worked out from.
        case current
    }

    enum Step: String {
        case change, minimum, maximum, rounding
        /// What is between maintenance and a goal that was not worked out from it.
        case own
    }

    enum EnergyBurn: String {
        case off, untilLogs, replacedByLogs
    }

    struct Line: Equatable {
        let step: Step
        /// Signed: what this step adds.
        let amount: Int
    }

    struct Burned: Equatable {
        /// Both nil when only the total is known.
        var resting: Int?
        var active: Int?
        /// Nil when only active energy is known.
        var total: Int?
        /// Resting energy is the profile's, for a full day, because none was measured.
        var restingFromProfile = false
        /// Burned minus eaten.
        var difference: Int?
    }

    struct Input {
        var goal: Int
        /// Whether a goal is saved, by a plan or by hand. Without one it follows the profile.
        var isSaved = true
        var planMaintenance: Int?
        var planFromLogs: Bool?
        var profileMaintenance: Int
        /// The plan's daily change: negative to lose weight.
        var dailyChange: Int
        /// Home's maintenance today.
        var currentMaintenance: Int
        /// Home's maintenance on the day shown. Zero when unknown.
        var dayMaintenance: Int
        var eaten: Int
        var activeEnergy: Int?
        var totalEnergy: Int?
        var bmr: Int
        var loggedWorkouts: Int?
        var deficitSource = HomeDeficitSource.estimated
        var adaptiveGoals = false
        var energyBurnGoals = false
    }

    /// The limits of a calculated goal (`GoalCalculation`).
    static let goalLimits = 800...6_000
    /// A plan may be this far from its own sum.
    static let rounding = 10

    // Every amount is in the unit on screen. The last line of a sum takes the rounding of the
    // others, so it also adds up in kilojoules.
    let maintenance: Int
    let maintenanceSource: Source
    let lines: [Line]
    let goal: Int
    /// The app worked the goal out, so nobody typed it.
    let isCalculated: Bool
    let updatesWeekly: Bool
    let energyBurn: EnergyBurn
    let eaten: Int
    /// Goal minus eaten. Nil without a goal.
    let left: Int?
    /// Nil when nothing was measured.
    let burned: Burned?
    /// Only when nothing was measured: a watch may have counted the same workout.
    let loggedWorkouts: Int?
    /// The day's maintenance, when Home counts its deficit from it.
    let homeMaintenance: Int?
    /// That maintenance minus eaten.
    let homeDifference: Int?

    init(_ input: Input, unit: EnergyUnit = .kcal) {
        func shown(_ kcal: Int) -> Int { unit.displayValue(kcal: kcal) }

        let plan = input.isSaved ? input.planMaintenance : nil
        let start = plan ?? input.profileMaintenance
        let sum = start + input.dailyChange
        let limited = min(max(sum, Self.goalLimits.lowerBound), Self.goalLimits.upperBound)
        let rest = input.goal - sum
        let calculated = abs(rest) <= Self.rounding || input.goal == limited

        let base = calculated ? start : plan ?? (input.currentMaintenance > 0 ? input.currentMaintenance : start)
        let goal = shown(input.goal)
        let maintenance = shown(base)
        let change = shown(input.dailyChange)
        if !calculated {
            lines = [Line(step: .own, amount: goal - maintenance)]
        } else if rest == 0 {
            lines = input.dailyChange == 0 ? [] : [Line(step: .change, amount: goal - maintenance)]
        } else {
            let last: Step = input.goal != limited || limited == sum ? .rounding : rest > 0 ? .minimum : .maximum
            lines = (change == 0 ? [] : [Line(step: .change, amount: change)])
                + [Line(step: last, amount: goal - maintenance - change)]
        }
        self.maintenance = maintenance
        self.goal = goal
        isCalculated = calculated
        updatesWeekly = calculated && input.adaptiveGoals
        if plan != nil {
            maintenanceSource = input.planFromLogs.map { $0 ? .logs : .starting } ?? .plan
        } else {
            maintenanceSource = calculated ? .profile : .current
        }
        energyBurn = !input.energyBurnGoals || plan == nil ? .off : input.planFromLogs == true ? .replacedByLogs : .untilLogs

        let eaten = shown(max(input.eaten, 0))
        self.eaten = eaten
        left = input.goal > 0 ? goal - eaten : nil

        // Someone who hides the deficit on Home gets none here either, and an empty diary has none.
        let comparesEaten = input.deficitSource != .hidden && input.eaten > 0
        let active = input.activeEnergy.flatMap { $0 > 0 ? $0 : nil }
        var burned: Burned?
        if let total = input.totalEnergy, total > 0 {
            burned = Burned(total: shown(total))
            if let active, active <= total {
                burned?.active = shown(active)
                burned?.resting = shown(total) - shown(active)
            }
        } else if let active {
            burned = Burned(active: shown(active))
            if input.deficitSource == .burned, input.bmr > 0 {
                burned?.total = shown(input.bmr + active)
                burned?.resting = shown(input.bmr + active) - shown(active)
                burned?.restingFromProfile = true
            }
        }
        if comparesEaten, let total = burned?.total { burned?.difference = total - eaten }
        self.burned = burned
        loggedWorkouts = burned == nil ? input.loggedWorkouts.flatMap { $0 > 0 ? shown($0) : nil } : nil

        let countsMaintenance = input.deficitSource == .estimated && input.dayMaintenance > 0 && comparesEaten
        homeMaintenance = countsMaintenance ? shown(input.dayMaintenance) : nil
        homeDifference = homeMaintenance.map { $0 - eaten }
    }
}
