import Charts
import SwiftUI

/// The chart and records above an exercise's past lifts.
struct GymExerciseStatsSections: View {
    let stats: GymExerciseStats
    let unit: WeightUnit
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        if !stats.points.isEmpty {
            Section {
                VStack(alignment: .leading, spacing: 12) {
                    AppCardHeader(title: chartTitle)
                    chart
                    if stats.chart == .estimatedMax {
                        Text("The most you could probably lift once, worked out from weight and reps. Only sets of up to 12 reps count.", tableName: GymStats.table)
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                }
                .padding(.vertical, 6)
                .listRowBackground(AppColors.appCard)
            }
        }
        if !records.isEmpty {
            Section {
                ForEach(records, id: \.title) { record in
                    let layout = typeSize.isAccessibilitySize
                        ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4)) : AnyLayout(HStackLayout(spacing: 12))
                    layout {
                        name(record).frame(maxWidth: .infinity, alignment: .leading)
                        value(record).layoutPriority(1)
                    }
                    .padding(.vertical, 2)
                    .accessibilityElement(children: .combine)
                    .listRowBackground(AppColors.appCard)
                }
            } header: {
                Text("Records", tableName: GymStats.table)
            }
        }
    }

    private var chartTitle: String {
        stats.chart == .estimatedMax
            ? String(localized: "Estimated one-rep max", table: GymStats.table)
            : String(localized: "Most reps in a set", table: GymStats.table)
    }

    // MARK: - Records

    private struct Record {
        let title: String
        let value: String
        let date: Date
    }

    private var records: [Record] {
        var records: [Record] = []
        if let best = stats.heaviest {
            records.append(Record(title: String(localized: "Heaviest weight", table: GymStats.table), value: text(best.set), date: best.date))
        }
        if let best = stats.bestEstimated {
            records.append(Record(
                title: String(localized: "Best estimated one-rep max", table: GymStats.table),
                value: GymStats.weight(best.kg, unit: unit), date: best.date
            ))
        }
        if let best = stats.mostReps {
            records.append(Record(title: String(localized: "Most reps in a set", table: GymStats.table), value: text(best.set), date: best.date))
        }
        if let best = stats.bestVolume {
            records.append(Record(
                title: String(localized: "Most volume in a day", table: GymStats.table),
                value: GymStats.volume(best.kg, unit: unit), date: best.date
            ))
        }
        return records
    }

    /// "85 kg × 5", or "9 reps" without a weight.
    private func text(_ set: GymSet) -> String {
        guard let kg = set.weightKg else { return String(localized: "\(set.reps) reps") }
        return "\(GymStats.weight(kg, unit: unit)) × \(set.reps.formatted())"
    }

    private func name(_ record: Record) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(verbatim: record.title).font(.system(.body, design: .rounded, weight: .medium))
            Text(record.date, format: .dateTime.month(.abbreviated).day().year())
                .font(.system(.footnote, design: .rounded))
                .foregroundStyle(.secondary)
        }
    }

    private func value(_ record: Record) -> some View {
        Text(verbatim: record.value)
            .font(.system(.body, design: .rounded, weight: .bold))
            .monospacedDigit()
            .foregroundStyle(AppColors.calorie)
    }

    // MARK: - Chart

    private func shown(_ point: GymExerciseStats.Point) -> Double {
        stats.chart == .estimatedMax ? GymStats.displayValue(point.value, unit: unit) : point.value
    }

    private func spoken(_ point: GymExerciseStats.Point) -> String {
        stats.chart == .estimatedMax ? GymStats.weight(point.value, unit: unit) : String(localized: "\(Int(point.value)) reps")
    }

    private var chart: some View {
        let points = stats.points
        let days = points.map(\.date.middleOfDay)
        let first = days.first ?? .now, last = days.last ?? .now
        let margin = max(43_200, last.timeIntervalSince(first) * 0.03)
        return Chart(points) { point in
            LineMark(x: .value("Date", point.date.middleOfDay), y: .value("Amount", shown(point)))
                .interpolationMethod(.monotone)
                .foregroundStyle(AppColors.energyBurn)
                .accessibilityHidden(true)
            PointMark(x: .value("Date", point.date.middleOfDay), y: .value("Amount", shown(point)))
                .symbolSize(points.count > 26 ? 12 : 36)
                .foregroundStyle(AppColors.energyBurn)
                .accessibilityLabel(point.date.formatted(date: .abbreviated, time: .omitted))
                .accessibilityValue(spoken(point))
        }
        .chartXScale(domain: first.addingTimeInterval(-margin)...last.addingTimeInterval(margin))
        .chartYScale(domain: .automatic(includesZero: false, dataType: Double.self) { domain in
            // Days that are nearly the same would otherwise repeat a label on the axis.
            let values = points.map(shown)
            guard let low = values.min(), let high = values.max() else { return }
            domain += [max(0, (low + high) / 2 - 2.5), (low + high) / 2 + 2.5]
        })
        .progressChartAxes(dates: points.map(\.date))
        .accessibilityIdentifier("exercise.stats.chart")
    }
}
