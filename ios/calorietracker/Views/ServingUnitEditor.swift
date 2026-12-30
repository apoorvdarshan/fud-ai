import SwiftUI

/// How much was eaten: the amount in a field, and its unit. The unit menu can add one the user
/// names, such as "yogurt" (#843).
struct ServingUnitEditor: View {
    @Binding var quantityText: String
    @Binding var servingSizeGrams: Double
    @Binding var selectedUnitID: String

    @Binding var unitOptions: [ServingUnitOption]
    /// False when the food's weight is unknown. A new unit needs that weight too.
    var allowsGramUnit = true
    let focusRequest: Int
    var onEditingChanged: (Bool) -> Void
    var onClear: () -> Void
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var isAddingUnit = false

    private var pickerOptions: [ServingUnitOption] {
        let options = ServingUnitOption.pickerOptions(for: unitOptions)
        return allowsGramUnit ? options : options.filter { !$0.isGramUnit }
    }

    private var selectedOption: ServingUnitOption {
        pickerOptions.first { $0.id == selectedUnitID }
            ?? pickerOptions.first
            ?? .grams
    }

    private var selectedQuantity: Double? {
        ServingAmountExpression.evaluate(quantityText)
    }

    private var selectedUnitLabel: String {
        displayUnit(for: selectedOption, quantity: selectedQuantity)
    }

    var body: some View {
        let isLarge = typeSize.isAccessibilitySize
        let layout = isLarge ? AnyLayout(VStackLayout(alignment: .leading)) : AnyLayout(HStackLayout(spacing: 8))
        VStack(alignment: .leading, spacing: 6) {
            layout {
                Text("Quantity")
                if !isLarge { Spacer(minLength: 0) }
                HStack(spacing: 10) {
                    quantityField
                    unitControl
                }
            }
            if allowsGramUnit { KitchenScaleButton(unit: selectedOption, onUse: useScale) }
        }
        .sheet(isPresented: $isAddingUnit) {
            AddServingUnitSheet(
                // One of what is chosen now, or all of it when that is in grams.
                weight: selectedOption.isGramUnit ? servingSizeGrams : selectedOption.gramsPerUnit,
                onAdd: addUnit
            )
        }
    }

