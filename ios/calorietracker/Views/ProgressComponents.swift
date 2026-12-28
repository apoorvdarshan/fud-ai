import Charts
import SwiftUI

// MARK: - Macro Averages Section

/// One-pass Progress nutrition aggregates for a selected time range.
/// Built off the main path so range switching stays interruptible.
struct ProgressFoodRangeStats {
    let dailyCalories: [(date: Date, calories: Int)]
    let avgProtein: Double
    let avgCarbs: Double
    let avgFat: Double
    let nutrientItems: [NutrientAverageItem]

    static let empty = ProgressFoodRangeStats(
        dailyCalories: [],
        avgProtein: 0,
        avgCarbs: 0,
        avgFat: 0,
        nutrientItems: []
    )

    /// `endDay` is the newest local day in the window (today unless the user
    /// is browsing a past period); the window covers `dayCount` days up to it.
    static func compute(
        entries: [FoodEntry],
        dayCount: Int,
        endDay: Date = .now,
        profile: UserProfile,
        optionalGoals: OptionalNutrientGoals,
        calendar: Calendar = .current
    ) -> ProgressFoodRangeStats {
        let lastDay = calendar.startOfDay(for: endDay)
        guard let rangeStart = calendar.date(byAdding: .day, value: -(dayCount - 1), to: lastDay) else {
            return .empty
        }

        var buckets: [Date: [FoodEntry]] = [:]
        for entry in entries {
            let day = calendar.startOfDay(for: entry.timestamp)
            guard day >= rangeStart, day <= lastDay else { continue }
            buckets[day, default: []].append(entry)
        }

        var dailyCalories: [(date: Date, calories: Int)] = []
        var totalP = 0.0, totalC = 0.0, totalF = 0.0
        var loggedDays = 0
        // A nutrient that no food has is missing here: nobody knows it, which isn't none.
        var nutrientTotals: [FoodNutrient: Double] = [:]

        for day in buckets.keys.sorted() {
            let dayEntries = buckets[day] ?? []
            guard !dayEntries.isEmpty else { continue }

            let calories = dayEntries.reduce(0) { $0 + $1.calories }
            if calories > 0 {
                dailyCalories.append((day, calories))
            }

            totalP += dayEntries.reduce(0) { $0 + $1.protein }
            totalC += dayEntries.reduce(0) { $0 + $1.carbs }
            totalF += dayEntries.reduce(0) { $0 + $1.fat }
            loggedDays += 1

            for nutrient in FoodNutrient.allCases {
                if let total = nutrient.total(in: dayEntries) { nutrientTotals[nutrient, default: 0] += total }
            }
        }

        let divisor = Double(max(loggedDays, 1))
        let nutrientItems: [NutrientAverageItem] = loggedDays == 0
            ? []
            : FoodNutrient.allCases.compactMap { nutrient in
                guard let optionalNutrient = nutrient.optionalNutrient, let total = nutrientTotals[nutrient] else { return nil }
                let average = total / divisor
                let goal = optionalGoals.goal(for: optionalNutrient)
                if average < 0.05 && goal == 0 { return nil }
                return NutrientAverageItem(
                    id: nutrient.rawValue,
                    label: nutrient.displayName,
                    current: average,
                    goal: goal,
                    unit: nutrient.unit,
                    isPrecise: nutrient.isMapped
                )
            }

        if loggedDays == 0 {
            return ProgressFoodRangeStats(
                dailyCalories: dailyCalories,
                avgProtein: 0,
                avgCarbs: 0,
                avgFat: 0,
                nutrientItems: []
            )
        }

        return ProgressFoodRangeStats(
            dailyCalories: dailyCalories,
            avgProtein: totalP / divisor,
            avgCarbs: totalC / divisor,
            avgFat: totalF / divisor,
            nutrientItems: nutrientItems
        )
    }
}

struct ProgressNutritionLoadingCard: View {
    var body: some View {
        HStack(spacing: 12) {
            ProgressView()
                .tint(AppColors.calorie)
            Text(LocalizedDisplayText.text("Loading nutrition…", polish: "Ładowanie wartości odżywczych…"))
                .font(.system(.subheadline, design: .rounded, weight: .medium))
                .foregroundStyle(.secondary)
            Spacer(minLength: 0)
        }
        .appCard()
        .accessibilityElement(children: .combine)
        .accessibilityLabel(LocalizedDisplayText.text("Loading nutrition…", polish: "Ładowanie wartości odżywczych…"))
    }
}

