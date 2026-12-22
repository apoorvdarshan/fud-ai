import Foundation
import Testing
@testable import calorietracker

/// The logging streak in the streak reminder.
struct CurrentStreakTests {
    @Test func countsBackFromTodayUntilADayWithoutFood() throws {
        let calendar = try calendar("Asia/Kolkata")
        let now = try date(2026, 5, 20, 12, 0, calendar)
        let times = try [
            date(2026, 5, 21, 9, 0, calendar), // planned for tomorrow
            date(2026, 5, 18, 0, 0, calendar), date(2026, 5, 20, 23, 59, calendar),
            date(2026, 5, 20, 8, 0, calendar), date(2026, 5, 19, 13, 0, calendar),
            date(2026, 5, 16, 13, 0, calendar), // the 17th is missing
        ]
        #expect(streak(times, now, calendar) == 3)
        #expect(streak([], now, calendar) == 0)
        #expect(streak(try [date(2026, 5, 19, 13, 0, calendar), date(2026, 5, 21, 9, 0, calendar)], now, calendar) == 0)
    }

    /// New York loses an hour on 8 March 2026 and gains one on 1 November. In Santiago
    /// 6 September starts at 01:00: that day has no midnight.
    @Test(arguments: [("America/New_York", 3, 8), ("America/New_York", 11, 1), ("America/Santiago", 9, 6)])
    func clockChangesKeepTheStreak(zone: String, month: Int, day: Int) throws {
        let calendar = try calendar(zone)
        let change = try date(2026, month, day, 12, 0, calendar)
        #expect(calendar.dateInterval(of: .day, for: change)?.duration != 86_400)
        let days = try (-3...2).map { offset -> DateInterval in
            let date = try #require(calendar.date(byAdding: .day, value: offset, to: change))
            return try #require(calendar.dateInterval(of: .day, for: date))
        }
        let now = try #require(days.last).start.addingTimeInterval(36_000)
        #expect(streak(days.map(\.start), now, calendar) == 6)
        #expect(streak(days.map { $0.end.addingTimeInterval(-1) }, now, calendar) == 6)
        var gap = days.map(\.start)
        gap.remove(at: 3) // the day of the change
        #expect(streak(gap, now, calendar) == 2)
    }

    private func streak(_ times: [Date], _ now: Date, _ calendar: Calendar) -> Int {
        NotificationManager.currentStreak(loggedAt: times, now: now, calendar: calendar)
    }

    private func calendar(_ zone: String) throws -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try #require(TimeZone(identifier: zone))
        return calendar
    }

    private func date(_ year: Int, _ month: Int, _ day: Int, _ hour: Int, _ minute: Int, _ calendar: Calendar) throws -> Date {
        try #require(calendar.date(from: DateComponents(year: year, month: month, day: day, hour: hour, minute: minute)))
    }
}
