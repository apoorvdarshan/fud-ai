import SwiftUI

// MARK: - Nutrition Detail View
struct NutritionDetailView: View {
    let date: Date
    @Binding var homeTopNutrientsRaw: String
    @Environment(FoodStore.self) private var foodStore
    @Environment(ProfileStore.self) private var profileStore
    @Environment(WaterStore.self) private var waterStore
    @Environment(\.dismiss) private var dismiss
    @AppStorage(OptionalNutrientGoals.storageKey) private var optionalNutrientGoalsData = Data()
    @AppStorage(WaterSettings.enabledKey) private var waterTrackingEnabled = false
    @AppStorage(WaterSettings.dailyGoalKey) private var waterDailyGoal = WaterSettings.defaultDailyGoalMl
    @AppStorage(WaterSettings.unitKey) private var waterUnitRaw = WaterUnit.defaultUnit.rawValue
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @AppStorage(AminoAcidSettings.enabledKey) private var aminoAcidsEnabled = false
    @State private var showHomeNutrientPicker = false

    private var userProfile: UserProfile { profileStore.profile }
    private var optionalNutrientGoals: OptionalNutrientGoals { OptionalNutrientGoals.decoded(from: optionalNutrientGoalsData) }
    private var homeTopNutrients: [HomeTopNutrient] { HomeTopNutrient.selection(from: homeTopNutrientsRaw) }
    private var waterUnit: WaterUnit { WaterUnit(rawValue: waterUnitRaw) ?? .defaultUnit }
    private var homeTopNutrientNames: String {
        let nutrientNames = homeTopNutrients.map(\.displayName)
        return (waterTrackingEnabled ? nutrientNames + ["Water"] : nutrientNames)
            .joined(separator: ", ")
    }

    var body: some View {
        let _ = profileStore.profile
        return NavigationStack {
            List {
                Section {
                    Button {
                        showHomeNutrientPicker = true
                    } label: {
                        AppRow(
                            systemImage: "square.grid.2x2.fill",
                            title: String(localized: "Home Nutrient Cards"), subtitle: homeTopNutrientNames
                        ) {
                            Image(systemName: "chevron.right")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.tertiary)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("nutrition.homeCards")
                    .accessibilityValue(homeTopNutrientNames)
                }
                .listRowBackground(AppColors.appCard)

                // Only food can be planned, so a later day has no water to show.
                if waterTrackingEnabled, !MealPlanning.isPlanned(date) {
                    Section {
                        NutritionDetailRow(
                            icon: "drop.fill",
                            color: AppColors.water,
                            label: "Water",
                            value: waterUnit.displayValue(forMilliliters: waterStore.total(on: date)),
                            unit: waterUnit.symbol,
                            goal: waterUnit.displayValue(forMilliliters: waterDailyGoal),
                            progress: Self.fraction(Double(waterStore.total(on: date)), of: Double(waterDailyGoal))
                        )
                    } header: {
                        NutritionSectionTitle("Water")
                    } footer: {
                        Text("Water is shown after your selected nutrients while Water Tracking is enabled.")
                    }
                    .listRowBackground(AppColors.appCard)
                }

                Section {
                    NutritionDetailRow(label: "Calories", value: energyUnit.number(kcal: foodStore.calories(for: date)), unit: energyUnit.symbol, goal: energyUnit.number(kcal: userProfile.effectiveCalories), progress: Self.fraction(Double(foodStore.calories(for: date)), of: Double(userProfile.effectiveCalories)))
                    NutritionDetailRow(label: "Protein", value: MacroValueFormatter.grouped(foodStore.protein(for: date)), unit: "g", goal: "\(userProfile.effectiveProtein)", progress: Self.fraction(foodStore.protein(for: date), of: Double(userProfile.effectiveProtein)))
                    NutritionDetailRow(label: "Carbs", value: MacroValueFormatter.grouped(foodStore.carbs(for: date)), unit: "g", goal: "\(userProfile.effectiveCarbs)", progress: Self.fraction(foodStore.carbs(for: date), of: Double(userProfile.effectiveCarbs)))
                    NutritionDetailRow(label: "Fat", value: MacroValueFormatter.grouped(foodStore.fat(for: date)), unit: "g", goal: "\(userProfile.effectiveFat)", progress: Self.fraction(foodStore.fat(for: date), of: Double(userProfile.effectiveFat)))
                } header: {
                    NutritionSectionTitle("Macros")
                }
                .listRowBackground(AppColors.appCard)

                Section {
                    optionalNutritionRow(.sugar, value: foodStore.sugar(for: date))
                    optionalNutritionRow(.addedSugar, value: foodStore.addedSugar(for: date))
                    optionalNutritionRow(.fiber, value: foodStore.fiber(for: date))
                    optionalNutritionRow(.saturatedFat, value: foodStore.saturatedFat(for: date))
                    NutritionDetailRow(label: "Mono Unsat. Fat", value: formatMicro(foodStore.monounsaturatedFat(for: date)), unit: "g")
                    NutritionDetailRow(label: "Poly Unsat. Fat", value: formatMicro(foodStore.polyunsaturatedFat(for: date)), unit: "g")
                    optionalNutritionRow(.cholesterol, value: foodStore.cholesterol(for: date))
                    optionalNutritionRow(.caffeine, value: foodStore.caffeine(for: date))
                    optionalNutritionRow(.sodium, value: foodStore.sodium(for: date))
                    optionalNutritionRow(.potassium, value: foodStore.potassium(for: date))
                    optionalNutritionRow(.transFat, value: foodStore.transFat(for: date))
                    optionalNutritionRow(.calcium, value: foodStore.calcium(for: date))
                    optionalNutritionRow(.iron, value: foodStore.iron(for: date))
                    optionalNutritionRow(.magnesium, value: foodStore.magnesium(for: date))
                    optionalNutritionRow(.zinc, value: foodStore.zinc(for: date))
                    optionalNutritionRow(.vitaminA, value: foodStore.vitaminA(for: date))
                    optionalNutritionRow(.vitaminC, value: foodStore.vitaminC(for: date))
                    optionalNutritionRow(.vitaminD, value: foodStore.vitaminD(for: date))
                    optionalNutritionRow(.vitaminB12, value: foodStore.vitaminB12(for: date))
                    optionalNutritionRow(.vitaminE, value: foodStore.vitaminE(for: date))
                    optionalNutritionRow(.vitaminK, value: foodStore.vitaminK(for: date))
                    optionalNutritionRow(.folate, value: foodStore.folate(for: date))
                    optionalNutritionRow(.omega3, value: foodStore.omega3(for: date))
                    ForEach(SupplementalNutrient.allCases) { nutrient in
                        optionalNutritionRow(
                            nutrient.optionalNutrient,
                            value: foodStore.supplementalNutrient(nutrient, for: date)
                        )
                    }
                } header: {
                    NutritionSectionTitle("Detailed Nutrition")
                }
                .listRowBackground(AppColors.appCard)

                if aminoAcidsEnabled {
                    AminoAcidDailySection(
                        totals: foodStore.aminoAcidTotals(for: date),
                        bodyWeightKg: userProfile.weightKg
                    )
                    .listRowBackground(AppColors.appCard)
                }
            }
            .scrollContentBackground(.hidden)
            .background(AppColors.appBackground)
            .navigationTitle("Nutrition Details")
            .navigationBarTitleDisplayMode(.inline)
            .sheet(isPresented: $showHomeNutrientPicker) {
                HomeNutrientPickerSheet(
                    selectionRawValue: $homeTopNutrientsRaw,
                    waterTrackingEnabled: waterTrackingEnabled
                )
            }
            .onChange(of: homeTopNutrientsRaw) { _, _ in
                refreshWidgetSnapshot()
            }
            .onChange(of: optionalNutrientGoalsData) { _, _ in
                refreshWidgetSnapshot()
            }
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                        .tint(AppColors.calorie)
                }
            }
        }
    }

    private func refreshWidgetSnapshot() {
        WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: userProfile)
    }

    private func formatMicro(_ value: Double) -> String {
        value == 0 ? "—" : MacroValueFormatter.grouped(value)
    }

    private func optionalNutritionRow(_ nutrient: OptionalNutrient, value: Double) -> some View {
        NutritionDetailRow(
            label: nutrient.displayName,
            value: formatMicro(value),
            unit: nutrient.unit,
            goal: optionalNutrientGoals.goal(for: nutrient).formatted(),
            progress: Self.fraction(value, of: Double(optionalNutrientGoals.goal(for: nutrient)))
        )
    }

    /// Nil without a goal, so the row shows no bar.
    static func fraction(_ value: Double, of goal: Double) -> Double? {
        goal > 0 ? value / goal : nil
    }
}

