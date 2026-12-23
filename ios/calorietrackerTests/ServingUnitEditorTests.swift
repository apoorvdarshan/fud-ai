import Foundation
import Testing
@testable import calorietracker

struct ServingUnitEditorTests {

    // MARK: - Units (#843). Android's ServingUnitOptionTest checks the same cases.

    private let container = ServingUnitOption(unit: "container", gramsPerUnit: 170, quantity: 1)
    private let yogurt = ServingUnitOption(unit: "yogurt", gramsPerUnit: 150, custom: true)

    @Test func defaultToGramsIsOnlyForNewFoods() {
        func opens(_ selected: String?, prefersGrams: Bool, isNewFood: Bool) -> String {
            ServingUnitOption.openingUnitID(
                selected: selected, options: [container], prefersGrams: prefersGrams, isNewFood: isNewFood
            )
        }
        #expect(opens("container", prefersGrams: false, isNewFood: true) == "container")
        #expect(opens("container", prefersGrams: true, isNewFood: true) == "g")
        #expect(opens("container", prefersGrams: true, isNewFood: false) == "container")
        #expect(opens("g", prefersGrams: false, isNewFood: false) == "g")
        // Without a chosen unit the setting still decides.
        #expect(opens(nil, prefersGrams: true, isNewFood: false) == "g")
        #expect(opens(nil, prefersGrams: false, isNewFood: false) == "container")
    }

    @Test func aTypedUnitNeedsANameAndAWeight() {
        #expect(ServingUnitOption.custom(named: "  yogurt ", grams: 150) == yogurt)
        for name in ["", "  ", "g", "Grams"] {
            #expect(ServingUnitOption.custom(named: name, grams: 150) == nil)
        }
        for grams in [0, -1, Double.nan, .infinity] {
            #expect(ServingUnitOption.custom(named: "yogurt", grams: grams) == nil)
        }
        #expect(ServingUnitOption.custom(named: String(repeating: "a", count: 60), grams: 1)?.unit.count == 24)
    }

    @Test func aTypedUnitIsKeptWhenTheFoodOpensAgain() {
        let four = ["cup", "slice", "bowl", "container"].map { ServingUnitOption(unit: $0, gramsPerUnit: 100) }
        let options = ServingUnitOption.adding(yogurt, to: four)
        #expect(options.map(\.unit) == ["yogurt", "cup", "slice", "bowl", "container"])
        let reopened = ServingUnitOption.normalizedOptions(options, totalGrams: 300)
        #expect(reopened.map(\.unit) == ["yogurt", "cup", "slice", "bowl"])
        #expect(reopened.first == ServingUnitOption(unit: "yogurt", gramsPerUnit: 150, quantity: 2, custom: true))

        // The same name replaces the unit instead of listing it twice.
        let heavier = ServingUnitOption(unit: "Container", gramsPerUnit: 180, custom: true)
        #expect(ServingUnitOption.adding(heavier, to: [container]) == [heavier])
    }

    @Test func changingTheUnitKeepsTheExactWeight() {
        #expect(ServingUnitEditor.formatQuantity(100.0 / 150) == "0.67")
        #expect(ServingUnitEditor.grams(typed: "0.67", unit: yogurt, current: 100) == 100)
        #expect(ServingUnitEditor.grams(typed: "2", unit: yogurt, current: 100) == 300)
        #expect(ServingUnitEditor.grams(typed: "1+0.5", unit: yogurt, current: 100) == 225)
        for text in ["", "0", "abc"] {
            #expect(ServingUnitEditor.grams(typed: text, unit: yogurt, current: 100) == nil)
        }
    }

