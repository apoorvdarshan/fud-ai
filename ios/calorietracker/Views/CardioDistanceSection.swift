import Charts
import SwiftUI

/// Progress's Distance section: weekly distance and the pace or speed of each week, one sport at a time.
struct CardioDistanceSection: View {
    let dateRange: ClosedRange<Date>
    @Environment(StrengthWorkoutStore.self) private var workouts
    @Environment(ImportedHealthWorkoutStore.self) private var imported
    @AppStorage(HeightUnit.storageKey) private var heightUnit = HeightUnit.ftin
    @AppStorage("weekStartsOnMonday") private var weekStartsOnMonday = true
    @State private var chosen: CardioSport?

    private var isMetric: Bool { heightUnit == .cm }
    private var calendar: Calendar { WeeklyRecap.calendar(weekStartsOnMonday: weekStartsOnMonday) }

    var body: some View {
        let entries = CardioDistanceProgress.entries(
            plans: workouts.dayPlans, sessions: workouts.completedSessions, imported: imported.workouts
        )
        let sports = CardioDistanceProgress.sports(entries)
        if let sport = chosen.flatMap({ sports.contains($0) ? $0 : nil }) ?? sports.first {
            content(entries: entries, sport: sport, sports: sports)
        }
    }

    private func content(entries: [CardioDistanceEntry], sport: CardioSport, sports: [CardioSport]) -> some View {
        let weeks = CardioDistanceProgress.weeks(entries, sport: sport, in: dateRange, calendar: calendar)
        let comparison = CardioDistanceProgress.comparison(entries, sport: sport, calendar: calendar)
        return VStack(alignment: .leading, spacing: 12) {
            AppCardHeader(title: String(localized: "Distance", table: CardioDistance.table))

            if sports.count > 1 {
                ScrollView(.horizontal) {
                    HStack(spacing: 8) {
                        ForEach(sports) { option in
                            AppChip(
                                title: option.title, systemImage: option.icon, color: AppColors.energyBurn,
                                isSelected: option == sport
                            ) { chosen = option }
                        }
                    }
                }
                .scrollIndicators(.hidden)
            } else {
                Label(sport.title, systemImage: sport.icon)
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .foregroundStyle(AppColors.energyBurn)
            }

            StatColumns(stats(weeks, sport: sport, comparison: comparison))
            if let text = comparisonText(comparison, sport: sport) {
                note(text)
            }

            if weeks.isEmpty {
                AppEmptyState(
                    systemImage: sport.icon, color: AppColors.energyBurn,
                    title: String(localized: "No distance in this range", table: CardioDistance.table)
                )
            } else {
                distanceChart(weeks, sport: sport)
                note(String(localized: "Each bar is one week. Workouts you logged and imported ones both count. A workout that is in both counts once.", table: CardioDistance.table))
                if weeks.contains(where: { $0.timedSeconds > 0 }) {
                    AppCardHeader(title: averageTitle(sport)).padding(.top, 8)
                    rateChart(weeks, sport: sport)
                    if sport.rate != .speed {
                        note(String(localized: "Higher on this line is faster.", table: CardioDistance.table))
                    }
                }
            }
        }
        .appCard()
    }

    private func stats(
        _ weeks: [CardioDistanceWeek], sport: CardioSport, comparison: (thisWeek: Double, average: Double)
    ) -> [(label: String, value: String)] {
        var items: [(label: String, value: String)] = [
            (String(localized: "This week"), CardioDistance.distance(comparison.thisWeek, sport: sport, metric: isMetric)),
            (String(localized: "4-week average", table: CardioDistance.table), CardioDistance.distance(comparison.average, sport: sport, metric: isMetric)),
        ]
        if let rate = CardioDistance.rate(
            sport, meters: weeks.reduce(0) { $0 + $1.timedMeters }, seconds: weeks.reduce(0) { $0 + $1.timedSeconds }, metric: isMetric
        ) {
            items.append((averageTitle(sport), rate))
        }
        return items
    }

    private func averageTitle(_ sport: CardioSport) -> String {
        sport.rate == .speed
            ? String(localized: "Average speed", table: CardioDistance.table)
            : String(localized: "Average pace", table: CardioDistance.table)
    }

    private func comparisonText(_ comparison: (thisWeek: Double, average: Double), sport: CardioSport) -> String? {
        guard comparison.thisWeek > 0 || comparison.average > 0 else { return nil }
        let difference = comparison.thisWeek - comparison.average
        let unit = CardioDistance.unit(sport, metric: isMetric)
        guard !CardioDistance.input(abs(difference), unit: unit).isEmpty, CardioDistance.input(abs(difference), unit: unit) != "0" else {
            return String(localized: "The same as the average of the 4 weeks before", table: CardioDistance.table)
        }
        let amount = CardioDistance.distance(abs(difference), sport: sport, metric: isMetric)
        return difference > 0
            ? String(localized: "\(amount) more than the average of the 4 weeks before", table: CardioDistance.table)
            : String(localized: "\(amount) less than the average of the 4 weeks before", table: CardioDistance.table)
    }

    private func note(_ text: String) -> some View {
        Text(verbatim: text)
            .font(.system(.footnote, design: .rounded))
            .foregroundStyle(.secondary)
            .fixedSize(horizontal: false, vertical: true)
    }

    // MARK: - Charts

