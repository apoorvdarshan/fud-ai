import SwiftUI
import Charts

// MARK: - Trend chart plotting helpers (shared by Weight + Body Fat charts)

/// One plotted point on a trend chart — either a raw entry or the average of
/// a date bucket when the range is too dense to draw every reading.
private struct TrendPoint: Identifiable, Equatable {
    let date: Date
    let value: Double
    var id: Date { date }
}

/// Averages a date-sorted series into equal date buckets once it outgrows
/// `maxPoints`. Hundreds of raw readings drew every dot on top of its
/// neighbours and turned the line into a solid band — ~60 bucket averages
/// keep the trend shape readable. Sparse series pass through untouched.
private func downsampled(_ points: [TrendPoint], maxPoints: Int = 60) -> [TrendPoint] {
    guard let first = points.first?.date, let last = points.last?.date else { return points }
    let calendar = Calendar.current
    let spanDays = max(1, calendar.dateComponents([.day], from: first, to: last).day ?? 1)
    let rangeLimit: Int
    switch spanDays {
    case ...45: rangeLimit = 60
    case ...100: rangeLimit = 48
    case ...200: rangeLimit = 36
    case ...400: rangeLimit = 30
    default: rangeLimit = 24
    }
    let adaptiveLimit = min(maxPoints, rangeLimit)
    guard points.count > adaptiveLimit else { return points }
    let bucketDays = max(1, Int((Double(spanDays) / Double(adaptiveLimit)).rounded(.up)))
    var buckets: [Int: (dateSum: TimeInterval, valueSum: Double, count: Int)] = [:]
    for point in points {
        let day = calendar.dateComponents([.day], from: first, to: point.date).day ?? 0
        var bucket = buckets[day / bucketDays] ?? (0, 0, 0)
        bucket.dateSum += point.date.timeIntervalSince1970
        bucket.valueSum += point.value
        bucket.count += 1
        buckets[day / bucketDays] = bucket
    }
    return buckets.keys.sorted().map { index in
        let bucket = buckets[index]!
        return TrendPoint(
            date: Date(timeIntervalSince1970: bucket.dateSum / Double(bucket.count)),
            value: bucket.valueSum / Double(bucket.count)
        )
    }
}

/// The line for weight and body fat: the readings, the goal as a dashed line, and the value
/// under the finger while it is dragged sideways.
private struct TrendChart: View {
    /// Date-sorted readings in the unit shown.
    let readings: [TrendPoint]
    /// The smooth line over the readings, which are then drawn paler; empty for none.
    var trend: [TrendPoint] = []
    let goal: Double?
    /// The least room above and below the line.
    let margin: Double
    /// What the values are, for VoiceOver's chart details.
    let name: LocalizedStringKey
    let text: (Double) -> String
    @State private var inspectedPoint: TrendPoint?

    private var domain: ClosedRange<Double> {
        let values = readings.map(\.value) + (goal.map { [$0] } ?? [])
        guard let low = values.min(), let high = values.max() else { return 0...1 }
        let padding = max((high - low) * 0.15, margin)
        return max(0, low - padding)...(high + padding)
    }

