import SwiftUI

/// Text for the repeating water reminder (#815), kept in its own string table.
enum WaterReminderText {
    static let table = "WaterReminders"

    /// The Repeat choice for a saved interval: "Once a day", "Every hour" or "Every 3 hours".
    static func repeatTitle(intervalHours: Int) -> String {
        switch intervalHours {
        case WaterReminderSchedule.onceADay:
            return String(localized: "Once a day", table: table)
        case 1:
            return String(localized: "Every hour", table: table)
        default:
            return String(localized: "Every \(intervalHours) hours", table: table)
        }
    }

    /// A time of day the way the user's region and 24-hour setting write it, such as
    /// "9:00 AM" or "09:00". Formatted in GMT from a fixed day, so a clock change
    /// never shifts or drops a time.
    static func time(minuteOfDay: Int, locale: Locale = .autoupdatingCurrent) -> String {
        let style = Date.FormatStyle(date: .omitted, time: .shortened, locale: locale, timeZone: .gmt)
        return Date(timeIntervalSinceReferenceDate: TimeInterval(minuteOfDay * 60)).formatted(style)
    }

    /// What a repeating schedule adds up to: "13 reminders a day, 9:00 AM to 9:00 PM".
    /// An Until that is not later than From leaves only the reminder at From, and the
    /// text says so instead of showing a range that sends nothing.
    static func summary(of schedule: WaterReminderSchedule, locale: Locale = .autoupdatingCurrent) -> String {
        let from = time(minuteOfDay: schedule.startMinute, locale: locale)
        guard schedule.endMinute > schedule.startMinute else {
            return String(
                localized: "Until is not later than From, so you get one reminder a day, at \(from).",
                table: table,
                locale: locale
            )
        }
        let until = time(minuteOfDay: schedule.endMinute, locale: locale)
        return String(
            localized: "\(schedule.slots.count) reminders a day, \(from) to \(until)",
            table: table,
            locale: locale
        )
    }
}

/// The Water section of Settings → Tracking & Notifications: the reminder's switch,
/// how often it repeats, and its time, or the From and Until times of a repeating
/// one with a line saying how many reminders that makes (#815).
struct WaterReminderSettingsSection: View {
    @Binding var isEnabled: Bool
    /// The time of the once-a-day reminder.
    @Binding var hour: Int
    @Binding var minute: Int
    /// Re-adds the water reminders from the saved settings. Called after every change here.
    let reschedule: () -> Void

    @AppStorage(WaterReminderSchedule.intervalHoursKey) private var storedIntervalHours = WaterReminderSchedule.onceADay
    @AppStorage(WaterReminderSchedule.startMinuteKey) private var storedStartMinute = WaterReminderSchedule.defaultStartMinute
    @AppStorage(WaterReminderSchedule.endMinuteKey) private var storedEndMinute = WaterReminderSchedule.defaultEndMinute

    private let table = WaterReminderText.table

    /// The saved schedule, with any value that can't be used replaced by its default.
    private var schedule: WaterReminderSchedule {
        WaterReminderSchedule(
            intervalHours: storedIntervalHours,
            startMinute: storedStartMinute,
            endMinute: storedEndMinute
        )
    }

    var body: some View {
        Section {
            SettingsHelpRow(String(localized: "Water Reminder"), systemImage: "drop.fill", help: .waterReminder) { title in
                Toggle(title, isOn: $isEnabled)
                    .tint(AppColors.calorie)
                    .accessibilityIdentifier("settings.water.reminder.enabled")
            }
            .onChange(of: isEnabled) { _, _ in reschedule() }
            .onChange(of: hour) { _, _ in reschedule() }
            .onChange(of: minute) { _, _ in reschedule() }
            .onChange(of: schedule) { _, _ in reschedule() }

            if isEnabled {
                Picker(selection: Binding(get: { schedule.intervalHours }, set: { storedIntervalHours = $0 })) {
                    ForEach(WaterReminderSchedule.intervalOptions, id: \.self) { option in
                        Text(verbatim: WaterReminderText.repeatTitle(intervalHours: option)).tag(option)
                    }
                } label: {
                    rowLabel(Text("Repeat", tableName: table), icon: "repeat")
                }
                .pickerStyle(.menu)
                .tint(.secondary)
                .accessibilityIdentifier("settings.water.reminder.repeat")

                if schedule.repeats {
                    timePicker(
                        Text("From", tableName: table),
                        icon: "sunrise.fill",
                        minuteOfDay: Binding(get: { schedule.startMinute }, set: { storedStartMinute = $0 })
                    )
                    .accessibilityIdentifier("settings.water.reminder.from")
                    timePicker(
                        Text("Until", tableName: table),
                        icon: "sunset.fill",
                        minuteOfDay: Binding(get: { schedule.endMinute }, set: { storedEndMinute = $0 })
                    )
                    .accessibilityIdentifier("settings.water.reminder.until")
                } else {
                    timePicker(
                        Text("Time"),
                        icon: "clock.fill",
                        minuteOfDay: Binding(
                            get: { hour * 60 + minute },
                            set: {
                                hour = $0 / 60
                                minute = $0 % 60
                            }
                        )
                    )
                    .accessibilityIdentifier("settings.water.reminder.time")
                }
            }
        } header: {
            Text("Water")
        } footer: {
            if isEnabled, schedule.repeats {
                Text(verbatim: WaterReminderText.summary(of: schedule))
                    .font(.system(.caption, design: .rounded))
                    .accessibilityIdentifier("settings.water.reminder.summary")
            }
        }
        .listRowBackground(AppColors.appCard)
    }

    private func rowLabel(_ title: Text, icon: String) -> some View {
        Label {
            title
        } icon: {
            Image(systemName: icon)
                .foregroundStyle(AppColors.calorie)
        }
    }

    private func timePicker(_ title: Text, icon: String, minuteOfDay: Binding<Int>) -> some View {
        DatePicker(
            selection: Binding(
                get: { WaterReminderSchedule.date(atMinuteOfDay: minuteOfDay.wrappedValue) },
                set: { minuteOfDay.wrappedValue = WaterReminderSchedule.minuteOfDay(of: $0) }
            ),
            displayedComponents: .hourAndMinute
        ) {
            rowLabel(title, icon: icon)
        }
        .tint(AppColors.calorie)
    }
}