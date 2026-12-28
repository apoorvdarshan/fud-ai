import SwiftUI

enum ManualEntryInput {
    static func optionalNutritionValue(_ text: String, locale: Locale = .current) -> Double? {
        guard let value = ServingUnitEditor.parseDecimal(text, locale: locale), value >= 0 else {
            return nil
        }
        return value
    }

    /// What was typed with a sum worked out; empty when it has no result, which `canSave` keeps out.
    static func number(_ text: String) -> String { FoodNumberSum.macro.resolved(text) ?? "" }

    static func calories(_ text: String) -> String { FoodNumberSum.calories.resolved(text) ?? "" }

    static func canSave(name: String, calories: String, others: [String]) -> Bool {
        !name.trimmingCharacters(in: .whitespaces).isEmpty
            && Int(Self.calories(calories)) != nil
            && others.allSatisfy { FoodNumberSum.macro.resolved($0) != nil }
    }
}

struct ManualEntryView: View {
    @State private var name = ""
    @State private var calories = ""
    @State private var protein = ""
    @State private var carbs = ""
    @State private var fat = ""
    @State private var fiber = ""
    @State private var mealTypeOverride: MealType?
    private var mealType: MealType {
        MealScheduleSettings.current.mealType(for: DiaryDay.clock(for: logDate), overridingWith: mealTypeOverride)
    }
    @State private var submissionGate = FoodSubmissionGate()
    @FocusState private var focused: Field?
    /// Calories are typed in the energy unit in use and stored as kcal.
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit

    let logDate: Date
    var onCancel: () -> Void
    var onSave: (FoodEntry) -> Void

    private enum Field: String { case name, calories, protein, carbs, fat, fiber }

    private var canSave: Bool {
        ManualEntryInput.canSave(name: name, calories: calories, others: [protein, carbs, fat, fiber])
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    AppSectionTitle(String(localized: "Manual Entry"))

                    field(label: "Name", text: $name, placeholder: String(localized: "e.g. Homemade salad"), keyboard: .default, focus: .name)

                    HStack(spacing: 10) {
                        numberField(label: energyUnit == .kj ? "Kilojoules" : "Calories", text: $calories, focus: .calories)
                        numberField(label: "Protein (g)", text: $protein, focus: .protein)
                    }

                    HStack(spacing: 10) {
                        numberField(label: "Carbs (g)", text: $carbs, focus: .carbs)
                        numberField(label: "Fat (g)", text: $fat, focus: .fat)
                    }

                    numberField(
                        label: "\(LocalizedDisplayText.text("Fiber", polish: "Błonnik")) (g)",
                        text: $fiber,
                        focus: .fiber
                    )

                    // Defaults to whatever currentMeal returns for the time of day.
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Meal")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                        FoodMealTypeRow(mealType: Binding(get: { mealType }, set: { mealTypeOverride = $0 }))
                            .padding(.horizontal, 14)
                            .frame(minHeight: 46)
                            .background(
                                Color.primary.opacity(0.06),
                                in: RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous)
                            )
                    }

                    Button {
                        guard submissionGate.begin() else { return }
                        let entry = FoodEntry(
                            name: name.trimmingCharacters(in: .whitespaces),
                            calories: energyUnit.kcal(fromInput: ManualEntryInput.calories(calories)) ?? 0,
                            protein: ServingUnitEditor.parseDecimal(ManualEntryInput.number(protein)) ?? 0,
                            carbs: ServingUnitEditor.parseDecimal(ManualEntryInput.number(carbs)) ?? 0,
                            fat: ServingUnitEditor.parseDecimal(ManualEntryInput.number(fat)) ?? 0,
                            timestamp: logDate,
                            source: .manual,
                            mealType: mealType,
                            fiber: ManualEntryInput.optionalNutritionValue(ManualEntryInput.number(fiber))
                        )
                        onSave(entry)
                    } label: {
                        Text("Save")
                    }
                    .buttonStyle(AppPrimaryButtonStyle())
                    .disabled(!canSave || submissionGate.isSubmitting)
                    .accessibilityIdentifier("manual.save")

                    FoodCancelButton(action: onCancel)
                        .padding(.top, -6)
                }
                .padding(20)
                .fontDesign(.rounded)
            }
            .background(AppColors.appBackground)
            .scrollDismissesKeyboard(.interactively)
            .scrollBounceBehavior(.basedOnSize)
            .toolbar(.hidden, for: .navigationBar)
            .toolbar {
                if focused != nil {
                    ToolbarItemGroup(placement: .keyboard) {
                        Spacer()
                        Button("Done") { focused = nil }
                    }
                }
            }
        }
        .frame(minWidth: 0, idealWidth: 340, maxWidth: 340)
        .frame(maxHeight: 460)
        .background(AppColors.appBackground.ignoresSafeArea())
        .presentationBackgroundInteraction(.disabled)
        .interactiveDismissDisabled()
    }

    @ViewBuilder
    private func field(label: String, text: Binding<String>, placeholder: String, keyboard: UIKeyboardType, focus: Field) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(LocalizedDisplayText.text(label))
                .font(.footnote)
                .foregroundStyle(.secondary)
            TextField(placeholder, text: text)
                .accessibilityIdentifier("manual.\(focus.rawValue)")
                .keyboardType(keyboard)
                .textFieldStyle(.plain)
                .autocorrectionDisabled()
                .focused($focused, equals: focus)
                .appField()
        }
    }

    @ViewBuilder
    private func numberField(label: String, text: Binding<String>, focus: Field) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(LocalizedDisplayText.text(label))
                .font(.footnote)
                .foregroundStyle(.secondary)
            FoodSumField(
                label: label,
                text: text,
                sum: focus == .calories ? .calories : .macro,
                look: .init(weight: .regular, alignment: .leading),
                keyboardType: focus == .calories ? .numberPad : .decimalPad
            )
            .accessibilityIdentifier("manual.\(focus.rawValue)")
            .appField()
        }
    }
}
