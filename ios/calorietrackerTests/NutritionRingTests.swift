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
        let before = NutritionRingProgress(snapshot: decoded, at: midnight.addingTimeInterval(-3600), showFasting: true)
        #expect(before.calories == 1247.0 / 2000)
        #expect(before.water == 1250.0 / 2000)
        #expect(before.fasting == 7.0 / 16)

        let nextDay = decoded.emptyForToday(midnight)
        let after = NutritionRingProgress(snapshot: nextDay, at: midnight, showFasting: true)
        #expect(after.calories == 0)
        #expect(after.water == 0)
        #expect(after.fasting == 0.5)
        #expect(NutritionRingProgress(snapshot: nextDay, at: midnight, showFasting: false).fasting == nil)
    }

    @Test func ringsHandleOlderSnapshotsAndClampProgress() throws {
        let payload = try #require(WidgetSnapshot.placeholder.payloadData)
        var snapshot = try #require(WidgetSnapshot.decodePayload(payload))
        #expect(NutritionRingProgress(snapshot: snapshot, at: .now, showFasting: true).fasting == nil)
        snapshot.waterTrackingEnabled = false
        #expect(NutritionRingProgress(snapshot: snapshot, at: .now, showFasting: true).water == nil)

        snapshot.waterTrackingEnabled = true
        snapshot.waterCurrentMl = 3_000
        snapshot.fastingWindow = DateInterval(start: .now, duration: 3600)
        let complete = NutritionRingProgress(snapshot: snapshot, at: .now.addingTimeInterval(7200), showFasting: true)
        #expect(complete.water == 1)
        #expect(complete.fasting == 1)
    }
}
