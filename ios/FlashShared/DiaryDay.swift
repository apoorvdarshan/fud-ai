import Foundation

/// Which calendar day the food and water diary is on (#860).
///
/// A day can start later than midnight, for people who are still up then. Before that time the
/// diary stays on the day before, and what is logged is saved in the last minute of that day, in
/// the order it was logged. At midnight, the default, every function here gives the calendar's
/// own answer. Only the food and water diary asks here: weight, workouts, fasting, steps and
/// Progress keep calendar days.
///
/// Compiled into the app, the widgets, the Watch app and its widgets. Android has the same rules
/// in `DiaryDay.kt`; `shared/day-start` holds the examples both are tested against.
nonisolated enum DiaryDay {
    /// Minutes after midnight, in the app's settings and backups.
    static let startKey = "dayStartMinutes"
    /// Midnight to noon in half hours.
    static let choices = Array(stride(from: 0, through: 12 * 60, by: 30))

    /// The time of day the diary's day starts.
    static func startMinutes(in defaults: UserDefaults = .standard) -> Int {
        checked(defaults.integer(forKey: startKey))
    }

    /// Anything but one of the `choices` means midnight.
    static func checked(_ minutes: Int) -> Int { choices.contains(minutes) ? minutes : 0 }

    /// The start of the calendar day the diary is on.
    static func today(
        now: Date = .now, startMinutes: Int = DiaryDay.startMinutes(), calendar: Calendar = .current
    ) -> Date {
        calendar.startOfDay(for: moment(now: now, startMinutes: startMinutes, calendar: calendar))
    }

    static func isToday(
        _ date: Date, now: Date = .now, startMinutes: Int = DiaryDay.startMinutes(), calendar: Calendar = .current
    ) -> Bool {
        calendar.isDate(date, inSameDayAs: moment(now: now, startMinutes: startMinutes, calendar: calendar))
    }

    /// When something eaten or drunk now is dated: now, or, before the day starts, a time in the
    /// last minute of the day before. The whole wait is squeezed into that minute, so what is
    /// logged later always comes later.
    static func moment(
        now: Date = .now, startMinutes: Int = DiaryDay.startMinutes(), calendar: Calendar = .current
    ) -> Date {
        guard startMinutes > 0 else { return now }
        let midnight = calendar.startOfDay(for: now)
        let start = start(of: midnight, startMinutes: startMinutes, calendar: calendar)
        guard now < start else { return now }
        let passed = now.timeIntervalSince(midnight) / start.timeIntervalSince(midnight)
        return midnight.addingTimeInterval(min(-60 + 60 * passed, -0.001))
    }

    /// The time on the clock when food dated by `moment` was eaten: an automatic meal goes by it.
    /// Any other date gives itself.
    static func clock(
        for date: Date, now: Date = .now, startMinutes: Int = DiaryDay.startMinutes(), calendar: Calendar = .current
    ) -> Date {
        guard startMinutes > 0 else { return date }
        let midnight = calendar.startOfDay(for: now)
        let start = start(of: midnight, startMinutes: startMinutes, calendar: calendar)
        guard now < start, date < midnight, date >= midnight.addingTimeInterval(-60) else { return date }
        return midnight.addingTimeInterval((date.timeIntervalSince(midnight) / 60 + 1) * start.timeIntervalSince(midnight))
    }

    /// `picked`, chosen in a date picker that stood on `date`. Moving food off the day `moment`
    /// put it on gives it back the time it really was, not one at the end of the picked day.
    static func picked(
        _ picked: Date, from date: Date, now: Date = .now, startMinutes: Int = DiaryDay.startMinutes(),
        calendar: Calendar = .current
    ) -> Date {
        let clock = clock(for: date, now: now, startMinutes: startMinutes, calendar: calendar)
        guard clock != date, !calendar.isDate(picked, inSameDayAs: date) else { return picked }
        let time = calendar.dateComponents([.hour, .minute, .second], from: clock)
        return calendar.date(
            bySettingHour: time.hour ?? 0, minute: time.minute ?? 0, second: time.second ?? 0, of: picked
        ) ?? picked
    }

    /// When the diary next moves to a new day.
    static func nextStart(
        after now: Date = .now, startMinutes: Int = DiaryDay.startMinutes(), calendar: Calendar = .current
    ) -> Date {
        let today = today(now: now, startMinutes: startMinutes, calendar: calendar)
        guard let tomorrow = calendar.dateInterval(of: .day, for: today)?.end else { return now }
        return start(of: tomorrow, startMinutes: startMinutes, calendar: calendar)
    }

    /// When a widget looks again: in half an hour, or when the diary's day changes if that is sooner.
    static func widgetRefresh(after now: Date, startMinutes: Int, calendar: Calendar = .current) -> Date {
        let refresh = calendar.date(byAdding: .minute, value: 30, to: now) ?? now.addingTimeInterval(1800)
        guard startMinutes > 0 else { return refresh }
        return min(refresh, nextStart(after: now, startMinutes: startMinutes, calendar: calendar))
    }

    /// The first moment of the day beginning at `midnight` whose clock shows the start time or
    /// later. The clocks can skip that time or show it twice.
    private static func start(of midnight: Date, startMinutes: Int, calendar: Calendar) -> Date {
        guard startMinutes > 0 else { return midnight }
        return calendar.nextDate(
            after: midnight.addingTimeInterval(-1),
            matching: DateComponents(hour: startMinutes / 60, minute: startMinutes % 60, second: 0),
            matchingPolicy: .nextTime, repeatedTimePolicy: .first
        ) ?? midnight
    }
}

extension Notification.Name {
    /// The diary moved to another day, or the time its day starts was changed.
    nonisolated static let diaryDayChanged = Notification.Name("ai.fud.diaryDayChanged")
}
