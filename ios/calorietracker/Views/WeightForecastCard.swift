import Charts
import SwiftUI

enum WeightForecastText {
    static let table = "WeightForecast"
}

/// Weights and dates as the forecast shows them, shared by Progress and Home.
struct WeightForecastFormat {
    let usesPounds: Bool
    var now: Date = .now
    var calendar: Calendar = .current

    var unit: String { usesPounds ? "lbs" : "kg" }

    /// Whole numbers stay whole ("80 kg"); a goal like 75.2 keeps its decimal.
    func weight(_ kg: Double) -> String {
        let value = usesPounds ? kg * WeightPrediction.poundsPerKilogram : kg
        let whole = abs(value - value.rounded()) < 0.05
        return "\(value.formatted(.number.precision(.fractionLength(whole ? 0 : 1)))) \(unit)"
    }

    func date(daysFromToday days: Int) -> String {
        let today = calendar.startOfDay(for: now)
        let date = calendar.date(byAdding: .day, value: days, to: today) ?? today
        // The year only once the month and day could be misread as this year's.
        return abs(days) < 330
            ? date.formatted(.dateTime.month(.abbreviated).day())
            : date.formatted(.dateTime.month(.abbreviated).day().year())
    }

    /// "Dec 31 – Jan 6", "From Mar 2", or nil without an earliest date.
    func range(earliest: Int?, latest: Int?) -> String? {
        guard let earliest else { return nil }
        guard let latest else {
            return String(localized: "From \(date(daysFromToday: earliest))", table: WeightForecastText.table,
                          comment: "Weight forecast: the earliest a weight may be reached, with no latest date.")
        }
        return earliest == latest ? nil : "\(date(daysFromToday: earliest)) – \(date(daysFromToday: latest))"
    }
}

/// Progress: where weight is heading on the calorie goal and at the last three weeks' average,
/// when the next whole kilogram or pound is reached, and when the goal is.
struct WeightForecastCard: View {
    let summary: WeightPrediction.Summary
    let pastWeights: [WeightEntry]
    let goalKg: Double?
    @AppStorage("weightUnit") private var weightUnitRaw = "lbs"
    @Environment(\.dynamicTypeSize) private var typeSize

    private var format: WeightForecastFormat { WeightForecastFormat(usesPounds: weightUnitRaw != "kg") }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            AppCardHeader(title: String(localized: "Weight Forecast", table: WeightForecastText.table,
                                        comment: "Progress: title of the card predicting future weight."))