    private func distanceChart(_ weeks: [CardioDistanceWeek], sport: CardioSport) -> some View {
        let unit = CardioDistance.unit(sport, metric: isMetric)
        return Chart(weeks) { week in
            BarMark(
                x: .value("Week", week.start, unit: .weekOfYear, calendar: calendar),
                y: .value("Distance", week.meters / unit.meters),
                width: weeks.count > 4 ? .ratio(0.62) : .fixed(36)
            )
            .foregroundStyle(AppColors.energyBurn)
            .cornerRadius(4)
            .accessibilityLabel(weekName(week))
            .accessibilityValue(CardioDistance.distance(week.meters, sport: sport, metric: isMetric))
        }
        .modifier(CardioWeekAxes(weeks: weeks, calendar: calendar) { $0.formatted(.number.precision(.fractionLength(0...1))) })
    }

    private func rateChart(_ weeks: [CardioDistanceWeek], sport: CardioSport) -> some View {
        let points = weeks.compactMap { week in week.rate(sport.rate, metric: isMetric).map { (week: week, rate: $0) } }
        return Chart(points, id: \.week.id) { point in
            LineMark(
                x: .value("Week", point.week.start, unit: .weekOfYear, calendar: calendar),
                y: .value("Rate", point.rate)
            )
            .interpolationMethod(.monotone)
            .foregroundStyle(AppColors.energyBurn)
            PointMark(
                x: .value("Week", point.week.start, unit: .weekOfYear, calendar: calendar),
                y: .value("Rate", point.rate)
            )
            .symbolSize(points.count > 26 ? 12 : 36)
            .foregroundStyle(AppColors.energyBurn)
            .accessibilityLabel(weekName(point.week))
            .accessibilityValue("\(CardioDistance.rateText(sport.rate, value: point.rate)) \(CardioDistance.rateUnit(sport.rate, metric: isMetric))")
        }
        .chartYScale(domain: .automatic(includesZero: false, reversed: sport.rate != .speed, dataType: Double.self) { domain in
            // Weeks that are nearly the same would otherwise repeat a label on the axis.
            let rates = points.map(\.rate)
            guard let low = rates.min(), let high = rates.max() else { return }
            let margin = sport.rate == .speed ? 0.5 : 5
            domain += [(low + high) / 2 - margin, (low + high) / 2 + margin]
        })
        .modifier(CardioWeekAxes(weeks: weeks, calendar: calendar) { CardioDistance.rateText(sport.rate, value: $0) })
    }

    private func weekName(_ week: CardioDistanceWeek) -> String {
        week.start.formatted(date: .abbreviated, time: .omitted)
    }
}

/// The look of `progressChartAxes`, with a date under the middle of a week's bar.
private struct CardioWeekAxes: ViewModifier {
    let weeks: [CardioDistanceWeek]
    let calendar: Calendar
    let value: (Double) -> String

    private var end: Date {
        weeks.last.flatMap { calendar.date(byAdding: .weekOfYear, value: 1, to: $0.start) } ?? .now
    }

    private var middles: [Date] {
        let step = max(1, Int((Double(weeks.count) / 5).rounded(.up)))
        return stride(from: (step - 1) / 2, to: weeks.count, by: step).map { weeks[$0].start.addingTimeInterval(3.5 * 86_400) }
    }

    private var labelFormat: Date.FormatStyle {
        guard let first = weeks.first?.start, let last = weeks.last?.start, weeks.count > 22,
              !calendar.isDate(first, equalTo: last, toGranularity: .year)
        else { return .dateTime.month(.abbreviated).day() }
        return .dateTime.month(.abbreviated).year()
    }

    func body(content: Content) -> some View {
        content
            .chartXScale(domain: (weeks.first?.start ?? .now)...end)
            .chartXAxis {
                AxisMarks(values: middles) { mark in
                    AxisValueLabel(collisionResolution: .greedy(minimumSpacing: 5), horizontalSpacing: 0) {
                        if let middle = mark.as(Date.self) {
                            Text(calendar.dateInterval(of: .weekOfYear, for: middle)?.start ?? middle, format: labelFormat)
                                .visualEffect { label, geometry in label.offset(x: -geometry.size.width / 2) }
                        }
                    }
                    .foregroundStyle(Color.secondary)
                }
            }
            .chartYAxis {
                AxisMarks(position: .trailing, values: .automatic(desiredCount: 5)) { mark in
                    AxisGridLine(stroke: StrokeStyle(lineWidth: 0.6))
                        .foregroundStyle(Color.primary.opacity(0.10))
                    AxisValueLabel {
                        if let number = mark.as(Double.self) { Text(verbatim: value(number)) }
                    }
                    .foregroundStyle(Color.secondary)
                }
            }
            .chartTextSize()
            .frame(height: 170)
    }
}

extension CardioSport {
    /// The names imported workouts already have.
    var title: String {
        switch self {
        case .run: ImportedHealthWorkoutFormatting.localizedTitle("Running")
        case .walk: ImportedHealthWorkoutFormatting.localizedTitle("Walking")
        case .ride: ImportedHealthWorkoutFormatting.localizedTitle("Cycling")
        case .swim: ImportedHealthWorkoutFormatting.localizedTitle("Swimming")
        case .row: ImportedHealthWorkoutFormatting.localizedTitle("Rowing")
        case .other: String(localized: "Other")
        }
    }
}
