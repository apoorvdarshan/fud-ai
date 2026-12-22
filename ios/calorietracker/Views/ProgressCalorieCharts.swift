import SwiftUI
import Charts

// MARK: - Calorie Chart Section

/// The period's calorie deficit or surplus added up day by day, with what it
/// amounts to in body fat and how much is left to the goal weight.
struct CumulativeBalanceSection: View {
    let dailyCalories: [(date: Date, calories: Int)]
    let profile: UserProfile
    let currentKg: Double?
    @Environment(FoodStore.self) private var foodStore: FoodStore?
    @Environment(WeightStore.self) private var weightStore: WeightStore?
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @AppStorage(WeightUnit.storageKey) private var weightUnit = WeightUnit.kg.rawValue
    @Environment(BodyFatStore.self) private var bodyFatStore: BodyFatStore?
    @AppStorage("maintenanceHistory") private var historyData = Data()
    @State private var maintenanceByDay: [Date: Int] = [:]
    /// The day under the finger while it is dragged across the chart.
    @State private var inspectedDay: Date?

    private var balance: CumulativeEnergyBalance {
        CumulativeEnergyBalance.build(
            dailyCalories: dailyCalories,
            // Every counted day has its own maintenance by the time the card shows; this is
            // only the figure for a period with nothing logged, as Home has it today.
            maintenance: profile.planMaintenance ?? profile.maintenanceBreakdown.maintenanceCalories,
            goal: profile.goal, currentKg: currentKg, goalKg: profile.goalWeightKg,
            maintenanceByDay: maintenanceByDay
        )
    }

    private func weight(_ kg: Double) -> String {
        weightUnit == WeightUnit.lbs.rawValue
            ? (kg * 2.20462).formatted(.number.precision(.fractionLength(1))) + " lb"
            : kg.formatted(.number.precision(.fractionLength(1))) + " kg"
    }

    /// Each logged day's maintenance is in, so no day is counted against an old estimate.
    private var hasEveryDaysMaintenance: Bool {
        dailyCalories.allSatisfy { $0.calories <= 0 || maintenanceByDay[$0.date] != nil }
    }

