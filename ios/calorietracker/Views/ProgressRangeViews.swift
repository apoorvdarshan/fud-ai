import SwiftUI

// MARK: - Time Range

enum TimeRange: String, CaseIterable {
    case week = "1W"
    case month = "1M"
    case threeMonths = "3M"
    case sixMonths = "6M"
    case year = "1Y"
    case allTime = "All"

    var title: String {
        switch self {
        case .week: String(localized: "1W", comment: "Progress time range: one week.")
        case .month: String(localized: "1M", comment: "Progress time range: one month.")
        case .threeMonths: String(localized: "3M", comment: "Progress time range: three months.")
        case .sixMonths: String(localized: "6M", comment: "Progress time range: six months.")
        case .year: String(localized: "1Y", comment: "Progress time range: one year.")
        case .allTime: String(localized: "All", comment: "Progress time range: all time.")
        }
    }

    var days: Int {
        switch self {
        case .week: 7
        case .month: 30
        case .threeMonths: 90
        case .sixMonths: 180
        case .year: 365
        case .allTime: 3650
        }
    }

    /// All has no earlier window to step back to.
    var supportsPeriodNavigation: Bool { self != .allTime }

    /// Inclusive local calendar days (start-of-day dates) covered by this range.
    /// `offset` steps back whole windows — 0 is the window ending on `endDay`,
    /// 1 the one just before it — so the rolling windows stay contiguous while
    /// browsing past periods.
    func dayRange(
        offset: Int = 0,
        endingAt endDay: Date = .now,
        calendar: Calendar = .current
    ) -> ClosedRange<Date> {
        let lastDay = calendar.startOfDay(for: endDay)
        let end = calendar.date(byAdding: .day, value: -days * max(offset, 0), to: lastDay) ?? lastDay
        let start = calendar.date(byAdding: .day, value: -(days - 1), to: end) ?? end
        return start...end
    }

    /// The same window as `dayRange`, stretched to the last instant of its final
    /// day for timestamped readings. A range ending at midnight dropped weigh-ins
    /// and body-fat readings logged earlier today from the 1W chart.
    func timestampRange(
        offset: Int = 0,
        endingAt endDay: Date = .now,
        calendar: Calendar = .current
    ) -> ClosedRange<Date> {
        dayRange(offset: offset, endingAt: endDay, calendar: calendar).throughEndOfLastDay(calendar: calendar)
    }

    /// Localized "Oct 11 – 17" label for a `dayRange`, adding the year once the
    /// window leaves the current year.
    static func periodLabel(
        for days: ClosedRange<Date>,
        now: Date = .now,
        calendar: Calendar = .current
    ) -> String {
        let showsYear = !calendar.isDate(days.lowerBound, equalTo: now, toGranularity: .year)
            || !calendar.isDate(days.upperBound, equalTo: now, toGranularity: .year)
        let style: Date.IntervalFormatStyle = showsYear
            ? .interval.year().month(.abbreviated).day()
            : .interval.month(.abbreviated).day()
        return (days.lowerBound..<days.upperBound).formatted(style)
    }
}

// MARK: - Period Navigator

/// Arrows + date label under the range picker for stepping through past
/// windows. Arrows instead of a page swipe because the charts already own
/// horizontal drags for their value inspectors.
struct ProgressPeriodNavigator: View {
    let label: String
    let canGoForward: Bool
    let onPrevious: () -> Void
    let onNext: () -> Void
    var previousLabel: LocalizedStringKey = "Previous period"
    var nextLabel: LocalizedStringKey = "Next period"
    /// Inside another card: a tinted fill instead of a second card frame.
    var isEmbedded = false

    var body: some View {
        if isEmbedded {
            arrows.background(
                AppColors.calorie.opacity(0.055),
                in: RoundedRectangle(cornerRadius: 12, style: .continuous)
            )
        } else {
            arrows.progressCardStyle(cornerRadius: 14)
        }
    }

    private var arrows: some View {
        HStack(spacing: 4) {
            Button(action: onPrevious) {
                Image(systemName: "chevron.backward")
                    .font(.system(.subheadline, weight: .semibold))
                    .frame(width: 44, height: 36)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel(Text(previousLabel))

            Text(label)
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.75)
                .frame(maxWidth: .infinity)

            Button(action: onNext) {
                Image(systemName: "chevron.forward")
                    .font(.system(.subheadline, weight: .semibold))
                    .frame(width: 44, height: 36)
                    .contentShape(Rectangle())
            }
            .disabled(!canGoForward)
            .accessibilityLabel(Text(nextLabel))
        }
        .tint(AppColors.calorie)
        .padding(.horizontal, 4)
    }
}

