import Foundation
import Testing
@testable import calorietracker

/// Vitamins, minerals and label extras in a food's map, beyond what `NutrientParityTests` shares with Android.
@MainActor
struct FoodNutrientTests {
    /// A bar with a real 0, two of the new nutrients, a label extra and an estimate.
    private func bar(grams: Double? = 40) -> FoodEntry {
        FoodEntry(
            name: "Oat bar", calories: 170, protein: 2, carbs: 20, fat: 9.5,
            timestamp: Date(timeIntervalSince1970: 1_790_000_000), source: .nutritionLabel, mealType: .snack,
            sugar: 7, supplementalNutrients: [
                "thiamin": 0.125, "selenium": 0, "creatine": 0.44, "leucine": 0.0126,
                "label.mcg.Chromium": 3.5, "estimated.vitamin_k": 1, "estimated.thiamin": 1,
            ],
            transFat: 0, vitaminK: 12.5, servingSizeGrams: grams
        )
    }

    // MARK: - What a food keeps

    @Test func everyNutrientHasItsOwnPlace() {
        for nutrient in FoodNutrient.allCases {
            var snapshot = MealMicronutrientSnapshot()
            snapshot[nutrient] = 3
            #expect(FoodNutrient.allCases.filter { snapshot[$0] != nil } == [nutrient])
            #expect(FoodNutrient(jsonKey: nutrient.jsonKey) == nutrient)
        }
        #expect(FoodNutrient.allCases.count == 43)
        #expect(NutrientGroup.allCases.flatMap(\.nutrients).count == 43)
        // Every goal belongs to a listed nutrient, and only these two have none.
        #expect(Set(FoodNutrient.allCases.compactMap(\.optionalNutrient)) == Set(OptionalNutrient.allCases))
        #expect(FoodNutrient.allCases.filter { $0.optionalNutrient == nil } == [.monounsaturatedFat, .polyunsaturatedFat])
    }

    @Test func foodsSavedBeforeTheNewNutrientsStillOpen() throws {
        let old = Data("""
        {"id":"\(UUID().uuidString)","name":"Toast","calories":80,"protein":3,"carbs":15,"fat":1,
         "timestamp":0,"source":"manual","mealType":"breakfast","sodium":0,"supplementalNutrients":{"creatine":5}}
        """.utf8)
        let food = try JSONDecoder().decode(FoodEntry.self, from: old)
        #expect(food[.sodium] == 0)
        #expect(food[.creatine] == 5)
        #expect(food[.thiamin] == nil)
        #expect(food.labelNutrients.isEmpty)
        #expect(!food.isEstimated(.sodium))
    }

    @Test func copiesKeepTheNewNutrients() throws {
        let bar = bar()
        let saved = try JSONDecoder().decode(FoodEntry.self, from: JSONEncoder().encode(bar))
        #expect(saved.supplementalNutrients == bar.supplementalNutrients)
        #expect(bar.duplicatedForLogging(at: .now).supplementalNutrients == bar.supplementalNutrients)
        #expect(bar.voiceAssistantCopy().supplementalNutrients == bar.supplementalNutrients)
        #expect(bar.reviewAnalysis.supplementalNutrients == bar.supplementalNutrients)
        let template = RepeatingFoodRules.template(from: bar, id: UUID(), mealType: .lunch)
        #expect(template.supplementalNutrients == bar.supplementalNutrients)
        let link = try #require(MealShare.link(for: [bar]))
        #expect(try #require(MealShare.meals(from: link)?.first).supplementalNutrients == bar.supplementalNutrients)
    }

    @Test func amountsScaleAndMarksDoNot() {
        let half = MealMicronutrientSnapshot(from: bar()).portion(scale: 0.5)
        #expect(half[.thiamin] == 0.063)
        #expect(half[.selenium] == 0)
        #expect(half[.transFat] == 0)
        #expect(half[.vitaminK] == 6.3)
        #expect(half.supplementalNutrients["creatine"] == 0.2)
        #expect(half.supplementalNutrients["leucine"] == 0.006)
        #expect(half.labelNutrients == [LabelNutrient(name: "Chromium", amount: 1.75, unit: .mcg)])
        #expect(half.supplementalNutrients["estimated.vitamin_k"] == 1)
        #expect(half.isEstimated(.vitaminK))
        #expect(half[.copper] == nil)
        #expect(bar().voiceAssistantCopy(factor: 2).supplementalNutrients["estimated.thiamin"] == 1)
    }