    private var quantityField: some View {
        HStack(spacing: 2) {
            EndEditingDecimalTextField(
                text: $quantityText,
                focusRequest: focusRequest,
                onEditingChanged: { editing in
                    if !editing {
                        finalizeQuantityExpression()
                    }
                    onEditingChanged(editing)
                },
                showsCalculatorToolbar: true
            )
            .frame(minWidth: 56, maxWidth: typeSize.isAccessibilitySize ? .infinity : 104)
            .onChange(of: quantityText) { _, newValue in
                guard let grams = Self.grams(typed: newValue, unit: selectedOption, current: servingSizeGrams) else { return }
                servingSizeGrams = grams
            }
            .onChange(of: selectedUnitID) { _, _ in
                syncQuantityTextToSelectedUnit()
            }

            if !quantityText.isEmpty {
                Button(action: onClear) {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 17))
                        .foregroundStyle(.secondary)
                        .frame(width: 32, height: 40)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Clear quantity")
            }
        }
        .padding(.leading, 10)
        .padding(.trailing, quantityText.isEmpty ? 10 : 2)
        .frame(minHeight: 40)
        .background(
            Color.primary.opacity(0.06),
            in: RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous)
        )
    }

    /// Ends at the row's right edge, whatever the unit is.
    @ViewBuilder
    private var unitControl: some View {
        if pickerOptions.count > 1 || allowsGramUnit {
            Menu {
                ForEach(pickerOptions) { option in
                    Button {
                        selectedUnitID = option.id
                    } label: {
                        Text(displayUnit(for: option, quantity: option.id == selectedUnitID ? selectedQuantity : nil))
                    }
                }
                if allowsGramUnit {
                    Divider()
                    Button {
                        isAddingUnit = true
                    } label: {
                        Label("Add Unit", systemImage: "plus")
                    }
                }
            } label: {
                HStack(spacing: 3) {
                    Text(selectedUnitLabel)
                        .fontWeight(.medium)
                        .lineLimit(1)
                        .minimumScaleFactor(0.78)
                        .allowsTightening(true)
                    Image(systemName: "chevron.up.chevron.down")
                        .font(.caption.weight(.semibold))
                }
                .foregroundStyle(AppColors.calorie)
                .frame(maxWidth: 110, minHeight: 40, alignment: .trailing)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .fixedSize(horizontal: true, vertical: false)
            .accessibilityIdentifier("food.unit")
        } else {
            Text(selectedUnitLabel)
                .foregroundStyle(.secondary)
        }
    }

    private func displayUnit(for option: ServingUnitOption, quantity: Double?) -> String {
        if option.normalizedUnit == "serving" {
            return String(localized: "Serving")
        }
        return option.displayUnit(for: quantity)
    }

    /// Shows the same amount in the new unit.
    private func addUnit(_ unit: ServingUnitOption) {
        unitOptions = ServingUnitOption.adding(unit, to: unitOptions)
        selectedUnitID = unit.id
        quantityText = Self.formatQuantity(servingSizeGrams / unit.gramsPerUnit)
    }

    /// The weight from a kitchen scale, in the chosen unit when that is a measure and in grams otherwise.
    private func useScale(_ grams: Double) {
        let unit = KitchenScaleAmount.unit(for: selectedOption)
        servingSizeGrams = grams
        selectedUnitID = unit.id
        quantityText = Self.formatQuantity(grams / unit.gramsPerUnit)
    }

    private func syncQuantityTextToSelectedUnit() {
        let option = selectedOption
        let quantity = option.gramsPerUnit > 0 ? servingSizeGrams / option.gramsPerUnit : servingSizeGrams
        quantityText = Self.formatQuantity(quantity)
    }

    private func finalizeQuantityExpression() {
        let trimmed = quantityText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        guard let quantity = ServingAmountExpression.evaluate(trimmed), quantity > 0,
              let grams = Self.grams(typed: trimmed, unit: selectedOption, current: servingSizeGrams) else {
            syncQuantityTextToSelectedUnit()
            return
        }
        quantityText = Self.formatQuantity(quantity)
        servingSizeGrams = grams
    }

    /// The weight of a typed amount; nil when it isn't one. Text that only shows `current` rounded
    /// ("0.67" of a 150 g unit is 100 g) keeps the exact weight.
    static func grams(typed text: String, unit: ServingUnitOption, current: Double) -> Double? {
        guard let quantity = ServingAmountExpression.evaluate(text), quantity > 0 else { return nil }
        if unit.gramsPerUnit > 0, text == formatQuantity(current / unit.gramsPerUnit) { return current }
        return quantity * unit.gramsPerUnit
    }

    static func formatQuantity(_ value: Double) -> String {
        if value == value.rounded(), value >= Double(Int.min), value <= Double(Int.max) {
            return String(Int(value))
        }
        let places = abs(value) < 10 ? 2 : 1
        // Halves go up, as on Android: String(format:) alone writes 0.125 as 0.12.
        guard var exact = Decimal(string: "\(value)", locale: Locale(identifier: "en_US_POSIX")) else {
            return String(format: "%.\(places)f", value).trimmingTrailingZeros()
        }
        var rounded = Decimal()
        NSDecimalRound(&rounded, &exact, places, .plain)
        return String(format: "%.\(places)f", NSDecimalNumber(decimal: rounded).doubleValue).trimmingTrailingZeros()
    }

    /// Parse a decimal string — accepts both "." (C locale) and "," (user locale).
    /// Tries C-locale parsing first, then locale-aware as fallback.
    static func parseDecimal(_ string: String, locale: Locale = .current) -> Double? {
        let trimmed = string.trimmingCharacters(in: .whitespacesAndNewlines).withWesternDigits
        guard !trimmed.isEmpty else { return nil }
        if let value = Double(trimmed) {
            return value
        }
        guard let decimalSeparator = locale.decimalSeparator,
              decimalSeparator != ".",
              trimmed.contains(decimalSeparator)
        else { return nil }

        var normalized = trimmed
        if let groupingSeparator = locale.groupingSeparator, groupingSeparator != decimalSeparator {
            normalized = normalized.replacingOccurrences(of: groupingSeparator, with: "")
        }
        normalized = normalized.replacingOccurrences(of: decimalSeparator, with: ".")
        return Double(normalized)
    }
}

nonisolated extension String {
    /// The digits of every script, such as the Arabic ones, as 0–9, which is all `Double` reads.
    var withWesternDigits: String {
        String(map { character in
            guard character.unicodeScalars.count == 1,
                  character.unicodeScalars.first?.properties.numericType == .decimal,
                  let digit = character.wholeNumberValue
            else { return character }
            return Character(String(digit))
        })
    }
}

/// Names a unit and says what one weighs.
private struct AddServingUnitSheet: View {
    let onAdd: (ServingUnitOption) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var weight: String
    @FocusState private var nameIsFocused: Bool

    init(weight: Double, onAdd: @escaping (ServingUnitOption) -> Void) {
        self.onAdd = onAdd
        _weight = State(initialValue: ServingUnitEditor.formatQuantity(weight))
    }

