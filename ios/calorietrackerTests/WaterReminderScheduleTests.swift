import Foundation
import Testing
@testable import calorietracker

/// The repeating water reminder (#815): the times of day it fires, how its saved
/// settings are read, the notifications it asks for, and its place in a backup.
@MainActor
struct WaterReminderScheduleTests {
    private typealias Schedule = WaterReminderSchedule

    private func withDefaults(_ body: (UserDefaults) throws -> Void) throws {
        let suite = "WaterReminderScheduleTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defaults.removePersistentDomain(forName: suite)
        defer { defaults.removePersistentDomain(forName: suite) }
        try body(defaults)
    }

    private func minutes(_ hour: Int, _ minute: Int = 0) -> Int { hour * 60 + minute }

    // MARK: - Slots

    @Test func everyHourFromNineToNineGivesThirteenSlots() {
        let slots = Schedule(intervalHours: 1, startMinute: minutes(9), endMinute: minutes(21)).slots
        #expect(slots.count == 13)
        #expect(slots == (9...21).map { minutes($0) })
    }

    @Test func everyTwoHoursFromNineToNineGivesSevenSlots() {
        let slots = Schedule(intervalHours: 2, startMinute: minutes(9), endMinute: minutes(21)).slots
        #expect(slots.count == 7)
        #expect(slots == [9, 11, 13, 15, 17, 19, 21].map { minutes($0) })
    }

    @Test func everyThreeHoursStopsAtTheLastTimeNotAfterUntil() {
        let slots = Schedule(intervalHours: 3, startMinute: minutes(8, 30), endMinute: minutes(20)).slots
        #expect(slots == [minutes(8, 30), minutes(11, 30), minutes(14, 30), minutes(17, 30)])
    }

    @Test func everyFourHoursIncludesAnUntilItLandsOn() {
        let slots = Schedule(intervalHours: 4, startMinute: minutes(9), endMinute: minutes(21)).slots
        #expect(slots == [minutes(9), minutes(13), minutes(17), minutes(21)])
    }

    @Test(arguments: [1, 2, 3, 4])
    func untilEqualToFromLeavesOneSlotAtFrom(intervalHours: Int) {
        let schedule = Schedule(intervalHours: intervalHours, startMinute: minutes(10), endMinute: minutes(10))
        #expect(schedule.slots == [minutes(10)])
    }

    @Test(arguments: [1, 2, 3, 4])
    func untilBeforeFromLeavesOneSlotAtFromInsteadOfRunningOvernight(intervalHours: Int) {
        let schedule = Schedule(intervalHours: intervalHours, startMinute: minutes(22), endMinute: minutes(6))
        #expect(schedule.slots == [minutes(22)])
    }

    @Test func aDayNeverHoldsMoreThanTwentyFourSlots() {
        let slots = Schedule(intervalHours: 1, startMinute: 0, endMinute: 1_439).slots
        #expect(slots.count == 24)
        #expect(slots == (0..<24).map { minutes($0) })
        #expect(Schedule.maxSlots == 24)
    }

    @Test func untilShortOfTheNextStepLeavesOnlyFrom() {
        #expect(Schedule(intervalHours: 1, startMinute: minutes(9), endMinute: minutes(9, 59)).slots == [minutes(9)])
        #expect(Schedule(intervalHours: 4, startMinute: minutes(23, 59), endMinute: 1_439).slots == [1_439])
    }

    @Test func onceADayHasNoSlots() {
        #expect(Schedule().slots.isEmpty)
        #expect(Schedule(intervalHours: 0, startMinute: minutes(9), endMinute: minutes(21)).slots.isEmpty)
        #expect(!Schedule().repeats)
        #expect(Schedule(intervalHours: 1).repeats)
    }

    /// Every interval with From and Until on a 15-minute grid, plus the first and last minute.
    @Test func slotsStartAtFromKeepTheirSpacingAndStayInsideTheDay() {
        let times = Array(stride(from: 0, to: 1_440, by: 15)) + [1, 1_439]
        for intervalHours in 1...4 {
            for start in times {
                for end in times {
                    let slots = Schedule(intervalHours: intervalHours, startMinute: start, endMinute: end).slots
                    #expect(slots.first == start)
                    #expect((1...Schedule.maxSlots).contains(slots.count))
                    #expect(slots.allSatisfy { (0..<1_440).contains($0) })
                    #expect(zip(slots, slots.dropFirst()).allSatisfy { $1 - $0 == intervalHours * 60 })
                    if end > start {
                        let last = slots[slots.count - 1]
                        #expect(last <= end, "no slot is after Until")
                        #expect(last + intervalHours * 60 > end, "the next slot would be after Until")
                    } else {
                        #expect(slots == [start])
                    }
                }
            }
        }
    }

    // MARK: - Saved settings

