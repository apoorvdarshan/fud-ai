import Foundation
import Testing
@testable import calorietracker

struct UnitPreferenceMigrationTests {
    private func units(_ stored: [String: Any], _ system: Locale.MeasurementSystem) throws -> [String?] {
        let name = "UnitPreferenceMigrationTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: name))
        defer { defaults.removePersistentDomain(forName: name) }
        for (key, value) in stored { defaults.set(value, forKey: key) }
        UnitPreferenceMigration.runIfNeeded(defaults: defaults, measurementSystem: system)
        return [defaults.string(forKey: HeightUnit.storageKey), defaults.string(forKey: WeightUnit.storageKey)]
    }

    @Test func newUsersStartWithTheirRegionsUnits() throws {
        #expect(try units([:], .us) == ["ftin", "lbs"])
        #expect(try units([:], .metric) == ["cm", "kg"])
        #expect(try units([:], .uk) == ["cm", "kg"])
    }

    @Test func peopleWhoAlreadyUseTheAppKeepTheirUnits() throws {
        #expect(try units(["hasCompletedOnboarding": true], .metric) == ["ftin", "lbs"])
        #expect(try units(["useMetric": true, "hasCompletedOnboarding": true], .us) == ["cm", "kg"])
        #expect(try units(["useMetric": false], .metric) == ["ftin", "lbs"])
        #expect(try units(["heightUnit": "cm", "weightUnit": "lbs"], .us) == ["cm", "lbs"])
    }
}
