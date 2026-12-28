import Foundation

/// How a number box for food takes a sum such as "250−30". Quantity has rules of its own in
/// `ServingUnitEditor`; these are for the boxes beside it. Plain numbers are none of its business.
struct FoodNumberSum {
    var allowsZero = true
    /// Writes a result the way the box writes its numbers.
    let format: (Double) -> String

    static let calories = FoodNumberSum { String(Int($0.rounded())) }
    static let macro = FoodNumberSum { MacroValueFormatter.string($0) }
    static let nutrient = FoodNumberSum { NutrientAmount.editText($0) }
    static let ingredientWeight = FoodNumberSum(allowsZero: false) { MacroValueFormatter.string($0) }
    static let unitWeight = FoodNumberSum(allowsZero: false) { ServingUnitEditor.formatQuantity($0) }

    static func isSum(_ text: String) -> Bool {
        ServingAmountExpression.containsOperation(text.trimmingCharacters(in: .whitespacesAndNewlines))
    }

    /// The text to use for what was typed: a sum becomes its result, and anything else stays as it
    /// is. Nil for a sum that isn't finished or has no result the box can hold.
    func resolved(_ text: String) -> String? {
        guard Self.isSum(text) else { return text }
        let plain = text.withWesternDigits.replacingOccurrences(of: "[,٫]", with: ".", options: .regularExpression)
        // 0.3−0.1−0.2 is a hair below zero in binary.
        guard let value = ServingAmountExpression.evaluate(plain), value > -1e-9, value < Double(Int32.max) else {
            return nil
        }
        let result = format(max(0, value))
        guard allowsZero || (Double(result) ?? 0) > 0 else { return nil }
        return result
    }
}