    @Test func aCombinedMealAddsUpNutrientsAndKeepsMarks() {
        var other = bar()
        other.supplementalNutrients = ["thiamin": 0.1, "copper": 0.2, "label.mcg.chromium": 1.5, "label.mg.Lutein": 2]
        other.vitaminK = nil
        let meal = CombinedMeal.combine([bar(), other])
        #expect(abs((meal[.thiamin] ?? 0) - 0.225) < 0.0001)
        #expect(meal[.copper] == 0.2)
        #expect(meal[.selenium] == 0)
        #expect(meal[.iodine] == nil)
        #expect(meal.isEstimated(.vitaminK))
        #expect(meal.isEstimated(.thiamin))
        #expect(!meal.isEstimated(.copper))
        #expect(meal.labelNutrients.map(\.name) == ["Chromium", "Lutein"])
        #expect(meal.labelNutrients.map(\.amount) == [5, 2])
    }

    // MARK: - Unknown and none

    @Test func aDayTellsUnknownFromNone() {
        var water = bar()
        water.supplementalNutrients = [:]
        water.transFat = nil
        let day = DayNutrients([bar(), water])
        #expect(day[.transFat] == 0)
        #expect(day[.selenium] == 0)
        #expect(day[.sugar] == 14)
        #expect(day[.iron] == nil)
        #expect(day[.monounsaturatedFat] == nil)
        #expect(DayNutrients([])[.iron] == 0)
        #expect(day.label == [LabelNutrient(name: "Chromium", amount: 3.5, unit: .mcg)])
    }

    @Test func supplementsAndRareNutrientsAreListedOnlyWhenTheyMatter() {
        var none = bar()
        none.supplementalNutrients = ["creatine": 0]
        #expect(!DayNutrients([none]).lists(.creatine, goal: 0))
        #expect(DayNutrients([none]).lists(.creatine, goal: 5))
        #expect(DayNutrients([bar()]).lists(.creatine, goal: 0))
        #expect(!DayNutrients([bar()]).lists(.taurine, goal: 0))
        // Biotin and iodine have a goal by default, which is no reason to list them.
        #expect(!DayNutrients([bar()]).lists(.iodine, goal: 150))
        none.supplementalNutrients = ["iodine": 0]
        #expect(DayNutrients([none]).lists(.iodine, goal: 150))
        #expect(DayNutrients([]).lists(.thiamin, goal: 0))
    }

    // MARK: - Goals

    @Test func goalsTakeTenthsInAnyLanguage() {
        let german = Locale(identifier: "de_DE"), english = Locale(identifier: "en_US")
        #expect(NutritionPickerSheet.text(12, scale: 10, locale: english) == "1.2")
        #expect(NutritionPickerSheet.text(12, scale: 10, locale: german) == "1,2")
        #expect(NutritionPickerSheet.text(150, scale: 1, locale: german) == "150")
        #expect(NutritionPickerSheet.value(of: "1.2", scale: 10, locale: english) == 12)
        #expect(NutritionPickerSheet.value(of: "1,2", scale: 10, locale: german) == 12)
        let arabic = Locale(identifier: "ar_SA")
        let shown = NutritionPickerSheet.text(12, scale: 10, locale: arabic)
        #expect(shown != "1.2")
        #expect(NutritionPickerSheet.value(of: NutritionPickerSheet.tidied(shown, scale: 10, locale: arabic), scale: 10, locale: arabic) == 12)
        #expect(NutritionPickerSheet.value(of: "2", scale: 10, locale: english) == 20)
        #expect(NutritionPickerSheet.value(of: "150", scale: 1, locale: english) == 150)
        #expect(NutritionPickerSheet.value(of: "", scale: 10, locale: english) == nil)
        #expect(NutritionPickerSheet.tidied("1.25x", scale: 10, locale: english) == "1.2")
        #expect(NutritionPickerSheet.tidied("1,2,5", scale: 10, locale: german) == "1,2")
        #expect(NutritionPickerSheet.tidied("1.2", scale: 1, locale: english) == "12")
    }

