import Foundation

/// How often the water reminder fires each day (#815): once, at the time picked in
/// Settings, or every 1 to 4 hours from a From time until an Until time. Saved as
/// three whole numbers that mean the same on Android.
nonisolated struct WaterReminderSchedule: Equatable, Sendable {
    static let intervalHoursKey = "waterReminderIntervalHours"
    static let startMinuteKey = "waterReminderStartMinute"
    static let endMinuteKey = "waterReminderEndMinute"

    /// The saved interval that means one reminder a day, at the reminder's own time.
    static let onceADay = 0
    /// The Repeat choices in the order shown: once a day, then every 1, 2, 3 or 4 hours.
    static let intervalOptions = [onceADay, 1, 2, 3, 4]
    /// 9:00, in minutes after midnight.
    static let defaultStartMinute = 540
    /// 21:00, in minutes after midnight.
    static let defaultEndMinute = 1_260
    static let minutesPerDay = 1_440
    /// Hourly from midnight fills a day with 24 reminders; no schedule has more.
    static let maxSlots = 24

    /// The once-a-day reminder keeps the identifier it always had, so an update of the
    /// app replaces the reminder an earlier version added instead of adding a second.
    static let onceADayIdentifier = "water.reminder"

    /// The identifier of the repeating reminder in slot `index`, counted from 0.
    static func slotIdentifier(_ index: Int) -> String {
        "water.reminder.slot\(index)"
    }

    /// Every identifier a water reminder can have. Removing all of them before adding
    /// the current ones leaves nothing behind from the schedule saved before.
    static let allIdentifiers = [onceADayIdentifier] + (0..<maxSlots).map(slotIdentifier)

    /// Hours between reminders, or `onceADay`.
    let intervalHours: Int
    /// "From", in minutes after midnight.
    let startMinute: Int
    /// "Until", in minutes after midnight.
    let endMinute: Int

    /// A missing, unknown or out-of-range value falls back to its default: once a
    /// day, 9:00 and 21:00.
    init(intervalHours: Int? = nil, startMinute: Int? = nil, endMinute: Int? = nil) {
        self.intervalHours = intervalHours.flatMap { Self.intervalOptions.contains($0) ? $0 : nil } ?? Self.onceADay
        self.startMinute = startMinute.flatMap(Self.validMinute) ?? Self.defaultStartMinute
        self.endMinute = endMinute.flatMap(Self.validMinute) ?? Self.defaultEndMinute
    }

    /// The schedule saved in `defaults`. A value that is not a whole number counts as missing.
    init(defaults: UserDefaults) {
        self.init(
            intervalHours: defaults.object(forKey: Self.intervalHoursKey) as? Int,
            startMinute: defaults.object(forKey: Self.startMinuteKey) as? Int,
            endMinute: defaults.object(forKey: Self.endMinuteKey) as? Int
        )
    }

    /// `minute` if it is a minute of the day, 0 (midnight) to 1439 (23:59), else nil.
    private static func validMinute(_ minute: Int) -> Int? {
        (0..<minutesPerDay).contains(minute) ? minute : nil
    }

    var repeats: Bool { intervalHours != Self.onceADay }

    /// The times a repeating reminder fires, in minutes after midnight: From, then
    /// every `intervalHours` while the time is not after Until, all within one day.
    /// An Until that is not after From leaves one reminder, at From. Empty for once a
    /// day, which fires at the reminder's own time instead.
    var slots: [Int] {
        guard repeats else { return [] }
        guard endMinute > startMinute else { return [startMinute] }
        return Array(stride(from: startMinute, through: endMinute, by: intervalHours * 60).prefix(Self.maxSlots))
    }

    /// One daily notification: its identifier and the time of day it fires.
    nonisolated struct Reminder: Equatable, Sendable {
        let identifier: String
        let hour: Int
        let minute: Int
    }

    /// The daily notifications this schedule asks for: the single one at
    /// `hour`:`minute` for once a day, otherwise one for each slot.
    func reminders(onceADayHour hour: Int, minute: Int) -> [Reminder] {
        guard repeats else {
            return [Reminder(identifier: Self.onceADayIdentifier, hour: hour, minute: minute)]
        }
        return slots.enumerated().map { index, slot in
            Reminder(identifier: Self.slotIdentifier(index), hour: slot / 60, minute: slot % 60)
        }
    }

    // MARK: - Time pickers

    /// Today's date at `minuteOfDay`, for a time picker.
    static func date(atMinuteOfDay minuteOfDay: Int, calendar: Calendar = .current, now: Date = .now) -> Date {
        calendar.date(bySettingHour: minuteOfDay / 60, minute: minuteOfDay % 60, second: 0, of: now) ?? now
    }

    /// The minute of the day a time picker shows for `date`.
    static func minuteOfDay(of date: Date, calendar: Calendar = .current) -> Int {
        let components = calendar.dateComponents([.hour, .minute], from: date)
        return (components.hour ?? 0) * 60 + (components.minute ?? 0)
    }
}