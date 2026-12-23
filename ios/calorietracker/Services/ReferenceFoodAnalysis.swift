import Foundation

/// Replaces a parsed AI estimate with USDA values where the model's "usda" names
/// match the bundled catalog without ambiguity (#762). The rules are in
/// `shared/reference-foods/README.md`; Android's `FoodJsonParser` applies the same ones.
extension GeminiService {
    private static let referenceNutrients: [(column: String, value: WritableKeyPath<FoodAnalysis, Double?>)] = [
        ("fiber", \.fiber),
        ("sugar", \.sugar),
        ("saturated_fat", \.saturatedFat),
        ("monounsaturated_fat", \.monounsaturatedFat),
        ("polyunsaturated_fat", \.polyunsaturatedFat),
        ("trans_fat", \.transFat),
        ("cholesterol", \.cholesterol),
        ("caffeine", \.caffeine),
        ("potassium", \.potassium),
        ("calcium", \.calcium),
        ("iron", \.iron),
        ("magnesium", \.magnesium),
        ("zinc", \.zinc),
        ("vitamin_a", \.vitaminA),
        ("vitamin_c", \.vitaminC),
        ("vitamin_d", \.vitaminD),
        ("vitamin_b12", \.vitaminB12),
        ("vitamin_e", \.vitaminE),
        ("vitamin_k", \.vitaminK),
        ("folate", \.folate),
        ("omega_3", \.omega3),
    ]

    /// Kept in `supplementalNutrients` under `key`, in the catalog's unit. They round to three
    /// decimals: one food often has only hundredths of a milligram.
    private static let referenceSupplementalNutrients: [(column: String, key: String)] = [
        ("thiamin", "thiamin"),
        ("riboflavin", "riboflavin"),
        ("niacin", "niacin"),
        ("pantothenic_acid", "pantothenicAcid"),
        ("vitamin_b6", "vitaminB6"),
        ("choline", "choline"),
        ("phosphorus", "phosphorus"),
        ("selenium", "selenium"),
        ("copper", "copper"),
        ("manganese", "manganese"),
    ]

    /// `json` is the model's response and `analysis` what the parser kept of it. The
    /// ingredient list is either complete and in the response's order, or empty.
    static func applyingReferenceFoods(
        _ catalog: ReferenceFoodCatalog,
        to analysis: FoodAnalysis,
        json: [String: Any],
        servingSizeGrams: Double?
    ) -> FoodAnalysis {
        var result = analysis
        var portions: [(food: ReferenceFoodCatalog.Food, grams: Double)] = []

        let items = json["ingredients"] as? [Any] ?? []
        if analysis.ingredients.isEmpty {
            // A meal whose breakdown was dropped as unreliable is not a single food, so its
            // meal-level name is ignored like any other meal's.
            guard items.isEmpty, let food = catalog.food(
                named: json["usda"] as? String,
                grams: servingSizeGrams,
                calories: (json["calories"] as? NSNumber)?.doubleValue ?? Double(analysis.calories)
            ), let grams = servingSizeGrams else { return analysis }
            portions.append((food, grams))
            result.referenceFood = food.description
            result.calories = ReferenceFoodCatalog.roundedWhole(ReferenceFoodCatalog.amount(per100g: food.kcal, grams: grams))
            result.protein = ReferenceFoodCatalog.roundedTenth(ReferenceFoodCatalog.amount(per100g: food.protein, grams: grams))
            result.carbs = ReferenceFoodCatalog.roundedTenth(ReferenceFoodCatalog.amount(per100g: food.carbs, grams: grams))
            result.fat = ReferenceFoodCatalog.roundedTenth(ReferenceFoodCatalog.amount(per100g: food.fat, grams: grams))
        } else {
            guard items.count == analysis.ingredients.count else { return analysis }
            for index in result.ingredients.indices {
                let item = items[index] as? [String: Any]
                // Only a weight the model gave itself: one the parser estimated from the
                // calories would make the energy check circular.
                guard let grams = ingredientNumber(item?["grams"]), let food = catalog.food(
                    named: item?["usda"] as? String,
                    grams: grams,
                    calories: ingredientNumber(item?["calories"]) ?? Double(result.ingredients[index].calories)
                ) else { continue }
                portions.append((food, grams))
                result.ingredients[index].referenceFood = food.description
                result.ingredients[index].calories = ReferenceFoodCatalog.roundedWhole(ReferenceFoodCatalog.amount(per100g: food.kcal, grams: grams))
                result.ingredients[index].protein = ReferenceFoodCatalog.roundedTenth(ReferenceFoodCatalog.amount(per100g: food.protein, grams: grams))
                result.ingredients[index].carbs = ReferenceFoodCatalog.roundedTenth(ReferenceFoodCatalog.amount(per100g: food.carbs, grams: grams))
                result.ingredients[index].fat = ReferenceFoodCatalog.roundedTenth(ReferenceFoodCatalog.amount(per100g: food.fat, grams: grams))
            }
            // One unmatched ingredient leaves the meal's other nutrients a mix of two
            // sources, so they stay the model's unless every ingredient matched.
            guard portions.count == result.ingredients.count else { return result }
        }

        /// Nil when one of the foods does not list the nutrient.
        func sum(_ column: String) -> Double? {
            var total = 0.0
            for portion in portions {
                guard let per100g = portion.food.nutrient(column) else { return nil }
                total += ReferenceFoodCatalog.amount(per100g: per100g, grams: portion.grams)
            }
            return total
        }
        for nutrient in referenceNutrients {
            guard let total = sum(nutrient.column) else { continue }
            result[keyPath: nutrient.value] = ReferenceFoodCatalog.roundedTenth(total)
        }
        for nutrient in referenceSupplementalNutrients {
            guard let total = sum(nutrient.column) else { continue }
            result.supplementalNutrients[nutrient.key] = ReferenceFoodCatalog.roundedThousandth(total)
        }
        return result
    }
}
