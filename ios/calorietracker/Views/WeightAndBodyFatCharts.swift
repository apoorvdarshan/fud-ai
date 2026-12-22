import SwiftUI
import Charts

// MARK: - Weight Chart Section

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

/// X-axis policy for the trend charts. Strides derive from the plotted DATE
/// SPAN — the old entry-count strides collapsed once users logged multiple
/// readings per day (506 entries over 2 years still picked a 60-day stride
/// and mashed the "All" labels into each other). Labels pick up the year
/// whenever a longer range crosses a calendar-year boundary, so "going back
/// into 2025" reads "Sep 2025" instead of an ambiguous "Sep 20".
private struct TrendXAxis {
    private let spanDays: Int
    private let showsYear: Bool

    init(first: Date?, last: Date?) {
        guard let first, let last else {
            spanDays = 1
            showsYear = false
            return
        }
        spanDays = max(1, Calendar.current.dateComponents([.day], from: first, to: last).day ?? 1)
        showsYear = spanDays > 150
            && !Calendar.current.isDate(first, equalTo: last, toGranularity: .year)
    }

    var strideDays: Int {
        if showsYear { return max(75, spanDays / 4) }
        if spanDays <= 8 { return 1 }
        if spanDays <= 35 { return 5 }
        if spanDays <= 100 { return 14 }
        if spanDays <= 200 { return 30 }
        return 60
    }

    var labelFormat: Date.FormatStyle {
        showsYear ? .dateTime.month(.abbreviated).year() : .dateTime.month(.abbreviated).day()
    }
}

struct WeightChartSection: View {
    let weightEntries: [WeightEntry]
    let goalWeightKg: Double?
    let currentWeightKg: Double?
    let onLogWeight: () -> Void
    @AppStorage("weightUnit") private var weightUnitRaw = "lbs"
    @State private var inspectedPoint: TrendPoint?
    @State private var showsBluetoothScale = false

    private var useMetric: Bool { weightUnitRaw == "kg" }

    private func displayWeight(_ kg: Double) -> Double {
        useMetric ? kg : kg * 2.20462
    }

