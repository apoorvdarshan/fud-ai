import Foundation
import Testing
import UserNotifications
@testable import calorietracker

/// The "Your 2026 Wrapped is ready" notification rules in shared/wrapped/README.md.
@MainActor
struct WrappedNotificationTests {
    static let calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Berlin")!
        return calendar
    }()

    static func date(_ year: Int, _ month: Int, _ day: Int, _ hour: Int = 12, _ minute: Int = 0) -> Date {
        calendar.date(from: DateComponents(year: year, month: month, day: day, hour: hour, minute: minute))!
    }

    static func plan(
        now: Date,
        eligible: Bool = true,
        completed: Bool = false,
        hidden: Bool = false,
        notificationsOn: Bool = true,
        authorized: Bool = true,
        delivered: [Date] = [],
        pending: Date? = nil,
        calendar: Calendar = calendar
    ) -> WrappedNotification.Plan {
        WrappedNotification.plan(
            now: now, calendar: calendar, eligible: eligible, completed: completed, hidden: hidden,
            notificationsOn: notificationsOn, authorized: authorized, delivered: delivered, pending: pending
        )
    }

    @Test func keepsTodaysReminderWhenOpenedInTheLastHour() {
        let today = Self.date(2026, 12, 16, 19)
        // Scheduled earlier today; opened at 18:30 every evening, it must still fire tonight.
        #expect(Self.plan(now: Self.date(2026, 12, 16, 18, 30), pending: today) == .schedule(today))
        #expect(Self.plan(now: Self.date(2026, 12, 16, 18, 59), pending: today) == .schedule(today))
        // Without one already scheduled, the hour's lead still picks tomorrow.
        #expect(Self.plan(now: Self.date(2026, 12, 16, 18, 30)) == .schedule(Self.date(2026, 12, 17, 19)))
    }

    @Test func aKeptReminderStillFollowsTheRules() {
        let today = Self.date(2026, 12, 16, 19)
        let now = Self.date(2026, 12, 16, 18, 30)
        #expect(Self.plan(now: now, completed: true, pending: today) == .cancel)
        #expect(Self.plan(now: now, hidden: true, pending: today) == .cancel)
        // Too soon after the first delivered one: a new time three days on.
        let first = Self.date(2026, 12, 15, 19)
        #expect(Self.plan(now: now, delivered: [first], pending: today) == .schedule(Self.date(2026, 12, 18, 19)))
        // One already in the past is not kept.
        #expect(Self.plan(now: Self.date(2026, 12, 16, 20), pending: today) == .schedule(Self.date(2026, 12, 17, 19)))
    }

    @Test func replacesAReminderAfterATimeZoneChange() {
        // Scheduled for 19:00 in Berlin, then the person flies to New York (13:00 there).
        let berlinEvening = Self.date(2026, 12, 16, 19)
        var newYork = Calendar(identifier: .gregorian)
        newYork.timeZone = TimeZone(identifier: "America/New_York")!
        let now = newYork.date(from: DateComponents(year: 2026, month: 12, day: 16, hour: 9))!
        let expected = newYork.date(from: DateComponents(year: 2026, month: 12, day: 16, hour: 19))!
        #expect(Self.plan(now: now, pending: berlinEvening, calendar: newYork) == .schedule(expected))
    }

    @Test func needsTheAppsNotificationsSwitch() {
        #expect(Self.plan(now: Self.date(2026, 12, 16, 10), notificationsOn: false) == .cancel)
        #expect(Self.plan(now: Self.date(2026, 12, 16, 10), notificationsOn: false, pending: Self.date(2026, 12, 16, 19)) == .cancel)
    }

    @Test(arguments: [Calendar.Identifier.buddhist, .islamicUmmAlQura])
    func otherCalendarsGetTheSameTime(_ identifier: Calendar.Identifier) {
        var other = Calendar(identifier: identifier)
        other.timeZone = Self.calendar.timeZone
        #expect(Self.plan(now: Self.date(2026, 12, 16, 10), calendar: other) == .schedule(Self.date(2026, 12, 16, 19)))
        #expect(Self.plan(now: Self.date(2027, 2, 1, 10), calendar: other) == .cancel)
    }

    @Test func cancelCountsAReminderThatAlreadyFiredBeforeClearingIt() {
        let defaults = UserDefaults.standard
        let keys = [WrappedNotification.pendingFireDateKey, WrappedNotification.deliveredDatesKey]
        let saved = keys.map { defaults.object(forKey: $0) }
        defer { for (key, value) in zip(keys, saved) { defaults.set(value, forKey: key) } }
        defaults.removeObject(forKey: WrappedNotification.deliveredDatesKey)
        let fired = Self.date(2026, 12, 16, 19)
        defaults.set(fired.timeIntervalSince1970, forKey: WrappedNotification.pendingFireDateKey)
        WrappedNotification.cancel(now: Self.date(2026, 12, 16, 21))
        #expect(WrappedNotification.deliveredDates() == [fired])
        #expect(defaults.object(forKey: WrappedNotification.pendingFireDateKey) == nil)
        // One not yet due is dropped, not counted.
        defaults.set(Self.date(2026, 12, 20, 19).timeIntervalSince1970, forKey: WrappedNotification.pendingFireDateKey)
        WrappedNotification.cancel(now: Self.date(2026, 12, 18, 10))
        #expect(WrappedNotification.deliveredDates() == [fired])
    }

    @Test func cancelInvalidatesARefreshInFlight() {
        let before = WrappedNotification.generation
        WrappedNotification.cancel()
        #expect(WrappedNotification.generation == before + 1)
    }

    @Test func schedulesTodayAtSevenWhenAnHourAway() {
        #expect(Self.plan(now: Self.date(2026, 12, 16, 10)) == .schedule(Self.date(2026, 12, 16, 19)))
        #expect(Self.plan(now: Self.date(2026, 12, 16, 18, 0)) == .schedule(Self.date(2026, 12, 16, 19)))
    }

    @Test func movesToTomorrowWhenLessThanAnHourAway() {
        #expect(Self.plan(now: Self.date(2026, 12, 16, 18, 1)) == .schedule(Self.date(2026, 12, 17, 19)))
        #expect(Self.plan(now: Self.date(2026, 12, 16, 21)) == .schedule(Self.date(2026, 12, 17, 19)))
    }

    @Test func staysInsideTheSeason() {
        // Before the season nothing is scheduled; it is planned once the app runs in season.
        #expect(Self.plan(now: Self.date(2026, 11, 30, 10)) == .cancel)
        #expect(Self.plan(now: Self.date(2026, 12, 1, 0, 0)) == .schedule(Self.date(2026, 12, 1, 19)))
        // The last evening of the season still counts; after it, nothing.
        #expect(Self.plan(now: Self.date(2027, 1, 31, 10)) == .schedule(Self.date(2027, 1, 31, 19)))
        #expect(Self.plan(now: Self.date(2027, 1, 31, 18, 30)) == .cancel)
        #expect(Self.plan(now: Self.date(2027, 2, 1, 10)) == .cancel)
    }

    @Test func needsEligibilityPermissionAndAnUnfinishedWrapped() {
        let now = Self.date(2026, 12, 16, 10)
        #expect(Self.plan(now: now, eligible: false) == .cancel)
        #expect(Self.plan(now: now, completed: true) == .cancel)
        #expect(Self.plan(now: now, authorized: false) == .cancel)
    }

    @Test func hiddenCancelsTheNotification() {
        #expect(Self.plan(now: Self.date(2026, 12, 16, 10), hidden: true) == .cancel)
        #expect(Self.plan(now: Self.date(2026, 12, 16, 10), hidden: false) == .schedule(Self.date(2026, 12, 16, 19)))
    }

    @Test func hidingStoresTheFlagAndUnhidingClearsIt() {
        let defaults = UserDefaults.standard
        let previous = defaults.object(forKey: WrappedSeason.hiddenKey)
        defer { defaults.set(previous, forKey: WrappedSeason.hiddenKey) }
        defaults.set(1_000.0, forKey: WrappedNotification.pendingFireDateKey)
        WrappedNotification.setHidden(true)
        #expect(WrappedSeason.isHidden)
        #expect(defaults.object(forKey: WrappedNotification.pendingFireDateKey) == nil)
        WrappedNotification.setHidden(false)
        #expect(!WrappedSeason.isHidden)
    }

    @Test func secondWaitsThreeDaysAfterTheFirst() {
        let first = Self.date(2026, 12, 10, 19)
        // Three days after Dec 10 19:00 is Dec 13 19:00 exactly.
        #expect(Self.plan(now: Self.date(2026, 12, 11, 9), delivered: [first]) == .schedule(Self.date(2026, 12, 13, 19)))
        // Already past the gap: the usual next evening.
        #expect(Self.plan(now: Self.date(2026, 12, 20, 9), delivered: [first]) == .schedule(Self.date(2026, 12, 20, 19)))
    }

    @Test func atMostTwoDelivered() {
        let delivered = [Self.date(2026, 12, 1, 19), Self.date(2026, 12, 5, 19)]
        #expect(Self.plan(now: Self.date(2026, 12, 16, 10), delivered: delivered) == .cancel)
    }

    @Test func gapThatEndsAfterTheSeasonCancels() {
        let first = Self.date(2027, 1, 30, 19)
        #expect(Self.plan(now: Self.date(2027, 1, 31, 9), delivered: [first]) == .cancel)
    }

    @Test func pendingCountsAsDeliveredOnlyOnceItsTimeHasPassed() {
        let fire = Self.date(2026, 12, 16, 19)
        let before = WrappedNotification.settleDelivered(now: Self.date(2026, 12, 16, 18), pending: fire, delivered: [])
        #expect(before.pending == fire)
        #expect(before.delivered.isEmpty)
        let after = WrappedNotification.settleDelivered(now: Self.date(2026, 12, 16, 20), pending: fire, delivered: [])
        #expect(after.pending == nil)
        #expect(after.delivered == [fire])
        let none = WrappedNotification.settleDelivered(now: Self.date(2026, 12, 16, 20), pending: nil, delivered: [fire])
        #expect(none.delivered == [fire])
    }

    @Test func contentIsLocalizedAndOpensWrapped() {
        let content = WrappedNotification.content()
        #expect(content.title == "Your 2026 Wrapped is ready 🎉")
        #expect(content.body == "See your year on Fud AI: your top foods, streaks and food personality.")
        #expect(content.userInfo["openWrapped"] as? Bool == true)
    }
}