/// The title above a group of nutrients.
struct NutritionSectionTitle: View {
    let title: LocalizedStringKey

    init(_ title: LocalizedStringKey) { self.title = title }

    var body: some View {
        Text(title)
            .font(.system(.title3, design: .rounded, weight: .bold))
            // Color.primary, because a list header dims the plain .primary.
            .foregroundStyle(Color.primary)
            .textCase(nil)
    }
}

struct NutritionDetailRow: View {
    var icon: String? = nil
    var color: Color = AppColors.calorie
    let label: String
    let value: String
    let unit: String
    var goal: String? = nil
    /// How far toward the goal, 0–1 or more; shows a slanted bar under the row.
    var progress: Double? = nil

    var body: some View {
        HStack(spacing: 12) {
            if let icon { AppIconTile(icon, color: color) }
            VStack(alignment: .leading, spacing: 7) {
                ViewThatFits(in: .horizontal) {
                    HStack(alignment: .firstTextBaseline, spacing: 12) {
                        name.lineLimit(1)
                        Spacer(minLength: 0)
                        amount
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        name
                        amount
                    }
                }
                if let progress {
                    SlantedProgressBar(
                        progress: progress, colors: [color], height: 6, count: 20, gap: 2,
                        glows: false, track: Color.primary.opacity(0.1)
                    )
                }
            }
        }
        .accessibilityElement(children: .combine)
    }

    private var isEmpty: Bool { value == "—" }

    private var name: some View {
        Text(LocalizedDisplayText.text(label))
            .font(.system(.body, design: .rounded))
    }

    private var amount: some View {
        HStack(alignment: .firstTextBaseline, spacing: 3) {
            Text(value)
                .font(.system(.body, design: .rounded, weight: isEmpty ? .regular : .bold))
                .foregroundStyle(isEmpty ? .secondary : .primary)
                .contentTransition(.numericText())
            Text(goal.map { "/ \($0) \(unit)" } ?? unit)
                .font(.system(.footnote, design: .rounded))
                .foregroundStyle(.secondary)
        }
        .monospacedDigit()
        .lineLimit(1)
        // Only the largest text on a narrow phone needs it.
        .minimumScaleFactor(0.6)
    }
}