    private var unit: String { useMetric ? "kg" : "lbs" }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                Text("Weight")
                    .font(.system(.headline, design: .rounded, weight: .semibold))
                    .layoutPriority(2)
                // The title and Log Weight take the room they need; From Scale, there
                // only while the scale is turned on, has what is left for its words.
                HStack(spacing: 14) {
                    BluetoothScaleLogButton { showsBluetoothScale = true }
                    Button(action: onLogWeight) {
                        Label("Log Weight", systemImage: "plus.circle.fill")
                            .font(.system(.subheadline, design: .rounded, weight: .medium))
                            .foregroundStyle(AppColors.calorie)
                    }
                    .layoutPriority(1)
                }
                .frame(maxWidth: .infinity, alignment: .trailing)
            }

            if weightEntries.isEmpty {
                // Weigh-ins outside this range still exist: say so instead of asking for a first one.
                emptyState(currentWeightKg == nil
                    ? String(localized: "Log your first weight to see trends")
                    : String(localized: "No weigh-ins in this period", table: WeightForecastText.table,
                             comment: "Progress weight chart: there are weigh-ins, but none in the selected range."))
            } else {
                let chartPoints = plottedPoints

                HStack(spacing: 8) {
                    if let current = currentWeightKg {
                        StatBadge(label: "Current", value: String(format: "%.1f %@", displayWeight(current), unit))
                    }
                    if let goal = goalWeightKg {
                        StatBadge(label: "Goal", value: String(format: "%.1f %@", displayWeight(goal), unit))
                    }
                    StatBadge(label: "Net Change", value: formattedWeightChange)
                    StatBadge(label: "Average", value: formattedAverageWeight)
                }

                Chart {
                    ForEach(chartPoints) { point in
                        AreaMark(
                            x: .value("Date", point.date, unit: .day),
                            yStart: .value("Visible range minimum", weightYDomain.lowerBound),
                            yEnd: .value("Weight", point.value)
                        )
                        .foregroundStyle(
                            LinearGradient(
                                colors: [AppColors.calorie.opacity(0.12), AppColors.calorie.opacity(0.01)],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                        )
                        .interpolationMethod(.catmullRom)

                        LineMark(
                            x: .value("Date", point.date, unit: .day),
                            y: .value("Weight", point.value)
                        )
                        .foregroundStyle(AppColors.calorie)
                        .interpolationMethod(.catmullRom)
                        .lineStyle(StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))

                        if chartPoints.count <= 31 {
                            PointMark(
                                x: .value("Date", point.date, unit: .day),
                                y: .value("Weight", point.value)
                            )
                            .foregroundStyle(AppColors.calorie)
                            .symbolSize(38)
                        }
                    }

                    if let goalKg = goalWeightKg {
                        RuleMark(y: .value("Goal", displayWeight(goalKg)))
                            .foregroundStyle(.green.opacity(0.7))
                            .lineStyle(StrokeStyle(lineWidth: 1.5, dash: [6, 4]))
                    }

                    if let inspectedPoint {
                        RuleMark(x: .value("Selected date", inspectedPoint.date))
                            .foregroundStyle(AppColors.calorie.opacity(0.6))
                            .lineStyle(StrokeStyle(lineWidth: 1.25, dash: [3, 3]))

                        PointMark(
                            x: .value("Selected date", inspectedPoint.date, unit: .day),
                            y: .value("Selected weight", inspectedPoint.value)
                        )
                        .foregroundStyle(.primary)
                        .symbolSize(115)

                        PointMark(
                            x: .value("Selected date", inspectedPoint.date, unit: .day),
                            y: .value("Selected weight", inspectedPoint.value)
                        )
                        .foregroundStyle(AppColors.calorie)
                        .symbolSize(52)
                    }
                }
                .chartYScale(domain: weightYDomain)
                .chartXAxis {
                    AxisMarks(values: .stride(by: .day, count: xAxis.strideDays)) { _ in
                        AxisGridLine(stroke: StrokeStyle(lineWidth: 0.6, dash: [3, 4]))
                            .foregroundStyle(Color.primary.opacity(0.11))
                        AxisValueLabel(format: xAxis.labelFormat)
                            .foregroundStyle(Color.secondary)
                    }
                }
                .chartYAxis {
                    AxisMarks(position: .trailing, values: .automatic(desiredCount: 5)) {
                        AxisGridLine(stroke: StrokeStyle(lineWidth: 0.6))
                            .foregroundStyle(Color.primary.opacity(0.10))
                        AxisValueLabel()
                            .foregroundStyle(Color.secondary)
                    }
                }
                .chartPlotStyle { plotArea in
                    plotArea.background(
                        AppColors.calorie.opacity(0.025),
                        in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                    )
                }
                .frame(height: 190)
                .clipped()
                .chartOverlay { proxy in
                    GeometryReader { geometry in
                        let plotFrame = proxy.plotFrame.map { geometry[$0] }

                        ZStack(alignment: .topLeading) {
                            Color.clear
                                .contentShape(Rectangle())
                                .horizontalScrub { location in
                                    guard let plotFrame else { return }
                                    inspectWeight(at: location.x - plotFrame.minX, proxy: proxy, points: chartPoints)
                                } onEnded: {
                                    withAnimation(.easeOut(duration: 0.16)) {
                                        inspectedPoint = nil
                                    }
                                }

                            if let inspectedPoint,
                               let plotFrame,
                               let pointX = proxy.position(forX: inspectedPoint.date) {
                                weightInspectorLabel(for: inspectedPoint)
                                    .fixedSize()
                                    .position(
                                        x: min(max(plotFrame.minX + pointX, plotFrame.minX + 56), plotFrame.maxX - 56),
                                        y: plotFrame.minY + 26
                                    )
                                    .transition(.opacity.combined(with: .scale(scale: 0.94)))
                            }
                        }
                    }
                }
                .animation(.snappy(duration: 0.16), value: inspectedPoint?.date)
            }
        }
        .padding()
        .progressCardStyle()
        .sheet(isPresented: $showsBluetoothScale) {
            BluetoothScaleWeighInSheet()
        }
    }

    /// What actually gets drawn: every entry for short ranges, bucket
    /// averages for dense ones. Dots only render while each reading is
    /// still individually distinguishable.
    private var plottedPoints: [TrendPoint] {
        downsampled(sortedWeightEntries.map { TrendPoint(date: $0.date, value: displayWeight($0.weightKg)) })
    }

    private var xAxis: TrendXAxis {
        TrendXAxis(first: sortedWeightEntries.first?.date, last: sortedWeightEntries.last?.date)
    }

    private var weightYDomain: ClosedRange<Double> {
        var weights = weightEntries.map { displayWeight($0.weightKg) }
        if let goalKg = goalWeightKg { weights.append(displayWeight(goalKg)) }
        guard let minW = weights.min(), let maxW = weights.max() else { return 0...200 }
        let padding = max((maxW - minW) * 0.15, 2)
        return (minW - padding)...(maxW + padding)
    }

    private var sortedWeightEntries: [WeightEntry] {
        weightEntries.sorted { $0.date < $1.date }
    }

    private var netWeightChange: Double {
        guard let first = sortedWeightEntries.first,
              let last = sortedWeightEntries.last else { return 0 }
        return displayWeight(last.weightKg) - displayWeight(first.weightKg)
    }

    private var averageWeight: Double {
        let values = sortedWeightEntries.map { displayWeight($0.weightKg) }
        guard !values.isEmpty else { return 0 }
        return values.reduce(0, +) / Double(values.count)
    }

    private var formattedWeightChange: String {
        let sign = netWeightChange > 0 ? "+" : ""
        return String(format: "%@%.1f %@", sign, netWeightChange, unit)
    }

    private var formattedAverageWeight: String {
        String(format: "%.1f %@", averageWeight, unit)
    }

    private func inspectWeight(at plotX: CGFloat, proxy: ChartProxy, points: [TrendPoint]) {
        guard let date: Date = proxy.value(atX: plotX), !points.isEmpty else { return }
        let nearest = points.min {
            abs($0.date.timeIntervalSince(date)) < abs($1.date.timeIntervalSince(date))
        }
        guard let nearest, nearest != inspectedPoint else { return }

        inspectedPoint = nearest
        AppHaptics.selection()
    }

    @ViewBuilder
    private func weightInspectorLabel(for point: TrendPoint) -> some View {
        VStack(spacing: 1) {
            Text(point.date.formatted(date: .abbreviated, time: .omitted))
                .font(.system(.caption2, design: .rounded, weight: .medium))
                .foregroundStyle(.secondary)
            Text(String(format: "%.1f %@", point.value, unit))
                .font(.system(.subheadline, design: .rounded, weight: .bold))
                .foregroundStyle(.primary)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .stroke(AppColors.calorie.opacity(0.22), lineWidth: 0.75)
        }
        .shadow(color: .black.opacity(0.12), radius: 8, y: 3)
    }
}