    var body: some View {
        let balance = balance
        if balance.daysCounted >= 2, let latest = balance.points.last {
            // Looked up in the balance as it is now, so a maintenance estimate that
            // arrives mid-drag cannot leave the old total on screen.
            let inspected = balance.points.first { $0.date == inspectedDay }

            VStack(alignment: .leading, spacing: 12) {
                // The card is always laid out for the period's total. An inspected day is
                // drawn over it, so its date cannot wrap the text and move the chart
                // under the finger.
                header(for: latest, showsDate: false)
                    .opacity(inspected == nil ? 1 : 0)
                    .accessibilityHidden(inspected != nil)
                    .overlay(alignment: .topLeading) {
                        if let inspected {
                            header(for: inspected, showsDate: true)
                        }
                    }
                Chart {
                    ForEach(balance.points, id: \.date) { point in
                        AreaMark(x: .value("Day", point.date), y: .value("Total", energyUnit.displayValue(kcal: point.total)))
                            .foregroundStyle(AppColors.calorie.opacity(0.12))
                        LineMark(x: .value("Day", point.date), y: .value("Total", energyUnit.displayValue(kcal: point.total)))
                            .foregroundStyle(AppColors.calorie)
                            .interpolationMethod(.monotone)
                    }

                    if let inspected {
                        RuleMark(x: .value("Selected date", inspected.date))
                            .foregroundStyle(AppColors.calorie.opacity(0.6))
                            .lineStyle(StrokeStyle(lineWidth: 1.25, dash: [3, 3]))

                        PointMark(
                            x: .value("Selected date", inspected.date),
                            y: .value("Total", energyUnit.displayValue(kcal: inspected.total))
                        )
                        .foregroundStyle(.primary)
                        .symbolSize(115)

                        PointMark(
                            x: .value("Selected date", inspected.date),
                            y: .value("Total", energyUnit.displayValue(kcal: inspected.total))
                        )
                        .foregroundStyle(AppColors.calorie)
                        .symbolSize(52)
                    }
                }
                .chartYAxis { AxisMarks(position: .trailing) }
                .frame(height: 140)
                .chartOverlay { proxy in
                    GeometryReader { geometry in
                        let plotFrame = proxy.plotFrame.map { geometry[$0] }

                        Color.clear
                            .contentShape(Rectangle())
                            .horizontalScrub { location in
                                guard let plotFrame else { return }
                                inspectDay(at: location.x - plotFrame.minX, proxy: proxy, in: balance)
                            } onEnded: {
                                withAnimation(.easeOut(duration: 0.16)) {
                                    inspectedDay = nil
                                }
                            }
                    }
                }
                .animation(.snappy(duration: 0.16), value: inspectedDay)
                .onChange(of: dailyCalories.map(\.date)) { _, _ in
                    inspectedDay = nil
                }
                .opacity(hasEveryDaysMaintenance ? 1 : 0)
                .accessibilityIdentifier("progress.cumulativeBalance.chart")
                if let remaining = balance.remainingToGoal {
                    Text("\(energyUnit.format(kcal: remaining)) more to reach your goal weight")
                        .font(.system(.subheadline, design: .rounded, weight: .medium))
                }
                Text("Average maintenance on days with food logged: \(energyUnit.format(kcal: balance.maintenance)).")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            // Until each day has its own maintenance the figures would use a stand-in, so
            // the card keeps its place but shows none of them.
            .redacted(reason: hasEveryDaysMaintenance ? [] : .placeholder)
            .padding()
            .progressCardStyle()
            .accessibilityIdentifier("progress.cumulativeBalance")
            .task(id: maintenanceKey) {
                guard let foodStore, let weightStore else { return }
                let history = (try? JSONDecoder().decode([MaintenanceRecord].self, from: historyData)) ?? []
                let foods = foodStore.loggedEntries, weights = weightStore.entries, bodyFat = bodyFatStore?.entries ?? []
                var values: [Date: Int] = [:]
                for day in dailyCalories where day.calories > 0 {
                    if Task.isCancelled { return }
                    let planned = Calendar.current.isDateInToday(day.date) ? profile.planMaintenance : nil
                    if let saved = planned ?? MaintenanceRecord.effective(in: history, on: day.date)?.calories {
                        values[day.date] = saved
                    } else {
                        values[day.date] = MaintenanceRecord.reconstructedCalories(
                            on: day.date, foods: foods, weights: weights, bodyFat: bodyFat, profile: profile
                        )
                        await Task.yield()
                    }
                }
                if !Task.isCancelled { maintenanceByDay = values }
            }
        }
    }

    private var maintenanceKey: String {
        let inputs = "\(foodStore?.loggedRevision ?? "")-\(EmpiricalMaintenance.signature(of: weightStore?.entries ?? []))-\(bodyFatStore?.entriesRevision ?? 0)"
        return "\(inputs)-\(profile.tdee)-\(profile.planMaintenance ?? 0)-\(historyData.hashValue)-\(dailyCalories.map(\.date).hashValue)"
    }

    /// The card's headline for a running total: the period's, or the total up to the
    /// day being inspected, which also carries that day's date.
    private func header(for point: CumulativeEnergyBalance.Point, showsDate: Bool) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text(point.total >= 0 ? "Total Deficit" : "Total Surplus")
                    .font(.system(.headline, design: .rounded, weight: .semibold))
                Spacer()
                Text(energyUnit.format(kcal: abs(point.total)))
                    .font(.system(.headline, design: .rounded, weight: .semibold))
                    .foregroundStyle(AppColors.calorie)
                    .monospacedDigit()
            }
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                // Beside a date the line shrinks before it would lose its end.
                Text("About \(weight(abs(point.equivalentKg))) of body fat")
                    .font(.system(.subheadline, design: .rounded))
                    .foregroundStyle(.secondary)
                    .lineLimit(showsDate ? 1 : nil)
                    .minimumScaleFactor(showsDate ? 0.7 : 1)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if showsDate {
                    Text(point.date.formatted(date: .abbreviated, time: .omitted))
                        .font(.system(.subheadline, design: .rounded, weight: .medium))
                        .monospacedDigit()
                        .lineLimit(1)
                        .layoutPriority(1)
                }
            }
        }
    }

    private func inspectDay(at plotX: CGFloat, proxy: ChartProxy, in balance: CumulativeEnergyBalance) {
        guard let date: Date = proxy.value(atX: plotX),
              let nearest = balance.point(nearest: date),
              nearest.date != inspectedDay else { return }

        inspectedDay = nearest.date
        AppHaptics.selection()
    }
}

struct CalorieChartSection: View {
    let dailyCalories: [(date: Date, calories: Int)]
    let calorieGoal: Int
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @State private var selectedDay: Date?
    /// True while a sideways drag scrubs the bars (and clears on release); a page
    /// scroll that starts on the chart leaves a tap-pinned value alone.
    @State private var isScrubbing = false

    private var selectedItem: (date: Date, calories: Int)? {
        guard let selectedDay else { return nil }
        return dailyCalories.first { $0.date == selectedDay }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Calories")
                    .font(.system(.headline, design: .rounded, weight: .semibold))
                Spacer()
                if !dailyCalories.isEmpty {
                    let avg = dailyCalories.reduce(0) { $0 + $1.calories } / max(dailyCalories.count, 1)
                    Text("Avg: \(energyUnit.format(kcal: avg))")
                        .font(.system(.subheadline, design: .rounded, weight: .medium))
                        .foregroundStyle(.secondary)
                }
            }