    var body: some View {
        // What actually gets drawn: every entry for short ranges, bucket averages for dense
        // ones. Dots only render while there is air between them.
        let points = downsampled(readings)
        let trend = downsampled(trend)
        let readingColor = AppColors.calorie.opacity(trend.isEmpty ? 1 : 0.38)
        let domain = domain

        Chart {
            ForEach(points) { point in
                AreaMark(
                    x: .value("Date", point.date, unit: .day),
                    yStart: .value("Visible range minimum", domain.lowerBound),
                    yEnd: .value(name, point.value)
                )
                .foregroundStyle(
                    LinearGradient(
                        colors: [AppColors.calorie.opacity(0.14), AppColors.calorie.opacity(0)],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                )
                .interpolationMethod(.catmullRom)

                LineMark(
                    x: .value("Date", point.date, unit: .day),
                    y: .value(name, point.value),
                    series: .value("Line", "Readings")
                )
                .foregroundStyle(readingColor)
                .interpolationMethod(.catmullRom)
                .lineStyle(StrokeStyle(lineWidth: trend.isEmpty ? 2.5 : 1.5, lineCap: .round, lineJoin: .round))

                if points.count <= 14 {
                    PointMark(
                        x: .value("Date", point.date, unit: .day),
                        y: .value(name, point.value)
                    )
                    .foregroundStyle(readingColor)
                    .symbolSize(trend.isEmpty ? 38 : 24)
                }
            }

            ForEach(trend) { point in
                LineMark(
                    x: .value("Date", point.date, unit: .day),
                    y: .value(name, point.value),
                    series: .value("Line", "Trend")
                )
                .foregroundStyle(AppColors.calorie)
                .interpolationMethod(.catmullRom)
                .lineStyle(StrokeStyle(lineWidth: 3, lineCap: .round, lineJoin: .round))
                .accessibilityHidden(true)
            }

            if let goal {
                RuleMark(y: .value("Goal", goal))
                    .foregroundStyle(.green.opacity(0.7))
                    .lineStyle(StrokeStyle(lineWidth: 1.5, dash: [6, 4]))
            }

            if let inspectedPoint {
                RuleMark(x: .value("Selected date", inspectedPoint.date.middleOfDay))
                    .foregroundStyle(AppColors.calorie.opacity(0.6))
                    .lineStyle(StrokeStyle(lineWidth: 1.25, dash: [3, 3]))

                PointMark(
                    x: .value("Selected date", inspectedPoint.date, unit: .day),
                    y: .value(name, inspectedPoint.value)
                )
                .foregroundStyle(.primary)
                .symbolSize(115)

                PointMark(
                    x: .value("Selected date", inspectedPoint.date, unit: .day),
                    y: .value(name, inspectedPoint.value)
                )
                .foregroundStyle(AppColors.calorie)
                .symbolSize(52)
            }
        }
        .chartYScale(domain: domain)
        .progressChartAxes(dates: readings.map(\.date))
        .chartOverlay { proxy in
            GeometryReader { geometry in
                let plotFrame = proxy.plotFrame.map { geometry[$0] }

                ZStack(alignment: .topLeading) {
                    Color.clear
                        .contentShape(Rectangle())
                        .horizontalScrub { location in
                            guard let plotFrame else { return }
                            inspect(at: location.x - plotFrame.minX, proxy: proxy, points: points)
                        } onEnded: {
                            withAnimation(.easeOut(duration: 0.16)) {
                                inspectedPoint = nil
                            }
                        }

                    if let inspectedPoint,
                       let plotFrame,
                       let pointX = proxy.position(forX: inspectedPoint.date.middleOfDay),
                       let pointY = proxy.position(forY: inspectedPoint.value) {
                        ProgressChartBubble(date: inspectedPoint.date, value: text(inspectedPoint.value))
                            .fixedSize()
                            .position(
                                x: min(max(plotFrame.minX + pointX, plotFrame.minX + 56), plotFrame.maxX - 56),
                                // At the top, or under a point it would cover there.
                                y: plotFrame.minY + (pointY < 64 ? pointY + 42 : 26)
                            )
                            .transition(.opacity.combined(with: .scale(scale: 0.94)))
                    }
                }
            }
        }
        .animation(.snappy(duration: 0.16), value: inspectedPoint?.date)
    }

    private func inspect(at plotX: CGFloat, proxy: ChartProxy, points: [TrendPoint]) {
        guard let date: Date = proxy.value(atX: plotX), !points.isEmpty else { return }
        let nearest = points.min {
            abs($0.date.middleOfDay.timeIntervalSince(date))
                < abs($1.date.middleOfDay.timeIntervalSince(date))
        }
        guard let nearest, nearest != inspectedPoint else { return }

        inspectedPoint = nearest
        AppHaptics.selection()
    }
}

/// The current reading, the goal, and the change and average over `readings`.
private func trendStats(
    _ readings: [TrendPoint],
    current: Double?,
    goal: Double?,
    text: (Double) -> String
) -> [(label: String, value: String)] {
    var stats: [(label: String, value: String)] = []
    if let current { stats.append(("Current", text(current))) }
    if let goal { stats.append(("Goal", text(goal))) }
    let change = (readings.last?.value ?? 0) - (readings.first?.value ?? 0)
    stats.append(("Net Change", (change > 0 ? "+" : "") + text(change)))
    let average = readings.reduce(0) { $0 + $1.value } / Double(max(readings.count, 1))
    stats.append(("Average", text(average)))
    return stats
}

/// The Log button in a card's title line.
private struct TrendLogButton: View {
    let title: LocalizedStringKey
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Label(title, systemImage: "plus.circle.fill")
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .foregroundStyle(AppColors.calorie)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        // The full touch height without a taller title line.
        .padding(.vertical, -12)
    }
}

