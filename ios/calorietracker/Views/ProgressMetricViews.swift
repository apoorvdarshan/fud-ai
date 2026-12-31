import Charts
import SwiftUI

enum ProgressHistoryCountText {
    static func localized(_ count: Int) -> String {
        String(localized: "\(count) entry · tap to view or delete")
    }
}

enum ProgressMetric: String, CaseIterable, Identifiable, Equatable {
    case weight
    case bodyFat
    case workouts
    case strength
    case distance
    case steps

    var id: String { rawValue }

    var title: String {
        switch self {
        case .weight: String(localized: "Weight")
        case .bodyFat: String(localized: "Body Fat")
        case .workouts: String(localized: "Workouts")
        case .strength: String(localized: "Strength", table: GymStats.table)
        case .distance: String(localized: "Distance", table: CardioDistance.table)
        case .steps: String(localized: "Steps")
        }
    }

    var icon: String {
        switch self {
        case .weight: "scalemass.fill"
        case .bodyFat: "percent"
        case .workouts: "dumbbell.fill"
        case .strength: "figure.strengthtraining.traditional"
        case .distance: "ruler"
        case .steps: "figure.walk"
        }
    }

    var color: Color {
        switch self {
        case .weight, .bodyFat: AppColors.body
        case .workouts, .strength, .distance, .steps: AppColors.energyBurn
        }
    }

    static func available(
        bodyFatAvailable: Bool,
        workoutBurnAvailable: Bool,
        importedWorkoutsAvailable: Bool = false,
        strengthAvailable: Bool = false,
        distanceAvailable: Bool = false,
        stepsAvailable: Bool = false
    ) -> [ProgressMetric] {
        var metrics: [ProgressMetric] = [.weight]
        if bodyFatAvailable { metrics.append(.bodyFat) }
        if workoutBurnAvailable || importedWorkoutsAvailable { metrics.append(.workouts) }
        if strengthAvailable { metrics.append(.strength) }
        if distanceAvailable { metrics.append(.distance) }
        if stepsAvailable { metrics.append(.steps) }
        return metrics
    }
}

struct ProgressOverviewModeSelector: View {
    @Binding var selection: ProgressOverviewMode
    /// The views offered: Health goes when both of its cards are switched off in Settings.
    var modes: [ProgressOverviewMode] = ProgressOverviewMode.allCases

    var body: some View {
        // Equal-width segments that always fit the screen, so every view is visible
        // without scrolling sideways. Long labels shrink instead of being cut off.
        HStack(spacing: 6) {
            ForEach(modes) { mode in
                Button {
                    withAnimation(.snappy) { selection = mode }
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: mode.icon)
                            .imageScale(.small)
                        Text(mode.title)
                            .lineLimit(1)
                            .minimumScaleFactor(0.6)
                    }
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .foregroundStyle(selection == mode ? AppColors.onCalorie : Color.secondary)
                    .padding(.horizontal, 6)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .background(selection == mode ? AppColors.calorie : .clear, in: Capsule())
                    .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                .accessibilityShowsLargeContentViewer {
                    Label(mode.title, systemImage: mode.icon)
                }
                .accessibilityLabel(mode.title)
                .accessibilityIdentifier("progress.mode.\(mode.rawValue)")
                .accessibilityAddTraits(selection == mode ? .isSelected : [])
            }
        }
        .padding(4)
        .background(AppColors.appCard, in: Capsule())
        // Larger text would leave one letter of each word; holding one shows it large instead.
        .dynamicTypeSize(...DynamicTypeSize.xxLarge)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(WeeklyChallengeL10n.text("Progress view"))
    }
}

struct ProgressMetricSelector: View {
    let metrics: [ProgressMetric]
    @Binding var selection: ProgressMetric

    var body: some View {
        // One choice is no choice: only Weight means there is nothing to switch.
        Group {
            if metrics.count > 1 {
                ScrollView(.horizontal) {
                    HStack(spacing: 8) {
                        ForEach(metrics) { metric in
                            AppChip(
                                title: metric.title,
                                systemImage: metric.icon,
                                color: metric.color,
                                isSelected: selection == metric
                            ) { selection = metric }
                        }
                    }
                    .padding(.horizontal, AppLayout.sideMargin)
                }
                .scrollIndicators(.hidden)
                .accessibilityElement(children: .contain)
                .accessibilityLabel("Progress metric")
            }
        }
        .onChange(of: metrics) { _, available in
            if !available.contains(selection), let first = available.first {
                selection = first
            }
        }
    }
}

struct WorkoutBurnDay: Identifiable, Equatable {
    let date: Date
    let calories: Int
    var id: Date { date }
}

enum WorkoutBurnAggregation {
    static let reliableCalories = 1...5_000

    static func isReliable(_ calories: Int?) -> Bool {
        guard let calories else { return false }
        return reliableCalories.contains(calories)
    }

