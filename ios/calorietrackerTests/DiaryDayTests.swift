import Foundation
import Testing
@testable import calorietracker

/// Day Starts At (#860): shared/day-start/examples.json, and what the app does with it.
@MainActor
@Suite(.serialized)
struct DiaryDayTests {
    @Test func daysMatchSharedExamples() throws {
        let days = try SharedExample.load("day-start").days.list
        try #require(!days.isEmpty)
        for day in days {
            let name = Comment(rawValue: day.name.string!)
            let calendar = Calendar.shared(zone: day.time_zone.string!)
            let now = try moment(day.now.string!), start = DiaryDay.checked(day.start_minutes.int!)
            let today = DiaryDay.today(now: now, startMinutes: start, calendar: calendar)
            let logged = DiaryDay.moment(now: now, startMinutes: start, calendar: calendar)
            #expect(calendar.sharedDay(today) == day.today.string, name)
            #expect(localTime(logged, calendar) == day.logged.string, name)
            #expect(try DiaryDay.nextStart(after: now, startMinutes: start, calendar: calendar) == moment(day.next_start.string!), name)
            // The meal goes by the time it really was.
            let clock = DiaryDay.clock(for: logged, now: now, startMinutes: start, calendar: calendar)
            #expect(abs(clock.timeIntervalSince(now)) < 0.5, name)
        }
    }

    @Test func aNightKeepsItsOrderAndGivesTheTimeBackOnAnotherDay() throws {
        let calendar = Calendar.shared(zone: "Europe/Berlin")
        let night = calendar.sharedDate("2026-12-23T00:00"), now = calendar.sharedDate("2026-12-23T06:29")
        let logged = stride(from: 0, to: 6.5 * 3_600, by: 5).map {
            DiaryDay.moment(now: night.addingTimeInterval($0), startMinutes: 390, calendar: calendar)
        }
        #expect(zip(logged, logged.dropFirst()).allSatisfy { $0 < $1 })
        #expect(logged.allSatisfy { calendar.sharedDay($0) == "2026-12-22" })

        let two = DiaryDay.moment(now: calendar.sharedDate("2026-12-23T02:00"), startMinutes: 390, calendar: calendar)
        let moved = DiaryDay.picked(two.addingTimeInterval(86_400), from: two, now: now, startMinutes: 390, calendar: calendar)
        #expect(abs(moved.timeIntervalSince(calendar.sharedDate("2026-12-23T02:00"))) < 2)
        // A time picked on the same day, and any other date, stay as picked.
        let picked = calendar.sharedDate("2026-12-22T21:00")
        #expect(DiaryDay.picked(picked, from: two, now: now, startMinutes: 390, calendar: calendar) == picked)
        #expect(DiaryDay.picked(now, from: picked, now: now, startMinutes: 390, calendar: calendar) == now)
    }

    @Test func foodAndWaterFromTheAssistantStayOnTheDayBefore() async throws {
        try await atNight { night, yesterday in
            let harness = VoiceAssistantHarness(confirmSaves: false, clock: { night })
            harness.host.homeDiaryDate = DiaryDay.moment(now: night)
            func log(_ more: [String: Any]) async throws -> FoodEntry {
                let item: [String: Any] = ["name": "Toast", "calories": 90]
                let result = await harness.executor.execute(name: "log_food", arguments: more.merging(["item": item]) { $1 })
                let id = try #require((result["entry_ids"] as? [String])?.first, "\(result)")
                return try #require(harness.food.entries.first { $0.id.uuidString == id })
            }
            let calendar = Calendar.current
            for arguments in [[:], ["date": "today"], ["time": "00:05"]] {
                let entry = try await log(arguments)
                #expect(calendar.isDate(entry.timestamp, inSameDayAs: yesterday), "\(arguments)")
                #expect(calendar.component(.hour, from: entry.timestamp) == 23)
                #expect(entry.mealType == MealScheduleSettings.mealType(for: night))
            }
            // A day given in so many words is kept, and so is an evening before midnight.
            let explicit = try await log(["date": VoiceAssistantParsing.isoDay(night)])
            #expect(explicit.timestamp == calendar.date(bySetting: .nanosecond, value: 0, of: night))
            #expect(!MealPlanning.isPlanned(explicit.timestamp, now: night))
            let evening = try await log(["time": "21:30"])
            #expect(evening.timestamp == calendar.date(bySettingHour: 21, minute: 30, second: 0, of: yesterday))

            _ = await harness.executor.execute(name: "log_water", arguments: ["amount": 300, "unit": "ml"])
            #expect(harness.water.total(on: yesterday) == 300)
            // Weight keeps the calendar's day.
            _ = await harness.executor.execute(name: "log_weight", arguments: ["value": 80, "unit": "kg"])
            #expect(harness.weight.entries.first.map { calendar.isDate($0.date, inSameDayAs: night) } == true)
        }
    }