    @Test func missingSettingsAreOnceADayFromNineToNine() throws {
        try withDefaults { defaults in
            let schedule = Schedule(defaults: defaults)
            #expect(schedule.intervalHours == 0)
            #expect(schedule.startMinute == 540)
            #expect(schedule.endMinute == 1_260)
            #expect(schedule == Schedule())
            #expect(Schedule.onceADay == 0)
            #expect(Schedule.defaultStartMinute == 540)
            #expect(Schedule.defaultEndMinute == 1_260)
        }
    }

    @Test(arguments: [0, 1, 2, 3, 4])
    func savedSettingsAreKept(intervalHours: Int) throws {
        try withDefaults { defaults in
            defaults.set(intervalHours, forKey: Schedule.intervalHoursKey)
            defaults.set(450, forKey: Schedule.startMinuteKey)
            defaults.set(1_350, forKey: Schedule.endMinuteKey)
            let schedule = Schedule(defaults: defaults)
            #expect(schedule.intervalHours == intervalHours)
            #expect(schedule.startMinute == 450)
            #expect(schedule.endMinute == 1_350)
        }
    }

    @Test func theFirstAndLastMinuteOfTheDayAreValidTimes() {
        let schedule = Schedule(intervalHours: 1, startMinute: 0, endMinute: 1_439)
        #expect(schedule.startMinute == 0)
        #expect(schedule.endMinute == 1_439)
    }

    @Test(arguments: [-1, 5, 6, 12, 24, 60, Int.min, Int.max])
    func anUnknownIntervalFallsBackToOnceADay(intervalHours: Int) {
        let schedule = Schedule(intervalHours: intervalHours, startMinute: 600, endMinute: 1_200)
        #expect(schedule.intervalHours == Schedule.onceADay)
        // The times are judged on their own, so a bad interval does not reset them.
        #expect(schedule.startMinute == 600)
        #expect(schedule.endMinute == 1_200)
    }

    @Test(arguments: [-1, -540, 1_440, 2_000, Int.min, Int.max])
    func anOutOfRangeTimeFallsBackToItsDefault(minute: Int) {
        let badStart = Schedule(intervalHours: 2, startMinute: minute, endMinute: 1_200)
        #expect(badStart == Schedule(intervalHours: 2, startMinute: 540, endMinute: 1_200))
        let badEnd = Schedule(intervalHours: 2, startMinute: 600, endMinute: minute)
        #expect(badEnd == Schedule(intervalHours: 2, startMinute: 600, endMinute: 1_260))
    }

    @Test func valuesThatAreNotWholeNumbersCountAsMissing() throws {
        try withDefaults { defaults in
            defaults.set("2", forKey: Schedule.intervalHoursKey)
            defaults.set(600.5, forKey: Schedule.startMinuteKey)
            defaults.set(Data([1, 2, 3]), forKey: Schedule.endMinuteKey)
            #expect(Schedule(defaults: defaults) == Schedule())
        }
    }

    @Test func eachSavedValueIsReadOnItsOwn() throws {
        try withDefaults { defaults in
            defaults.set(9, forKey: Schedule.intervalHoursKey)
            defaults.set(480, forKey: Schedule.startMinuteKey)
            defaults.set(-3, forKey: Schedule.endMinuteKey)
            #expect(Schedule(defaults: defaults) == Schedule(intervalHours: 0, startMinute: 480, endMinute: 1_260))
        }
    }

    // MARK: - Notifications

    @Test func onceADayKeepsTheSingleReminderAndItsIdentifier() {
        // "water.reminder" is what earlier versions added; keeping it lets an update replace that one.
        #expect(Schedule().reminders(onceADayHour: 14, minute: 0) == [.init(identifier: "water.reminder", hour: 14, minute: 0)])
        let ignoresFromAndUntil = Schedule(intervalHours: 0, startMinute: 600, endMinute: 700)
        #expect(ignoresFromAndUntil.reminders(onceADayHour: 7, minute: 45) == [.init(identifier: "water.reminder", hour: 7, minute: 45)])
    }