            if dailyCalories.isEmpty {
                emptyState(String(localized: "No food logged yet"))
            } else {
                let selected = selectedItem

                Chart {
                    ForEach(dailyCalories, id: \.date) { item in
                        BarMark(
                            x: .value("Date", item.date, unit: .day),
                            y: .value("Calories", energyUnit.displayValue(kcal: item.calories))
                        )
                        .foregroundStyle(
                            LinearGradient(colors: AppColors.calorieGradient, startPoint: .bottom, endPoint: .top)
                        )
                        .opacity(selected == nil || selected?.date == item.date ? 1 : 0.4)
                        .cornerRadius(4)
                    }

                    RuleMark(y: .value("Goal", energyUnit.displayValue(kcal: calorieGoal)))
                        .foregroundStyle(AppColors.calorie.opacity(0.6))
                        .lineStyle(StrokeStyle(lineWidth: 1.5, dash: [6, 4]))

                    if let selected {
                        RuleMark(x: .value("Selected date", Self.barCenter(for: selected.date)))
                            .foregroundStyle(AppColors.calorie.opacity(0.6))
                            .lineStyle(StrokeStyle(lineWidth: 1.25, dash: [3, 3]))
                    }
                }
                .chartXAxis {
                    AxisMarks(values: .stride(by: .day, count: calorieXStride)) { _ in
                        AxisGridLine(stroke: StrokeStyle(lineWidth: 0.6, dash: [3, 4]))
                            .foregroundStyle(Color.primary.opacity(0.11))
                        AxisValueLabel(format: .dateTime.month(.abbreviated).day())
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
                .chartOverlay { proxy in
                    GeometryReader { geometry in
                        let plotFrame = proxy.plotFrame.map { geometry[$0] }

                        ZStack(alignment: .topLeading) {
                            // Tap pins a day's value; a clearly horizontal drag scrubs
                            // across bars. Other drags are the page scroll: they neither
                            // move nor clear the selection.
                            Color.clear
                                .contentShape(Rectangle())
                                .simultaneousGesture(
                                    SpatialTapGesture()
                                        .onEnded { value in
                                            guard let plotFrame,
                                                  let day = nearestDay(at: value.location.x - plotFrame.minX, proxy: proxy)
                                            else { return }
                                            if day == selected?.date {
                                                selectedDay = nil
                                            } else {
                                                selectedDay = day
                                                AppHaptics.selection()
                                            }
                                        }
                                )
                                .horizontalScrub { location in
                                    isScrubbing = true
                                    guard let plotFrame,
                                          let day = nearestDay(at: location.x - plotFrame.minX, proxy: proxy),
                                          day != selectedDay else { return }
                                    selectedDay = day
                                    AppHaptics.selection()
                                } onEnded: {
                                    // A scrub clears its day when it ends; a tap keeps the pinned one.
                                    guard isScrubbing else { return }
                                    isScrubbing = false
                                    withAnimation(.easeOut(duration: 0.16)) {
                                        selectedDay = nil
                                    }
                                }

                            if let selected,
                               let plotFrame,
                               let barX = proxy.position(forX: Self.barCenter(for: selected.date)) {
                                calorieInspectorLabel(for: selected)
                                    .fixedSize()
                                    .position(
                                        x: min(max(plotFrame.minX + barX, plotFrame.minX + 56), plotFrame.maxX - 56),
                                        y: plotFrame.minY + 26
                                    )
                                    .transition(.opacity.combined(with: .scale(scale: 0.94)))
                            }
                        }
                    }
                }
                .animation(.snappy(duration: 0.16), value: selectedDay)
                .onChange(of: dailyCalories.map(\.date)) { _, _ in
                    selectedDay = nil
                }
            }
        }
        .padding()
        .progressCardStyle()
    }

    /// Whether a drag's first movement is clearly sideways (well over its
    /// vertical travel) rather than the start of a page scroll. Used by every
    /// Progress chart's scrub.
    static func isClearlyHorizontal(_ translation: CGSize) -> Bool {
        abs(translation.width) > abs(translation.height) * 1.5
    }

    /// Bars are binned by day, so their visual centre is midday.
    private static func barCenter(for day: Date) -> Date {
        Calendar.current.date(byAdding: .hour, value: 12, to: day) ?? day
    }

    private func nearestDay(at plotX: CGFloat, proxy: ChartProxy) -> Date? {
        guard let date: Date = proxy.value(atX: plotX) else { return nil }
        return dailyCalories.min {
            abs(Self.barCenter(for: $0.date).timeIntervalSince(date))
                < abs(Self.barCenter(for: $1.date).timeIntervalSince(date))
        }?.date
    }

    @ViewBuilder
    private func calorieInspectorLabel(for item: (date: Date, calories: Int)) -> some View {
        VStack(spacing: 1) {
            Text(item.date.formatted(date: .abbreviated, time: .omitted))
                .font(.system(.caption2, design: .rounded, weight: .medium))
                .foregroundStyle(.secondary)
            Text(energyUnit.format(kcal: item.calories))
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

    private var calorieXStride: Int {
        let count = dailyCalories.count
        if count <= 7 { return 1 }
        if count <= 30 { return 5 }
        if count <= 90 { return 14 }
        if count <= 180 { return 30 }
        return 60
    }
}
