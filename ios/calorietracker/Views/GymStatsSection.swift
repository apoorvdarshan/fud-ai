import Charts
import SwiftUI

/// Progress's Strength section: this week, a bar for each week, the sets of each muscle and the exercises trained.
struct GymStatsSection: View {
    let dateRange: ClosedRange<Date>
    @Environment(StrengthWorkoutStore.self) private var workouts
    @AppStorage("weekStartsOnMonday") private var weekStartsOnMonday = true
    @State private var openExercise: WorkoutLogExerciseHistoryRequest?
    @AppStorage(WeightUnit.storageKey) private var weightUnit = WeightUnit.lbs

    var body: some View {
        let days = workouts.gymDays
        let calendar = WeeklyRecap.calendar(weekStartsOnMonday: weekStartsOnMonday)
        let muscles = GymStats.muscleSets(days, in: dateRange)
        let exercises = GymStats.exercises(days, in: dateRange)
        VStack(spacing: AppLayout.cardSpacing) {
            GymWeeksCard(
                weeks: GymStats.weeks(days, in: dateRange, calendar: calendar),
                comparison: GymStats.comparison(days, calendar: calendar),
                calendar: calendar, unit: weightUnit
            )
            if !muscles.isEmpty {
                GymMusclesCard(sets: muscles, weeks: GymStats.weekCount(days, in: dateRange, calendar: calendar))
            }
            if !exercises.isEmpty {
                GymExercisesCard(exercises: exercises) { openExercise = $0 }
            }
        }
        .sheet(item: $openExercise) { request in
            WorkoutLogExerciseHistorySheet(
                request: request,
                selectedDate: .now,
                weightUnit: weightUnit,
                history: workouts.exerciseLiftHistory(
                    itemID: request.itemID, name: request.name,
                    before: Calendar.current.date(byAdding: .day, value: 1, to: .now) ?? .now
                ),
                onClose: { openExercise = nil }
            )
            .presentationDragIndicator(.visible)
        }
    }
}

private enum GymWeekMetric: CaseIterable {
    case workouts, sets, volume

    var title: String {
        switch self {
        case .workouts: String(localized: "Workouts")
        case .sets: String(localized: "Sets")
        case .volume: String(localized: "Volume", table: GymStats.table)
        }
    }

    func value(_ week: GymWeek) -> Double {
        switch self {
        case .workouts: Double(week.workouts)
        case .sets: Double(week.sets)
        case .volume: week.volumeKg
        }
    }

    func text(_ value: Double, unit: WeightUnit) -> String {
        self == .volume ? GymStats.volume(value, unit: unit) : value.formatted(.number.precision(.fractionLength(0...1)))
    }
}

private struct GymWeeksCard: View {
    let weeks: [GymWeek]
    let comparison: (thisWeek: GymWeek, before: [GymWeek])
    let calendar: Calendar
    let unit: WeightUnit
    @State private var metric = GymWeekMetric.workouts
    @Environment(\.dynamicTypeSize) private var typeSize

    /// Nothing is compared when the four weeks before are all empty.
    private var compares: Bool { comparison.before.contains { $0.sets > 0 } }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            AppCardHeader(title: String(localized: "Strength", table: GymStats.table))
            if typeSize.isAccessibilitySize { stackedNumbers } else { numbers }

            if weeks.isEmpty {
                AppEmptyState(
                    systemImage: "figure.strengthtraining.traditional", color: AppColors.energyBurn,
                    title: String(localized: "No strength training in this range", table: GymStats.table)
                )
            } else {
                Picker(selection: $metric) {
                    ForEach(GymWeekMetric.allCases, id: \.self) { Text(verbatim: $0.title).tag($0) }
                } label: {
                    Text("Strength", tableName: GymStats.table)
                }
                .pickerStyle(.segmented)
                .accessibilityIdentifier("progress.strength.metric")
                chart
                ProgressNote(String(localized: "Each bar is one week.", table: GymStats.table))
                if metric == .volume {
                    ProgressNote(String(localized: "Volume is weight × reps, added up.", table: GymStats.table))
                }
            }
        }
        .appCard()
    }

    private var averageTitle: String { String(localized: "4-week average", table: CardioDistance.table) }

    private func thisWeek(_ metric: GymWeekMetric) -> String { metric.text(metric.value(comparison.thisWeek), unit: unit) }

    private func average(_ metric: GymWeekMetric) -> String {
        metric.text(comparison.before.reduce(0) { $0 + metric.value($1) } / 4, unit: unit)
    }

    private var numbers: some View {
        Grid(alignment: .trailing, horizontalSpacing: 14, verticalSpacing: 8) {
            GridRow {
                Color.clear.gridCellUnsizedAxes([.horizontal, .vertical])
                Text("This week")
                if compares { Text(verbatim: averageTitle) }
            }
            .font(.system(.caption, design: .rounded))
            .foregroundStyle(.secondary)
            .accessibilityHidden(true)
            ForEach(GymWeekMetric.allCases, id: \.self) { metric in
                GridRow {
                    Text(verbatim: metric.title)
                        .font(.system(.subheadline, design: .rounded))
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Text(verbatim: thisWeek(metric))
                        .font(.system(.callout, design: .rounded, weight: .bold))
                        .foregroundStyle(AppColors.calorie)
                    if compares {
                        Text(verbatim: average(metric))
                            .font(.system(.callout, design: .rounded, weight: .semibold))
                            .foregroundStyle(.secondary)
                    }
                }
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(metric.title)
                .accessibilityValue(spoken(metric))
            }
        }
    }

    private func spoken(_ metric: GymWeekMetric) -> String {
        var text = "\(String(localized: "This week")): \(thisWeek(metric))"
        if compares { text += ", \(averageTitle): \(average(metric))" }
        return text
    }

    private var stackedNumbers: some View {
        VStack(alignment: .leading, spacing: 14) {
            ForEach(GymWeekMetric.allCases, id: \.self) { metric in
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: metric.title).font(.system(.headline, design: .rounded))
                    Text("This week").font(.system(.caption, design: .rounded)).foregroundStyle(.secondary)
                    Text(verbatim: thisWeek(metric))
                        .font(.system(.callout, design: .rounded, weight: .bold))
                        .foregroundStyle(AppColors.calorie)
                    if compares {
                        Text(verbatim: averageTitle).font(.system(.caption, design: .rounded)).foregroundStyle(.secondary)
                        Text(verbatim: average(metric)).font(.system(.callout, design: .rounded, weight: .semibold))
                    }
                }
                .accessibilityElement(children: .combine)
            }
        }
    }

    private var chart: some View {
        Chart(weeks) { week in
            BarMark(
                x: .value("Week", week.start, unit: .weekOfYear, calendar: calendar),
                y: .value("Amount", metric == .volume ? GymStats.displayValue(week.volumeKg, unit: unit) : metric.value(week)),
                width: weeks.count > 4 ? .ratio(0.62) : .fixed(36)
            )
            .foregroundStyle(AppColors.energyBurn)
            .cornerRadius(4)
            .accessibilityLabel(week.start.formatted(date: .abbreviated, time: .omitted))
            .accessibilityValue("\(metric.title): \(metric.text(metric.value(week), unit: unit))")
        }
        .modifier(ProgressWeekAxes(starts: weeks.map(\.start), calendar: calendar) {
            // Half a workout is no label.
            $0 == $0.rounded() ? $0.formatted(.number.precision(.fractionLength(0))) : ""
        })
    }
}