/// A card's title and what logs its next value; under the title at the largest text sizes.
/// A weigh-in from the scale logs both weight and body fat.
private struct TrendCardHeader: View {
    let title: String
    let logTitle: LocalizedStringKey
    let onLog: () -> Void
    @State private var showsBluetoothScale = false
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let isStacked = typeSize.isAccessibilitySize
        let layout = isStacked
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 18)) : AnyLayout(HStackLayout(spacing: 12))
        layout {
            AppCardHeader(title: title)
                .fixedSize(horizontal: !isStacked, vertical: false)
                .layoutPriority(2)
            // The title and the log button take the room they need; From Scale, there
            // only while the scale is turned on, has what is left for its words.
            HStack(spacing: 14) {
                BluetoothScaleLogButton { showsBluetoothScale = true }
                TrendLogButton(title: logTitle, action: onLog)
                    .layoutPriority(1)
            }
            .frame(maxWidth: .infinity, alignment: isStacked ? .leading : .trailing)
        }
        .sheet(isPresented: $showsBluetoothScale) {
            BluetoothScaleWeighInSheet()
        }
    }
}

// MARK: - Weight

struct WeightChartSection: View {
    /// The weigh-ins in the range shown.
    let weightEntries: [WeightEntry]
    /// All weigh-ins: the trend at the edge of the range counts those just outside it.
    let allEntries: [WeightEntry]
    /// Today's weigh-in went the wrong way, and it is probably water.
    let jump: WeightJump?
    let goalWeightKg: Double?
    let currentWeightKg: Double?
    let onLogWeight: () -> Void
    @AppStorage("weightUnit") private var weightUnitRaw = "lbs"

    private var useMetric: Bool { weightUnitRaw == "kg" }

    private func displayWeight(_ kg: Double) -> Double {
        useMetric ? kg : kg * 2.20462
    }

