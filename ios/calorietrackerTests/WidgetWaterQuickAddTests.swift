import Foundation
import Testing
@testable import calorietracker

@MainActor
struct WidgetWaterQuickAddTests {
    private let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)

    @Test func drainsTwoTapsIntoTheDiaryOnce() throws {
        defer { try? FileManager.default.removeItem(at: directory) }
        let suiteName = "WidgetWaterQuickAddTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let date = Date(timeIntervalSince1970: 1_786_000_000)
        let first = try WidgetWaterQuickAdd.enqueue(date: date, directory: directory)
        let second = try WidgetWaterQuickAdd.enqueue(date: date.addingTimeInterval(60), directory: directory)
        #expect(first.id != second.id)
        #expect(WidgetWaterQuickAdd.pending(directory: directory) == [first, second])

        let store = WaterStore(defaults: defaults)
        WidgetWaterQuickAdd.drain(directory: directory) { request in
            store.add(id: request.id, milliliters: request.milliliters, on: request.date) != nil
        }
        let expected = [
            WaterEntry(id: first.id, date: date, milliliters: 250),
            WaterEntry(id: second.id, date: date.addingTimeInterval(60), milliliters: 250),
        ]
        #expect(store.entries == expected)
        #expect(WidgetWaterQuickAdd.pending(directory: directory).isEmpty)

        WidgetWaterQuickAdd.drain(directory: directory) { _ in
            Issue.record("An already drained tap was delivered again")
            return true
        }
        #expect(WaterStore(defaults: defaults).entries == expected)
    }

    @Test func publishCountsOnlyTodaysUnrecordedTapsWhenTrackingIsEnabled() throws {
        defer { try? FileManager.default.removeItem(at: directory) }
        let suiteName = "WidgetWaterQuickAddTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }
        let previousSnapshot = WidgetSnapshot.read()
        defer {
            if let previousSnapshot {
                WidgetSnapshot.write(previousSnapshot)
            } else {
                WidgetSnapshot.clear()
            }
        }

        let now = Date()
        let yesterday = try #require(Calendar.current.date(byAdding: .day, value: -1, to: now))
        _ = try WidgetWaterQuickAdd.enqueue(date: yesterday, directory: directory)
        let recorded = try WidgetWaterQuickAdd.enqueue(date: now, directory: directory)
        let pending = try WidgetWaterQuickAdd.enqueue(date: now, directory: directory)
        let store = WaterStore(defaults: defaults)
        store.add(milliliters: 100, on: now)
        store.add(id: recorded.id, milliliters: recorded.milliliters, on: now)

        func publish() {
            WidgetSnapshotWriter.publish(foods: [], profile: .default, waterDefaults: defaults) {
                WidgetWaterQuickAdd.pending(directory: directory)
            }
        }
        defaults.set(true, forKey: WaterSettings.enabledKey)
        publish()
        #expect(WidgetSnapshot.read()?.waterCurrentMl == 600)
        #expect(WidgetWaterQuickAdd.pending(directory: directory).contains(pending))

        defaults.set(false, forKey: WaterSettings.enabledKey)
        publish()
        #expect(WidgetSnapshot.read()?.waterCurrentMl == 350)
    }

    @Test func failedAddStaysQueuedForRetry() throws {
        defer { try? FileManager.default.removeItem(at: directory) }
        let request = try WidgetWaterQuickAdd.enqueue(directory: directory)
        WidgetWaterQuickAdd.drain(directory: directory) { _ in false }
        #expect(WidgetWaterQuickAdd.pending(directory: directory) == [request])
    }

    @Test func resetDiscardsPendingTaps() throws {
        defer { try? FileManager.default.removeItem(at: directory) }
        _ = try WidgetWaterQuickAdd.enqueue(directory: directory)
        WidgetWaterQuickAdd.removeAll(directory: directory)
        #expect(WidgetWaterQuickAdd.pending(directory: directory).isEmpty)
    }
}
