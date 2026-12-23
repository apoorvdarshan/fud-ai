import SwiftUI

// MARK: - Copy prior day

struct WorkoutLogCopyDay: Identifiable {
    let date: Date
    let exercises: [StrengthPlannedExercise]

    var id: String { StrengthWorkoutStore.dateKey(for: date) }
}

struct WorkoutLogCopySheet: View {
    let days: [WorkoutLogCopyDay]
    let targetTitle: String
    let onCopy: (Date, Bool) -> Void
    let onClose: () -> Void
    @State private var includeSetDetails = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    VStack(alignment: .leading, spacing: 10) {
                        Picker("What to copy", selection: $includeSetDetails) {
                            Text("Without details").tag(false)
                            Text("With set details").tag(true)
                        }
                        .pickerStyle(.segmented)
                        Text(includeSetDetails
                             ? "Copies sets, weights, reps, RPE, units, and timers."
                             : "Adds exercise names only, with blank sets.")
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                    .padding(.vertical, 4)
                } header: {
                    Text("What to copy")
                }
                .listRowBackground(AppColors.appCard)
                if days.isEmpty {
                    AppEmptyState(systemImage: "calendar", color: AppColors.energyBurn, title: String(localized: "No previous workouts"))
                        .listRowBackground(AppColors.appCard)
                } else {
                    ForEach(days) { day in
                        Button {
                            onCopy(day.date, includeSetDetails)
                        } label: {
                            WorkoutLogCopyDayRow(day: day)
                        }
                        .buttonStyle(.plain)
                        .listRowBackground(AppColors.appCard)
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .listStyle(.insetGrouped)
            .background(Color.workoutBackground)
            .navigationTitle("Copy to \(targetTitle)")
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
}

private struct WorkoutLogCopyDayRow: View {
    let day: WorkoutLogCopyDay

    private var workoutNames: String {
        let names = day.exercises.prefix(3).map(\.name).joined(separator: ", ")
        let remaining = day.exercises.count - 3
        return remaining > 0 ? "\(names) + \(remaining)" : names
    }

    var body: some View {
        AppRow(systemImage: "calendar", color: AppColors.energyBurn, title: dayTitle, subtitle: workoutNames) {
            VStack(alignment: .trailing, spacing: 0) {
                Text("\(day.exercises.count)")
                    .font(.system(.headline, design: .rounded, weight: .bold).monospacedDigit())
                Text(day.exercises.count == 1 ? "workout" : "workouts")
                    .font(.system(.caption, design: .rounded))
                    .foregroundStyle(.secondary)
            }

            Image(systemName: "plus.circle.fill")
                .font(.system(size: 22, weight: .medium))
                .foregroundStyle(Color.workoutAccent)
        }
        .lineLimit(2)
        .contentShape(Rectangle())
    }

    private var dayTitle: String {
        if Calendar.current.isDateInToday(day.date) { return String(localized: "Today") }
        if Calendar.current.isDateInYesterday(day.date) { return String(localized: "Yesterday") }
        return day.date.formatted(.dateTime.weekday(.wide).month(.abbreviated).day())
    }
}