    private func text(_ value: Double) -> String {
        String(format: "%.1f %@", value, useMetric ? "kg" : "lbs")
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            TrendCardHeader(title: String(localized: "Weight"), logTitle: "Log Weight", onLog: onLogWeight)

            if weightEntries.isEmpty {
                // Weigh-ins outside this range still exist: say so instead of asking for a first one.
                AppEmptyState(
                    systemImage: "scalemass.fill",
                    color: AppColors.body,
                    title: currentWeightKg == nil
                        ? String(localized: "Log your first weight to see trends")
                        : String(localized: "No weigh-ins in this period", table: WeightForecastText.table,
                                 comment: "Progress weight chart: there are weigh-ins, but none in the selected range.")
                )
            } else {
                let readings = weightEntries.sorted { $0.date < $1.date }
                    .map { TrendPoint(date: $0.date, value: displayWeight($0.weightKg)) }
                let goal = goalWeightKg.map(displayWeight)

                StatColumns(trendStats(readings, current: currentWeightKg.map(displayWeight), goal: goal, text: text))
                if let jump { jumpNote(jump) }

                let trend = trend(readings)
                TrendChart(readings: readings, trend: trend, goal: goal, margin: 2, name: "Weight", text: text)
                if !trend.isEmpty { legend }
            }
        }
        .appCard()
    }

    /// The trend line on the days shown; none for a single one.
    private func trend(_ readings: [TrendPoint]) -> [TrendPoint] {
        guard let first = readings.first?.date, let last = readings.last?.date else { return [] }
        let line = WeightTrendLine.line(allEntries).filter { $0.date >= first && $0.date <= last }
        return line.count < 2 ? [] : line.map { TrendPoint(date: $0.date, value: displayWeight($0.kg)) }
    }

    private var legend: some View {
        HStack(spacing: 14) {
            legendItem(width: 3, opacity: 1, Text("Trend", tableName: WeightForecastText.table,
                                                  comment: "Progress weight chart legend: the smooth line that evens out daily ups and downs."))
            legendItem(width: 1.5, opacity: 0.38, Text("Weigh-ins", tableName: WeightForecastText.table,
                                                       comment: "Progress weight chart legend: the pale line through the readings themselves."))
        }
        .font(.system(.caption, design: .rounded))
        .foregroundStyle(.secondary)
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("progress.weight.legend")
    }

    private func legendItem(width: CGFloat, opacity: Double, _ text: Text) -> some View {
        HStack(spacing: 5) {
            Capsule().fill(AppColors.calorie.opacity(opacity)).frame(width: 14, height: width).accessibilityHidden(true)
            text
        }
    }

    /// Why the scale jumped although the food doesn't explain it.
    private func jumpNote(_ jump: WeightJump) -> some View {
        let change = text(displayWeight(abs(jump.changeKg)))
        let isUp = jump.changeKg > 0
        return HStack(alignment: .top, spacing: 12) {
            AppIconTile("drop.fill", color: AppColors.water)
            VStack(alignment: .leading, spacing: 3) {
                Group {
                    switch (isUp, jump.days == 1) {
                    case (true, true):
                        Text("Up \(change) since yesterday", tableName: WeightForecastText.table,
                             comment: "Progress weight card: today's weigh-in is this much over yesterday's, like 0.8 kg.")
                    case (true, false):
                        Text("Up \(change) since your last weigh-in", tableName: WeightForecastText.table,
                             comment: "Progress weight card: today's weigh-in is this much over the one a few days ago, like 0.8 kg.")
                    case (false, true):
                        Text("Down \(change) since yesterday", tableName: WeightForecastText.table,
                             comment: "Progress weight card: today's weigh-in is this much under yesterday's, like 0.8 kg.")
                    case (false, false):
                        Text("Down \(change) since your last weigh-in", tableName: WeightForecastText.table,
                             comment: "Progress weight card: today's weigh-in is this much under the one a few days ago, like 0.8 kg.")
                    }
                }
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                Group {
                    if !jump.foodOpposes {
                        Text("That's more than your food explains. Most of it is probably water, not fat.", tableName: WeightForecastText.table,
                             comment: "Progress weight card, under a sudden change: the food logged since the last weigh-in explains less than half of it.")
                    } else if isUp {
                        Text("You ate less than you burn, so this is probably water, not fat. Salt, carbs and hard training can hold water for a few days.",
                             tableName: WeightForecastText.table,
                             comment: "Progress weight card, under a sudden gain: the food logged since the last weigh-in was under maintenance.")
                    } else {
                        Text("You ate more than you burn, so this is probably water, not fat.", tableName: WeightForecastText.table,
                             comment: "Progress weight card, under a sudden loss: the food logged since the last weigh-in was over maintenance.")
                    }
                }
                .font(.system(.footnote, design: .rounded))
                .foregroundStyle(.secondary)
            }
            .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("progress.weight.jump")
    }
}

// MARK: - Body Fat

/// Visual twin of WeightChartSection for body-fat % readings. The goal value is purely
/// visual — it never enters BMR / TDEE / macro math.
struct BodyFatChartSection: View {
    let entries: [BodyFatEntry]
    let goalBodyFatFraction: Double?
    let currentBodyFatFraction: Double?
    let onLogBodyFat: () -> Void

    private func text(_ percent: Double) -> String { String(format: "%.1f%%", percent) }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            TrendCardHeader(title: String(localized: "Body Fat"), logTitle: "Log Body Fat", onLog: onLogBodyFat)

            if entries.isEmpty {
                AppEmptyState(
                    systemImage: "percent",
                    color: AppColors.body,
                    title: String(localized: "Log your first body fat % to see trends")
                )
            } else {
                let readings = entries.sorted { $0.date < $1.date }
                    .map { TrendPoint(date: $0.date, value: $0.bodyFatFraction * 100) }
                let goal = goalBodyFatFraction.map { $0 * 100 }

                StatColumns(trendStats(readings, current: currentBodyFatFraction.map { $0 * 100 }, goal: goal, text: text))
                TrendChart(readings: readings, goal: goal, margin: 1, name: "Body Fat", text: text)
            }
        }
        .appCard()
    }
}
