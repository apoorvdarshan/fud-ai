import Foundation
import Testing
@testable import calorietracker

/// USDA reference values (#762): both apps must agree with
/// `shared/reference-foods/examples.json`, which `scripts/build_reference_foods.py` writes.
@MainActor
struct ReferenceFoodParityTests {
    private static let repository = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()

    private static func catalog() throws -> ReferenceFoodCatalog {
        let url = repository.appendingPathComponent("ios/calorietracker/Resources/ReferenceFoods/reference_foods.tsv")
        return try #require(ReferenceFoodCatalog(tsv: String(contentsOf: url, encoding: .utf8)))
    }

    private static func examples(_ list: String) throws -> [[String: Any]] {
        let url = repository.appendingPathComponent("shared/reference-foods/examples.json")
        let document = try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any]
        let cases = try #require(document?[list] as? [[String: Any]])
        try #require(!cases.isEmpty)
        return cases
    }

    private static func number(_ value: Any?) -> Double? {
        (value as? NSNumber)?.doubleValue
    }

    private static let nutrients: [(key: String, value: KeyPath<GeminiService.FoodAnalysis, Double?>)] = [
        ("fiber", \.fiber), ("sugar", \.sugar), ("saturated_fat", \.saturatedFat),
        ("monounsaturated_fat", \.monounsaturatedFat), ("polyunsaturated_fat", \.polyunsaturatedFat),
        ("trans_fat", \.transFat), ("cholesterol", \.cholesterol), ("caffeine", \.caffeine),
        ("potassium", \.potassium), ("calcium", \.calcium), ("iron", \.iron), ("magnesium", \.magnesium),
        ("zinc", \.zinc), ("vitamin_a", \.vitaminA), ("vitamin_c", \.vitaminC), ("vitamin_d", \.vitaminD),
        ("vitamin_b12", \.vitaminB12), ("vitamin_e", \.vitaminE), ("vitamin_k", \.vitaminK),
        ("folate", \.folate), ("omega_3", \.omega3),
    ]

    /// Column in the catalog and the examples, and key in `supplementalNutrients`.
    private static let supplementalNutrients = [
        ("thiamin", "thiamin"), ("riboflavin", "riboflavin"), ("niacin", "niacin"),
        ("pantothenic_acid", "pantothenicAcid"), ("vitamin_b6", "vitaminB6"), ("choline", "choline"),
        ("phosphorus", "phosphorus"), ("selenium", "selenium"), ("copper", "copper"), ("manganese", "manganese"),
    ]

    @Test func tokensMatchSharedExamples() throws {
        for example in try Self.examples("tokens") {
            let text = try #require(example["text"] as? String)
            #expect(ReferenceFoodCatalog.tokens(text) == example["tokens"] as? [String], "\(text)")
        }
    }

    @Test func matchesMatchSharedExamples() throws {
        let catalog = try Self.catalog()
        for example in try Self.examples("matches") {
            let query = try #require(example["query"] as? String)
            let food = catalog.match(query)
            #expect(food?.fdcID == (example["fdcId"] as? NSNumber)?.intValue, "\(query)")
            #expect(food?.description == example["description"] as? String, "\(query)")
        }
    }

    @Test func energyDensityCheckMatchesSharedExamples() throws {
        for example in try Self.examples("density") {
            let ai = try #require(Self.number(example["ai"]))
            let reference = try #require(Self.number(example["reference"]))
            #expect(
                ReferenceFoodCatalog.densityIsPlausible(aiPer100g: ai, referencePer100g: reference)
                    == (example["plausible"] as? Bool),
                "\(ai) vs \(reference)"
            )
        }
    }

    @Test func parsedResponsesMatchSharedExamples() throws {
        let catalog = try Self.catalog()
        var replaced: Set<String> = []
        for example in try Self.examples("responses") {
            let name = try #require(example["name"] as? String)
            let response = try #require(example["response"])
            let expected = try #require(example["expected"] as? [String: Any])
            let text = try #require(String(data: JSONSerialization.data(withJSONObject: response), encoding: .utf8))
            let analysis = try GeminiService.parseFoodAnalysis(from: text, referenceFoods: catalog)

            #expect(Double(analysis.calories) == Self.number(expected["calories"]), "\(name): calories")
            for (key, value) in [("protein", analysis.protein), ("carbs", analysis.carbs), ("fat", analysis.fat)] {
                let wanted = try #require(Self.number(expected[key]))
                #expect(abs(value - wanted) < 1e-6, "\(name): \(key)")
            }
            #expect(analysis.referenceFood == expected["referenceFood"] as? String, "\(name): referenceFood")

            let ingredients = try #require(expected["ingredients"] as? [[String: Any]])
            try #require(analysis.ingredients.count == ingredients.count, "\(name): ingredient count")
            for (ingredient, wanted) in zip(analysis.ingredients, ingredients) {
                #expect(Double(ingredient.calories) == Self.number(wanted["calories"]), "\(name): \(ingredient.name) calories")
                for (key, value) in [("protein", ingredient.protein), ("carbs", ingredient.carbs), ("fat", ingredient.fat)] {
                    let amount = try #require(Self.number(wanted[key]))
                    #expect(abs(value - amount) < 1e-6, "\(name): \(ingredient.name) \(key)")
                }
                #expect(ingredient.referenceFood == wanted["referenceFood"] as? String, "\(name): \(ingredient.name) referenceFood")
            }

            let nutrients = try #require(expected["nutrients"] as? [String: Any])
            for nutrient in Self.nutrients {
                let wanted = try #require(Self.number(nutrients[nutrient.key]), "\(name): \(nutrient.key)")
                let value = try #require(analysis[keyPath: nutrient.value], "\(name): \(nutrient.key)")
                #expect(abs(value - wanted) < 1e-6, "\(name): \(nutrient.key)")
            }
            for (column, key) in Self.supplementalNutrients {
                let wanted = try #require(nutrients[column], "\(name): \(column)")
                let value = analysis.supplementalNutrients[key]
                if let wanted = Self.number(wanted) {
                    #expect(abs(try #require(value, "\(name): \(column)") - wanted) < 1e-6, "\(name): \(column)")
                    replaced.insert(key)
                } else {
                    #expect(value == nil, "\(name): \(column)")
                }
            }
            #expect(nutrients.count == Self.nutrients.count + Self.supplementalNutrients.count, "\(name): nutrients")
            // Never taken from the database: cooking salt and added sugar stay the model's.
            let model = try #require(response as? [String: Any])
            #expect(analysis.sodium == Self.number(model["sodium"]), "\(name): sodium")
            #expect(analysis.addedSugar == Self.number(model["added_sugar"]), "\(name): added sugar")
        }
        #expect(replaced == Set(Self.supplementalNutrients.map(\.1)))
    }

    @Test func supplementalNutrientsAreReplacedOnlyWhenEveryFoodListsThem() throws {
        let catalog = try Self.catalog()
        // USDA lists no choline for tempeh.
        func analysis(_ second: String) throws -> GeminiService.FoodAnalysis {
            let text = """
            {"name":"Plate","calories":410,"protein":25.0,"carbs":53.0,"fat":12.0,"serving_size_grams":280.0,"creatine":0.4,"leucine":1.8,
             "ingredients":[{"name":"Brown rice","grams":180.0,"calories":215,"protein":4.5,"carbs":45.0,"fat":1.6,"usda":"Rice, brown, long-grain, cooked"},
                            {"name":"Second","grams":100.0,"calories":195,"protein":20.0,"carbs":8.0,"fat":11.0,"usda":"\(second)"}],
             "unit_options":[]}
            """
            var model = try GeminiService.parseFoodAnalysis(from: text, referenceFoods: nil)
            model.supplementalNutrients.merge(["choline": 61.5, "vitaminB6": 9, "biotin": 4]) { $1 }
            let json = try #require(JSONSerialization.jsonObject(with: Data(text.utf8)) as? [String: Any])
            return GeminiService.applyingReferenceFoods(catalog, to: model, json: json, servingSizeGrams: 280)
        }

        let matched = try analysis("Tempeh").supplementalNutrients
        #expect(matched["vitaminB6"] == 0.436)
        #expect(matched["pantothenicAcid"] == 0.962)
        #expect(matched["choline"] == 61.5)
        #expect(matched["creatine"] == 0.4)
        #expect(matched["leucine"] == 1.8)
        #expect(matched["biotin"] == 4)

        let partly = try analysis("").supplementalNutrients
        #expect(partly == ["choline": 61.5, "vitaminB6": 9, "biotin": 4, "creatine": 0.4, "leucine": 1.8])
    }

    @Test func settingOffLeavesPromptAndResultUnchanged() throws {
        let response = try #require(try Self.examples("responses").first?["response"])
        let text = try #require(String(data: JSONSerialization.data(withJSONObject: response), encoding: .utf8))
        let analysis = try GeminiService.parseFoodAnalysis(from: text, referenceFoods: nil)
        #expect(analysis.calories == 560)
        #expect(analysis.referenceFood == nil)
        #expect(analysis.ingredients.allSatisfy { $0.referenceFood == nil })
        #expect(analysis.fiber == 3)

        let off = GeminiService.withFoodAnalysisAddenda("Prompt", referenceFoods: false, aminoAcids: false)
        #expect(off == "Prompt\n\n" + GeminiService.foodNameInstruction() + "\n\n" + CanonicalFoodAllergens.prompt)
        let on = GeminiService.withFoodAnalysisAddenda("Prompt", referenceFoods: true, aminoAcids: false)
        #expect(on == off + "\n\n" + ReferenceFoodSettings.promptInstruction)
        #expect(ReferenceFoodSettings.promptInstruction.contains("\"usda\""))
    }

    @Test func foodNamesFollowTheAppLocalization() {
        let instruction = GeminiService.foodNameInstruction(localization: "zh-Hans")
        #expect(instruction.contains("zh-Hans"))
        #expect(instruction.contains("ingredient names"))
        #expect(instruction.contains("allergen identifiers"))
        #expect(instruction.contains("English USDA"))
        #expect(GeminiService.foodNameInstruction(localization: "fr").contains("(fr)"))
    }

    @Test func droppedBreakdownIsNotASingleFood() throws {
        // The two listed dishes cover a fifth of the meal calories, so the list is dropped.
        let text = """
        {"name":"Banana plate","calories":500,"protein":5.0,"carbs":120.0,"fat":1.5,"serving_size_grams":500.0,"usda":"Bananas, raw",
         "ingredients":[{"name":"Banana","grams":60.0,"calories":50,"protein":0.6,"carbs":13.0,"fat":0.2,"usda":"Bananas, raw"},
                        {"name":"Banana","grams":60.0,"calories":50,"protein":0.6,"carbs":13.0,"fat":0.2,"usda":"Bananas, raw"}],
         "unit_options":[]}
        """
        let analysis = try GeminiService.parseFoodAnalysis(from: text, referenceFoods: try Self.catalog())
        #expect(analysis.ingredients.isEmpty)
        #expect(analysis.calories == 500)
        #expect(analysis.referenceFood == nil)
    }

    @Test func singleFoodAddedAsAnIngredientKeepsItsMark() throws {
        let text = """
        {"name":"Banana","calories":100,"protein":1.0,"carbs":26.0,"fat":0.3,"serving_size_grams":118.0,"usda":"Bananas, raw","ingredients":[],"unit_options":[]}
        """
        let analysis = try GeminiService.parseFoodAnalysis(from: text, referenceFoods: try Self.catalog())
        #expect(analysis.asMealIngredient().referenceFood == "Bananas, raw")
    }

    @Test func bundledCatalogIsReadable() throws {
        let bundled = try #require(ReferenceFoodCatalog.bundled)
        #expect(bundled.foods.count == (try Self.catalog()).foods.count)
        #expect(bundled.match("Bananas, raw")?.kcal == 89)
    }

    @Test func malformedCatalogIsRejected() {
        #expect(ReferenceFoodCatalog(tsv: "") == nil)
        #expect(ReferenceFoodCatalog(tsv: "fdc_id\tdescription\tkcal\n1\tRice\t130\n") == nil)
    }

    @Test func markSurvivesOnlyAWeightChange() {
        let original = MealIngredient(
            name: "White rice", grams: 200, calories: 260, protein: 5.4, carbs: 56.4, fat: 0.6,
            referenceFood: "Rice, white, long-grain, regular, enriched, cooked"
        )
        var resized = original.scaled(by: 1.5)
        #expect(resized.referenceFood == original.referenceFood)
        #expect(MealIngredient.referenceFood(keptFrom: original, edited: resized) == original.referenceFood)

        resized.protein += 3
        #expect(MealIngredient.referenceFood(keptFrom: original, edited: resized) == nil)

        var renamed = original
        renamed.name = "Fried rice"
        #expect(MealIngredient.referenceFood(keptFrom: original, edited: renamed) == nil)

        var recounted = original
        recounted.calories = 300
        #expect(MealIngredient.referenceFood(keptFrom: original, edited: recounted) == nil)

        var plain = original
        plain.referenceFood = nil
        #expect(MealIngredient.referenceFood(keptFrom: plain, edited: plain) == nil)
    }

    @Test func storedIngredientsWithoutTheFieldStillDecode() throws {
        let legacy = Data(#"{"id":"11111111-1111-1111-1111-111111111111","name":"Rice","grams":100,"calories":130,"protein":2.7,"carbs":28.2,"fat":0.3}"#.utf8)
        #expect(try JSONDecoder().decode(MealIngredient.self, from: legacy).referenceFood == nil)
        let marked = MealIngredient(name: "Rice", grams: 100, calories: 130, protein: 2.7, carbs: 28.2, fat: 0.3, referenceFood: "Rice")
        let decoded = try JSONDecoder().decode(MealIngredient.self, from: JSONEncoder().encode(marked))
        #expect(decoded.referenceFood == "Rice")
    }
}
