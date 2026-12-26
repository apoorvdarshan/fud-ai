import Foundation
import Testing
@testable import calorietracker

@MainActor
struct HomeDeficitTests {
    private func deficit(
        _ source: HomeDeficitSource, eaten: Int = 1_800, maintenance: Int = 2_200,
        energy: HealthDailyEnergy? = .init(activeCalories: 500, totalCalories: 2_500)
    ) -> HomeDeficit {
        HomeDeficit(source: source, eaten: eaten, maintenance: maintenance, energy: energy, bmr: 1_600)
    }

    @Test func estimatedComparesWithMaintenance() {
        let day = deficit(.estimated)
        #expect(day.maintenance == 2_200)
        #expect(day.burned == nil)
        #expect(day.balance?.direction == .deficit && day.balance?.differenceCalories == 400)
        #expect(deficit(.estimated, eaten: 0).balance == nil)
        #expect(deficit(.estimated, maintenance: 0).balance == nil, "a planned day")
    }

    @Test func burnedComparesWithWhatHealthCounted() {
        let day = deficit(.burned)
        #expect(day.maintenance == 0)
        #expect(day.burned == 2_500)
        #expect(day.balance?.direction == .deficit && day.balance?.differenceCalories == 700)
        #expect(deficit(.burned, eaten: 2_600).balance?.direction == .surplus)
        #expect(deficit(.burned, eaten: 0).balance == nil)
        // Only active calories: what the body burns at rest is added.
        #expect(deficit(.burned, energy: .init(activeCalories: 300, totalCalories: nil)).burned == 1_900)
        // Nothing from Health is no reason to fall back to the estimate they turned away from.
        for energy in [nil, HealthDailyEnergy(activeCalories: 0, totalCalories: nil)] {
            let empty = deficit(.burned, energy: energy)
            #expect(empty.maintenance == 0 && empty.burned == nil && empty.balance == nil)
        }
    }

    @Test func hiddenShowsNeither() {
        let day = deficit(.hidden)
        #expect(day.maintenance == 0 && day.burned == nil && day.balance == nil)
    }

    @Test func storedValuesMatchAndroidAndAnUnknownOneMeansEstimated() {
        #expect(HomeDeficitSource.storageKey == "homeDeficitSource")
        #expect(HomeDeficitSource.allCases.map(\.rawValue) == ["estimated", "burned", "hidden"])
        #expect(HomeDeficitSource(rawValue: "") == nil)
    }

    @Test func everyTextIsTranslated() throws {
        let strings = try LocalizationCatalogTests.sourceStrings("calorietracker/HomeDeficit.xcstrings")
        #expect(strings.count == 12)
        for language in LocalizationCatalogTests.appLanguages where language != "en" {
            let path = try #require(Bundle.main.path(forResource: language, ofType: "lproj"), "\(language)")
            let bundle = try #require(Bundle(path: path))
            for key in strings.keys {
                #expect(bundle.localizedString(forKey: key, value: "missing", table: HomeDeficitText.table) != "missing", "\(language): \(key)")
            }
        }
    }
}
