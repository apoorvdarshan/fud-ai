import SwiftUI

/// Full workout-calorie history, intentionally mirroring Weight and Body Fat History.
struct WorkoutHistoryView: View {
    let sessions: [StrengthWorkoutSession]
    let onDelete: (StrengthWorkoutSession) -> Void

    @Environment(\.dismiss) private var dismiss
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @State private var pendingDeletion: StrengthWorkoutSession?
    @State private var visibleSessions: [StrengthWorkoutSession] = []
    @AppStorage(HeightUnit.storageKey) private var heightUnit = HeightUnit.ftin

    /// The day, and a line for each exercise with a distance.
    private func detail(_ session: StrengthWorkoutSession) -> String {
        let distances = session.exercises.compactMap { exercise in
            CardioDistance.summary(
                sport: exercise.cardioSport, meters: exercise.distance, seconds: exercise.durationSeconds, metric: heightUnit == .cm
            ).map { "\(exercise.name) · \($0)" }
        }
        return ([workoutHistoryFormatter.string(from: session.calendarDiaryDate)] + distances).joined(separator: "\n")
    }

    var body: some View {
        NavigationStack {
            List {
                ForEach(visibleSessions) { session in
                    ProgressHistoryRow(
                        title: energyUnit.format(kcal: session.caloriesBurned ?? 0),
                        detail: detail(session)
                    ) { pendingDeletion = session }
                }
            }
            .progressHistoryList()
            .navigationTitle("Workout History")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .onAppear {
            visibleSessions = sessions
                .filter { $0.caloriesBurned != nil }
                .sorted {
                    if $0.stableDiaryDateKey == $1.stableDiaryDateKey {
                        return $0.completedAt > $1.completedAt
                    }
                    return $0.stableDiaryDateKey > $1.stableDiaryDateKey
                }
        }
        .alert("Delete Workout Entry", isPresented: Binding(
            get: { pendingDeletion != nil },
            set: { if !$0 { pendingDeletion = nil } }
        )) {
            Button("Cancel", role: .cancel) { pendingDeletion = nil }
            Button("Delete", role: .destructive) {
                if let session = pendingDeletion {
                    visibleSessions.removeAll { $0.id == session.id }
                    onDelete(session)
                }
                pendingDeletion = nil
            }
        } message: {
            if let session = pendingDeletion {
                Text("Remove \(workoutHistoryFormatter.string(from: session.calendarDiaryDate))'s entry of \(energyUnit.format(kcal: session.caloriesBurned ?? 0))? This also deletes the matching sample from Apple Health. The dated workout plan stays in your diary.")
            }
        }
    }
}

private let workoutHistoryFormatter: DateFormatter = {
    let formatter = DateFormatter()
    formatter.dateStyle = .medium
    formatter.timeStyle = .none
    return formatter
}()

/// Read-only sessions from Apple Health and from COROS shown in the workout diary, a card for each.
struct ImportedHealthWorkoutDaySection: View {
    let workouts: [ImportedHealthWorkout]

    var body: some View {
        VStack(spacing: AppLayout.cardSpacing) {
            card(String(localized: "Apple Health"), workouts.filter { $0.corosID == nil })
            card("COROS", workouts.filter { $0.corosID != nil })
        }
    }

    @ViewBuilder
    private func card(_ title: String, _ workouts: [ImportedHealthWorkout]) -> some View {
        if !workouts.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 12) {
                    AppIconTile("applewatch", color: AppColors.energyBurn)
                    AppCardHeader(title: title)
                    AppStatusTag(text: String(localized: "Imported"), color: .secondary)
                }

                ForEach(workouts) { workout in
                    ImportedHealthWorkoutRow(workout: workout)
                }
            }
            .appCard()
        }
    }
}

struct ImportedHealthWorkoutRow: View {
    let workout: ImportedHealthWorkout
    @AppStorage(HeightUnit.storageKey) private var heightUnit = HeightUnit.ftin
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit

    private var timeRangeText: String {
        let duration = ImportedHealthWorkoutFormatting.durationText(seconds: workout.durationSeconds)
        if workout.hasUnknownTime == true { return duration }
        let formatter = DateFormatter()
        formatter.dateStyle = .none
        formatter.timeStyle = .short
        let times = "\(formatter.string(from: workout.startedAt)) – \(formatter.string(from: workout.endedAt))"
        return String(localized: "\(duration) · \(times)")
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .firstTextBaseline) {
                Text(ImportedHealthWorkoutFormatting.localizedTitle(workout.activityTitle))
                    .font(.system(.body, design: .rounded, weight: .medium))
                Spacer()
                if let calories = workout.totalEnergyBurned, calories > 0 {
                    Text(energyUnit.format(kcal: calories))
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .foregroundStyle(AppColors.calorie)
                }
            }
            Text(verbatim: timeRangeText)
                .font(.system(.caption, design: .rounded))
                .foregroundStyle(.secondary)
            if let distance = CardioDistance.summary(
                sport: workout.cardioSport, meters: workout.distance, seconds: Double(workout.durationSeconds), metric: heightUnit == .cm
            ) {
                Text(verbatim: distance)
                    .font(.system(.caption, design: .rounded, weight: .medium))
                    .foregroundStyle(Color.workoutAccent)
            }
            if let sourceSummary = workout.sourceSummary {
                Text(sourceSummary)
                    .font(.system(.caption, design: .rounded))
                    .foregroundStyle(.secondary)
            }
        }
        .accessibilityElement(children: .combine)
    }
}

/// Read-only history for Apple Watch / Health and COROS workouts imported into Fud AI.
struct ImportedHealthWorkoutHistoryView: View {
    let workouts: [ImportedHealthWorkout]

    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                ForEach(workouts) { workout in
                    VStack(alignment: .leading, spacing: 4) {
                        ImportedHealthWorkoutRow(workout: workout)
                        Text(workoutHistoryFormatter.string(from: workout.calendarDiaryDate))
                            .font(.system(.caption, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                    .listRowBackground(AppColors.appCard)
                }
            }
            .progressHistoryList()
            .navigationTitle(ImportedHealthWorkoutFormatting.listTitle(withCOROS: workouts.contains { $0.corosID != nil }))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}
