import Foundation

/// "Estimate Missing Nutrients": what the AI is asked about a food, and what is kept of its answer
/// (`shared/nutrients/README.md`). All amounts are for the portion that is shown.
struct MissingNutrients {
    let name: String
    /// Nil when nobody knows the weight.
    let grams: Double?
    let calories: Int
    let protein: Double
    let carbs: Double
    let fat: Double
    let known: [FoodNutrient: Double]

    /// The nutrients to ask for.
    var missing: [FoodNutrient] { FoodNutrient.estimable.filter { known[$0] == nil } }

    init(name: String, grams: Double?, calories: Int, protein: Double, carbs: Double, fat: Double,
         nutrients: some NutrientCarrying) {
        self.name = name
        self.grams = grams
        self.calories = calories
        self.protein = protein
        self.carbs = carbs
        self.fat = fat
        known = Dictionary(uniqueKeysWithValues: FoodNutrient.estimable.compactMap { nutrient in
            nutrients[nutrient].map { (nutrient, $0) }
        })
    }

    var promptValues: [String: String] {
        let known = FoodNutrient.estimable.compactMap { nutrient in
            known[nutrient].map { "\(nutrient.jsonKey) \(Self.plain($0)) \(nutrient.unit)" }
        }
        return [
            "name": name,
            "amount": grams.map { "\(Self.plain($0)) g" } ?? "one serving, weight not known",
            "calories": "\(calories)",
            "macros": "\(Self.plain(protein)) g protein, \(Self.plain(carbs)) g carbs, \(Self.plain(fat)) g fat",
            "known": known.isEmpty ? "none" : known.joined(separator: ", "),
            "missing_keys": "{\(missing.map { "\"\($0.jsonKey)\":0.0" }.joined(separator: ","))}",
        ]
    }

    var prompt: String { AIPrompts.text("food.missing_nutrients", promptValues) }

    /// The usable part of the answer, rounded: never something the food already has, nor more
    /// than it can hold.
    func estimates(from json: [String: Any]) -> [FoodNutrient: Double] {
        var amounts: [FoodNutrient: Double] = [:]
        for nutrient in missing {
            guard let amount = NutrientMap.number(json[nutrient.jsonKey]), amount >= 0 else { continue }
            if let grams, amount * nutrient.gramsPerUnit > grams { continue }
            amounts[nutrient] = amount
        }
        func cap(_ nutrient: FoodNutrient, at limit: Double) {
            amounts[nutrient] = amounts[nutrient].map { min($0, limit) }
        }
        for nutrient in [FoodNutrient.saturatedFat, .monounsaturatedFat, .polyunsaturatedFat, .transFat, .omega3] {
            cap(nutrient, at: fat)
        }
        cap(.sugar, at: carbs)
        cap(.addedSugar, at: min(known[.sugar] ?? amounts[.sugar] ?? carbs, carbs))
        return Dictionary(uniqueKeysWithValues: amounts.map { ($0, $0.rounded($1)) })
    }

    /// A number as the prompt writes it: up to three decimals, the same in every language.
    private static func plain(_ value: Double) -> String {
        NutrientAmount.editText(value, locale: Locale(identifier: "en_US_POSIX"))
    }
}

nonisolated extension FoodNutrient {
    /// Grams in one of the nutrient's unit.
    var gramsPerUnit: Double {
        switch unit {
        case "mg": 0.001
        case "mcg": 0.000_001
        default: 1
        }
    }
}

nonisolated extension NutrientCarrying {
    /// Adds the estimates and marks them.
    /// - Parameter scale: what the food's own amounts are multiplied by to get the portion the
    ///   estimates are for.
    mutating func addEstimates(_ estimates: [FoodNutrient: Double], scale: Double = 1) {
        for (nutrient, amount) in estimates where self[nutrient] == nil {
            self[nutrient] = amount / scale
            supplementalNutrients[NutrientMap.estimateMark(for: nutrient)] = 1
        }
    }
}