    @Test func pluralsAreEnglishAndTypedUnitsStayAsTypedElsewhere() {
        func two(_ unit: String, custom: Bool? = nil, english: Bool = true) -> String {
            ServingUnitOption(unit: unit, gramsPerUnit: 100, custom: custom).displayUnit(for: 2, appIsEnglish: english)
        }
        let plurals = [
            "yogurt": "yogurts", "piece": "pieces", "box": "boxes", "glass": "glasses", "pouch": "pouches",
            "dish": "dishes", "berry": "berries", "tray": "trays", "chips": "chips", "ml": "ml", "fl oz": "fl oz",
        ]
        for (unit, plural) in plurals { #expect(two(unit, custom: true) == plural) }
        #expect(two("Becher", custom: true, english: false) == "Becher")
        #expect(two("slice", english: false) == "slices")
        #expect(yogurt.displayUnit(for: 1) == "yogurt")
    }

    @Test func unitsSavedBeforeStillLoad() throws {
        let old = Data(#"{"unit":"container","gramsPerUnit":170,"quantity":1}"#.utf8)
        #expect(try JSONDecoder().decode(ServingUnitOption.self, from: old) == container)
        #expect(try JSONDecoder().decode(ServingUnitOption.self, from: JSONEncoder().encode(yogurt)) == yogurt)
    }

    // MARK: - Serving calculator

    @Test func calculatorEvaluatesCommonServingAdjustments() {
        #expect(ServingAmountExpression.evaluate("50+20") == 70)
        #expect(ServingAmountExpression.evaluate("200−35") == 165)
        #expect(ServingAmountExpression.evaluate("80×2") == 160)
        #expect(ServingAmountExpression.evaluate("300÷3") == 100)
    }

    @Test func calculatorUsesStandardOperatorPrecedence() {
        #expect(ServingAmountExpression.evaluate("50+20×2") == 90)
    }

    @Test func calculatorAcceptsLocalizedDecimals() {
        #expect(ServingAmountExpression.evaluate("1,5+0,5", locale: Locale(identifier: "de_DE")) == 2)
        #expect(ServingAmountExpression.evaluate("1.5+0.25", locale: Locale(identifier: "en_US")) == 1.75)
    }

    @Test func calculatorRejectsIncompleteAndUnsafeExpressions() {
        #expect(ServingAmountExpression.evaluate("50+") == nil)
        #expect(ServingAmountExpression.evaluate("50÷0") == nil)
        #expect(ServingAmountExpression.evaluate("food+20") == nil)
    }

    @Test func calculatorOperatorButtonsReplaceAnIncompleteOperator() {
        #expect(ServingAmountExpression.appending("+", to: "50") == "50+")
        #expect(ServingAmountExpression.appending("×", to: "50+") == "50×")
    }

    // MARK: - C locale (period decimal)

    @Test func cLocale_simpleInteger() {
        #expect(ServingUnitEditor.parseDecimal("5") == 5)
    }

    @Test func cLocale_simpleDecimal() {
        #expect(ServingUnitEditor.parseDecimal("0.5") == 0.5)
    }

    @Test func cLocale_wholeWithDecimal() {
        #expect(ServingUnitEditor.parseDecimal("1.5") == 1.5)
    }

    @Test func cLocale_largeNumber() {
        #expect(ServingUnitEditor.parseDecimal("1000") == 1000)
    }

    @Test func cLocale_numberWithGroupingSeparator() {
        // "1.000" in C locale → period is decimal → 1.0
        #expect(ServingUnitEditor.parseDecimal("1.000") == 1.0)
    }

    @Test func cLocale_trailingZeros() {
        #expect(ServingUnitEditor.parseDecimal("0.500") == 0.5)
    }

    @Test func cLocale_negative() {
        #expect(ServingUnitEditor.parseDecimal("-2.5") == -2.5)
    }

    // MARK: - Comma-decimal locale (de_DE)

    @Test func deLocale_simpleCommaDecimal() {
        let deLocale = Locale(identifier: "de_DE")
        #expect(ServingUnitEditor.parseDecimal("0,5", locale: deLocale) == 0.5)
    }

    @Test func deLocale_wholeWithComma() {
        #expect(ServingUnitEditor.parseDecimal("1,5", locale: Locale(identifier: "de_DE")) == 1.5)
    }

    @Test func deLocale_periodStillWorks() {
        // C-locale fallback catches period-decimal in any locale
        #expect(ServingUnitEditor.parseDecimal("0.5", locale: Locale(identifier: "de_DE")) == 0.5)
    }

    // MARK: - French locale (fr_FR)

    @Test func frLocale_commaDecimal() {
        #expect(ServingUnitEditor.parseDecimal("1,5", locale: Locale(identifier: "fr_FR")) == 1.5)
    }

    // MARK: - Invalid inputs

    @Test func invalid_empty() {
        #expect(ServingUnitEditor.parseDecimal("") == nil)
    }

    @Test func invalid_text() {
        #expect(ServingUnitEditor.parseDecimal("abc") == nil)
    }

    @Test func invalid_emoji() {
        #expect(ServingUnitEditor.parseDecimal("🍕") == nil)
    }

    @Test func invalid_wrongLocaleSeparator() {
        // "," is not a decimal separator in en_US
        #expect(ServingUnitEditor.parseDecimal("0,5", locale: Locale(identifier: "en_US")) == nil)
    }

    @Test func invalid_multipleDecimalSeparators() {
        #expect(ServingUnitEditor.parseDecimal("1.2.3", locale: Locale(identifier: "en_US")) == nil)
        #expect(ServingUnitEditor.parseDecimal("1,2,3", locale: Locale(identifier: "de_DE")) == nil)
    }

    // MARK: - Optional manual nutrition

    @Test func manualNutrition_blankRemainsUnknown() {
        #expect(ManualEntryInput.optionalNutritionValue("", locale: Locale(identifier: "en_US")) == nil)
    }

    @Test func manualNutrition_acceptsLocalizedDecimal() {
        #expect(ManualEntryInput.optionalNutritionValue("7.5", locale: Locale(identifier: "en_US")) == 7.5)
        #expect(ManualEntryInput.optionalNutritionValue("7,5", locale: Locale(identifier: "de_DE")) == 7.5)
    }

    @Test func manualNutrition_rejectsNegativeAndInvalidValues() {
        #expect(ManualEntryInput.optionalNutritionValue("-1", locale: Locale(identifier: "en_US")) == nil)
        #expect(ManualEntryInput.optionalNutritionValue("fiber", locale: Locale(identifier: "en_US")) == nil)
    }

}