    @Test func theCalendarDayIsPlannedUntilItStarts() throws {
        try atNight { night, yesterday in
            let start = DiaryDay.nextStart(after: night)
            #expect(MealPlanning.isPlannedDay(night, now: night) && !MealPlanning.isPlannedDay(yesterday, now: night))
            #expect(MealPlanning.isPlanned(night.addingTimeInterval(3_600), now: night))
            #expect(!MealPlanning.isPlanned(night, now: night))
            #expect(!MealPlanning.isPlannedDay(night, now: start) && !MealPlanning.isPlanned(night.addingTimeInterval(3_600), now: start))
            #expect(MealPlanning.copyDate(of: yesterday, to: yesterday, now: night) == DiaryDay.moment(now: night))
        }
    }

    @Test func homeMovesOnWhenTheDayStarts() throws {
        try atNight { night, yesterday in
            let calendar = Calendar.current
            var now = yesterday
            let navigator = VoiceAssistantNavigator(clock: { now }, calendar: calendar)
            now = night
            navigator.refreshDiaryDates()
            #expect(calendar.isDate(navigator.homeDiaryDate, inSameDayAs: yesterday))
            #expect(calendar.isDate(navigator.workoutDiaryDate, inSameDayAs: night))
            now = DiaryDay.nextStart(after: night)
            navigator.refreshDiaryDates()
            #expect(calendar.isDate(navigator.homeDiaryDate, inSameDayAs: night))
        }
    }

    @Test func waterTappedOnTheWidgetAtNightCountsForTheDayBefore() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: directory) }
        let calendar = Calendar.shared(zone: "Europe/Berlin")
        try WidgetWaterQuickAdd.enqueue(date: calendar.sharedDate("2026-12-23T02:00"), directory: directory)
        func pending(_ day: String, start: Int) -> Int {
            WidgetWaterQuickAdd.pendingMilliliters(
                on: calendar.sharedDate(day), dayStartMinutes: start, calendar: calendar, directory: directory
            )
        }
        #expect(pending("2026-12-22", start: 390) == 250 && pending("2026-12-23", start: 390) == 0)
        #expect(pending("2026-12-22", start: 0) == 0 && pending("2026-12-23", start: 0) == 250)
    }

    // MARK: - Helpers

    /// Runs `body` at ten past midnight with the day starting at 00:30, the earliest there is: the
    /// setting is the app's own, and the other tests that run meanwhile must not notice it.
    private func atNight(_ body: (_ night: Date, _ yesterday: Date) throws -> Void) throws {
        let (night, yesterday) = try startAtHalfPast()
        defer { UserDefaults.standard.removeObject(forKey: DiaryDay.startKey) }
        try body(night, yesterday)
    }

    private func atNight(_ body: (_ night: Date, _ yesterday: Date) async throws -> Void) async throws {
        let (night, yesterday) = try startAtHalfPast()
        defer { UserDefaults.standard.removeObject(forKey: DiaryDay.startKey) }
        try await body(night, yesterday)
    }

    private func startAtHalfPast() throws -> (Date, Date) {
        UserDefaults.standard.set(30, forKey: DiaryDay.startKey)
        let calendar = Calendar.current
        let night = try #require(calendar.date(bySettingHour: 0, minute: 10, second: 0, of: .now))
        let noon = try #require(calendar.date(bySettingHour: 12, minute: 0, second: 0, of: .now))
        return (night, try #require(calendar.date(byAdding: .day, value: -1, to: noon)))
    }

    private func moment(_ text: String) throws -> Date { try Date(text, strategy: .iso8601) }

    private func localTime(_ date: Date, _ calendar: Calendar) -> String {
        let parts = calendar.dateComponents([.hour, .minute, .second], from: date)
        return String(format: "%@T%02d:%02d:%02d", calendar.sharedDay(date), parts.hour!, parts.minute!, parts.second!)
    }
}
