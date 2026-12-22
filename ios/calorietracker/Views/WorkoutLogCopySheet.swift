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
                    Picker("What to copy", selection: $includeSetDetails) {
                        Text("Without details").tag(false)
                        Text("With set details").tag(true)
                    }
                    .pickerStyle(.segmented)
                    .listRowBackground(Color.workoutPanel.opacity(0.24))
                    Text(includeSetDetails
                         ? "Copies sets, weights, reps, RPE, units, and timers."
                         : "Adds exercise names only, with blank sets.")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(Color.workoutMutedText)
                        .listRowBackground(Color.workoutPanel.opacity(0.24))
                } header: {
                    Text("What to copy")
                }
                if days.isEmpty {
                    ContentUnavailableView("No previous workouts", systemImage: "calendar.badge.exclamationmark")
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                } else {
                    ForEach(days) { day in
                        Button {
                            onCopy(day.date, includeSetDetails)
                        } label: {
                            WorkoutLogCopyDayRow(day: day)
                        }
                        .buttonStyle(.plain)
                        .listRowBackground(Color.workoutPanel.opacity(0.24))
                        .listRowSeparatorTint(Color.workoutHairline.opacity(0.28))
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .listStyle(.plain)
            .background(Color.workoutBackground)
            .navigationTitle("Copy to \(targetTitle)")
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
}

private struct WorkoutLogCopyDayRow: View {
    let day: WorkoutLogCopyDay

    private var workoutNames: String {
        let names = day.exercises.prefix(3).map(\.name).joined(separator: ", ")
        let remaining = day.exercises.count - 3
        return remaining > 0 ? "\(names) + \(remaining)" : names
    }

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            Image(systemName: "calendar")
                .font(.headline.weight(.black))
                .foregroundStyle(Color.workoutAccent)
                .frame(width: 38, height: 38)
                .background(Color.workoutCard.opacity(0.60), in: Circle())
                .overlay {
                    Circle()
                        .stroke(Color.workoutHairline.opacity(0.34), lineWidth: 0.7)
                }

            VStack(alignment: .leading, spacing: 4) {
                Text(dayTitle)
                    .font(.headline.weight(.semibold))
                    .foregroundStyle(Color.workoutCharcoal)
                    .lineLimit(1)
                Text(workoutNames)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(Color.workoutMutedText)
                    .lineLimit(2)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            VStack(alignment: .trailing, spacing: 4) {
                Text("\(day.exercises.count)")
                    .font(.system(.title3, design: .rounded, weight: .black).monospacedDigit())
                    .foregroundStyle(Color.workoutAccent)
                Text(day.exercises.count == 1 ? "workout" : "workouts")
                    .font(.caption2.weight(.heavy))
                    .foregroundStyle(Color.workoutMutedText)
            }

            Image(systemName: "plus")
                .font(.caption.weight(.black))
                .foregroundStyle(Color.workoutOnAccent)
                .frame(width: 28, height: 28)
                .background(Color.workoutAccent, in: Circle())
        }
        .padding(.vertical, 4)
    }

    private var dayTitle: String {
        if Calendar.current.isDateInToday(day.date) { return String(localized: "Today") }
        if Calendar.current.isDateInYesterday(day.date) { return String(localized: "Yesterday") }
        return day.date.formatted(.dateTime.weekday(.wide).month(.abbreviated).day())
    }
}