            switch summary.result {
            case let .locked(completeDays, weighInDays):
                locked(completeDays: completeDays, weighInDays: weighInDays)
            case let .ready(forecast):
                ready(forecast)
            }
        }
        .appCard()
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("progress.weightForecast")
    }

    // MARK: Locked

    private func locked(completeDays: Int, weighInDays: Int) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Log food for 7 days and weigh in on 2 days to see when you'll reach your next weight.",
                 tableName: WeightForecastText.table,
                 comment: "Weight forecast: shown until there is enough data.")
                .font(.system(.subheadline, design: .rounded))
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
            let food = min(completeDays, WeightPrediction.minimumIntakeDays)
            let weighIns = min(weighInDays, WeightPrediction.minimumWeighInDays)
            Text("Food logs \(food)/7 · Weigh-ins \(weighIns)/2", tableName: WeightForecastText.table,
                 comment: "Weight forecast: progress toward the data it needs.")
                .font(.system(.subheadline, design: .rounded, weight: .bold))
                .monospacedDigit()
        }
    }

    // MARK: Ready

    @ViewBuilder
    private func ready(_ forecast: WeightPrediction.Forecast) -> some View {
        WeightForecastChart(forecast: forecast, pastWeights: pastWeights, goalKg: goalKg,
                            horizonDays: horizonDays(forecast), format: format)
        legend(forecast)

        let tiles = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(spacing: 10)) : AnyLayout(HStackLayout(alignment: .top, spacing: 10))
        tiles {
            nextTile(forecast)
            if goalKg != nil, forecast.goal != .none { goalTile(forecast) }
        }
        .fixedSize(horizontal: false, vertical: true)

        if let extra = forecast.todayExtra { todayExtraNote(extra, forecast: forecast) }
        if forecast.habit.worse { habitWarning(forecast.habit) }

        if let shift = summary.goalShiftDays, case let .onTrack(days, _, _) = forecast.goal {
            let before = format.date(daysFromToday: days - shift)
            HStack(spacing: 6) {
                Image(systemName: shift > 0 ? "arrow.up.right" : shift < 0 ? "arrow.down.right" : "equal")
                    .foregroundStyle(shift > 0 ? AppColors.warning : Color.green)
                    .flipsForRightToLeftLayoutDirection(true)
                    .accessibilityHidden(true)
                Text("Last week: \(before)", tableName: WeightForecastText.table,
                     comment: "Weight forecast: the goal date the forecast gave a week ago.")
                    .foregroundStyle(.secondary)
            }
            .font(.system(.footnote, design: .rounded, weight: .medium))
            .accessibilityIdentifier("progress.weightForecast.shift")
        }

        Text("Both lines count the food logged since your last weigh-in, today included. Water and salt move the scale day to day, so dates are estimates.",
             tableName: WeightForecastText.table,
             comment: "Weight forecast: how it is worked out, under the card.")
            .font(.system(.footnote, design: .rounded))
            .foregroundStyle(.secondary)
            .fixedSize(horizontal: false, vertical: true)
    }

    /// Today's calories past the goal, and how far they move the date.
    private func todayExtraNote(_ extra: WeightPrediction.TodayExtra, forecast: WeightPrediction.Forecast) -> some View {
        let days: Int? = if extra.isGoal, case let .onTrack(days, _, _) = forecast.goal { days } else { forecast.next?.days }
        let kg: Double? = extra.isGoal ? goalKg : forecast.next?.kg
        return Group {
            if let days, let kg {
                warningRow(icon: "fork.knife") {
                    Text("Today's extra \(Int(extra.kilocalories.rounded()).formatted()) kcal moves \(format.weight(kg)) from \(format.date(daysFromToday: days - extra.days)) to \(format.date(daysFromToday: days)).",
                         tableName: WeightForecastText.table,
                         comment: "Weight forecast: today's food is over the calorie goal. The calories, the weight, the date without the extra, the date with it.")
                }
                .accessibilityIdentifier("progress.weightForecast.todayExtra")
            }
        }
    }

    /// The last three weeks' average is behind the calorie goal.
    private func habitWarning(_ habit: WeightPrediction.Habit) -> some View {
        let average = Int(habit.intake.rounded()).formatted()
        let plan = Int(habit.plannedCalories.rounded()).formatted()
        return warningRow(icon: "exclamationmark.triangle.fill") {
            Group {
                if habit.intake > habit.plannedCalories {
                    Text("Lately you've averaged \(average) kcal a day, over your \(plan) kcal goal.", tableName: WeightForecastText.table,
                         comment: "Weight forecast: the last three weeks' average calories are over the calorie goal.")
                } else {
                    Text("Lately you've averaged \(average) kcal a day, under your \(plan) kcal goal.", tableName: WeightForecastText.table,
                         comment: "Weight forecast: the last three weeks' average calories are under the calorie goal.")
                }
            }
        }
        .accessibilityIdentifier("progress.weightForecast.habit")
    }

    private func warningRow<Content: View>(icon: String, @ViewBuilder content: () -> Content) -> some View {
        HStack(spacing: 12) {
            AppIconTile(icon, color: AppColors.warning)
            content()
                .fixedSize(horizontal: false, vertical: true)
        }
        .font(.system(.footnote, design: .rounded, weight: .medium))
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }

    /// Which line is which: the calorie goal, and the last three weeks' average.
    private func legend(_ forecast: WeightPrediction.Forecast) -> some View {
        let items = Group {
            legendItem(color: AppColors.calorie,
                       Text("Your calorie goal (\(Int(forecast.habit.plannedCalories.rounded()).formatted()) kcal)", tableName: WeightForecastText.table,
                            comment: "Weight forecast chart legend: the line if the calorie goal is eaten every day."))
            legendItem(color: habitColor(forecast),
                       Text("Last 3 weeks (\(Int(forecast.habit.intake.rounded()).formatted()) kcal)", tableName: WeightForecastText.table,
                            comment: "Weight forecast chart legend: the line if the last three weeks' average calories carry on."))
        }
        return ViewThatFits(in: .horizontal) {
            HStack(spacing: 14) { items }
            VStack(alignment: .leading, spacing: 4) { items }
        }
        .font(.system(.caption, design: .rounded))
        .foregroundStyle(.secondary)
        .accessibilityElement(children: .combine)
    }

    private func legendItem(color: Color, _ text: Text) -> some View {
        HStack(spacing: 5) {
            legendDash(color)
            text
        }
    }

    private func legendDash(_ color: Color) -> some View {
        Capsule().fill(color).frame(width: 14, height: 3).accessibilityHidden(true)
    }

    /// Orange when the recent average is behind the goal, otherwise grey.
    private func habitColor(_ forecast: WeightPrediction.Forecast) -> Color {
        forecast.habit.worse ? AppColors.warning : .secondary
    }

    /// Under the calorie goal's next weight: when the last three weeks' average reaches it, or the
    /// weight that average leads to instead.
    @ViewBuilder
    private func habitNextLine(_ forecast: WeightPrediction.Forecast) -> some View {
        let habit = forecast.habit
        if habit.nextDays == nil, let next = habit.next, let days = next.days {
            Text("Recent pace: \(format.weight(next.kg)) ≈ \(unbrokenDate(days))", tableName: WeightForecastText.table,
                 comment: "Weight forecast: the weight the last three weeks' average calories lead to, and its date.")
                .forecastDetail()
        } else if forecast.next != nil {
            habitLine(days: habit.nextDays, levelsOffKg: nil)
        }
    }

    /// A date that moves to the next line as a whole.
    private func unbrokenDate(_ days: Int) -> String {
        format.date(daysFromToday: days).replacingOccurrences(of: " ", with: "\u{A0}")
    }

    /// The date at the last three weeks' average, under the calorie goal's.
    private func habitLine(days: Int?, levelsOffKg: Double?) -> some View {
        Group {
            if let days {
                Text("Recent pace ≈ \(unbrokenDate(days))", tableName: WeightForecastText.table,
                     comment: "Weight forecast: the date if the last three weeks' average calories carry on.")
            } else if let levelsOffKg {
                Text("Recent pace: levels off near \(format.weight(levelsOffKg))", tableName: WeightForecastText.table,
                     comment: "Weight forecast: at the last three weeks' average weight settles before this.")
            } else {
                Text("Recent pace: not reached", tableName: WeightForecastText.table,
                     comment: "Weight forecast: at the last three weeks' average this weight is not reached.")
            }
        }
        .forecastDetail()
    }

    private func horizonDays(_ forecast: WeightPrediction.Forecast) -> Int {
        if case let .onTrack(days, _, latest) = forecast.goal {
            var end = latest ?? days
            if case let .onTrack(habitDays, _, _) = forecast.habit.goal { end = max(end, habitDays) }
            return min(max(end, 30), 365)
        }
        if let next = forecast.next?.latest ?? forecast.next?.days ?? forecast.habit.next?.days { return min(max(next * 3, 30), 180) }
        return 60
    }

    private func nextTile(_ forecast: WeightPrediction.Forecast) -> some View {
        tile(mark: AppColors.calorie, title: Text("Next", tableName: WeightForecastText.table, comment: "Weight forecast: the next whole kilogram or pound.")) {
            if let next = forecast.next, let days = next.days {
                Text(format.weight(next.kg))
                    .font(.system(.title3, design: .rounded, weight: .bold))
                Text(verbatim: "≈ \(format.date(daysFromToday: days))")
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .foregroundStyle(AppColors.calorie)
                if let range = format.range(earliest: next.earliest, latest: next.latest) {
                    Text(range).forecastDetail()
                }
                habitNextLine(forecast)
            } else if forecast.direction == 0 {
                Text(format.weight(forecast.todayKg))
                    .font(.system(.title3, design: .rounded, weight: .bold))
                Text("Holding steady", tableName: WeightForecastText.table,
                     comment: "Weight forecast: intake matches maintenance.")
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .foregroundStyle(AppColors.calorie)
                habitNextLine(forecast)
            } else {
                Text(format.weight(forecast.levelOffKg))
                    .font(.system(.title3, design: .rounded, weight: .bold))
                Text("Levels off here", tableName: WeightForecastText.table,
                     comment: "Weight forecast: weight settles before the next whole number at this intake.")
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .foregroundStyle(AppColors.calorie)
            }
        }
        .accessibilityIdentifier("progress.weightForecast.next")
    }

    private func goalTile(_ forecast: WeightPrediction.Forecast) -> some View {
        tile(mark: .green, title: Text("Goal", tableName: WeightForecastText.table, comment: "Weight forecast: the goal weight.")) {
            if let goalKg {
                Text(format.weight(goalKg))
                    .font(.system(.title3, design: .rounded, weight: .bold))
            }
            switch forecast.goal {
            case let .onTrack(days, earliest, latest):
                Text(verbatim: "≈ \(format.date(daysFromToday: days))")
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .foregroundStyle(AppColors.calorie)
                if let range = format.range(earliest: earliest, latest: latest) {
                    Text(range).forecastDetail()
                }
                habitGoalLine(forecast)
            case .reached:
                status(Text("Goal reached", tableName: WeightForecastText.table, comment: "Weight forecast: the goal weight is reached."), icon: "checkmark.circle.fill", color: .green)
            case .away:
                status(Text("Heading away from your goal", tableName: WeightForecastText.table,
                            comment: "Weight forecast: weight is moving the other way from the goal."))
            case .levelsOff:
                status(Text("Levels off near \(format.weight(forecast.levelOffKg))", tableName: WeightForecastText.table,
                            comment: "Weight forecast: at this intake weight settles before the goal."))
            case .beyondHorizon:
                status(Text("Not within 2 years at this intake", tableName: WeightForecastText.table,
                            comment: "Weight forecast: the goal is more than two years away."))
            case .none:
                EmptyView()
            }
            if forecast.goal == .away || forecast.goal == .levelsOff || forecast.goal == .beyondHorizon {
                habitGoalLine(forecast)
            }
        }
        .accessibilityIdentifier("progress.weightForecast.goal")
    }

    @ViewBuilder
    private func habitGoalLine(_ forecast: WeightPrediction.Forecast) -> some View {
        switch forecast.habit.goal {
        case let .onTrack(days, _, _): habitLine(days: days, levelsOffKg: nil)
        case .levelsOff: habitLine(days: nil, levelsOffKg: forecast.habit.levelOffKg)
        case .away, .beyondHorizon: habitLine(days: nil, levelsOffKg: nil)
        case .none, .reached: EmptyView()
        }
    }

    private func status(_ text: Text, icon: String = "exclamationmark.triangle.fill", color: Color = AppColors.warning) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 5) {
            Image(systemName: icon)
                .foregroundStyle(color)
                .accessibilityHidden(true)
            text.fixedSize(horizontal: false, vertical: true)
        }
        .font(.system(.footnote, design: .rounded, weight: .semibold))
    }

    /// `mark` is the color the weight has on the chart: the dot of the next one, the goal's dashed line.
    private func tile<Content: View>(mark: Color, title: Text, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            HStack(spacing: 6) {
                legendDash(mark)
                title
                    .font(.system(.caption, design: .rounded, weight: .semibold))
                    .textCase(.uppercase)
                    .foregroundStyle(.secondary)
            }
            content()
                .lineLimit(2)
                .minimumScaleFactor(0.75)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .padding(12)
        .background(Color.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

private extension View {
    /// The grey lines under a weight's date.
    func forecastDetail() -> some View {
        font(.system(.caption, design: .rounded)).foregroundStyle(.secondary)
    }
}

/// Recent weigh-ins, then the forecast as a dashed line inside its range.
private struct WeightForecastChart: View {
    let forecast: WeightPrediction.Forecast
    let pastWeights: [WeightEntry]
    let goalKg: Double?
    let horizonDays: Int
    let format: WeightForecastFormat

    private struct Point: Identifiable {
        let date: Date
        let value: Double
        let low: Double
        let high: Double
        var id: Date { date }
    }

    private func shown(_ kg: Double) -> Double {
        format.usesPounds ? kg * WeightPrediction.poundsPerKilogram : kg
    }

    private var today: Date { format.calendar.startOfDay(for: format.now) }

    private var past: [Point] {
        let start = format.calendar.date(byAdding: .day, value: -WeightPrediction.weightWindowDays, to: today) ?? today
        let byDay = Dictionary(grouping: pastWeights.filter { $0.date >= start }) { format.calendar.startOfDay(for: $0.date) }
        return byDay.map { day, readings in
            let value = shown(readings.reduce(0) { $0 + $1.weightKg } / Double(readings.count))
            return Point(date: day, value: value, low: value, high: value)
        }.sorted { $0.date < $1.date }
    }

    private var future: [Point] {
        let step = max(1, horizonDays / 40)
        // From the last weigh-in, so the dashed line joins the weigh-ins with no gap.
        let first = -forecast.todayOffset
        return (stride(from: first, to: horizonDays, by: step).map { $0 } + [horizonDays]).map { day in
            let date = format.calendar.date(byAdding: .day, value: day, to: today) ?? today
            let a = shown(forecast.weight(daysFromToday: Double(day), marginShift: -1))
            let b = shown(forecast.weight(daysFromToday: Double(day), marginShift: 1))
            return Point(date: date, value: shown(forecast.weight(daysFromToday: Double(day))), low: min(a, b), high: max(a, b))
        }
    }

    /// The last three weeks' average carried on, from today.
    private var habitFuture: [Point] {
        let step = max(1, horizonDays / 40)
        return (stride(from: 0, to: horizonDays, by: step).map { $0 } + [horizonDays]).map { day in
            let date = format.calendar.date(byAdding: .day, value: day, to: today) ?? today
            let value = shown(forecast.weight(daysFromToday: Double(day), habit: true))
            return Point(date: date, value: value, low: value, high: value)
        }
    }

    private var nextPoint: (date: Date, value: Double)? {
        guard let next = forecast.next, let days = next.days, days <= horizonDays,
              let date = format.calendar.date(byAdding: .day, value: days, to: today) else { return nil }
        return (date, shown(next.kg))
    }

    private var yDomain: ClosedRange<Double> {
        var values = past.map(\.value) + future.flatMap { [$0.low, $0.high] } + habitFuture.map(\.value)
        if let goalKg { values.append(shown(goalKg)) }
        let low = values.min() ?? 0
        let high = values.max() ?? 1
        let pad = max((high - low) * 0.12, 1)
        return (low - pad)...(high + pad)
    }

    var body: some View {
        let past = past
        let future = future
        let habitFuture = habitFuture
        Chart {
            ForEach(future) { point in
                AreaMark(
                    x: .value("Date", point.date),
                    yStart: .value("Low", point.low),
                    yEnd: .value("High", point.high),
                    series: .value("Series", "range")
                )
                .foregroundStyle(AppColors.calorie.opacity(0.12))
                .interpolationMethod(.monotone)
            }
            ForEach(past) { point in
                LineMark(x: .value("Date", point.date), y: .value("Weight", point.value), series: .value("Series", "weigh-ins"))
                    .foregroundStyle(AppColors.calorie)
                    .lineStyle(StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
                    .interpolationMethod(.monotone)
                if past.count <= 14 {
                    PointMark(x: .value("Date", point.date), y: .value("Weight", point.value))
                        .foregroundStyle(AppColors.calorie)
                        .symbolSize(22)
                }
            }
            ForEach(habitFuture) { point in
                LineMark(x: .value("Date", point.date), y: .value("Recent pace", point.value), series: .value("Series", "habit"))
                    .foregroundStyle(forecast.habit.worse ? AppColors.warning : Color.secondary)
                    .lineStyle(StrokeStyle(lineWidth: 2, lineCap: .round, dash: [2, 4]))
                    .interpolationMethod(.monotone)
            }
            ForEach(future) { point in
                LineMark(x: .value("Date", point.date), y: .value("Forecast", point.value), series: .value("Series", "forecast"))
                    .foregroundStyle(AppColors.calorie)
                    .lineStyle(StrokeStyle(lineWidth: 2, lineCap: .round, dash: [5, 4]))
                    .interpolationMethod(.monotone)
            }
            RuleMark(x: .value("Today", today))
                .foregroundStyle(Color.primary.opacity(0.18))
                .lineStyle(StrokeStyle(lineWidth: 1, dash: [2, 3]))
            if let goalKg {
                RuleMark(y: .value("Goal", shown(goalKg)))
                    .foregroundStyle(.green.opacity(0.7))
                    .lineStyle(StrokeStyle(lineWidth: 1.5, dash: [6, 4]))
            }
            if let nextPoint {
                PointMark(x: .value("Date", nextPoint.date), y: .value("Next", nextPoint.value))
                    .foregroundStyle(AppColors.appCard)
                    .symbolSize(90)
                PointMark(x: .value("Date", nextPoint.date), y: .value("Next", nextPoint.value))
                    .foregroundStyle(AppColors.calorie)
                    .symbolSize(40)
            }
        }
        .chartYScale(domain: yDomain)
        .chartXAxis {
            AxisMarks(values: .automatic(desiredCount: 4)) {
                AxisGridLine(stroke: StrokeStyle(lineWidth: 0.6, dash: [3, 4])).foregroundStyle(Color.primary.opacity(0.11))
                AxisValueLabel(format: .dateTime.month(.abbreviated).day(), collisionResolution: .greedy(minimumSpacing: 5))
                    .foregroundStyle(Color.secondary)
            }
        }
        .chartYAxis {
            AxisMarks(position: .trailing, values: .automatic(desiredCount: 4)) {
                AxisGridLine(stroke: StrokeStyle(lineWidth: 0.6)).foregroundStyle(Color.primary.opacity(0.10))
                AxisValueLabel().foregroundStyle(Color.secondary)
            }
        }
        .chartLegend(.hidden)
        .chartTextSize()
        .frame(height: 170)
        .accessibilityHidden(true)
    }
}
