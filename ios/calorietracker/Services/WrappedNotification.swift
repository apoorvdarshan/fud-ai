import Foundation
import UserNotifications

/// The "Your 2026 Wrapped is ready" local notification: scheduled whenever the app runs,
/// only for people who already allow notifications (it never asks), at most twice in total.
enum WrappedNotification {
    static let identifier = "wrapped.2026.ready"
    static let hour = 19
    static let maxDelivered = 2
    static let minimumLead: TimeInterval = 60 * 60
    static let minimumGap: TimeInterval = 3 * 24 * 60 * 60

    /// When the pending notification is due, so a later run can tell it was delivered.
    static let pendingFireDateKey = "wrapped.2026.notification.pendingFireDate"
    /// When each delivered notification went out.
    static let deliveredDatesKey = "wrapped.2026.notification.deliveredDates"

    enum Plan: Equatable {
        case cancel
        case schedule(Date)
    }

    /// The next 19:00 local time at least an hour away and inside the season, for someone
    /// eligible who has not completed or hidden Wrapped and has the app's notifications on;
    /// at most two in total, three days apart. A request already scheduled that is still in
    /// the future and allowed is kept, so opening the app in the hour before 19:00 doesn't
    /// push the reminder to tomorrow: the one-hour lead only applies when choosing a new time.
    static func plan(
        now: Date,
        calendar: Calendar,
        eligible: Bool,
        completed: Bool,
        hidden: Bool = false,
        notificationsOn: Bool = true,
        authorized: Bool,
        delivered: [Date],
        pending: Date? = nil
    ) -> Plan {
        let calendar = WrappedSeason.gregorian(calendar)
        let season = WrappedSeason.season(calendar: calendar)
        guard authorized, notificationsOn, eligible, !completed, !hidden,
              season.contains(now), delivered.count < maxDelivered else {
            return .cancel
        }
        let gapEnd = delivered.max().map { $0.addingTimeInterval(minimumGap) }
        // Kept only while it is still 19:00 here: after a time zone change it would come at another hour.
        let pendingAtDeliveryTime = pending.map {
            let c = calendar.dateComponents([.hour, .minute, .second], from: $0)
            return c.hour == hour && c.minute == 0 && c.second == 0
        } ?? false
        if let pending, pendingAtDeliveryTime, pending > now, season.contains(pending), gapEnd.map({ pending >= $0 }) ?? true {
            return .schedule(pending)
        }
        var earliest = now.addingTimeInterval(minimumLead)
        if let gapEnd { earliest = max(earliest, gapEnd) }
        earliest = max(earliest, season.lowerBound)
        var components = calendar.dateComponents([.year, .month, .day], from: earliest)
        components.hour = hour
        components.minute = 0
        guard var fire = calendar.date(from: components) else { return .cancel }
        if fire < earliest {
            guard let nextDay = calendar.date(byAdding: .day, value: 1, to: calendar.startOfDay(for: earliest)),
                  let next = calendar.date(bySettingHour: hour, minute: 0, second: 0, of: nextDay) else { return .cancel }
            fire = next
        }
        return season.contains(fire) ? .schedule(fire) : .cancel
    }

    /// Moves a pending notification whose time has passed into the delivered list.
    static func settleDelivered(now: Date, pending: Date?, delivered: [Date]) -> (pending: Date?, delivered: [Date]) {
        guard let pending, pending <= now else { return (pending, delivered) }
        return (nil, delivered + [pending])
    }

    // MARK: Store

    static func deliveredDates(_ defaults: UserDefaults = .standard) -> [Date] {
        (defaults.array(forKey: deliveredDatesKey) as? [Double] ?? []).map(Date.init(timeIntervalSince1970:))
    }

    static func pendingFireDate(_ defaults: UserDefaults = .standard) -> Date? {
        (defaults.object(forKey: pendingFireDateKey) as? Double).map(Date.init(timeIntervalSince1970:))
    }

    /// Counts a pending notification that has already fired, and returns what is still pending.
    @discardableResult
    static func settleStored(now: Date, defaults: UserDefaults = .standard) -> Date? {
        let settled = settleDelivered(now: now, pending: pendingFireDate(defaults), delivered: deliveredDates(defaults))
        defaults.set(settled.delivered.map(\.timeIntervalSince1970), forKey: deliveredDatesKey)
        if settled.pending == nil { defaults.removeObject(forKey: pendingFireDateKey) }
        return settled.pending
    }