    @Test func aRepeatingScheduleAsksForOneReminderForEachSlot() {
        let schedule = Schedule(intervalHours: 3, startMinute: minutes(8, 30), endMinute: minutes(20))
        #expect(schedule.reminders(onceADayHour: 14, minute: 0) == [
            .init(identifier: "water.reminder.slot0", hour: 8, minute: 30),
            .init(identifier: "water.reminder.slot1", hour: 11, minute: 30),
            .init(identifier: "water.reminder.slot2", hour: 14, minute: 30),
            .init(identifier: "water.reminder.slot3", hour: 17, minute: 30),
        ])
    }

    @Test func theIdentifiersRemovedBeforeAddingCoverEveryReminderAnyScheduleAdds() {
        #expect(Schedule.allIdentifiers.count == 25)
        #expect(Set(Schedule.allIdentifiers).count == 25)
        #expect(Schedule.allIdentifiers.contains(Schedule.onceADayIdentifier))

        let removed = Set(Schedule.allIdentifiers)
        let times = Array(stride(from: 0, to: 1_440, by: 15)) + [1, 1_439]
        for intervalHours in Schedule.intervalOptions {
            for start in times {
                for end in times {
                    let reminders = Schedule(intervalHours: intervalHours, startMinute: start, endMinute: end)
                        .reminders(onceADayHour: 14, minute: 0)
                    let identifiers = reminders.map(\.identifier)
                    #expect(!identifiers.isEmpty)
                    #expect(Set(identifiers).count == identifiers.count, "each reminder has its own identifier")
                    #expect(removed.isSuperset(of: identifiers))
                    #expect(reminders.allSatisfy { (0..<24).contains($0.hour) && (0..<60).contains($0.minute) })
                }
            }
        }
    }

    @Test func aShorterScheduleLeavesNoReminderOfTheLongerOneBehind() {
        let hourly = Schedule(intervalHours: 1, startMinute: 0, endMinute: 1_439).reminders(onceADayHour: 14, minute: 0)
        let fourHourly = Schedule(intervalHours: 4, startMinute: minutes(9), endMinute: minutes(21)).reminders(onceADayHour: 14, minute: 0)
        let onceADay = Schedule().reminders(onceADayHour: 14, minute: 0)
        #expect(hourly.count == 24)
        #expect(fourHourly.count == 4)

        // Whatever the earlier schedule added and the next one does not add again is still removed.
        let removed = Set(Schedule.allIdentifiers)
        for (earlier, later) in [(hourly, fourHourly), (hourly, onceADay), (fourHourly, onceADay), (onceADay, hourly)] {
            let stale = Set(earlier.map(\.identifier)).subtracting(later.map(\.identifier))
            #expect(!stale.isEmpty)
            #expect(removed.isSuperset(of: stale))
        }
        #expect(Set(onceADay.map(\.identifier)).isDisjoint(with: hourly.map(\.identifier)))
    }

    // MARK: - Time pickers

    @Test func everyMinuteOfTheDayRoundTripsThroughATimePicker() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try #require(TimeZone(secondsFromGMT: 0))
        let today = Date(timeIntervalSince1970: 1_800_000_000)
        for minute in 0..<1_440 {
            let date = Schedule.date(atMinuteOfDay: minute, calendar: calendar, now: today)
            #expect(Schedule.minuteOfDay(of: date, calendar: calendar) == minute)
            #expect(calendar.isDate(date, inSameDayAs: today))
        }
    }

    // MARK: - Backup and restore

    private static let savedKeys = [
        WaterReminderSchedule.intervalHoursKey,
        WaterReminderSchedule.startMinuteKey,
        WaterReminderSchedule.endMinuteKey,
    ]

    @Test func aBackupCarriesTheScheduleAndARestoreBringsItBack() throws {
        try withDefaults { phone in
            phone.set(2, forKey: Schedule.intervalHoursKey)
            phone.set(480, forKey: Schedule.startMinuteKey)
            phone.set(1_200, forKey: Schedule.endMinuteKey)

            let snapshot = CloudBackupService(defaults: phone).snapshotValues()
            for key in Self.savedKeys {
                #expect(CloudBackupPolicy.include(key), "\(key) is left out of backups")
                #expect(snapshot[key]?.t == "i", "\(key) is not saved as a whole number")
            }

            try withDefaults { newPhone in
                CloudBackupService(defaults: newPhone).applyValues(snapshot.filter { Self.savedKeys.contains($0.key) })
                #expect(Schedule(defaults: newPhone) == Schedule(intervalHours: 2, startMinute: 480, endMinute: 1_200))
                let restored = NotificationManager.RepeatingReminderSettings(defaults: newPhone)
                #expect(restored.waterSchedule.slots == [480, 600, 720, 840, 960, 1_080, 1_200])
            }
        }
    }

    @Test func restoringABackupFromBeforeRepeatingRemindersGoesBackToOnceADay() throws {
        try withDefaults { phone in
            phone.set(1, forKey: Schedule.intervalHoursKey)
            phone.set(300, forKey: Schedule.startMinuteKey)
            phone.set(900, forKey: Schedule.endMinuteKey)

            // A backup made by a version without these settings has none of the three keys.
            CloudBackupService(defaults: phone).applyValues([
                WaterSettings.reminderEnabledKey: .bool(true),
                WaterSettings.reminderHourKey: .int(16),
            ])

            #expect(Schedule(defaults: phone) == Schedule())
            for key in Self.savedKeys {
                #expect(phone.object(forKey: key) == nil)
            }
            #expect(phone.integer(forKey: WaterSettings.reminderHourKey) == 16)
        }
    }
}