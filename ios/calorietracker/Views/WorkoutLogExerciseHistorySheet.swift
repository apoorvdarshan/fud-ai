import SwiftUI

struct WorkoutLogExerciseHistoryRequest: Identifiable {
    let itemID: String
    let name: String

    var id: String { itemID }
}

struct WorkoutLogExerciseHistorySheet: View {
    let request: WorkoutLogExerciseHistoryRequest
    let selectedDate: Date
    let weightUnit: WeightUnit
    let history: [StrengthExerciseLiftDay]
    let onClose: () -> Void

    var body: some View {
        NavigationStack {
            List {
                if history.isEmpty {
                    AppEmptyState(systemImage: "clock.arrow.circlepath", title: String(localized: "No lift history yet"))
                        .listRowBackground(AppColors.appCard)
                } else {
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
                }
            }
            .scrollContentBackground(.hidden)
            .listStyle(.insetGrouped)
            .background(Color.workoutBackground)
            .navigationTitle(request.name)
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
