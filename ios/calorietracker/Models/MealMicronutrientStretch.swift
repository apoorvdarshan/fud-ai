import Foundation

/// Meal-level micro stretch used when ingredients change but micros are not per-ingredient.
enum MealMicronutrientStretch {
    static func factor(oldGrams: Double, newGrams: Double) -> Double? {
        guard oldGrams > 0 else { return nil }
        if newGrams <= 0 { return 0 }
        return newGrams / oldGrams
    }

    static func scale(_ value: Double?, by factor: Double) -> Double? {
        value.map { $0 * factor }
    }
}

struct MealMicronutrientSnapshot: Equatable {
    var sugar: Double?
    var addedSugar: Double?
    var fiber: Double?
    var saturatedFat: Double?
    var monounsaturatedFat: Double?
    var polyunsaturatedFat: Double?
    var cholesterol: Double?
    var caffeine: Double?
    var supplementalNutrients: [String: Double]
    var sodium: Double?
    var potassium: Double?
    var transFat: Double?
    var calcium: Double?
    var iron: Double?
    var magnesium: Double?
    var zinc: Double?
    var vitaminA: Double?
    var vitaminC: Double?
    var vitaminD: Double?
    var vitaminB12: Double?
    var vitaminE: Double?
    var vitaminK: Double?
    var folate: Double?
    var omega3: Double?

    init(
        sugar: Double? = nil,
        addedSugar: Double? = nil,
        fiber: Double? = nil,
        saturatedFat: Double? = nil,
        monounsaturatedFat: Double? = nil,
        polyunsaturatedFat: Double? = nil,
        cholesterol: Double? = nil,
        caffeine: Double? = nil,
        supplementalNutrients: [String: Double] = [:],
        sodium: Double? = nil,
        potassium: Double? = nil,
        transFat: Double? = nil,
        calcium: Double? = nil,
        iron: Double? = nil,
        magnesium: Double? = nil,
        zinc: Double? = nil,
        vitaminA: Double? = nil,
        vitaminC: Double? = nil,
        vitaminD: Double? = nil,
        vitaminB12: Double? = nil,
        vitaminE: Double? = nil,
        vitaminK: Double? = nil,
        folate: Double? = nil,
        omega3: Double? = nil
    ) {
        self.sugar = sugar
        self.addedSugar = addedSugar
        self.fiber = fiber
        self.saturatedFat = saturatedFat
        self.monounsaturatedFat = monounsaturatedFat
        self.polyunsaturatedFat = polyunsaturatedFat
        self.cholesterol = cholesterol
        self.caffeine = caffeine
        self.supplementalNutrients = supplementalNutrients
        self.sodium = sodium
        self.potassium = potassium
        self.transFat = transFat
        self.calcium = calcium
        self.iron = iron
        self.magnesium = magnesium
        self.zinc = zinc
        self.vitaminA = vitaminA
        self.vitaminC = vitaminC
        self.vitaminD = vitaminD
        self.vitaminB12 = vitaminB12
        self.vitaminE = vitaminE
        self.vitaminK = vitaminK
        self.folate = folate
        self.omega3 = omega3
    }

    init(from food: some NutrientCarrying) {
        self.init()
        copyNutrients(from: food)
    }

    func stretched(oldGrams: Double, newGrams: Double) -> MealMicronutrientSnapshot {
        guard let factor = MealMicronutrientStretch.factor(oldGrams: oldGrams, newGrams: newGrams) else {
            return self
        }
        var next = self
        next.supplementalNutrients = NutrientMap.scaled(supplementalNutrients, by: factor)
        for nutrient in FoodNutrient.withField {
            next[nutrient] = MealMicronutrientStretch.scale(self[nutrient], by: factor)
        }
        return next
    }

    /// The nutrients of a portion of the food, rounded as they are saved.
    func portion(scale: Double) -> MealMicronutrientSnapshot {
        var next = self
        next.supplementalNutrients = NutrientMap.rounded(supplementalNutrients, scaledBy: scale)
        for nutrient in FoodNutrient.withField {
            next[nutrient] = self[nutrient].map { nutrient.rounded($0 * scale) }
        }
        return next
    }
}

extension FoodEntry {
    /// Review/Edit Food ingredient edits reset meal scale to 1.0, so micros must be rewritten.
    func applyingIngredientChanges(_ displayedIngredients: [MealIngredient]) -> FoodEntry {
        let totals = displayedIngredients.ingredientTotals
        let stretched = MealMicronutrientSnapshot(from: self)
            .stretched(oldGrams: ingredients.ingredientTotals.grams, newGrams: totals.grams)
        var next = self
        next.calories = totals.calories
        next.protein = totals.protein
        next.carbs = totals.carbs
        next.fat = totals.fat
        next.copyNutrients(from: stretched)
        next.servingSizeGrams = totals.grams > 0 ? totals.grams : servingSizeGrams
        next.servingUnitOptions = []
        next.selectedServingUnit = nil
        next.selectedServingQuantity = nil
        next.ingredients = displayedIngredients
        return next
    }
}
