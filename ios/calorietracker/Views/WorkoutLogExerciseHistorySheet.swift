import SwiftUI

struct WorkoutLogExerciseHistoryRequest: Identifiable {
    let itemID: String
    let name: String

    var id: String { itemID.isEmpty ? name : itemID }
    var title: String { ExerciseLabels.current.names[itemID] ?? name }
}

struct WorkoutLogExerciseHistorySheet: View {
    let request: WorkoutLogExerciseHistoryRequest
    let selectedDate: Date
    let weightUnit: WeightUnit
    let history: [StrengthExerciseLiftDay]
    let onClose: () -> Void
    @Environment(StrengthWorkoutStore.self) private var workoutStore

    var body: some View {
        NavigationStack {
            List {
                GymExerciseStatsSections(
                    stats: GymStats.exercise(
                        itemID: request.itemID,
                        normalizedName: StrengthExerciseLiftHistory.normalizedName(request.name),
                        in: workoutStore.gymDays
                    ),
                    unit: weightUnit
                )
                Section {
                    if history.isEmpty {
                        AppEmptyState(systemImage: "clock.arrow.circlepath", title: String(localized: "No lift history yet"))
                            .listRowBackground(AppColors.appCard)
                    }
                    ForEach(history) { day in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(dayTitle(for: day.dateKey))
                                .font(.system(.body, design: .rounded, weight: .semibold))
                            Text(StrengthExerciseLiftHistory.formatSummary(day.sets, displayUnit: weightUnit))
                                .font(.system(.subheadline, design: .rounded))
                                .monospacedDigit()
                                .foregroundStyle(.secondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        .padding(.vertical, 2)
                        .listRowBackground(AppColors.appCard)
                    }
                } header: {
                    if !history.isEmpty { Text("History") }
                }
            }
            .scrollContentBackground(.hidden)
            .listStyle(.insetGrouped)
            .contentMargins(.top, 8, for: .scrollContent)
            .background(Color.workoutBackground)
            .navigationTitle(request.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done", action: onClose)
                        .fontWeight(.semibold)
                        .tint(Color.workoutAccent)
                }
            }
        }
    }

    private func dayTitle(for dateKey: String) -> String {
        guard let date = StrengthWorkoutStore.date(for: dateKey) else { return dateKey }
        if Calendar.current.isDateInToday(date) { return String(localized: "Today") }
        if Calendar.current.isDateInYesterday(date) { return String(localized: "Yesterday") }
        if Calendar.current.isDate(date, inSameDayAs: selectedDate) { return String(localized: "Selected day") }
        return date.formatted(.dateTime.weekday(.wide).month(.abbreviated).day().year())
    }
}
