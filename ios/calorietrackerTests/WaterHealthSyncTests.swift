import Foundation
import Testing
@testable import calorietracker

/// Stands in for Apple Health: Fud AI's samples, by water log. That other apps' water is
/// left alone is down to the source predicate in HealthKitManager.deleteWaterSample.
private final class FakeWaterHealth: WaterHealthWriter {
    var canWriteWater = true
    var samples: [UUID: [WaterEntry]] = [:]
    var failingIDs: Set<UUID> = []

    func replaceWaterSample(for entry: WaterEntry) async -> Bool {
        guard !failingIDs.contains(entry.id) else { return false }
        samples[entry.id] = [entry]
        return true
    }

    func deleteWaterSample(entryID: UUID) async -> Bool {
        guard !failingIDs.contains(entryID) else { return false }
        samples[entryID] = nil
        return true
    }

    var written: [WaterEntry] { samples.values.flatMap { $0 }.sorted { $0.date < $1.date } }
}

@MainActor
struct WaterHealthSyncTests {
    private let start = Date(timeIntervalSince1970: 1_796_000_000)
    private func glass(_ minutes: Double, _ milliliters: Int, id: UUID = UUID()) -> WaterEntry {
        WaterEntry(id: id, date: start.addingTimeInterval(minutes * 60), milliliters: milliliters)
    }

    /// A sync with Apple Health and water tracking on, over a diary the test edits, and the
    /// switch as given.
    private func makeSync(enabled: Bool, health: FakeWaterHealth, diary: @escaping () -> [WaterEntry]) -> (WaterHealthSync, UserDefaults) {
        let suite = "WaterHealthSyncTests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.removePersistentDomain(forName: suite)
        defaults.set(true, forKey: "healthKitEnabled")
        defaults.set(true, forKey: WaterSettings.enabledKey)
        let sync = WaterHealthSync(defaults: defaults, writer: health, entries: diary)
        sync.setEnabled(enabled)
        return (sync, defaults)
    }

    // MARK: - Decisions

    @Test func onlyAddedRemovedOrChangedLogsCount() {
        let kept = glass(0, 250)
        let removed = glass(10, 500)
        let changed = glass(20, 300)
        let added = glass(30, 750)
        let after = [kept, WaterEntry(id: changed.id, date: changed.date, milliliters: 400), added]
        #expect(WaterHealthSync.changedIDs(before: [kept, removed, changed], after: after) == [removed.id, changed.id, added.id])
        #expect(WaterHealthSync.changedIDs(before: [kept], after: [kept]).isEmpty)
        #expect(WaterHealthSync.removedIDs(before: [kept, removed], after: [kept, added]) == [removed.id])
    }