// MARK: - Body Metrics Section (Weight / Body Fat toggle)

enum BodyMetric: String, CaseIterable, Identifiable {
    case weight, bodyFat
    var id: String { rawValue }
    var displayName: String {
        switch self {
        case .weight: LocalizedDisplayText.text("Weight", polish: "Waga")
        case .bodyFat: LocalizedDisplayText.text("Body Fat", polish: "Tkanka tłuszczowa")
        }
    }
}

/// Single card with a segmented Weight / Body Fat toggle at the top and the
/// matching chart below — replaces the two stacked cards. The toggle is only
/// rendered when both metrics are available; users without body-fat data see
/// the bare WeightChartSection (no toggle, identical to the v3.1 layout) so
/// nothing changes for users who never opted into body-fat tracking.
struct BodyMetricsSection: View {
    let weightEntries: [WeightEntry]
    let goalWeightKg: Double?
    let currentWeightKg: Double?
    let onLogWeight: () -> Void

    let bodyFatEntries: [BodyFatEntry]
    let goalBodyFatFraction: Double?
    let currentBodyFatFraction: Double?
    let onLogBodyFat: () -> Void

    /// True when the user has opted into body-fat tracking — drives whether
    /// the segmented toggle renders at all.
    let bodyFatAvailable: Bool