    /// Bumped by every cancel, so a refresh that was waiting on the notification settings
    /// when Wrapped was completed or hidden does not add the request back.
    static var generation = 0

    /// Schedules, keeps or cancels the notification for the current state.
    static func refresh(eligible: Bool, completed: Bool, hidden: Bool, now: Date = .now, calendar: Calendar = .current) async {
        let defaults = UserDefaults.standard
        let startedGeneration = generation
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        // Anything may have changed while waiting: a cancel wins, and the flags are read again.
        guard generation == startedGeneration else { return }
        let authorized = settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
        let pending = settleStored(now: now, defaults: defaults)
        let plan = plan(
            now: now, calendar: calendar, eligible: eligible,
            completed: completed || defaults.bool(forKey: WrappedSeason.completedKey),
            hidden: hidden || defaults.bool(forKey: WrappedSeason.hiddenKey),
            notificationsOn: defaults.bool(forKey: "notificationsEnabled"),
            authorized: authorized, delivered: deliveredDates(defaults), pending: pending
        )
        switch plan {
        case .cancel:
            cancel(now: now)
        case .schedule(let date):
            let gregorian = WrappedSeason.gregorian(calendar)
            var components = gregorian.dateComponents([.year, .month, .day, .hour, .minute], from: date)
            components.second = 0
            // Read in Gregorian whatever calendar the phone shows.
            components.calendar = gregorian
            components.timeZone = gregorian.timeZone
            let trigger = UNCalendarNotificationTrigger(dateMatching: components, repeats: false)
            PendingNotificationRequests.replace(
                [identifier],
                with: [UNNotificationRequest(identifier: identifier, content: content(), trigger: trigger)]
            )
            defaults.set(date.timeIntervalSince1970, forKey: pendingFireDateKey)
        }
    }

    /// Removes the pending notification. One whose time has already passed (it fired while
    /// the app stayed open) is counted as delivered first; one not yet due is not.
    static func cancel(now: Date = .now) {
        generation += 1
        settleStored(now: now)
        PendingNotificationRequests.remove([identifier])
        UserDefaults.standard.removeObject(forKey: pendingFireDateKey)
    }

    /// Hide on the banner, or the Settings switch turned off.
    static func setHidden(_ hidden: Bool) {
        UserDefaults.standard.set(hidden, forKey: WrappedSeason.hiddenKey)
        if hidden { cancel() }
    }

    static func content() -> UNNotificationContent {
        let content = UNMutableNotificationContent()
        content.title = String(
            localized: "Your 2026 Wrapped is ready 🎉", table: "Wrapped",
            comment: "Title of the notification that the year-in-review story is ready. Wrapped is the feature name."
        )
        content.body = String(
            localized: "See your year on Fud AI: your top foods, streaks and food personality.", table: "Wrapped",
            comment: "Body of the notification that the year-in-review story is ready. Fud AI is the app name."
        )
        content.sound = .default
        content.userInfo = ["openWrapped": true]
        return content
    }


    // MARK: Tap

    /// Set when the notification is tapped, until the app opens Wrapped. Survives a cold
    /// launch, where the tap arrives before the screens are listening.
    @MainActor static var openRequested = false

    @MainActor
    static func handleTap() {
        openRequested = true
        NotificationCenter.default.post(name: .openWrappedFromNotification, object: nil)
    }

    /// `--wrapped-notification-test` (DEBUG simulator only): asks for permission and fires the
    /// notification eight seconds later, even in UI-testing mode, so its banner and tap can be checked.
    static var isTestRequested: Bool {
        #if DEBUG && targetEnvironment(simulator)
        CommandLine.arguments.contains("--wrapped-notification-test")
        #else
        false
        #endif
    }

    #if DEBUG && targetEnvironment(simulator)
    static func fireTest() async {
        _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: 8, repeats: false)
        PendingNotificationRequests.replace(
            [identifier], with: [UNNotificationRequest(identifier: identifier, content: content(), trigger: trigger)]
        )
    }
    #endif
}

extension Notification.Name {
    static let openWrappedFromNotification = Notification.Name("openWrappedFromNotification")
}
