import SwiftUI

/// Workout preferences embedded directly in Fud AI's main Settings list.
struct WorkoutLoggingSettingsSection: View {
    @Environment(StrengthWorkoutStore.self) private var workoutStore
    @AppStorage(OutdoorActivitySettings.enabledKey) private var walkRunQuickLogEnabled = false

    @State private var draft = StrengthWorkoutPreferences()
    @State private var hasLoaded = false

    var body: some View {
        sections
            .onAppear(perform: loadPreferences)
            .onChange(of: draft) { _, newValue in
                guard hasLoaded else { return }
                workoutStore.updatePreferences { $0 = newValue }
            }
    }

    @ViewBuilder private var sections: some View {
        Section {
            HStack {
                SettingsLabel("Walk & Run", systemImage: "figure.walk", color: AppColors.energyBurn)
                Spacer()
                Toggle("Walk & Run", isOn: $walkRunQuickLogEnabled)
                    .labelsHidden()
                    .tint(AppColors.calorie)
            }
        } footer: {
            Text("Off by default. When enabled, Walking and Running appear in the Workouts + menu for quick outdoor logging.")
        }
        .listRowBackground(AppColors.appCard)
        Section {
            SettingsMenuRow(
                title: String(localized: "Training Split"), systemImage: "square.grid.2x2.fill", color: AppColors.energyBurn,
                selection: $draft.split, options: StrengthWorkoutSplit.selectableCases, label: \.localizedTitle, help: .trainingSplit
            )

            SettingsMenuRow(
                title: String(localized: "RPE Scale"), systemImage: "gauge.with.dots.needle.50percent", color: AppColors.energyBurn,
                selection: $draft.rpeScale, options: StrengthWorkoutRPEScale.allCases, label: \.localizedTitle
            )
        } footer: {
            rpeScaleGuide
        }
        .listRowBackground(AppColors.appCard)
        Section {
            SettingsMenuRow(
                title: String(localized: "Rest Timer"),
                systemImage: "hourglass",
                color: AppColors.energyBurn,
                selection: Binding(
                    get: { draft.restSeconds },
                    set: { draft.restTimerSeconds = $0 }
                ),
                options: WorkoutRestTimerSetting.options,
                label: WorkoutRestTimerSetting.label(for:)
            )
        } footer: {
            Text("Counts down after you log a set today. With notifications on, Fud AI alerts you when rest ends in the background.")
        }
        .listRowBackground(AppColors.appCard)
    }

    private func loadPreferences() {
        guard !hasLoaded else { return }
        draft = workoutStore.preferences
        hasLoaded = true
    }

    private var rpeScaleGuide: some View {
        VStack(alignment: .leading, spacing: 5) {
            Text("**Strength 1–10:** Lifting effort based on how many reps you had left.")
            Text("**CR10 0–10:** General effort from rest to maximum.")
            Text("**Borg 6–20:** Endurance effort linked to breathing and heart rate.")
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel(
            "RPE scale guide. Strength 1 to 10 measures lifting effort by reps left. CR10 0 to 10 measures general effort from rest to maximum. Borg 6 to 20 measures endurance effort using breathing and heart rate."
        )
    }
}