    @Test func oldGoalsGetTheNewNutrientsDefaults() {
        let goals = OptionalNutrientGoals.decoded(from: Data(#"{"values":{"sodium":1800}}"#.utf8))
        #expect(goals.goal(for: .sodium) == 1800)
        #expect(goals.goal(for: .thiamin) == 1.2)
        #expect(goals.goal(for: .iodine) == 150)
        // The AI isn't asked about these, so what the user chose stays.
        let chosen = goals.settingGoal(15, for: .thiamin).applying(.defaults)
        #expect(chosen.goal(for: .thiamin) == 1.5)
        #expect(OptionalNutrient.allCases.filter { !$0.hasAIGoal }.count == 12)
    }

    // MARK: - Answers from the AI

    @Test func aFoodAnswerFillsTheMap() throws {
        let food = try GeminiService.parseFoodAnalysis(from: """
        {"name":"Cereal","calories":150,"protein":4,"carbs":30,"fat":1.5,"serving_size_grams":40,"unit_options":[],
         "thiamin":0.4,"vitamin_b6":"0.5","iodine":null,"copper":-1,"choline":0,
         "other_nutrients":[{"name":"Chromium","amount":35,"unit":"µg"},{"name":"Vitamin B1","amount":1,"unit":"mg"}]}
        """)
        #expect(food[.thiamin] == 0.4)
        #expect(food[.vitaminB6] == 0.5)
        #expect(food[.choline] == 0)
        #expect(food[.iodine] == nil)
        #expect(food[.copper] == nil)
        #expect(food.labelNutrients == [LabelNutrient(name: "Chromium", amount: 35, unit: .mcg)])
    }

    @Test func aLabelAnswerScalesToThePortion() throws {
        let label = try GeminiService.parseNutritionLabel(from: """
        {"name":"Cereal","calories_per_100g":380,"protein_per_100g":8,"carbs_per_100g":80,"fat_per_100g":3,
         "serving_size_grams":30,"unit_options":[],"thiamin_per_100g":0.91,"biotin_per_100g":41.5,
         "other_nutrients_per_100g":[{"name":"Polyols","amount":12.5,"unit":"g"}]}
        """)
        let portion = label.scaled(to: 30)
        #expect(portion[.thiamin] == 0.273)
        #expect(portion[.biotin] == 12.45)
        #expect(portion.labelNutrients == [LabelNutrient(name: "Polyols", amount: 3.75, unit: .g)])
    }

    // MARK: - Estimates

    @Test func anEstimateIsForThePortionThatIsShown() {
        // 40 g is the food's own amount; the page shows 100 g of it.
        var food = MealMicronutrientSnapshot(from: bar())
        food.addEstimates([.potassium: 300, .sugar: 99, .copper: 0.25], scale: 2.5)
        #expect(food[.potassium] == 120)
        #expect(food[.sugar] == 7)
        #expect(!food.isEstimated(.sugar))
        #expect(food.isEstimated(.potassium))
        #expect(food.portion(scale: 2.5)[.potassium] == 300)
        #expect(food.portion(scale: 2.5)[.copper] == 0.25)
        #expect(food.portion(scale: 1.25)[.potassium] == 150)
    }

    @Test func aTypedValueIsNoEstimateAndIsNotAskedForAgain() {
        var food = MealMicronutrientSnapshot(from: bar())
        food.addEstimates([.potassium: 300])
        food.setByHand(280, for: .potassium)
        #expect(food[.potassium] == 280)
        #expect(!food.isEstimated(.potassium))
        #expect(food.supplementalNutrients["estimated.potassium"] == nil)
        food.addEstimates([.potassium: 300])
        #expect(food[.potassium] == 280)

        // Clearing it makes it unknown again, without a mark left behind.
        food.addEstimates([.copper: 0.2])
        food.setByHand(nil, for: .copper)
        #expect(food[.copper] == nil)
        #expect(food.supplementalNutrients["estimated.copper"] == nil)
        let request = MissingNutrients(name: "Oat bar", grams: 40, calories: 170, protein: 2, carbs: 20, fat: 9.5, nutrients: food)
        #expect(request.missing.contains(.copper))
        #expect(!request.missing.contains(.potassium))
        #expect(!request.missing.contains(.transFat))
    }

    @Test func theEstimatorRunsOnceAndDropsAnAnswerForAnotherFood() async throws {
        let request = MissingNutrients(name: "Oat bar", grams: 40, calories: 170, protein: 2, carbs: 20, fat: 9.5,
                                       nutrients: MealMicronutrientSnapshot(from: bar()))
        let estimator = MissingNutrientsEstimator()
        var asked = 0, applied: [[FoodNutrient: Double]] = []
        func run(_ answer: @escaping () async throws -> [FoodNutrient: Double]) {
            estimator.run(request, estimate: { _ in asked += 1; return try await answer() }, apply: { applied.append($0) })
        }

        run { [.copper: 0.2] }
        run { [.copper: 0.9] }
        #expect(estimator.isRunning)
        try await finished(estimator)
        #expect(asked == 1)
        #expect(applied == [[.copper: 0.2]])

        // The food changed while the AI was still answering.
        let (gate, open) = AsyncStream<Void>.makeStream()
        run { for await _ in gate { break }; return [.copper: 0.7] }
        await Task.yield()
        estimator.cancel()
        open.yield()
        try await Task.sleep(for: .milliseconds(50))
        #expect(applied.count == 1)
        #expect(estimator.errorMessage == nil)

        run { throw GeminiService.AnalysisError.invalidResponse }
        try await finished(estimator)
        #expect(applied.count == 1)
        #expect(estimator.errorMessage == String(localized: "Couldn't estimate the missing nutrients. Try again."))

        run { throw HostedAIQuotaError.quotaExceeded(remainingDaily: 0, creditBank: 0) }
        try await finished(estimator)
        #expect(estimator.showsQuotaPaywall)
        #expect(estimator.errorMessage == nil)
    }

    private func finished(_ estimator: MissingNutrientsEstimator) async throws {
        for _ in 0..<200 where estimator.isRunning { try await Task.sleep(for: .milliseconds(10)) }
        #expect(!estimator.isRunning)
    }

    // MARK: - Where else the nutrients go

    @Test func coachGetsEveryAmountWithItsUnit() {
        let nutrients = CoachTools.nutrients(of: bar())
        #expect(nutrients == [
            "sugar_g": 7, "trans_fat_g": 0, "vitamin_k_mcg": 12.5, "thiamin_mg": 0.125, "selenium_mcg": 0,
            "creatine_g": 0.44, "leucine_g": 0.0126, "chromium_mcg": 3.5,
        ])
        let range = CoachAppData.Days(from: "2026-08-05", to: "2026-08-05", today: RepeatingDay(isoString: "2026-08-06")!)
        let answer = CoachAppData.answer(CoachAppData.Nutrition(
            calories: 2000, protein: 120, carbs: 200, fat: 60,
            goals: [.init(key: "thiamin_mg", amount: 1.2, isLimit: false)],
            days: [.init(day: "2026-08-05", calories: 170, protein: 2, carbs: 20, fat: 9.5, nutrients: nutrients)]
        ), days: range)
        let day = (answer["days"] as? [[String: Any]])?.first
        #expect(day?["thiamin_mg"] as? Double == 0.125)
        #expect(day?["leucine_g"] as? Double == 0.013)
        #expect(day?["creatine_g"] as? Double == 0.4)
        let goals = (answer["current_goals"] as? [String: Any])?["nutrients"] as? [String: [String: Any]]
        #expect(goals?["thiamin_mg"]?["amount"] as? Double == 1.2)
    }

