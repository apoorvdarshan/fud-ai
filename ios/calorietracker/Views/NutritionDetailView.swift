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
    @AppStorage(HomeTopNutrient.widgetStorageKey) private var widgetNutrientsRaw = ""
    @State private var showHomeNutrientPicker = false
    @State private var showWidgetNutrientPicker = false

    private var userProfile: UserProfile { profileStore.profile }
    private var optionalNutrientGoals: OptionalNutrientGoals { OptionalNutrientGoals.decoded(from: optionalNutrientGoalsData) }
    private var homeTopNutrients: [HomeTopNutrient] { HomeTopNutrient.selection(from: homeTopNutrientsRaw) }
    private var waterUnit: WaterUnit { WaterUnit(rawValue: waterUnitRaw) ?? .defaultUnit }
    private var homeTopNutrientNames: String {
        let nutrientNames = homeTopNutrients.map(\.displayName)
        return (waterTrackingEnabled ? nutrientNames + ["Water"] : nutrientNames)
            .joined(separator: ", ")
    }
    private var widgetNutrientNames: String {
        HomeTopNutrient.widgetSelection(from: widgetNutrientsRaw).map(\.displayName).joined(separator: ", ")
    }

    var body: some View {
        let _ = profileStore.profile
        let day = foodStore.nutrients(for: date)
        return NavigationStack {
            List {
                Section {
                    pickerRow(
                        icon: "square.grid.2x2.fill", title: String(localized: "Home Nutrient Cards"),
                        names: homeTopNutrientNames, isShown: $showHomeNutrientPicker
                    )
                    .accessibilityIdentifier("nutrition.homeCards")
                    pickerRow(
                        icon: "list.bullet.rectangle.fill",
                        title: String(localized: "Nutrients Widget", table: NutrientColors.table),
                        names: widgetNutrientNames, isShown: $showWidgetNutrientPicker
                    )
                    .accessibilityIdentifier("nutrition.widget")
                }
                .listRowBackground(AppColors.appCard)

                // Only food can be planned, so a later day has no water to show.
                if waterTrackingEnabled, !MealPlanning.isPlannedDay(date) {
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
                    NutritionDetailRow(color: AppColors.nutrient(.protein), label: "Protein", value: MacroValueFormatter.grouped(foodStore.protein(for: date)), unit: "g", goal: "\(userProfile.effectiveProtein)", progress: Self.fraction(foodStore.protein(for: date), of: Double(userProfile.effectiveProtein)))
                    NutritionDetailRow(color: AppColors.nutrient(.carbs), label: "Carbs", value: MacroValueFormatter.grouped(foodStore.carbs(for: date)), unit: "g", goal: "\(userProfile.effectiveCarbs)", progress: Self.fraction(foodStore.carbs(for: date), of: Double(userProfile.effectiveCarbs)))
                    NutritionDetailRow(color: AppColors.nutrient(.fat), label: "Fat", value: MacroValueFormatter.grouped(foodStore.fat(for: date)), unit: "g", goal: "\(userProfile.effectiveFat)", progress: Self.fraction(foodStore.fat(for: date), of: Double(userProfile.effectiveFat)))
                } header: {
                    NutritionSectionTitle("Macros")
                }
                .listRowBackground(AppColors.appCard)

                ForEach(NutrientGroup.allCases) { group in
                    let nutrients = group.nutrients.filter { day.lists($0, goal: goal(for: $0) ?? 0) }
                    if !nutrients.isEmpty {
                        Section {
                            ForEach(nutrients) { nutritionRow($0, amount: day[$0]) }
                        } header: {
                            NutritionSectionTitle(Text(group.title))
                        }
                        .listRowBackground(AppColors.appCard)
                    }
                }

                if !day.label.isEmpty {
                    Section {
                        ForEach(day.label) { nutrient in
                            NutritionDetailRow(
                                label: nutrient.name, value: NutrientAmount.text(nutrient.amount),
                                unit: nutrient.unit.rawValue, localizesLabel: false
                            )
                        }
                    } header: {
                        NutritionSectionTitle("Also on the Label")
                    }
                    .listRowBackground(AppColors.appCard)
                }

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
                NutrientPickerSheet(
                    place: .home(waterTrackingEnabled: waterTrackingEnabled), selectionRawValue: $homeTopNutrientsRaw
                )
            }
            .sheet(isPresented: $showWidgetNutrientPicker) {
                NutrientPickerSheet(place: .widget, selectionRawValue: $widgetNutrientsRaw)
            }
            .onChange(of: widgetNutrientsRaw) { _, _ in
                refreshWidgetSnapshot()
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

    private func pickerRow(icon: String, title: String, names: String, isShown: Binding<Bool>) -> some View {
        Button {
            isShown.wrappedValue = true
        } label: {
            AppRow(systemImage: icon, title: title, subtitle: names) {
                Image(systemName: "chevron.right")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.tertiary)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityValue(names)
    }

    private func refreshWidgetSnapshot() {
        WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: userProfile)
    }

    private func goal(for nutrient: FoodNutrient) -> Double? {
        nutrient.optionalNutrient.map { optionalNutrientGoals.goal(for: $0) }
    }

    /// "—" when nobody knows the amount; a food with none counts as 0.
    private func nutritionRow(_ nutrient: FoodNutrient, amount: Double?) -> some View {
        let goal = goal(for: nutrient)
        return NutritionDetailRow(
            color: AppColors.nutrient(HomeTopNutrient(rawValue: nutrient.rawValue)),
            label: nutrient.displayName,
            value: amount.map(nutrient.text) ?? NutritionDetailRow.unknown,
            unit: nutrient.unit,
            goal: goal?.formatted(),
            progress: goal.flatMap { Self.fraction(amount ?? 0, of: $0) }
        )
    }

    /// Nil without a goal, so the row shows no bar.
    static func fraction(_ value: Double, of goal: Double) -> Double? {
        goal > 0 ? value / goal : nil
    }
}

/// The title above a group of nutrients.
struct NutritionSectionTitle: View {
    let title: Text

    init(_ title: LocalizedStringKey) { self.title = Text(title) }
    init(_ title: Text) { self.title = title }

    var body: some View {
        title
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
    /// Off for a name that comes from the food.
    var localizesLabel = true

    static let unknown = "—"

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

    private var isEmpty: Bool { value == Self.unknown }

    private var name: some View {
        Text(localizesLabel ? LocalizedDisplayText.text(label) : label)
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