    @Test func eachQueuedLogGetsOneOperation() {
        let late = glass(60, 500)
        let early = glass(5, 250)
        let gone = UUID()
        let unqueued = glass(30, 750)
        let restoredAway = UUID()
        let operations = WaterHealthSync.operations(
            writes: [late.id, restoredAway, early.id], deletes: [gone, early.id], entries: [late, unqueued, early]
        )
        #expect(operations == [.write(early), .write(late), .delete(gone)],
                "oldest log first, then the removals; a write whose log is gone is not a removal, and a log that came back is not removed")
        #expect(WaterHealthSync.operations(writes: [], deletes: [], entries: [late]).isEmpty)
        #expect(WaterHealthSync.liveWrites([late.id, restoredAway], entries: [late]) == [late.id])
        #expect(WaterHealthSync.liveDeletes([gone, late.id], entries: [late]) == [gone])
    }

    @Test func aLogThatChangedWhileItWasWrittenStaysQueued() {
        let written = glass(0, 250)
        let changed = WaterEntry(id: written.id, date: written.date, milliliters: 500)
        let other = UUID()
        let pending: Set<UUID> = [written.id, other]
        #expect(WaterHealthSync.pending(pending, afterCompleting: .write(written), entries: [written]) == [other])
        #expect(WaterHealthSync.pending(pending, afterCompleting: .write(written), entries: [changed]) == pending)
        #expect(WaterHealthSync.pending(pending, afterCompleting: .delete(written.id), entries: []) == [other])
        #expect(WaterHealthSync.pending(pending, afterCompleting: .delete(written.id), entries: [changed]) == pending, "it came back")
    }

    // MARK: - Against a stand-in for Apple Health

    @Test func everyLogLandsOnceHoweverOftenItIsSynced() async {
        let health = FakeWaterHealth()
        var diary: [WaterEntry] = []
        let (sync, defaults) = makeSync(enabled: true, health: health, diary: { diary })

        let first = glass(0, 250)
        let second = glass(90, 500)
        for entry in [first, second] {
            let before = diary
            diary.append(entry)
            sync.diaryChanged(from: before, to: diary)
        }
        await sync.drain()
        #expect(health.written == [first, second])
        #expect(sync.pendingIDs.isEmpty)

        // The same logs queued and written again, as a retry would, replace their samples.
        defaults.set([first.id.uuidString, second.id.uuidString], forKey: WaterHealthSync.pendingKey)
        await sync.drain()
        await sync.drain()
        #expect(health.written == [first, second])
        #expect(health.samples.values.allSatisfy { $0.count == 1 })
    }

    @Test func anImportedChangeReplacesTheSampleAndADeleteRemovesOnlyThatLog() async {
        let health = FakeWaterHealth()
        let kept = glass(0, 250)
        let edited = glass(30, 500)
        var diary = [kept, edited]
        let (sync, _) = makeSync(enabled: true, health: health, diary: { diary })
        sync.diaryChanged(from: [], to: diary)
        await sync.drain()

        let changed = WaterEntry(id: edited.id, date: edited.date.addingTimeInterval(600), milliliters: 750)
        var before = diary
        diary = [kept, changed]
        sync.diaryChanged(from: before, to: diary)
        await sync.drain()
        #expect(health.written == [kept, changed], "the new amount and time, still one sample")

        before = diary
        diary = [changed]
        sync.diaryChanged(from: before, to: diary)
        await sync.drain()
        #expect(health.written == [changed])
    }

    @Test func aLogDeletedAfterTheSwitchWasTurnedOffStillTakesItsSampleAlong() async {
        let health = FakeWaterHealth()
        let shared = glass(0, 250)
        var diary = [shared]
        let (sync, _) = makeSync(enabled: true, health: health, diary: { diary })
        sync.diaryChanged(from: [], to: diary)
        await sync.drain()
        sync.setEnabled(false)

        diary = []
        sync.diaryChanged(from: [shared], to: diary)
        await sync.drain()
        #expect(health.written.isEmpty)
        #expect(sync.pendingIDs.isEmpty && sync.pendingDeleteIDs.isEmpty)
    }

    @Test func aRemovalThatFailsWhileTheSwitchIsOffIsRetried() async {
        let health = FakeWaterHealth()
        let shared = glass(0, 250)
        var diary = [shared]
        let (sync, _) = makeSync(enabled: true, health: health, diary: { diary })
        sync.diaryChanged(from: [], to: diary)
        await sync.drain()
        sync.setEnabled(false)

        health.failingIDs = [shared.id]
        diary = []
        sync.diaryChanged(from: [shared], to: diary)
        await sync.drain()
        #expect(health.written == [shared], "Health was unavailable")
        #expect(sync.pendingDeleteIDs == [shared.id], "kept for the next time")

        health.failingIDs = []
        await sync.drain()
        #expect(health.written.isEmpty)
        #expect(sync.pendingDeleteIDs.isEmpty)
    }

    @Test func aRestoreThatDropsAQueuedLogLeavesHealthAsItIs() async {
        let health = FakeWaterHealth()
        let shared = glass(0, 250)
        var diary = [shared]
        let (sync, _) = makeSync(enabled: true, health: health, diary: { diary })
        sync.diaryChanged(from: [], to: diary)
        await sync.drain()

        // An import changes the log, Health fails, so the write stays queued...
        let changed = WaterEntry(id: shared.id, date: shared.date, milliliters: 500)
        health.failingIDs = [shared.id]
        diary = [changed]
        sync.diaryChanged(from: [shared], to: diary)
        await sync.drain()
        #expect(sync.pendingIDs == [shared.id])

        // ...then an iCloud restore replaces the diary without that log. It is not a deletion.
        health.failingIDs = []
        diary = []
        await sync.drain()
        #expect(health.written == [shared], "the sample already in Health stays")
        #expect(sync.pendingIDs.isEmpty && sync.pendingDeleteIDs.isEmpty)
    }

    @Test func logsFromBeforeTheSwitchWasOnAreNotWritten() async {
        let health = FakeWaterHealth()
        let earlier = glass(0, 250)
        var diary = [earlier]
        let (sync, _) = makeSync(enabled: false, health: health, diary: { diary })
        sync.diaryChanged(from: [], to: diary)
        sync.setEnabled(true)
        await sync.drain()
        #expect(health.written.isEmpty)

        let later = glass(60, 500)
        let before = diary
        diary.append(later)
        sync.diaryChanged(from: before, to: diary)
        await sync.drain()
        #expect(health.written == [later])
    }

    @Test func nothingIsWrittenWhileTheSwitchOrWhatItSitsUnderIsOff() async {
        let health = FakeWaterHealth()
        var diary: [WaterEntry] = []
        let (sync, defaults) = makeSync(enabled: true, health: health, diary: { diary })
        for key in ["healthKitEnabled", WaterSettings.enabledKey] {
            defaults.set(false, forKey: key)
            let before = diary
            diary.append(glass(Double(diary.count), 250))
            sync.diaryChanged(from: before, to: diary)
            await sync.drain()
            #expect(health.written.isEmpty, "\(key) off")
            #expect(sync.pendingIDs.isEmpty)
            defaults.set(true, forKey: key)
        }

        let queued = glass(10, 500)
        let before = diary
        diary.append(queued)
        health.canWriteWater = false
        sync.diaryChanged(from: before, to: diary)
        await sync.drain()
        #expect(sync.pendingIDs == [queued.id], "kept for when Health allows it")
        sync.setEnabled(false)
        #expect(sync.pendingIDs.isEmpty, "turning the switch off drops the queue")
        health.canWriteWater = true
        await sync.drain()
        #expect(health.written.isEmpty)
    }

    @Test func aFailedWriteStaysQueuedAndTwoInARowStopThePass() async {
        let health = FakeWaterHealth()
        let first = glass(0, 250)
        let second = glass(10, 500)
        let third = glass(20, 750)
        var diary = [first, second, third]
        let (sync, _) = makeSync(enabled: true, health: health, diary: { diary })

        health.failingIDs = [first.id]
        sync.diaryChanged(from: [], to: diary)
        await sync.drain()
        #expect(health.written == [second, third], "one failure leaves the rest to go ahead")
        #expect(sync.pendingIDs == [first.id])

        // first and second fail; third, queued behind them, waits for the next pass.
        health.failingIDs = [first.id, second.id]
        let before = diary
        let changedThird = WaterEntry(id: third.id, date: third.date, milliliters: 900)
        diary = [first, WaterEntry(id: second.id, date: second.date, milliliters: 600), changedThird]
        sync.diaryChanged(from: before, to: diary)
        await sync.drain()
        #expect(health.samples[third.id] == [third], "a pass stops after two failures in a row")
        #expect(sync.pendingIDs == [first.id, second.id, third.id])

        health.failingIDs = []
        await sync.drain()
        #expect(health.written == [first, diary[1], changedThird])
        #expect(sync.pendingIDs.isEmpty)
    }
}