struct MacroAveragesSection: View {
    let avgProtein: Double
    let avgCarbs: Double
    let avgFat: Double
    let proteinGoal: Int
    let carbsGoal: Int
    let fatGoal: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            AppCardHeader(title: String(localized: "Macro Averages"))

            MacroProgressRow(label: "Protein", current: avgProtein, goal: Double(proteinGoal), color: AppColors.nutrient(.protein))
            MacroProgressRow(label: "Carbs", current: avgCarbs, goal: Double(carbsGoal), color: AppColors.nutrient(.carbs))
            MacroProgressRow(label: "Fat", current: avgFat, goal: Double(fatGoal), color: AppColors.nutrient(.fat))
        }
        .appCard()
    }
}

struct NutrientAverageItem: Identifiable {
    let id: String
    let label: String
    let current: Double
    let goal: Double
    let unit: String
    let isPrecise: Bool
}

struct NutrientAveragesSection: View {
    let items: [NutrientAverageItem]

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            AppCardHeader(title: String(localized: "Nutrient Averages"))

            ForEach(items) { item in
                MacroProgressRow(
                    label: item.label,
                    current: item.current,
                    goal: item.goal,
                    unit: item.unit,
                    localizeLabel: false,
                    isPrecise: item.isPrecise,
                    color: AppColors.nutrient(HomeTopNutrient(rawValue: item.id))
                )
            }
        }
        .appCard()
    }
}

struct MacroProgressRow: View {
    let label: String
    let current: Double
    let goal: Double
    var unit: String = "g"
    var localizeLabel: Bool = true
    /// Amounts below 1 matter, such as 0.46 mg of vitamin B1.
    var isPrecise = false
    var color: Color = AppColors.calorie

    private var progress: Double {
        goal > 0 ? min(current / goal, 1.0) : 0
    }

    /// How far past the goal, in Home's words; nil up to the goal.
    private var overText: String? {
        let over = current - goal
        guard goal > 0, over >= (isPrecise ? 0.005 : 0.05) else { return nil }
        let amount = isPrecise ? NutrientAmount.text(over) : MacroValueFormatter.grouped(over)
        return String(localized: "\(amount)\(unit) over")
    }

    private var valueText: Text {
        let eaten = isPrecise ? NutrientAmount.text(current, grouped: false) : MacroValueFormatter.display(current)
        let amount = Text(verbatim: "\(eaten)\(unit)").fontWeight(.bold)
        guard goal > 0 else { return amount }
        return amount + Text(verbatim: " / \(MacroValueFormatter.display(goal))\(unit)").foregroundStyle(.secondary)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 7) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                // A long name moves what's over below it, so neither is cut.
                ViewThatFits(in: .horizontal) {
                    HStack(alignment: .firstTextBaseline, spacing: 6) { nameAndOver }
                    VStack(alignment: .leading, spacing: 1) { nameAndOver }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                valueText
                    .monospacedDigit()
                    .layoutPriority(1)
            }
            .font(.system(.subheadline, design: .rounded))

            // Plain, unlike Home's: a long list of slanted segments is hard to read.
            Capsule()
                .fill(Color.primary.opacity(0.1))
                .overlay(alignment: .leading) {
                    GeometryReader { proxy in
                        if progress > 0 {
                            Capsule().fill(color).frame(width: max(6, proxy.size.width * progress))
                        }
                    }
                }
                .frame(height: 6)
        }
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var nameAndOver: some View {
        Text(localizeLabel ? LocalizedDisplayText.text(label) : label)
        if let overText {
            Text(overText).font(.system(.caption, design: .rounded, weight: .bold))
        }
    }
}

// MARK: - Shared by the Progress cards

/// A few numbers side by side with thin lines between them, the first one in the theme color.
/// They stand below each other when the text is large.
struct StatColumns: View {
    let items: [(label: String, value: String)]