extension ClosedRange where Bound == Date {
    /// True when `date` falls on a calendar day this range covers. The
    /// `TimeRange.dayRange()` bounds are day starts, so timestamped readings
    /// must be compared by day — a plain `contains` excludes everything logged
    /// after midnight on the last day (today).
    func containsDay(of date: Date, calendar: Calendar = .current) -> Bool {
        contains(calendar.startOfDay(for: date))
    }

    /// A day range stretched to the last instant of its final day, so it also
    /// covers readings timestamped later on that day.
    func throughEndOfLastDay(calendar: Calendar = .current) -> ClosedRange<Date> {
        guard let nextDay = calendar.date(byAdding: .day, value: 1, to: upperBound) else { return self }
        return lowerBound...Date(timeIntervalSinceReferenceDate: nextDay.timeIntervalSinceReferenceDate.nextDown)
    }

    /// Whole local days a day range covers, counting both its first and last.
    func dayCount(calendar: Calendar = .current) -> Int {
        (calendar.dateComponents([.day], from: lowerBound, to: upperBound).day ?? 0) + 1
    }
}

// MARK: - Custom Range

/// A segment of the Progress range picker: one of the rolling windows, or
/// Custom for dates the user picks themselves (a cut or a bulk, say).
enum ProgressRangeOption: Hashable {
    case preset(TimeRange)
    case custom
}

enum CustomProgressRange {
    /// `days` cut down to what the Custom date pickers allow: nothing before
    /// `earliestDay`, nothing after today, and never a start after the end.
    static func clamped(
        _ days: ClosedRange<Date>,
        earliestDay: Date,
        today: Date = .now,
        calendar: Calendar = .current
    ) -> ClosedRange<Date> {
        let lastDay = calendar.startOfDay(for: today)
        let firstDay = min(calendar.startOfDay(for: earliestDay), lastDay)
        let end = min(max(calendar.startOfDay(for: days.upperBound), firstDay), lastDay)
        let start = min(max(calendar.startOfDay(for: days.lowerBound), firstDay), end)
        return start...end
    }
}

/// The chosen dates under the range picker while Custom is selected. Tapping
/// it reopens the date pickers.
struct ProgressCustomRangeBar: View {
    let label: String
    let onEdit: () -> Void

    var body: some View {
        Button(action: onEdit) {
            HStack(spacing: 8) {
                Image(systemName: "calendar")
                    .font(.system(.subheadline, weight: .semibold))
                    .foregroundStyle(AppColors.calorie)

                Text(label)
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .monospacedDigit()
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
                    .frame(maxWidth: .infinity, alignment: .leading)

                Text("Edit")
                    .font(.system(.subheadline, design: .rounded, weight: .medium))
                    .foregroundStyle(AppColors.calorie)
            }
            .padding(.horizontal, 14)
            .frame(minHeight: 36)
            .contentShape(Rectangle())
            .progressCardStyle(cornerRadius: 14)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text("Custom Range", comment: "Progress: the range whose start and end dates the user picks."))
        .accessibilityValue(Text(label))
    }
}

/// Start and end date pickers for the Custom range. Each is bounded by the
/// other, so the start can never pass the end, and the end stops at today.
struct ProgressCustomRangeSheet: View {
    @Environment(\.dismiss) private var dismiss
    private let earliestDay: Date
    private let onApply: (ClosedRange<Date>) -> Void
    @State private var start: Date
    @State private var end: Date

    /// `earliestDay` is how far back the start may go: the first recorded data.
    init(days: ClosedRange<Date>, earliestDay: Date, onApply: @escaping (ClosedRange<Date>) -> Void) {
        // The pickers must be able to show the dates they open on.
        self.earliestDay = min(earliestDay, days.lowerBound)
        self.onApply = onApply
        _start = State(initialValue: days.lowerBound)
        _end = State(initialValue: days.upperBound)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    DatePicker("From", selection: $start, in: earliestDay...end, displayedComponents: .date)
                    DatePicker("To", selection: $end, in: start...max(end, .now), displayedComponents: .date)
                } footer: {
                    Text(
                        "Weight change, calories and averages are shown for these dates.",
                        comment: "Progress: note under the Custom range's start and end date pickers."
                    )
                }
            }
            .tint(AppColors.calorie)
            .navigationTitle(Text("Custom Range", comment: "Progress: the range whose start and end dates the user picks."))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") {
                        let calendar = Calendar.current
                        onApply(calendar.startOfDay(for: start)...calendar.startOfDay(for: end))
                        dismiss()
                    }
                }
            }
        }
        .presentationDetents([.medium])
    }
}