private struct GymMusclesCard: View {
    let sets: [String: Int]
    let weeks: Double

    private var muscles: [(name: String, sets: Int)] {
        sets.map { (name: ExerciseLabels.term($0.key), sets: $0.value) }.sorted { first, second in
            if first.sets != second.sets { return first.sets > second.sets }
            return first.name.localizedStandardCompare(second.name) == .orderedAscending
        }
    }

    var body: some View {
        let muscles = muscles
        let most = Double(muscles.first?.sets ?? 1)
        VStack(alignment: .leading, spacing: 12) {
            AppCardHeader(title: String(localized: "Sets for each muscle per week", table: GymStats.table))
            ForEach(muscles, id: \.name) { muscle in
                row(muscle.name, average: Double(muscle.sets) / weeks, share: Double(muscle.sets) / most)
            }
            ProgressNote(String(localized: "The average for this time range. Only the main muscles of an exercise count.", table: GymStats.table))
        }
        .appCard()
    }

    private func row(_ name: String, average: Double, share: Double) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(verbatim: name).frame(maxWidth: .infinity, alignment: .leading)
                Text(average, format: .number.precision(.fractionLength(0...1)))
                    .fontWeight(.bold)
                    .monospacedDigit()
            }
            .font(.system(.subheadline, design: .rounded))
            Capsule()
                .fill(Color.primary.opacity(0.1))
                .overlay(alignment: .leading) {
                    GeometryReader { proxy in
                        Capsule().fill(AppColors.energyBurn).frame(width: max(6, proxy.size.width * share))
                    }
                }
                .frame(height: 6)
        }
        .accessibilityElement(children: .combine)
    }
}

private struct GymExercisesCard: View {
    let exercises: [(exercise: GymExercise, date: Date)]
    let open: (WorkoutLogExerciseHistoryRequest) -> Void
    @State private var showsAll = false
    private static let shortCount = 8

    var body: some View {
        let count = showsAll ? exercises.count : min(exercises.count, Self.shortCount)
        VStack(alignment: .leading, spacing: 4) {
            AppCardHeader(title: String(localized: "Exercises", table: GymStats.table))
            LazyVStack(spacing: 0) {
                ForEach(0..<count, id: \.self) { index in
                    if index > 0 { Divider() }
                    row(index)
                }
            }
            if count < exercises.count {
                Button(String(localized: "Show all", table: GymStats.table)) { showsAll = true }
                    .buttonStyle(AppSecondaryButtonStyle())
                    .padding(.top, 8)
            }
        }
        .appCard()
    }

    private func row(_ index: Int) -> some View {
        let item = exercises[index]
        let request = WorkoutLogExerciseHistoryRequest(itemID: item.exercise.itemID, name: item.exercise.name)
        return Button { open(request) } label: {
            AppRow(title: request.title, subtitle: item.date.formatted(date: .abbreviated, time: .omitted)) {
                Image(systemName: "chevron.forward")
                    .font(.system(.footnote, weight: .semibold))
                    .foregroundStyle(.tertiary)
            }
            .padding(.vertical, 4)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("progress.strength.exercise.\(index)")
    }
}

/// `ProgressCardNote` for text from another table.
private struct ProgressNote: View {
    let text: String
    init(_ text: String) { self.text = text }

    var body: some View {
        Text(verbatim: text)
            .font(.system(.footnote, design: .rounded))
            .foregroundStyle(.secondary)
            .fixedSize(horizontal: false, vertical: true)
    }
}