    init(_ items: [(label: String, value: String)]) { self.items = items }

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        if typeSize.isAccessibilitySize {
            VStack(alignment: .leading, spacing: 8) {
                ForEach(items, id: \.label) { item in
                    VStack(alignment: .leading, spacing: 0) {
                        label(item)
                        value(item)
                    }
                    .accessibilityElement(children: .combine)
                }
            }
        } else {
            // Two rows when one would have to cut a label.
            ViewThatFits(in: .horizontal) {
                row(items)
                VStack(spacing: 10) {
                    row(items.prefix(2))
                    row(items.dropFirst(2))
                }
            }
        }
    }

    private func row(_ items: some RandomAccessCollection<(label: String, value: String)>) -> some View {
        HStack(spacing: 0) {
            ForEach(items, id: \.label) { item in
                if item.label != items.first?.label {
                    Divider().frame(height: 28)
                }
                Spacer(minLength: 5)
                VStack(spacing: 2) {
                    value(item)
                    label(item)
                }
                .lineLimit(1)
                .accessibilityElement(children: .combine)
                Spacer(minLength: 5)
            }
        }
    }

    private func value(_ item: (label: String, value: String)) -> some View {
        Text(item.value)
            .font(.system(.callout, design: .rounded, weight: .bold))
            .monospacedDigit()
            .foregroundStyle(item.label == items.first?.label ? AppColors.calorie : Color.primary)
    }

    private func label(_ item: (label: String, value: String)) -> some View {
        Text(LocalizedDisplayText.text(item.label))
            .font(.system(.caption, design: .rounded))
            .foregroundStyle(.secondary)
    }
}

/// The day and value under the finger on a chart.
struct ProgressChartBubble: View {
    let date: Date
    let value: String

    var body: some View {
        VStack(spacing: 1) {
            Text(date.formatted(date: .abbreviated, time: .omitted))
                .font(.system(.caption2, design: .rounded, weight: .medium))
            Text(value)
                .font(.system(.subheadline, design: .rounded, weight: .bold))
                .monospacedDigit()
        }
        .foregroundStyle(AppColors.onCalorie)
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(AppColors.calorie, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }
}

/// X-axis policy for the dated charts. Strides derive from the plotted DATE
/// SPAN — the old entry-count strides collapsed once users logged multiple
/// readings per day (506 entries over 2 years still picked a 60-day stride
/// and mashed the "All" labels into each other). Labels pick up the year
/// whenever a longer range crosses a calendar-year boundary, so "going back
/// into 2025" reads "Sep 2025" instead of an ambiguous "Sep 20".
private struct TrendXAxis {
    private let first: Date
    private let spanDays: Int
    private let showsYear: Bool

    init(_ dates: [Date]) {
        first = dates.min() ?? .now
        guard let last = dates.max() else {
            spanDays = 0
            showsYear = false
            return
        }
        spanDays = max(0, Calendar.current.dateComponents([.day], from: Calendar.current.startOfDay(for: first), to: last).day ?? 0)
        showsYear = spanDays > 150
            && !Calendar.current.isDate(first, equalTo: last, toGranularity: .year)
    }

    /// The days that get a date, clear of the chart's sides.
    var labeledDays: [Date] {
        let step = strideDays
        return stride(from: step / 2, through: spanDays - step / 4, by: step).compactMap {
            Calendar.current.date(byAdding: .day, value: $0, to: first)?.middleOfDay
        }
    }

    private var strideDays: Int {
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

extension Date {
    /// Where a day's bar or dot stands on a chart that gives each day the same room.
    var middleOfDay: Date { Calendar.current.startOfDay(for: self).addingTimeInterval(12 * 3600) }
}

extension View {
    /// The grid, labels and height every dated Progress chart has, for the days it plots.
    func progressChartAxes(dates: [Date]) -> some View {
        let xAxis = TrendXAxis(dates)
        return chartXAxis {
            AxisMarks(values: xAxis.labeledDays) { mark in
                // A date that would touch its neighbour is left out.
                AxisValueLabel(collisionResolution: .greedy(minimumSpacing: 5), horizontalSpacing: 0) {
                    if let day = mark.as(Date.self) {
                        // Charts starts a date at its day; half its width back centres it there.
                        Text(day, format: xAxis.labelFormat)
                            .visualEffect { label, geometry in label.offset(x: -geometry.size.width / 2) }
                    }
                }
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
        .chartTextSize()
        .frame(height: 190)
    }

    /// Dates and values beside a chart stop growing before they cover each other.
    func chartTextSize() -> some View { dynamicTypeSize(...DynamicTypeSize.xxxLarge) }
}

/// The card that opens everything logged behind a chart.
struct ProgressHistoryLink: View {
    let title: String
    let count: Int
    let systemImage: String
    var color: Color = AppColors.body
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            AppRow(
                systemImage: systemImage,
                color: color,
                title: title,
                subtitle: ProgressHistoryCountText.localized(count)
            ) {
                Image(systemName: "chevron.forward")
                    .font(.system(.footnote, weight: .semibold))
                    .foregroundStyle(.tertiary)
            }
            .padding(.vertical, 6)
            .padding(.horizontal, AppLayout.cardPadding)
            .appCard(padding: 0)
        }
        .buttonStyle(.plain)
    }
}
