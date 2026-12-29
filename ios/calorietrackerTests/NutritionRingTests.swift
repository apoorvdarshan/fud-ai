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
        let emptyStore = FastingStore(defaults: defaults)
        let session = try #require(store.start(goalMinutes: 960))
        #expect(WidgetSnapshotWriter.activeFastingWindow(defaults: defaults) == nil)

        defaults.set(true, forKey: FastingSettings.enabledKey)
        let window = DateInterval(start: session.startedAt, end: session.goalDate)
        #expect(WidgetSnapshotWriter.activeFastingWindow(defaults: defaults) == window)
        #expect(WidgetSnapshotWriter.activeFastingWindow(store: store, defaults: defaults) == window)
        #expect(WidgetSnapshotWriter.activeFastingWindow(store: emptyStore, defaults: defaults) == nil)
        store.endActive()
        #expect(WidgetSnapshotWriter.activeFastingWindow(store: store, defaults: defaults) == nil)
        #expect(WidgetSnapshotWriter.activeFastingWindow(defaults: defaults) == nil)
    }

    @Test(arguments: [0, 240])
    func dailyRingsResetWhileAnOvernightFastContinues(startMinutes: Int) throws {
        var snapshot = WidgetSnapshot.placeholder
        snapshot.dayStartMinutes = startMinutes
        let reset = DiaryDay.nextStart(after: snapshot.dayStart.addingTimeInterval(12 * 3600), startMinutes: startMinutes)
        let now = reset.addingTimeInterval(-10 * 60)
        snapshot.fastingWindow = DateInterval(start: reset.addingTimeInterval(-8 * 3600), duration: 16 * 3600)
        let payload = try #require(snapshot.payloadData)
        let decoded = try #require(WidgetSnapshot.decodePayload(payload))
        for preset in NutritionRingPreset.allCases {
            let timeline = NutritionRingTimeline(snapshot: decoded, from: now, preset: preset)
            #expect(timeline.refresh == reset)
            let dates = preset == .fasting ? [now, now.addingTimeInterval(300), reset] : [now, reset]
            #expect(timeline.entries.map(\.date) == dates)
            let before = try #require(timeline.entries.first)
            #expect(before.calories == 1247.0 / 2000)
            #expect(before.water == 1250.0 / 2000)
            let after = try #require(timeline.entries.last)
            #expect(after.calories == 0)
            #expect(after.water == 0)
            switch preset {
            case .daily: #expect(after.inner == nil)
            case .nutrition: #expect(after.inner == .protein(0))
            case .fasting: #expect(after.inner == .fasting(0.5))
            }
        }
    }

    @Test(arguments: [0, 240])
    func fastingGoalAtDiaryResetHasOneEntryWithFreshTotals(startMinutes: Int) throws {
        var snapshot = WidgetSnapshot.placeholder
        snapshot.dayStartMinutes = startMinutes
        let reset = DiaryDay.nextStart(after: snapshot.dayStart.addingTimeInterval(12 * 3600), startMinutes: startMinutes)
        let now = reset.addingTimeInterval(-10 * 60)
        snapshot.fastingWindow = DateInterval(start: reset.addingTimeInterval(-16 * 3600), end: reset)
        let timeline = NutritionRingTimeline(snapshot: snapshot, from: now, preset: .fasting)
        #expect(timeline.entries.map(\.date) == [now, now.addingTimeInterval(300), reset])
        let goal = try #require(timeline.entries.last)
        #expect(goal.inner == .fasting(1))
        #expect(goal.calories == 0)
        #expect(goal.water == 0)
    }

    @Test func daytimeTimelineStopsAtTheExactGoalAndKeepsTodaysTotals() throws {
        var snapshot = WidgetSnapshot.placeholder
        let now = snapshot.dayStart.addingTimeInterval(12 * 3600)
        let goal = now.addingTimeInterval(7 * 60)
        snapshot.fastingWindow = DateInterval(start: now.addingTimeInterval(-3600), end: goal)
        let timeline = NutritionRingTimeline(snapshot: snapshot, from: now, preset: .fasting)
        #expect(timeline.entries.map(\.date) == [now, now.addingTimeInterval(300), goal])
        let last = try #require(timeline.entries.last)
        #expect(last.inner == .fasting(1))
        #expect(last.calories == snapshot.calorieProgress)
        #expect(last.water == snapshot.waterProgress)
        #expect(NutritionRingTimeline(snapshot: snapshot, from: now, preset: .nutrition).entries.count == 1)
    }

    @Test func nutritionKeepsProteinDuringAFastAndResetsWithTheDiary() {
        let now = Date()
        var snapshot = WidgetSnapshot.placeholder
        let initial = NutritionRingProgress(snapshot: snapshot, at: now, preset: .nutrition)
        #expect(initial.inner == .protein(84.0 / 150))

        snapshot.macroColorHexes = ["protein": 0xFF6600]
        snapshot.fastingWindow = DateInterval(start: now.addingTimeInterval(-3600), duration: 4 * 3600)
        let nutrition = NutritionRingProgress(snapshot: snapshot, at: now, preset: .nutrition)
        let daily = NutritionRingProgress(snapshot: snapshot, at: now, preset: .daily)
        let fasting = NutritionRingProgress(snapshot: snapshot, at: now, preset: .fasting)
        #expect(nutrition.inner == .protein(84.0 / 150, colorHex: 0xFF6600))
        #expect(daily.inner == nil)
        #expect(fasting.inner == .fasting(0.25))
        #expect(nutrition.calories == daily.calories && nutrition.water == daily.water)
        #expect(nutrition.calories == fasting.calories && nutrition.water == fasting.water)

        let reset = NutritionRingProgress(snapshot: snapshot.emptyForToday(now), at: now, preset: .nutrition)
        #expect(reset.inner == .protein(0, colorHex: 0xFF6600))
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
        let start = snapshot.dayStart.addingTimeInterval(12 * 3600)
        snapshot.fastingWindow = DateInterval(start: start, duration: 3600)
        let complete = NutritionRingProgress(snapshot: snapshot, at: start.addingTimeInterval(7200), preset: .fasting)
        #expect(complete.water == 1)
        #expect(complete.inner == .fasting(1))
    }
}