    /// The burn calculator owns one estimate per diary day. Older data or a
    /// restore race can still contain duplicates, so choose the newest/highest
    /// sync-version record instead of summing and overstating the workout.
    static func daily(
        sessions: [StrengthWorkoutSession],
        in range: ClosedRange<Date>,
        calendar: Calendar = .current
    ) -> [WorkoutBurnDay] {
        var preferredByDay: [String: StrengthWorkoutSession] = [:]
        for session in sessions {
            guard isReliable(session.caloriesBurned) else { continue }
            let day = calendar.startOfDay(for: session.calendarDiaryDate)
            guard range.contains(day) else { continue }
            let key = session.stableDiaryDateKey
            if let current = preferredByDay[key], !shouldPrefer(session, over: current) { continue }
            preferredByDay[key] = session
        }
        return preferredByDay.values.compactMap { session in
            guard let calories = session.caloriesBurned else { return nil }
            return WorkoutBurnDay(
                date: calendar.startOfDay(for: session.calendarDiaryDate),
                calories: calories
            )
        }
        .sorted { $0.date < $1.date }
    }

    private static func shouldPrefer(
        _ candidate: StrengthWorkoutSession,
        over current: StrengthWorkoutSession
    ) -> Bool {
        let candidateVersion = candidate.healthSyncVersion ?? 0
        let currentVersion = current.healthSyncVersion ?? 0
        if candidateVersion != currentVersion { return candidateVersion > currentVersion }
        return candidate.completedAt > current.completedAt
    }
}

struct WorkoutBurnChartSection: View {
    let sessions: [StrengthWorkoutSession]
    let dateRange: ClosedRange<Date>

    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit

    private var days: [WorkoutBurnDay] {
        WorkoutBurnAggregation.daily(sessions: sessions, in: dateRange)
    }

    private var total: Int { days.reduce(0) { $0 + $1.calories } }
    private var average: Int { days.isEmpty ? 0 : Int((Double(total) / Double(days.count)).rounded()) }
    private var latest: Int { days.last?.calories ?? 0 }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            AppCardHeader(title: String(localized: "Calculated Workout Burn"))

            if days.isEmpty {
                AppEmptyState(
                    systemImage: "flame.fill",
                    color: AppColors.energyBurn,
                    title: String(localized: "No calculated workout burn in this range")
                )
            } else {
                StatColumns([
                    ("Total", energyUnit.format(kcal: total)),
                    ("Average", energyUnit.format(kcal: average)),
                    ("Latest", energyUnit.format(kcal: latest)),
                    ("Days", days.count.formatted())
                ])

                Chart(days) { day in
                    BarMark(
                        x: .value("Date", day.date, unit: .day),
                        y: .value("Calculated calories burned", energyUnit.displayValue(kcal: day.calories)),
                        width: .ratio(0.62)
                    )
                    .foregroundStyle(AppColors.energyBurn)
                    .cornerRadius(4)
                }
                .progressChartAxes(dates: days.map(\.date))
            }

            ProgressCardNote("Only workout burns calculated in Fud AI are shown. Workouts without a burn estimate are not included.")
        }
        .appCard()
    }
}

struct ImportedHealthWorkoutDay: Identifiable, Equatable {
    let date: Date
    let sessionCount: Int
    let totalCalories: Int
    var id: Date { date }
}

enum ImportedHealthWorkoutAggregation {
    static func daily(
        workouts: [ImportedHealthWorkout],
        in range: ClosedRange<Date>,
        calendar: Calendar = .current
    ) -> [ImportedHealthWorkoutDay] {
        var grouped: [String: (date: Date, count: Int, calories: Int)] = [:]
        for workout in workouts {
            let day = calendar.startOfDay(for: workout.calendarDiaryDate)
            guard range.contains(day) else { continue }
            var bucket = grouped[workout.diaryDateKey] ?? (day, 0, 0)
            bucket.count += 1
            bucket.calories += workout.totalEnergyBurned ?? 0
            grouped[workout.diaryDateKey] = bucket
        }
        return grouped.values.map {
            ImportedHealthWorkoutDay(date: $0.date, sessionCount: $0.count, totalCalories: $0.calories)
        }
        .sorted { $0.date < $1.date }
    }
}

struct ImportedHealthWorkoutChartSection: View {
    let workouts: [ImportedHealthWorkout]
    let dateRange: ClosedRange<Date>
    /// Whether any of them, also outside the range, come from COROS.
    var withCOROS = false

    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit

    private var days: [ImportedHealthWorkoutDay] {
        ImportedHealthWorkoutAggregation.daily(workouts: workouts, in: dateRange)
    }

