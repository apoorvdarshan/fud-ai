import SwiftUI

/// Why the calorie goal doesn't grow with a workout. Shown once to people who already use the
/// app, and from its row in Settings.
struct WorkoutCaloriesIntro: View {
    static let table = "WorkoutCalories"
    static var title: String { String(localized: "How workout calories count", table: table) }

    let close: () -> Void
    @AppStorage(EnergyBurnSettings.enabledKey) private var energyBurnOn = false
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var textHeight: CGFloat?

    var body: some View {
        NavigationStack {
            List {
                Section {
                    VStack(alignment: .leading, spacing: 16) {
                        Text(Self.title)
                            .font(.system(.title3, design: .rounded, weight: .bold))
                            .accessibilityAddTraits(.isHeader)
                        part(
                            "target", AppColors.calorie,
                            String(localized: "Your goal already includes workouts", table: Self.table),
                            String(localized: "They’re part of your Activity Level, so adding them again would count them twice.", table: Self.table)
                        )
                        part(
                            "scalemass.fill", AppColors.body,
                            String(localized: "Just log food and weight", table: Self.table),
                            String(localized: "After about 3 weeks, Fud AI can estimate your real burn from your own results, wherever you work out.", table: Self.table)
                        )
                        part(
                            "applewatch", AppColors.energyBurn,
                            String(localized: "Your watch may show a different number", table: Self.table),
                            String(localized: "It can include calories you’d burn at rest, which Fud AI’s workout estimates leave out.", table: Self.table)
                        )
                        if !energyBurnOn {
                            part(
                                "flame", AppColors.energyBurn,
                                String(localized: "Want your goal to follow your watch?", table: Self.table),
                                String(localized: "Turn on Energy Burn to use Apple Health until your own logs take over.", table: Self.table)
                            )
                        }
                    }
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { textHeight = $0 }
                    .listRowInsets(EdgeInsets(top: 20, leading: 20, bottom: 20, trailing: 20))
                }
                .listRowBackground(AppColors.appCard)
            }
            .contentMargins(.top, 8, for: .scrollContent)
            .scrollContentBackground(.hidden)
            .background(AppColors.appBackground)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                if !energyBurnOn {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Energy Burn") {
                            close()
                            VoiceAssistantNavigator.shared.show(.settings, settingsSection: .goalsNutrition, settingsTarget: .energyBurn)
                        }
                        .accessibilityIdentifier("workoutCalories.energyBurn")
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(action: close) { Text("Got it").foregroundStyle(AppColors.onCalorie) }
                        .buttonStyle(.borderedProminent)
                        .accessibilityIdentifier("workoutCalories.gotIt")
                }
            }
        }
        // As tall as its text, like OutsideWorkoutsIntro.
        .presentationDetents([textHeight.map { .height($0 + 135) } ?? .large])
    }

    private func part(_ systemImage: String, _ color: Color, _ title: String, _ text: String) -> some View {
        let layout = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
            : AnyLayout(HStackLayout(alignment: .top, spacing: 12))
        return layout {
            AppIconTile(systemImage, color: color)
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.system(.subheadline, design: .rounded, weight: .bold))
                Text(text)
                    .font(.system(.subheadline, design: .rounded))
                    .foregroundStyle(.secondary)
            }
        }
        .accessibilityElement(children: .combine)
    }
}

/// The row under Energy Burn that opens it again.
struct WorkoutCaloriesRow: View {
    @State private var isShown = false

    var body: some View {
        Button {
            isShown = true
        } label: {
            SettingsValueRow(
                title: WorkoutCaloriesIntro.title, systemImage: "questionmark.circle",
                color: AppColors.energyBurn, showsChevron: true
            )
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("settings.workoutCalories")
        .sheet(isPresented: $isShown) {
            WorkoutCaloriesIntro { isShown = false }
        }
    }
}
