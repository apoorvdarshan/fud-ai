import Foundation
import Testing
@testable import calorietracker

/// shared/calorie-breakdown/examples.json, which Android's CalorieBreakdownTest reads too.
@MainActor
struct CalorieBreakdownTests {
    @Test func sumsMatchSharedExamples() throws {
        let shared = try SharedExample.load("calorie-breakdown")
        let examples = shared.examples.list
        try #require(!examples.isEmpty)
        for example in examples {
            let name = Comment(rawValue: example.name.string!)
            let known = Set(shared.defaults.fields.keys)
            #expect(known.isSuperset(of: example.input.fields.keys), name)
            func value(_ key: String) -> SharedExample { example.input.fields[key] ?? shared.defaults.fields[key]! }

            let day = CalorieBreakdown(.init(
                goal: value("goal").int!, isSaved: value("saved").bool!,
                planMaintenance: value("plan").int, planFromLogs: value("fromLogs").bool,
                profileMaintenance: value("profile").int!, dailyChange: value("change").int!,
                currentMaintenance: value("current").int!, dayMaintenance: value("day").int!, eaten: value("eaten").int!,
                activeEnergy: value("active").int, totalEnergy: value("total").int, bmr: value("bmr").int!,
                loggedWorkouts: value("workouts").int,
                deficitSource: try #require(HomeDeficitSource(rawValue: value("deficit").string!)),
                adaptiveGoals: value("adaptive").bool!, energyBurnGoals: value("energyBurn").bool!
            ), unit: try #require(EnergyUnit(rawValue: value("unit").string!)))

            let expected = example.expected
            #expect(day.maintenance == expected.maintenance.int, name)
            #expect(day.maintenanceSource.rawValue == expected.source.string, name)
            #expect(day.lines.map(\.step.rawValue) == expected.lines.list.map { $0[0].string }, name)
            #expect(day.lines.map(\.amount) == expected.lines.list.map { $0[1].int }, name)
            #expect(day.goal == expected.goal.int, name)
            #expect(day.isCalculated == expected.calculated.bool, name)
            #expect(day.updatesWeekly == expected.weekly.bool, name)
            #expect(day.energyBurn.rawValue == expected.energyBurn.string, name)
            #expect(day.eaten == expected.eaten.int, name)
            #expect(day.left == expected.left.int, name)
            let burned = expected.burned
            #expect((day.burned == nil) == burned.isNull, name)
            if !burned.isNull {
                #expect(day.burned?.resting == burned.resting.int, name)
                #expect(day.burned?.active == burned.active.int, name)
                #expect(day.burned?.total == burned.total.int, name)
                #expect(day.burned?.restingFromProfile == burned.fromProfile.bool, name)
                #expect(day.burned?.difference == burned.difference.int, name)
            }
            #expect(day.loggedWorkouts == expected.workouts.int, name)
            #expect(day.homeMaintenance == expected.homeMaintenance.int, name)
            #expect(day.homeDifference == expected.homeDifference.int, name)
        }
    }

    /// Whatever the numbers, no sum on the sheet may be off, in either unit.
    @Test(arguments: EnergyUnit.allCases)
    func everySumAddsUp(unit: EnergyUnit) {
        for goal in stride(from: 780, through: 6_020, by: 37) {
            for change in [-1_100, -553, -1, 0, 1, 276, 1_100] {
                for plan in [nil, 1_301, 2_257, 5_999] as [Int?] {
                    let day = CalorieBreakdown(.init(
                        goal: goal, planMaintenance: plan, profileMaintenance: goal - change + 3, dailyChange: change,
                        currentMaintenance: 2_111, dayMaintenance: 2_013, eaten: goal - 211,
                        activeEnergy: 333, totalEnergy: 1_777, bmr: 1_601
                    ), unit: unit)
                    #expect(day.lines.reduce(day.maintenance) { $0 + $1.amount } == day.goal)
                    #expect(day.goal == unit.displayValue(kcal: goal), "the number on Home")
                    #expect(day.left == day.goal - day.eaten)
                    #expect(day.burned?.resting.map { $0 + day.burned!.active! } == day.burned?.total)
                    #expect(day.homeDifference == day.homeMaintenance.map { $0 - day.eaten })
                }
            }
        }
    }

    /// The app's own calculation always reads as calculated, also at its limits.
    @Test func aRealPlanReadsAsCalculated() {
        for weight in stride(from: 40.0, through: 220, by: 20) {
            for goal in WeightGoal.allCases {
                var profile = UserProfile.default
                profile.weightKg = weight
                profile.goal = goal
                profile.weeklyChangeKg = 1
                for learned in [nil, 900, 2_400, 5_900] as [Int?] {
                    GeminiService.GoalCalculation.local(profile: profile, measured: nil, learned: learned).apply(to: &profile)
                    let day = CalorieBreakdown(.init(
                        profile: profile, currentMaintenance: profile.planMaintenance!, dayMaintenance: 0, eaten: 0,
                        energy: nil, loggedWorkouts: nil, deficitSource: .estimated
                    ))
                    #expect(day.isCalculated, "\(weight) kg, \(goal), \(learned ?? 0)")
                    #expect(day.goal == profile.effectiveCalories)
                }
            }
        }
    }

    @Test func aProfileWithoutAPlanOrEditedByHand() {
        var profile = UserProfile.default
        profile.goal = .lose
        func breakdown() -> CalorieBreakdown {
            CalorieBreakdown(.init(
                profile: profile, currentMaintenance: 2_400, dayMaintenance: 2_400, eaten: 500,
                energy: nil, loggedWorkouts: 210, deficitSource: .estimated
            ))
        }
        #expect(breakdown().maintenanceSource == .profile && breakdown().lines.map(\.step) == [.change])
        profile.customCalories = 1_234
        #expect(breakdown().maintenanceSource == .current && breakdown().lines == [.init(step: .own, amount: -1_166)])
        #expect(breakdown().loggedWorkouts == 210)
    }

    @Test func everyTextIsTranslated() throws {
        let strings = try LocalizationCatalogTests.sourceStrings("calorietracker/CalorieBreakdown.xcstrings")
        #expect(strings.count == 36)
        for language in LocalizationCatalogTests.appLanguages {
            let path = try #require(Bundle.main.path(forResource: language, ofType: "lproj"), "\(language)")
            let bundle = try #require(Bundle(path: path))
            for key in strings.keys {
                let text = bundle.localizedString(forKey: key, value: "missing", table: CalorieBreakdownSheet.table)
                #expect(text != "missing" && text != key, "\(language): \(key)")
            }
        }
    }
}
