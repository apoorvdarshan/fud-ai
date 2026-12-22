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
                    ContentUnavailableView("No lift history yet", systemImage: "clock.arrow.circlepath")
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                } else {
                    ForEach(history) { day in
                        VStack(alignment: .leading, spacing: 6) {
                            Text(dayTitle(for: day.dateKey))
                                .font(.headline.weight(.semibold))
                                .foregroundStyle(Color.workoutCharcoal)
                            Text(StrengthExerciseLiftHistory.formatSummary(day.sets, displayUnit: weightUnit))
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(Color.workoutMutedText)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        .padding(.vertical, 4)
                        .listRowBackground(Color.workoutPanel.opacity(0.24))
                        .listRowSeparatorTint(Color.workoutHairline.opacity(0.28))
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .listStyle(.plain)
            .background(Color.workoutBackground)
            .navigationTitle(request.name)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done", action: onClose)
                        .font(.headline.weight(.heavy))
                        .foregroundStyle(Color.workoutAccent)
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
