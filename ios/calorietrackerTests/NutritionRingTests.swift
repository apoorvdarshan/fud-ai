import Foundation
import Testing
@testable import calorietracker

@MainActor
struct NutritionRingTests {
    @Test func onlyAnEnabledActiveFastIsPublished() throws {
        let suite = "NutritionRingTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FastingStore(defaults: defaults)
        let session = try #require(store.start(goalMinutes: 960))
        #expect(WidgetSnapshotWriter.activeFastingWindow(defaults: defaults) == nil)

        defaults.set(true, forKey: FastingSettings.enabledKey)
        #expect(WidgetSnapshotWriter.activeFastingWindow(defaults: defaults) ==
                DateInterval(start: session.startedAt, end: session.goalDate))
        store.endActive()
        #expect(WidgetSnapshotWriter.activeFastingWindow(defaults: defaults) == nil)
    }

    @Test func dailyRingsResetWhileAnOvernightFastContinues() throws {
        let midnight = Calendar.current.startOfDay(for: .now)
        var snapshot = WidgetSnapshot.placeholder
        snapshot.fastingWindow = DateInterval(start: midnight.addingTimeInterval(-8 * 3600), duration: 16 * 3600)
        let payload = try #require(snapshot.payloadData)
        let decoded = try #require(WidgetSnapshot.decodePayload(payload))
        let before = NutritionRingProgress(snapshot: decoded, at: midnight.addingTimeInterval(-3600), preset: .fasting)
        #expect(before.calories == 1247.0 / 2000)
        #expect(before.water == 1250.0 / 2000)
        #expect(before.inner == .fasting(7.0 / 16))

        let nextDay = decoded.emptyForToday(midnight)
        let after = NutritionRingProgress(snapshot: nextDay, at: midnight, preset: .fasting)
        #expect(after.calories == 0)
        #expect(after.water == 0)
        #expect(after.inner == .fasting(0.5))
        #expect(NutritionRingProgress(snapshot: nextDay, at: midnight, preset: .daily).inner == nil)
    }

    @Test func nutritionKeepsProteinDuringAFastAndResetsWithTheDiary() {
        let now = Date()
        var snapshot = WidgetSnapshot.placeholder
        let initial = NutritionRingProgress(snapshot: snapshot, at: now, preset: .nutrition)
        #expect(initial.inner == .protein(84.0 / 150))

        snapshot.fastingWindow = DateInterval(start: now.addingTimeInterval(-3600), duration: 4 * 3600)
        let nutrition = NutritionRingProgress(snapshot: snapshot, at: now, preset: .nutrition)
        let daily = NutritionRingProgress(snapshot: snapshot, at: now, preset: .daily)
        let fasting = NutritionRingProgress(snapshot: snapshot, at: now, preset: .fasting)
        #expect(nutrition.inner == initial.inner)
        #expect(daily.inner == nil)
        #expect(fasting.inner == .fasting(0.25))
        #expect(nutrition.calories == daily.calories && nutrition.water == daily.water)
        #expect(nutrition.calories == fasting.calories && nutrition.water == fasting.water)

        let reset = NutritionRingProgress(snapshot: snapshot.emptyForToday(now), at: now, preset: .nutrition)
        #expect(reset.inner == .protein(0))
    }

    @Test func proteinProgressHandlesMissingGoalsAndOutOfRangeAmounts() {
        func inner(protein: Double, goal: Int) -> NutritionRingProgress.InnerRing? {
            let snapshot = WidgetSnapshot(
                date: .now, dayStart: .now, calories: 0, calorieGoal: 2000,
                protein: protein, proteinGoal: goal, carbs: 0, carbsGoal: 220,
                fat: 0, fatGoal: 70, homeNutrients: nil, themeStartHex: nil, themeEndHex: nil
            )
            return NutritionRingProgress(snapshot: snapshot, at: .now, preset: .nutrition).inner
        }
        #expect(inner(protein: 80, goal: 0) == .protein(0))
        #expect(inner(protein: -1, goal: 150) == .protein(0))
        #expect(inner(protein: 180, goal: 150) == .protein(1))
    }

    @Test func ringsHandleOlderSnapshotsAndClampProgress() throws {
        let payload = try #require(WidgetSnapshot.placeholder.payloadData)
        var snapshot = try #require(WidgetSnapshot.decodePayload(payload))
        #expect(NutritionRingProgress(snapshot: snapshot, at: .now, preset: .fasting).inner == nil)
        snapshot.waterTrackingEnabled = false
        #expect(NutritionRingProgress(snapshot: snapshot, at: .now, preset: .fasting).water == nil)

        snapshot.waterTrackingEnabled = true
        snapshot.waterCurrentMl = 3_000
        snapshot.fastingWindow = DateInterval(start: .now, duration: 3600)
        let complete = NutritionRingProgress(snapshot: snapshot, at: .now.addingTimeInterval(7200), preset: .fasting)
        #expect(complete.water == 1)
        #expect(complete.inner == .fasting(1))
    }
}
