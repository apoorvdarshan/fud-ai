import Foundation

/// Unrounded nutrition baseline used while typing a new ingredient weight.
struct IngredientPortion: Equatable, Sendable {
    var grams: Double
    var calories: Double
    var protein: Double
    var carbs: Double
    var fat: Double

    nonisolated init(grams: Double, calories: Double, protein: Double, carbs: Double, fat: Double) {
        self.grams = grams
        self.calories = calories
        self.protein = protein
        self.carbs = carbs
        self.fat = fat
    }

    nonisolated func resized(to newGrams: Double) -> IngredientPortion? {
        guard grams.isFinite, grams > 0, newGrams.isFinite, newGrams > 0 else { return nil }
        let factor = newGrams / grams
        let result = IngredientPortion(grams: newGrams, calories: calories * factor,
                                      protein: protein * factor, carbs: carbs * factor, fat: fat * factor)
        guard [result.calories, result.protein, result.carbs, result.fat].allSatisfy({ $0.isFinite && $0 >= 0 && $0 < Double(Int32.max) }) else { return nil }
        return result
    }
}

/// The number boxes of the ingredient editor, as typed. Calories are in the energy unit shown.
struct IngredientNumbers {
    private(set) var grams: String
    private(set) var calories: String
    private(set) var protein: String
    private(set) var carbs: String
    private(set) var fat: String
    /// What a new weight scales. Weights typed on the way to it leave this alone.
    private var base: IngredientPortion

    init(_ base: IngredientPortion) {
        self.base = base
        grams = MacroValueFormatter.string(base.grams)
        calories = String(Int(base.calories.rounded()))
        protein = MacroValueFormatter.string(base.protein)
        carbs = MacroValueFormatter.string(base.carbs)
        fat = MacroValueFormatter.string(base.fat)
    }

    /// Nil while a box can't be used.
    var portion: IngredientPortion? {
        guard let typed, base.resized(to: typed.grams) != nil, typed.calories < Double(Int32.max) else { return nil }
        return typed
    }

    mutating func setWeight(_ text: String) {
        grams = text
        guard let weight = Self.decimal(text, .ingredientWeight), let scaled = base.resized(to: weight) else { return }
        calories = String(Int(scaled.calories.rounded()))
        protein = MacroValueFormatter.string(scaled.protein)
        carbs = MacroValueFormatter.string(scaled.carbs)
        fat = MacroValueFormatter.string(scaled.fat)
    }

    mutating func setCalories(_ text: String) { setNutrition(\.calories, text) }
    mutating func setProtein(_ text: String) { setNutrition(\.protein, text) }
    mutating func setCarbs(_ text: String) { setNutrition(\.carbs, text) }
    mutating func setFat(_ text: String) { setNutrition(\.fat, text) }

    private mutating func setNutrition(_ box: WritableKeyPath<Self, String>, _ text: String) {
        self[keyPath: box] = text
        if let typed { base = typed }
    }

    private var typed: IngredientPortion? {
        guard let grams = Self.decimal(grams, .ingredientWeight), grams > 0,
              let calories = Self.decimal(calories, .calories),
              let protein = Self.decimal(protein, .macro),
              let carbs = Self.decimal(carbs, .macro),
              let fat = Self.decimal(fat, .macro)
        else { return nil }
        return IngredientPortion(grams: grams, calories: calories, protein: protein, carbs: carbs, fat: fat)
    }

    private static func decimal(_ text: String, _ sum: FoodNumberSum) -> Double? {
        guard let text = sum.resolved(text) else { return nil }
        let normalized = text.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: ",", with: ".")
        guard let number = Double(normalized), number.isFinite, number >= 0 else { return nil }
        return number
    }
}
