import Testing
@testable import calorietracker

/// Sums in the number boxes beside Quantity.
struct FoodNumberSumTests {
    private var chicken: IngredientNumbers {
        IngredientNumbers(IngredientPortion(grams: 100, calories: 165, protein: 31, carbs: 2, fat: 3.6))
    }

    @Test func plainNumbersStayAsTyped() {
        for text in ["", "12", "12,50", "012", "abc", "-3"] {
            #expect(FoodNumberSum.macro.resolved(text) == text)
            #expect(FoodNumberSum.ingredientWeight.resolved(text) == text)
        }
    }

    @Test func zeroIsAResultForNutrientsButNotForWeights() {
        #expect(FoodNumberSum.calories.resolved("5−5") == "0")
        #expect(FoodNumberSum.macro.resolved("5−5") == "0")
        #expect(FoodNumberSum.nutrient.resolved("0.3−0.1−0.2") == "0")
        #expect(FoodNumberSum.ingredientWeight.resolved("5−5") == nil)
        #expect(FoodNumberSum.unitWeight.resolved("5−5") == nil)
        #expect(FoodNumberSum.ingredientWeight.resolved("0.1÷10") == nil)
    }

    @Test func sumsWithoutAUsableResultAreRefused() {
        for sum in [FoodNumberSum.calories, .macro, .nutrient, .ingredientWeight, .unitWeight] {
            for text in ["250−", "250÷0", "20−50", "5+x", "99999×99999×99999×99999"] {
                #expect(sum.resolved(text) == nil, "\(text)")
            }
        }
    }

    @Test func resultsAreWrittenAsTheBoxWritesThem() {
        #expect(FoodNumberSum.calories.resolved("100÷3") == "33")
        #expect(FoodNumberSum.calories.resolved("1÷2") == "1")
        #expect(FoodNumberSum.macro.resolved("100÷3") == "33.3")
        #expect(FoodNumberSum.unitWeight.resolved("10÷4") == "2.5")
        #expect(FoodNumberSum.nutrient.resolved("1+0.125").flatMap { FoodNutritionSection.amount(from: $0) } == 1.125)
    }

    @Test func decimalCommasPointsAndArabicDigitsWork() {
        #expect(FoodNumberSum.macro.resolved("1,5+0,7") == "2.2")
        #expect(FoodNumberSum.macro.resolved("1.5+0.7") == "2.2")
        #expect(FoodNumberSum.calories.resolved("٢٥٠−٣٠") == "220")
    }

    // MARK: - Ingredient

    @Test func aSumInTheWeightScalesFromTheOriginalAmounts() {
        var numbers = chicken
        for text in ["", "2", "25", "250", "250−", "250−3", "250−30"] { numbers.setWeight(text) }
        #expect(numbers.portion == IngredientPortion(grams: 220, calories: 363, protein: 68.2, carbs: 4.4, fat: 7.9))
        numbers.setWeight("100")
        #expect(numbers.portion == IngredientPortion(grams: 100, calories: 165, protein: 31, carbs: 2, fat: 3.6))
    }

    @Test func anUnfinishedSumKeepsTheOtherNumbersAndCannotBeSaved() {
        var numbers = chicken
        numbers.setWeight("200")
        for text in ["200−", "200−300", "200÷0", "200−200"] {
            numbers.setWeight(text)
            #expect(numbers.portion == nil, "\(text)")
            #expect([numbers.calories, numbers.protein, numbers.carbs, numbers.fat] == ["330", "62", "4", "7.2"])
        }
    }

    @Test func aSumInCaloriesOrMacrosBecomesWhatTheWeightScales() {
        var numbers = chicken
        for text in ["165+", "165+3", "165+35"] { numbers.setCalories(text) }
        numbers.setProtein("31−31")
        #expect(numbers.portion == IngredientPortion(grams: 100, calories: 200, protein: 0, carbs: 2, fat: 3.6))
        numbers.setProtein("40÷")
        #expect(numbers.portion == nil)
        numbers.setProtein("40÷2")
        numbers.setWeight("50×4")
        #expect(numbers.portion == IngredientPortion(grams: 200, calories: 400, protein: 40, carbs: 4, fat: 7.2))
    }

    // MARK: - Manual entry

    @Test func manualEntrySavesResultsAndRefusesUnfinishedSums() {
        #expect(ManualEntryInput.calories("250−30") == "220")
        #expect(ManualEntryInput.number("10÷4") == "2.5")
        #expect(ManualEntryInput.canSave(name: "Salad", calories: "250−30", others: ["", "5−5", "3", ""]))
        #expect(!ManualEntryInput.canSave(name: "Salad", calories: "250−", others: ["", "", "", ""]))
        #expect(!ManualEntryInput.canSave(name: "Salad", calories: "", others: ["", "", "", ""]))
        #expect(!ManualEntryInput.canSave(name: "Salad", calories: "250", others: ["", "", "", "3+"]))
        #expect(ManualEntryInput.optionalNutritionValue(ManualEntryInput.number("")) == nil)
    }
}
