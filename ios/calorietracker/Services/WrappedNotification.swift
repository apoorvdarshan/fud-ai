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
    /// eligible who has not completed Wrapped; at most two in total, three days apart.
    static func plan(
        now: Date,
        calendar: Calendar,
        eligible: Bool,
        completed: Bool,
        hidden: Bool = false,
        authorized: Bool,
        delivered: [Date]
    ) -> Plan {
        let season = WrappedSeason.season(calendar: calendar)
        guard authorized, eligible, !completed, !hidden, season.contains(now), delivered.count < maxDelivered else {
            return .cancel
        }
        var earliest = now.addingTimeInterval(minimumLead)
        if let last = delivered.max() {
            earliest = max(earliest, last.addingTimeInterval(minimumGap))
        }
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

    /// Schedules, reschedules or cancels the notification for the current state.
    @MainActor
    static func refresh(eligible: Bool, completed: Bool, hidden: Bool, now: Date = .now, calendar: Calendar = .current) async {
        let defaults = UserDefaults.standard
        let pendingStored = defaults.object(forKey: pendingFireDateKey) as? Double
        let settled = settleDelivered(
            now: now,
            pending: pendingStored.map(Date.init(timeIntervalSince1970:)),
            delivered: deliveredDates(defaults)
        )
        defaults.set(settled.delivered.map(\.timeIntervalSince1970), forKey: deliveredDatesKey)

        let settings = await UNUserNotificationCenter.current().notificationSettings()
        let authorized = settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
        switch plan(now: now, calendar: calendar, eligible: eligible, completed: completed, hidden: hidden,
                    authorized: authorized, delivered: settled.delivered) {
        case .cancel:
            cancel()
        case .schedule(let date):
            var components = calendar.dateComponents([.year, .month, .day, .hour, .minute], from: date)
            components.second = 0
            let trigger = UNCalendarNotificationTrigger(dateMatching: components, repeats: false)
            PendingNotificationRequests.replace(
                [identifier],
                with: [UNNotificationRequest(identifier: identifier, content: content(), trigger: trigger)]
            )
            defaults.set(date.timeIntervalSince1970, forKey: pendingFireDateKey)
        }
    }

    /// Removes the pending notification; one not yet due is not counted as delivered.
    static func cancel() {
        PendingNotificationRequests.remove([identifier])
        UserDefaults.standard.removeObject(forKey: pendingFireDateKey)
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

    /// Hide on the banner, or the Settings switch turned off.
    static func setHidden(_ hidden: Bool) {
        UserDefaults.standard.set(hidden, forKey: WrappedSeason.hiddenKey)
        if hidden { cancel() }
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
