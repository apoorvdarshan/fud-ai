import Foundation
import Testing
@testable import calorietracker

/// Stands in for Apple Health: other apps' drinks, and what changed since each anchor.
private final class FakeOtherApps: WaterHealthReader {
    private(set) var questions: [(anchor: Data?, start: Date)] = []
    private var log: [(added: WaterEntry?, deleted: UUID?)] = []
    var fails = false
    var beforeAnswer: (() async -> Void)?

    func add(_ entry: WaterEntry) { log.append((entry, nil)) }
    func delete(_ id: UUID) { log.append((nil, id)) }

    func waterChanges(since anchor: Data?, from start: Date) async -> WaterHealthChanges? {
        questions.append((anchor, start))
        await beforeAnswer?()
        guard !fails else { return nil }
        let seen = anchor.flatMap { Int(String(decoding: $0, as: UTF8.self)) } ?? 0
        let new = log.dropFirst(seen)
        let deleted = Set(new.compactMap(\.deleted))
        return WaterHealthChanges(
            added: new.compactMap(\.added).filter { $0.date >= start && !deleted.contains($0.id) },
            deleted: deleted, anchor: Data(String(log.count).utf8)
        )
    }
}

@MainActor
struct WaterHealthImportTests {
    private let noon = Calendar.current.date(bySettingHour: 12, minute: 0, second: 0, of: Date(timeIntervalSince1970: 1_796_000_000))!
    private let health = FakeOtherApps()
    private let defaults: UserDefaults
    private let store: WaterStore
    private let importer: WaterHealthImport

    init() {
        let suite = "WaterHealthImportTests.\(UUID().uuidString)"
        defaults = UserDefaults(suiteName: suite)!
        defaults.set(true, forKey: "healthKitEnabled")
        defaults.set(true, forKey: WaterSettings.enabledKey)
        store = WaterStore(defaults: defaults)
        importer = WaterHealthImport(defaults: defaults, reader: health, store: store)
        store.onDiaryEdited = { [importer] in importer.diaryChanged(from: $0, to: $1) }
    }

    private func drink(_ hours: Double, _ milliliters: Int, id: UUID = UUID()) -> WaterEntry {
        WaterEntry(id: id, date: noon.addingTimeInterval(hours * 3600), milliliters: milliliters, source: "Waterllama")
    }

    @Test func countsFromTheDayItIsTurnedOnAndOnlyWhileItIsOn() async {
        health.add(drink(-24, 900))
        let morning = drink(-4, 250)
        health.add(morning)
        await importer.sync()
        #expect(store.entries.isEmpty, "off")

        importer.setEnabled(true, now: noon)
        await importer.sync()
        #expect(store.entries == [morning])
        #expect(health.questions.first?.start == Calendar.current.startOfDay(for: noon))

        importer.setEnabled(false)
        health.add(drink(1, 300))
        await importer.sync()
        #expect(store.entries == [morning], "kept, and nothing new")
    }

    @Test func eachDrinkCountsOnceAndFollowsTheOtherApp() async {
        store.add(milliliters: 500, on: noon)
        importer.setEnabled(true, now: noon)
        let first = drink(0, 250)
        health.add(first)
        await importer.sync()
        await importer.sync()
        importer.startOver()
        await importer.sync()
        #expect(store.total(on: noon) == 750)

        // An edit in the other app is a deletion and a new sample.
        health.delete(first.id)
        health.add(drink(0, 400))
        await importer.sync()
        #expect(store.total(on: noon) == 900)
        health.delete(store.entries.first { $0.source != nil }!.id)
        await importer.sync()
        #expect(store.entries.map(\.milliliters) == [500], "Fud AI's own log stays")
    }

    @Test func aDrinkRemovedHereStaysRemoved() async {
        importer.setEnabled(true, now: noon)
        let removed = drink(0, 250), kept = drink(1, 300)
        health.add(removed)
        health.add(kept)
        await importer.sync()
        store.delete(id: removed.id)
        await importer.sync()
        importer.setEnabled(false)
        importer.setEnabled(true, now: noon)
        await importer.sync()
        #expect(store.entries == [kept])

        health.delete(removed.id)
        await importer.sync()
        #expect(defaults.stringArray(forKey: WaterHealthImport.removedKey) == [], "gone from Health, nothing to remember")
    }

    @Test func aFailedOrOutdatedAnswerChangesNothing() async {
        importer.setEnabled(true, now: noon)
        let first = drink(0, 250)
        health.add(first)
        health.fails = true
        await importer.sync()
        #expect(store.entries.isEmpty)
        health.fails = false
        await importer.sync()
        #expect(store.entries == [first], "asked again from the same place")

        health.add(drink(1, 300))
        health.beforeAnswer = { [importer] in importer.setEnabled(false) }
        await importer.sync()
        #expect(store.entries == [first], "turned off while Health was read")
        #expect(defaults.data(forKey: WaterHealthImport.anchorKey) == nil)
    }

    @Test func aRestoredDiaryGetsTheMissingDrinksBack() async {
        importer.setEnabled(true, now: noon)
        let old = drink(0, 250), new = drink(1, 300)
        health.add(old)
        health.add(new)
        await importer.sync()
        defaults.set(try! JSONEncoder().encode([old]), forKey: WaterSettings.entriesKey)
        store.reloadFromDefaults()
        importer.startOver()
        await importer.sync()
        #expect(store.entries == [old, new])
    }

    @Test func otherAppsWaterIsNeverWrittenBack() {
        final class Writer: WaterHealthWriter {
            var canWriteWater: Bool { true }
            func replaceWaterSample(for entry: WaterEntry) async -> Bool { false }
            func deleteWaterSample(entryID: UUID) async -> Bool { false }
        }
        let own = WaterEntry(date: noon, milliliters: 500), other = drink(0, 250)
        let sync = WaterHealthSync(defaults: defaults, writer: Writer(), entries: { [] })
        sync.setEnabled(true)
        sync.diaryChanged(from: [], to: [own, other])
        #expect(sync.pendingIDs == [own.id])
        sync.diaryChanged(from: [other], to: [])
        #expect(sync.pendingDeleteIDs.isEmpty)
    }

    @Test func theSourceSurvivesStorageAndOldDiariesStillOpen() throws {
        let other = drink(0, 250)
        #expect(try JSONDecoder().decode(WaterEntry.self, from: JSONEncoder().encode(other)) == other)
        let old = #"{"id":"\#(other.id.uuidString)","date":0,"milliliters":250}"#
        #expect(try JSONDecoder().decode(WaterEntry.self, from: Data(old.utf8)).source == nil)
    }
}
