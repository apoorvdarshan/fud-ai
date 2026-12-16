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
        authorized: Bool = true,
        delivered: [Date] = []
    ) -> WrappedNotification.Plan {
        WrappedNotification.plan(
            now: now, calendar: calendar, eligible: eligible, completed: completed, hidden: hidden,
            authorized: authorized, delivered: delivered
        )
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