    @Test func aDiaryFileBringsEverythingBack() throws {
        let bar = bar()
        let file = try #require(DiaryExporter.build(
            from: bar.timestamp, to: bar.timestamp, format: .json, entries: [bar], profile: UserProfile.default
        ))
        let imported = try #require(try DiaryImporter.parse(file.data).entries.first)
        #expect(imported.supplementalNutrients == NutrientMap.rounded(bar.supplementalNutrients))
        #expect(imported.isEstimated(.vitaminK))

        func parse(_ changing: (String) -> String) throws -> DiaryImportPreview {
            try DiaryImporter.parse(Data(changing(String(decoding: file.data, as: UTF8.self)).utf8))
        }
        // A unit and an estimate this version doesn't know are left out; an impossible amount is refused.
        let newer = try parse {
            $0.replacingOccurrences(of: "\"unit\" : \"mcg\"", with: "\"unit\" : \"CFU\"")
                .replacingOccurrences(of: "\"vitamin_k\"", with: "\"stardust\"")
        }
        #expect(newer.entries.first?.labelNutrients.isEmpty == true)
        #expect(newer.entries.first?.isEstimated(.vitaminK) == false)
        #expect(throws: DiaryImportError.self) {
            _ = try parse { $0.replacingOccurrences(of: "\"thiamin_mg\" : 0.125", with: "\"thiamin_mg\" : -1") }
        }
    }

    @Test func smallAmountsKeepTheirDecimalsInWidgets() throws {
        let value = WidgetNutrientValue(
            id: "thiamin", label: "B1", shortLabel: "B1", unit: "mg", iconName: "b.circle.fill",
            value: 0.46, goal: 1.2, showsFractions: true
        )
        #expect(value.zeroedForToday().showsFractions == true)
        // A snapshot written before this has no such field.
        let old = Data(#"{"id":"iron","label":"Iron","shortLabel":"I","unit":"mg","iconName":"i","value":4,"goal":18}"#.utf8)
        #expect(try JSONDecoder().decode(WidgetNutrientValue.self, from: old).showsFractions == nil)
        #expect(HomeTopNutrient.thiamin.isPrecise)
        #expect(!HomeTopNutrient.iron.isPrecise)
        #expect(HomeTopNutrient.thiamin.goal(for: .default, optionalGoals: .defaults) == 1.2)
        #expect(HomeTopNutrient.selection(from: "thiamin,protein") == [.thiamin, .protein])
    }

    @Test func aPageReadsWhatWasTyped() {
        #expect(FoodNutritionSection.amount(from: " 1,25 ") == 1.25)
        #expect(FoodNutritionSection.amount(from: NutrientAmount.editText(0.185, locale: Locale(identifier: "ar_SA"))) == 0.185)
        #expect(FoodNutritionSection.amount(from: "०.५") == 0.5)
        #expect(FoodNutritionSection.amount(from: "0") == 0)
        #expect(FoodNutritionSection.amount(from: "") == nil)
        #expect(FoodNutritionSection.amount(from: "—") == nil)
        #expect(FoodNutritionSection.amount(from: "-3") == 0)
    }
}