    private var totalSessions: Int { days.reduce(0) { $0 + $1.sessionCount } }
    private var totalCalories: Int { days.reduce(0) { $0 + $1.totalCalories } }
    private var averageCalories: Int {
        let daysWithCalories = days.filter { $0.totalCalories > 0 }
        guard !daysWithCalories.isEmpty else { return 0 }
        let sum = daysWithCalories.reduce(0) { $0 + $1.totalCalories }
        return Int((Double(sum) / Double(daysWithCalories.count)).rounded())
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            AppCardHeader(title: ImportedHealthWorkoutFormatting.listTitle(withCOROS: withCOROS))

            if days.isEmpty {
                AppEmptyState(
                    systemImage: "applewatch",
                    color: AppColors.energyBurn,
                    title: withCOROS ? String(localized: "No workouts logged") : String(localized: "No Apple Health workouts in this range")
                )
            } else {
                StatColumns([
                    ("Sessions", totalSessions.formatted()),
                    ("Calories", energyUnit.format(kcal: totalCalories)),
                    ("Average", energyUnit.format(kcal: averageCalories)),
                    ("Days", days.count.formatted())
                ])

                Chart(days) { day in
                    BarMark(
                        x: .value("Date", day.date, unit: .day),
                        y: .value("Sessions", day.sessionCount),
                        width: .ratio(0.62)
                    )
                    .foregroundStyle(AppColors.energyBurn)
                    .cornerRadius(4)
                }
                .progressChartAxes(dates: days.map(\.date))
            }

            if !withCOROS { ProgressCardNote("Imported from Apple Health and Apple Watch. Read-only here — edit or delete them in the Health app. These sessions do not affect Energy Burn goals.") }
        }
        .appCard()
    }
}

struct StepDay: Identifiable, Equatable {
    let date: Date
    let steps: Int
    var id: Date { date }
}

enum StepsAggregation {
    /// Longer ranges chart one bar per week so 6M / 1Y / All stay readable.
    static let dailyBarLimit = 90

    struct Summary: Equatable {
        let total: Int
        let average: Int
        let best: StepDay?
    }

    /// Total, mean over the days Health has steps for (a day without data
    /// would otherwise read as a zero-step day), and the best single day.
    static func summary(_ days: [StepDay]) -> Summary {
        let total = days.reduce(0) { $0 + $1.steps }
        let average = days.isEmpty ? 0 : Int((Double(total) / Double(days.count)).rounded())
        return Summary(total: total, average: average, best: days.max { $0.steps < $1.steps })
    }

    /// Daily bars, or each calendar week's average daily steps when `weekly`
    /// (dated at the week's first day), oldest first.
    static func chartBars(_ days: [StepDay], weekly: Bool, calendar: Calendar = .current) -> [StepDay] {
        guard weekly else { return days.sorted { $0.date < $1.date } }
        var weeks: [Date: (total: Int, count: Int)] = [:]
        for day in days {
            let week = calendar.dateInterval(of: .weekOfYear, for: day.date)?.start ?? day.date
            var bucket = weeks[week] ?? (0, 0)
            bucket.total += day.steps
            bucket.count += 1
            weeks[week] = bucket
        }
        return weeks.keys.sorted().map { week in
            let bucket = weeks[week]!
            return StepDay(date: week, steps: Int((Double(bucket.total) / Double(bucket.count)).rounded()))
        }
    }
}

struct StepsChartSection: View {
    /// nil while Apple Health is still answering.
    let days: [StepDay]?
    let dateRange: ClosedRange<Date>

    private var showsWeeklyBars: Bool {
        let span = Calendar.current.dateComponents([.day], from: dateRange.lowerBound, to: dateRange.upperBound).day ?? 0
        return span + 1 > StepsAggregation.dailyBarLimit
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            AppCardHeader(title: String(localized: "Steps"))

            if let days {
                if days.isEmpty {
                    AppEmptyState(
                        systemImage: "figure.walk",
                        color: AppColors.energyBurn,
                        title: String(localized: "No step data in this range")
                    )
                } else {
                    let summary = StepsAggregation.summary(days)
                    StatColumns([
                        ("Total", summary.total.formatted()),
                        ("Average", summary.average.formatted()),
                        ("Best Day", (summary.best?.steps ?? 0).formatted())
                    ])
                    stepsChart(StepsAggregation.chartBars(days, weekly: showsWeeklyBars))
                    if showsWeeklyBars {
                        ProgressCardNote("Bars show the average daily steps for each week.")
                    }
                }
            } else {
                ProgressView()
                    .tint(AppColors.calorie)
                    .frame(maxWidth: .infinity, minHeight: 80)
            }

            ProgressCardNote("Daily step totals from Apple Health.")
        }
        .appCard()
    }

    private func stepsChart(_ bars: [StepDay]) -> some View {
        Chart(bars) { bar in
            BarMark(
                x: .value("Date", bar.date, unit: showsWeeklyBars ? .weekOfYear : .day),
                y: .value("Steps", bar.steps),
                width: .ratio(0.62)
            )
            .foregroundStyle(AppColors.energyBurn)
            .cornerRadius(4)
        }
        .progressChartAxes(dates: bars.map(\.date))
    }
}

/// The grey line that says what a card's numbers cover.
struct ProgressCardNote: View {
    let text: LocalizedStringKey

    init(_ text: LocalizedStringKey) { self.text = text }

    var body: some View {
        Text(text)
            .font(.system(.footnote, design: .rounded))
            .foregroundStyle(.secondary)
            .fixedSize(horizontal: false, vertical: true)
    }
}
