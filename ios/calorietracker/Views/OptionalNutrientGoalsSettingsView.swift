import SwiftUI

struct OptionalNutrientGoalsSettingsView: View {
    let profile: UserProfile

    @AppStorage(OptionalNutrientGoals.storageKey) private var storedGoalsData = Data()
    @AppStorage(AminoAcidSettings.enabledKey) private var aminoAcidsEnabled = false
    @State private var goals: OptionalNutrientGoals = .current
    @State private var editingNutrient: OptionalNutrient?

    var body: some View {
        List {
            ForEach(NutrientGroup.allCases) { group in
                Section {
                    ForEach(group.nutrients.compactMap(\.optionalNutrient)) { row(for: $0) }
                } header: {
                    Text(group.title)
                } footer: {
                    if group == NutrientGroup.allCases.last {
                        Text("Goal updates keep your custom values. Set a nutrient back to its default to let AI adjust it again.")
                    }
                }
                .listRowBackground(AppColors.appCard)
            }

            Section {
                Toggle(isOn: $aminoAcidsEnabled) {
                    SettingsLabel("Amino acids", systemImage: "atom")
                }
                .tint(AppColors.calorie)
            } footer: {
                Text("When on, AI food analyses also estimate the 9 essential amino acids. Values are AI estimates, not measurements.")
            }
            .listRowBackground(AppColors.appCard)
        }
        .settingsList()
        .navigationTitle("Other Nutrients")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            goals = OptionalNutrientGoals.decoded(from: storedGoalsData)
        }
        .onChange(of: storedGoalsData) { _, newData in
            goals = OptionalNutrientGoals.decoded(from: newData)
        }
        .sheet(item: $editingNutrient) { nutrient in
            NutritionPickerSheet(
                label: nutrient.displayName,
                unit: nutrient.unit,
                currentValue: goals.savedGoal(for: nutrient),
                range: nutrient.range,
                step: nutrient.step,
                scale: nutrient.goalScale,
                allowsCustomValue: true,
                guidanceUpperLimit: nutrient.generalAdultUpperLimit,
                customValueDetail: nutrient.customValueDetail
            ) { value in
                save(goals.settingGoal(value, for: nutrient))
            }
        }
    }

    private func row(for nutrient: OptionalNutrient) -> some View {
        Button {
            editingNutrient = nutrient
        } label: {
            HStack(spacing: 12) {
                Label {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(nutrient.displayName)
                        Text(nutrient.localizedGoalStyle)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                } icon: {
                    Image(systemName: nutrient.outlineIconName)
                        .foregroundStyle(AppColors.nutrient(HomeTopNutrient(rawValue: nutrient.rawValue)))
                }
                Spacer(minLength: 0)
                Text(verbatim: "\(goals.goal(for: nutrient).formatted()) \(nutrient.unit)")
                    .foregroundStyle(.secondary)
                SettingsChevron()
            }
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("nutrientGoal.\(nutrient.rawValue)")
    }

    private func save(_ newGoals: OptionalNutrientGoals) {
        let normalized = newGoals.mergedWithDefaults()
        goals = normalized
        storedGoalsData = normalized.encodedData
    }
}
