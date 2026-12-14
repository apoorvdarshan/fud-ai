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

    @Test func theWidgetsCountOnlyTheTapsOfTheDayTheyShow() throws {
        defer { try? FileManager.default.removeItem(at: directory) }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try #require(TimeZone(identifier: "Asia/Kolkata"))
        let today = try #require(calendar.date(from: DateComponents(year: 2026, month: 12, day: 14, hour: 9)))
        let lateToday = try #require(calendar.date(from: DateComponents(year: 2026, month: 12, day: 14, hour: 23, minute: 59)))
        let yesterday = try #require(calendar.date(from: DateComponents(year: 2026, month: 12, day: 13, hour: 23, minute: 59)))

        #expect(WidgetWaterQuickAdd.pendingMilliliters(on: today, calendar: calendar, directory: directory) == 0)

        try WidgetWaterQuickAdd.enqueue(date: yesterday, directory: directory)
        try WidgetWaterQuickAdd.enqueue(date: today, directory: directory)
        try WidgetWaterQuickAdd.enqueue(date: lateToday, directory: directory)

        #expect(WidgetWaterQuickAdd.pendingMilliliters(on: today, calendar: calendar, directory: directory) == 500)
        #expect(WidgetWaterQuickAdd.pendingMilliliters(on: yesterday, calendar: calendar, directory: directory) == 250)
    }

    @Test func aTapTheAppHasSavedIsNotCountedTwice() throws {
        defer { try? FileManager.default.removeItem(at: directory) }
        let suiteName = "WidgetWaterQuickAddTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let now = Date()
        let first = try WidgetWaterQuickAdd.enqueue(date: now, directory: directory)
        try WidgetWaterQuickAdd.enqueue(date: now, directory: directory)
        let store = WaterStore(defaults: defaults)

        // The widgets show the app's saved total plus the queue. The app saves a tap just
        // before it deletes the tap's file, and a snapshot published in between already has
        // the tap in its total. The IDs it lists keep the widgets from adding it again.
        store.add(id: first.id, milliliters: first.milliliters, on: first.date)
        let saved = Set(store.entries(on: now).map(\.id))
        let queued = WidgetWaterQuickAdd.pendingMilliliters(on: now, excluding: saved, directory: directory)
        #expect(store.total(on: now) + queued == 500)

        WidgetWaterQuickAdd.drain(directory: directory) { request in
            store.add(id: request.id, milliliters: request.milliliters, on: request.date) != nil
        }
        #expect(store.total(on: now) == 500)
        #expect(WidgetWaterQuickAdd.pendingMilliliters(on: now, directory: directory) == 0)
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
