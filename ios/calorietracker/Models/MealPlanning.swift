import Foundation

/// How far ahead food can be planned, and where eaten food ends and planned food begins (#840).
/// Home's date picker, day swipe and week strip, and every screen that sets a food's date, take
/// their limit from here. "Today" is the diary's: see `DiaryDay`.
nonisolated enum MealPlanning {
    /// Food can be added to any day up to this many days after today.
    static let daysAhead = 14

    /// The last day that can be opened, as its start.
    static func lastDay(now: Date = .now, calendar: Calendar = .current) -> Date {
        let today = DiaryDay.today(now: now, calendar: calendar)
        return calendar.date(byAdding: .day, value: daysAhead, to: today) ?? today
    }

    /// Whether the diary can show `date`'s day: any day in the past, today, or a day within the limit.
    static func canOpen(_ date: Date, now: Date = .now, calendar: Calendar = .current) -> Bool {
        calendar.startOfDay(for: date) <= lastDay(now: now, calendar: calendar)
    }

    /// The first moment of tomorrow. Food from here on is planned; food before it was eaten.
    /// While a day that starts after midnight is still on the day before, that is the next moment:
    /// what is dated earlier this night is not planned.
    static func plannedStart(now: Date = .now, calendar: Calendar = .current) -> Date {
        guard let tomorrow = calendar.dateInterval(of: .day, for: DiaryDay.today(now: now, calendar: calendar))?.end else { return now }
        return max(tomorrow, Date(timeIntervalSinceReferenceDate: now.timeIntervalSinceReferenceDate.nextUp))
    }

    /// Whether food dated `date` is only planned: it lies on a day after today.
    static func isPlanned(_ date: Date, now: Date = .now, calendar: Calendar = .current) -> Bool {
        date >= plannedStart(now: now, calendar: calendar)
    }

    /// Whether `date`'s day comes after today, whatever its time.
    static func isPlannedDay(_ date: Date, now: Date = .now, calendar: Calendar = .current) -> Bool {
        calendar.startOfDay(for: date) > DiaryDay.today(now: now, calendar: calendar)
    }

    /// What a date picker offers. A food that already lies further ahead (an import) keeps its
    /// day: a picker would otherwise show another date than the one that is saved.
    static func selectableDates(
        including date: Date? = nil,
        now: Date = .now,
        calendar: Calendar = .current
    ) -> PartialRangeThrough<Date> {
        let last = lastDay(now: now, calendar: calendar)
        let end = calendar.dateInterval(of: .day, for: last)?.end.addingTimeInterval(-1) ?? last
        return ...max(end, date ?? end)
    }

    /// How many weeks a strip of whole weeks needs after the current one to reach the last day.
    static let weeksAhead = (daysAhead + 6) / 7

    /// When food copied from another day is dated. A copy to a planned day keeps the time of day
    /// it had, so the plan looks like the day it came from. A copy to today or a past day gets the
    /// time it is now.
    static func copyDate(
        of source: Date,
        to targetDay: Date,
        now: Date = .now,
        calendar: Calendar = .current
    ) -> Date {
        let keepsTime = isPlannedDay(targetDay, now: now, calendar: calendar)
        let now = DiaryDay.isToday(targetDay, now: now, calendar: calendar) ? DiaryDay.moment(now: now, calendar: calendar) : now
        let clock = calendar.dateComponents([.hour, .minute, .second, .nanosecond], from: keepsTime ? source : now)
        var components = calendar.dateComponents([.era, .year, .month, .day], from: targetDay)
        components.hour = clock.hour
        components.minute = clock.minute
        components.second = clock.second
        components.nanosecond = clock.nanosecond
        guard let date = calendar.date(from: components) else { return targetDay }
        // The clocks skip this time on the target day. The first moment after the gap keeps the
        // food ahead of what came later; shifting it by an hour could put it behind.
        let landed = calendar.dateComponents([.hour, .minute], from: date)
        if keepsTime, landed.hour != clock.hour || landed.minute != clock.minute,
           let afterGap = calendar.timeZone.nextDaylightSavingTimeTransition(
               after: calendar.startOfDay(for: targetDay).addingTimeInterval(-1)
           ), calendar.isDate(afterGap, inSameDayAs: targetDay) {
            return afterGap
        }
        return date
    }
}

extension FoodEntry {
    /// This food as a new entry on `day`, for copying from another day. On a planned day it keeps
    /// its meal and time of day; on today or a past day it gets the current ones.
    func copied(to day: Date, now: Date = .now, calendar: Calendar = .current) -> FoodEntry {
        duplicatedForLogging(
            at: MealPlanning.copyDate(of: timestamp, to: day, now: now, calendar: calendar),
            mealType: MealPlanning.isPlannedDay(day, now: now, calendar: calendar)
                ? mealType : MealScheduleSettings.mealType(for: now)
        )
    }
}