    @State private var metric: BodyMetric = .weight

    var body: some View {
        VStack(spacing: 10) {
            if bodyFatAvailable {
                Picker("Metric", selection: $metric.animation(.snappy)) {
                    ForEach(BodyMetric.allCases) { m in
                        Text(m.displayName).tag(m)
                    }
                }
                .pickerStyle(.segmented)
                .tint(AppColors.calorie)
            }

            // Render the active metric. Both children carry their own card
            // background, so the parent VStack just stacks them naturally.
            switch metric {
            case .weight:
                WeightChartSection(
                    weightEntries: weightEntries,
                    goalWeightKg: goalWeightKg,
                    currentWeightKg: currentWeightKg,
                    onLogWeight: onLogWeight
                )
                // Swipe right to flip to Body Fat (only when available).
                .gesture(
                    bodyFatAvailable
                        ? DragGesture(minimumDistance: 30)
                            .onEnded { value in
                                if value.translation.width < -50 {
                                    withAnimation(.snappy) { metric = .bodyFat }
                                }
                            }
                        : nil
                )
            case .bodyFat:
                BodyFatChartSection(
                    entries: bodyFatEntries,
                    goalBodyFatFraction: goalBodyFatFraction,
                    currentBodyFatFraction: currentBodyFatFraction,
                    onLogBodyFat: onLogBodyFat
                )
                // Swipe left to flip back to Weight.
                .gesture(
                    DragGesture(minimumDistance: 30)
                        .onEnded { value in
                            if value.translation.width > 50 {
                                withAnimation(.snappy) { metric = .weight }
                            }
                        }
                )
            }
        }
    }
}

// MARK: - Body Fat Chart Section

/// Visual twin of WeightChartSection for body-fat % readings. Goal line is
/// drawn as a dashed RuleMark in green if `goalBodyFatFraction` is set. The
/// goal value is purely visual — it never enters BMR / TDEE / macro math.
struct BodyFatChartSection: View {
    let entries: [BodyFatEntry]
    let goalBodyFatFraction: Double?
    let currentBodyFatFraction: Double?
    let onLogBodyFat: () -> Void
    @State private var inspectedPoint: TrendPoint?
    @State private var showsBluetoothScale = false

    private func displayPercent(_ fraction: Double) -> Double {
        fraction * 100
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                Text("Body Fat")
                    .font(.system(.headline, design: .rounded, weight: .semibold))
                    .layoutPriority(2)
                Spacer(minLength: 0)
                // The same weigh-in as on the weight card: it logs both.
                BluetoothScaleLogButton { showsBluetoothScale = true }
                Button(action: onLogBodyFat) {
                    Label("Log Body Fat", systemImage: "plus.circle.fill")
                        .font(.system(.subheadline, design: .rounded, weight: .medium))
                        .foregroundStyle(AppColors.calorie)
                }
                .layoutPriority(1)
            }
            .sheet(isPresented: $showsBluetoothScale) {
                BluetoothScaleWeighInSheet()
            }

