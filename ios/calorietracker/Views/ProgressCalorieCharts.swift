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
    @ScaledMetric(relativeTo: .subheadline) private var widerDateGap: CGFloat = 28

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
                // Laid out for the period and its highest and lowest day too, with a date
                // and room for a wider one, so no day under the finger can change the
                // height and move the chart.
                let reserved = [
                    latest,
                    balance.points.min { $0.total < $1.total } ?? latest,
                    balance.points.max { $0.total < $1.total } ?? latest
                ]
                ZStack(alignment: .topLeading) {
                    ForEach(reserved.indices, id: \.self) { header(for: reserved[$0], showsDate: true, gap: widerDateGap).hidden() }
                    header(for: inspected ?? latest, showsDate: inspected != nil)
                }
                Chart {
                    ForEach(balance.points, id: \.date) { point in
                        AreaMark(x: .value("Day", point.date, unit: .day), y: .value("Total", energyUnit.displayValue(kcal: point.total)))
                            .foregroundStyle(AppColors.calorie.opacity(0.12))
                            .interpolationMethod(.monotone)
                        LineMark(x: .value("Day", point.date, unit: .day), y: .value("Total", energyUnit.displayValue(kcal: point.total)))
                            .foregroundStyle(AppColors.calorie)
                            .interpolationMethod(.monotone)
                        if balance.points.count <= 14 {
                            PointMark(x: .value("Day", point.date, unit: .day), y: .value("Total", energyUnit.displayValue(kcal: point.total)))
                                .foregroundStyle(AppColors.calorie)
                                .symbolSize(38)
                        }
                    }

                    if let inspected {
                        RuleMark(x: .value("Selected date", inspected.date.middleOfDay))
                            .foregroundStyle(AppColors.calorie.opacity(0.6))
                            .lineStyle(StrokeStyle(lineWidth: 1.25, dash: [3, 3]))

                        PointMark(
                            x: .value("Selected date", inspected.date.middleOfDay),
                            y: .value("Total", energyUnit.displayValue(kcal: inspected.total))
                        )
                        .foregroundStyle(.primary)
                        .symbolSize(115)

                        PointMark(
                            x: .value("Selected date", inspected.date.middleOfDay),
                            y: .value("Total", energyUnit.displayValue(kcal: inspected.total))
                        )
                        .foregroundStyle(AppColors.calorie)
                        .symbolSize(52)
                    }
                }
                .progressChartAxes(dates: balance.points.map(\.date))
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
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                }
                Text("Average maintenance on days with food logged: \(energyUnit.format(kcal: balance.maintenance)).")
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            // Until each day has its own maintenance the figures would use a stand-in, so
            // the card keeps its place but shows none of them.
            .redacted(reason: hasEveryDaysMaintenance ? [] : .placeholder)
            .appCard()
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

    /// The card's headline for a running total and what it amounts to in body fat. A day
    /// being inspected has its date beside that or, without `gap` to spare, under it.
    private func header(for point: CumulativeEnergyBalance.Point, showsDate: Bool, gap: CGFloat = 8) -> some View {
        let bodyFat = Text("About \(weight(abs(point.equivalentKg))) of body fat")
            .font(.system(.subheadline, design: .rounded))
            .foregroundStyle(.secondary)
        let date = Text(point.date.formatted(date: .abbreviated, time: .omitted))
            .font(.system(.subheadline, design: .rounded, weight: .medium))
            .monospacedDigit()
        return VStack(alignment: .leading, spacing: 4) {
            AppCardHeader(
                title: point.total >= 0 ? String(localized: "Total Deficit") : String(localized: "Total Surplus"),
                value: energyUnit.format(kcal: abs(point.total))
            )
            if showsDate {
                ViewThatFits(in: .horizontal) {
                    HStack(alignment: .firstTextBaseline, spacing: 0) {
                        bodyFat.lineLimit(1)
                        Spacer(minLength: gap)
                        date.lineLimit(1)
                    }
                    VStack(alignment: .leading, spacing: 0) {
                        bodyFat
                        date.lineLimit(1).minimumScaleFactor(0.5)
                    }
                }
            } else {
                bodyFat
            }
        }
    }

    private func inspectDay(at plotX: CGFloat, proxy: ChartProxy, in balance: CumulativeEnergyBalance) {
        guard let date: Date = proxy.value(atX: plotX),
              let nearest = balance.point(nearest: date.addingTimeInterval(-12 * 3600)),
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
            let average = dailyCalories.reduce(0) { $0 + $1.calories } / max(dailyCalories.count, 1)
            AppCardHeader(
                title: String(localized: "Calories"),
                value: dailyCalories.isEmpty ? nil : String(localized: "Avg: \(energyUnit.format(kcal: average))")
            )

            if dailyCalories.isEmpty {
                AppEmptyState(systemImage: "fork.knife", color: AppColors.food, title: String(localized: "No food logged yet"))
            } else {
                let selected = selectedItem

                Chart {
                    ForEach(dailyCalories, id: \.date) { item in
                        BarMark(
                            x: .value("Date", item.date, unit: .day),
                            y: .value("Calories", energyUnit.displayValue(kcal: item.calories)),
                            width: .ratio(0.62)
                        )
                        .foregroundStyle(AppColors.calorie)
                        .opacity(selected == nil || selected?.date == item.date ? 1 : 0.4)
                        .cornerRadius(4)
                    }

                    RuleMark(y: .value("Goal", energyUnit.displayValue(kcal: calorieGoal)))
                        .foregroundStyle(.green)
                        .lineStyle(StrokeStyle(lineWidth: 1.5, dash: [6, 4]))

                    if let selected {
                        RuleMark(x: .value("Selected date", selected.date.middleOfDay))
                            .foregroundStyle(AppColors.calorie.opacity(0.6))
                            .lineStyle(StrokeStyle(lineWidth: 1.25, dash: [3, 3]))
                    }
                }
                .progressChartAxes(dates: dailyCalories.map(\.date))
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
                               let barX = proxy.position(forX: selected.date.middleOfDay) {
                                ProgressChartBubble(date: selected.date, value: energyUnit.format(kcal: selected.calories))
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
        .appCard()
    }

    /// Whether a drag's first movement is clearly sideways (well over its
    /// vertical travel) rather than the start of a page scroll. Used by every
    /// Progress chart's scrub.
    static func isClearlyHorizontal(_ translation: CGSize) -> Bool {
        abs(translation.width) > abs(translation.height) * 1.5
    }

    private func nearestDay(at plotX: CGFloat, proxy: ChartProxy) -> Date? {
        guard let date: Date = proxy.value(atX: plotX) else { return nil }
        return dailyCalories.min {
            abs($0.date.middleOfDay.timeIntervalSince(date))
                < abs($1.date.middleOfDay.timeIntervalSince(date))
        }?.date
    }
}