    private var unit: ServingUnitOption? {
        FoodNumberSum.unitWeight.resolved(weight).flatMap { ServingUnitEditor.parseDecimal($0) }.flatMap { ServingUnitOption.custom(named: name, grams: $0) }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Name", text: $name)
                        .textInputAutocapitalization(.never)
                        .focused($nameIsFocused)
                        .accessibilityIdentifier("food.unit.name")
                    FoodNutrientRow(label: "Weight of One", unit: "g") {
                        FoodSumField(label: "Weight of One", text: $weight, sum: .unitWeight)
                            .frame(maxWidth: 110)
                            .accessibilityIdentifier("food.unit.weight")
                    }
                } footer: {
                    Text("Like “yogurt”, “can” or “bowl”. The total weight and calories stay the same.")
                }
                .listRowBackground(AppColors.appCard)
            }
            .settingsList()
            .navigationTitle("Add Unit")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                FoodBarTitle(title: String(localized: "Add Unit"))
                ToolbarItem(placement: .confirmationAction) {
                    FoodMainActionButton("Add") {
                        guard let unit else { return }
                        onAdd(unit)
                        dismiss()
                    }
                    .disabled(unit == nil)
                }
            }
            .onAppear { nameIsFocused = true }
        }
        .presentationDetents([.medium, .large])
    }
}

private extension String {
    func trimmingTrailingZeros() -> String {
        var value = self
        while value.contains(".") && value.last == "0" {
            value.removeLast()
        }
        if value.last == "." {
            value.removeLast()
        }
        return value
    }
}

extension ServingUnitOption {
    static let maximumNameLength = 24

    /// A unit the user typed, or nil when the name or weight can't be one. Grams are always there.
    static func custom(named name: String, grams: Double) -> ServingUnitOption? {
        let name = String(name.trimmingCharacters(in: .whitespacesAndNewlines).prefix(maximumNameLength))
        let unit = ServingUnitOption(unit: name, gramsPerUnit: grams, custom: true)
        return unit.isValid && !unit.isGramUnit && grams.isFinite ? unit : nil
    }

    /// `options` with `unit` first, so it survives the four that are kept. It replaces one of the same name.
    static func adding(_ unit: ServingUnitOption, to options: [ServingUnitOption]) -> [ServingUnitOption] {
        [unit] + options.filter { $0.id != unit.id }
    }

    /// The unit a food opens with. "Default to Grams" is for new foods: one that was logged or saved
    /// before keeps its unit (#843).
    static func openingUnitID(
        selected: String?,
        options: [ServingUnitOption],
        prefersGrams: Bool,
        isNewFood: Bool
    ) -> String {
        initialUnitID(
            preferredUnit: prefersGrams && isNewFood ? nil : selected,
            options: options,
            defaultToGrams: prefersGrams
        )
    }

    static func normalizedOptions(_ options: [ServingUnitOption], totalGrams: Double) -> [ServingUnitOption] {
        var seen = Set<String>()
        var normalized: [ServingUnitOption] = []

        for rawOption in options {
            var option = rawOption
            if option.quantity == nil, option.gramsPerUnit > 0 {
                option.quantity = totalGrams / option.gramsPerUnit
            }
            guard option.isValid, !option.isGramUnit, !seen.contains(option.id) else { continue }
            seen.insert(option.id)
            normalized.append(option)
        }

        return Array(normalized.prefix(4))
    }

    static func pickerOptions(for options: [ServingUnitOption]) -> [ServingUnitOption] {
        var seen: Set<String> = [ServingUnitOption.grams.id]
        let nonGramOptions = options.filter { option in
            option.isValid && !option.isGramUnit && seen.insert(option.id).inserted
        }
        return [ServingUnitOption.grams] + nonGramOptions
    }

    static func option(matching id: String, in options: [ServingUnitOption]) -> ServingUnitOption {
        pickerOptions(for: options).first { $0.id == id } ?? .grams
    }

    static func initialUnitID(
        preferredUnit: String?,
        options: [ServingUnitOption],
        defaultToGrams: Bool = false
    ) -> String {
        let pickerOptions = pickerOptions(for: options)
        if let preferredUnit {
            let preferredID = preferredUnit.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            if pickerOptions.contains(where: { $0.id == preferredID }) {
                return preferredID
            }
        }
        if defaultToGrams {
            return ServingUnitOption.grams.id
        }
        return options.first?.id ?? ServingUnitOption.grams.id
    }

    static func initialQuantityText(
        totalGrams: Double,
        selectedUnitID: String,
        selectedQuantity: Double?,
        options: [ServingUnitOption]
    ) -> String {
        let option = option(matching: selectedUnitID, in: options)
        if let selectedQuantity, selectedQuantity > 0, !option.isGramUnit {
            return ServingUnitEditor.formatQuantity(selectedQuantity)
        }
        let quantity = option.gramsPerUnit > 0 ? totalGrams / option.gramsPerUnit : totalGrams
        return ServingUnitEditor.formatQuantity(quantity)
    }
}