            if entries.isEmpty {
                emptyState(String(localized: "Log your first body fat % to see trends"))
            } else {
                HStack(spacing: 8) {
                    if let current = currentBodyFatFraction {
                        StatBadge(label: "Current", value: String(format: "%.1f%%", displayPercent(current)))
                    }
                    if let goal = goalBodyFatFraction {
                        StatBadge(label: "Goal", value: String(format: "%.1f%%", displayPercent(goal)))
                    }
                    StatBadge(label: "Net Change", value: formattedBodyFatChange)
                    StatBadge(label: "Average", value: formattedAverageBodyFat)
                }

                Chart {
                    ForEach(plottedPoints) { point in
                        AreaMark(
                            x: .value("Date", point.date, unit: .day),
                            yStart: .value("Visible range minimum", bodyFatYDomain.lowerBound),
                            yEnd: .value("Body Fat", point.value)
                        )
                        .foregroundStyle(
                            LinearGradient(
                                colors: [AppColors.calorie.opacity(0.12), AppColors.calorie.opacity(0.01)],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                        )
                        .interpolationMethod(.catmullRom)

                        LineMark(
                            x: .value("Date", point.date, unit: .day),
                            y: .value("Body Fat", point.value)
                        )
                        .foregroundStyle(AppColors.calorie)
                        .interpolationMethod(.catmullRom)
                        .lineStyle(StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))

                        if showsPointMarks {
                            PointMark(
                                x: .value("Date", point.date, unit: .day),
                                y: .value("Body Fat", point.value)
                            )
                            .foregroundStyle(AppColors.calorie)
                            .symbolSize(38)
                        }
                    }

                    if let goalFraction = goalBodyFatFraction {
                        RuleMark(y: .value("Goal", displayPercent(goalFraction)))
                            .foregroundStyle(.green.opacity(0.7))
                            .lineStyle(StrokeStyle(lineWidth: 1.5, dash: [6, 4]))
                    }

                    if let inspectedPoint {
                        RuleMark(x: .value("Selected date", inspectedPoint.date))
                            .foregroundStyle(AppColors.calorie.opacity(0.6))
                            .lineStyle(StrokeStyle(lineWidth: 1.25, dash: [3, 3]))

                        PointMark(
                            x: .value("Selected date", inspectedPoint.date, unit: .day),
                            y: .value("Selected body fat", inspectedPoint.value)
                        )
                        .foregroundStyle(.primary)
                        .symbolSize(115)

                        PointMark(
                            x: .value("Selected date", inspectedPoint.date, unit: .day),
                            y: .value("Selected body fat", inspectedPoint.value)
                        )
                        .foregroundStyle(AppColors.calorie)
                        .symbolSize(52)
                    }
                }
                .chartYScale(domain: bodyFatYDomain)
                .chartXAxis {
                    AxisMarks(values: .stride(by: .day, count: xAxis.strideDays)) { _ in
                        AxisGridLine(stroke: StrokeStyle(lineWidth: 0.6, dash: [3, 4]))
                            .foregroundStyle(Color.primary.opacity(0.11))
                        AxisValueLabel(format: xAxis.labelFormat)
                            .foregroundStyle(Color.secondary)
                    }
                }
                .chartYAxis {
                    AxisMarks(position: .trailing, values: .automatic(desiredCount: 5)) {
                        AxisGridLine(stroke: StrokeStyle(lineWidth: 0.6))
                            .foregroundStyle(Color.primary.opacity(0.10))
                        AxisValueLabel()
                            .foregroundStyle(Color.secondary)
                    }
                }
                .chartPlotStyle { plotArea in
                    plotArea.background(
                        AppColors.calorie.opacity(0.025),
                        in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                    )
                }
                .frame(height: 190)
                .clipped()
                .chartOverlay { proxy in
                    GeometryReader { geometry in
                        let plotFrame = proxy.plotFrame.map { geometry[$0] }

                        ZStack(alignment: .topLeading) {
                            Color.clear
                                .contentShape(Rectangle())
                                .horizontalScrub { location in
                                    guard let plotFrame else { return }
                                    inspectBodyFat(at: location.x - plotFrame.minX, proxy: proxy, points: plottedPoints)
                                } onEnded: {
                                    withAnimation(.easeOut(duration: 0.16)) {
                                        inspectedPoint = nil
                                    }
                                }

                            if let inspectedPoint,
                               let plotFrame,
                               let pointX = proxy.position(forX: inspectedPoint.date) {
                                bodyFatInspectorLabel(for: inspectedPoint)
                                    .fixedSize()
                                    .position(
                                        x: min(max(plotFrame.minX + pointX, plotFrame.minX + 56), plotFrame.maxX - 56),
                                        y: plotFrame.minY + 26
                                    )
                                    .transition(.opacity.combined(with: .scale(scale: 0.94)))
                            }
                        }
                    }
                }
                .animation(.snappy(duration: 0.16), value: inspectedPoint?.date)
            }
        }
        .padding()
        .progressCardStyle()
    }

    /// Same plotting policy as WeightChartSection — raw entries for short
    /// ranges, bucket averages once the series gets dense, dots only while
    /// each reading is distinguishable.
    private var plottedPoints: [TrendPoint] {
        downsampled(sortedEntries.map { TrendPoint(date: $0.date, value: displayPercent($0.bodyFatFraction)) })
    }

    private var showsPointMarks: Bool { plottedPoints.count <= 31 }

    private var xAxis: TrendXAxis {
        TrendXAxis(first: sortedEntries.first?.date, last: sortedEntries.last?.date)
    }

    private var bodyFatYDomain: ClosedRange<Double> {
        var values = entries.map { displayPercent($0.bodyFatFraction) }
        if let goal = goalBodyFatFraction { values.append(displayPercent(goal)) }
        guard let minV = values.min(), let maxV = values.max() else { return 0...60 }
        let padding = max((maxV - minV) * 0.15, 1)
        return max(0, minV - padding)...(maxV + padding)
    }

    private var sortedEntries: [BodyFatEntry] {
        entries.sorted { $0.date < $1.date }
    }

    private var netBodyFatChange: Double {
        guard let first = sortedEntries.first,
              let last = sortedEntries.last else { return 0 }
        return displayPercent(last.bodyFatFraction) - displayPercent(first.bodyFatFraction)
    }

    private var averageBodyFat: Double {
        let values = sortedEntries.map { displayPercent($0.bodyFatFraction) }
        guard !values.isEmpty else { return 0 }
        return values.reduce(0, +) / Double(values.count)
    }

    private var formattedBodyFatChange: String {
        let sign = netBodyFatChange > 0 ? "+" : ""
        return String(format: "%@%.1f%%", sign, netBodyFatChange)
    }

    private var formattedAverageBodyFat: String {
        String(format: "%.1f%%", averageBodyFat)
    }

    private func inspectBodyFat(at plotX: CGFloat, proxy: ChartProxy, points: [TrendPoint]) {
        guard let date: Date = proxy.value(atX: plotX), !points.isEmpty else { return }
        let nearest = points.min {
            abs($0.date.timeIntervalSince(date)) < abs($1.date.timeIntervalSince(date))
        }
        guard let nearest, nearest != inspectedPoint else { return }

        inspectedPoint = nearest
        AppHaptics.selection()
    }

    @ViewBuilder
    private func bodyFatInspectorLabel(for point: TrendPoint) -> some View {
        VStack(spacing: 1) {
            Text(point.date.formatted(date: .abbreviated, time: .omitted))
                .font(.system(.caption2, design: .rounded, weight: .medium))
                .foregroundStyle(.secondary)
            Text(String(format: "%.1f%%", point.value))
                .font(.system(.subheadline, design: .rounded, weight: .bold))
                .foregroundStyle(.primary)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .stroke(AppColors.calorie.opacity(0.22), lineWidth: 0.75)
        }
        .shadow(color: .black.opacity(0.12), radius: 8, y: 3)
    }
}
