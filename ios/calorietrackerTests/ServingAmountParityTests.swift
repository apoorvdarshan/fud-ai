import Foundation
import Testing
@testable import calorietracker

/// shared/serving-amounts/examples.json, for the rules in its README.
@MainActor
struct ServingAmountParityTests {
    @Test func typedAmountsMatchSharedExamples() throws {
        let shared = try SharedExample.load("serving-amounts")
        try #require(!shared.amounts.list.isEmpty)
        for row in shared.amounts.list {
            let result = ServingAmountExpression.evaluate(row[0].string!, locale: Locale(identifier: row[1].string!))
            #expect(isClose(result, row[2].double), "\(row.value ?? "")")
        }
        for row in shared.operators.list {
            #expect(ServingAmountExpression.appending(Character(row[1].string!), to: row[0].string!) == row[2].string)
        }
        for row in shared.operations.list {
            #expect(ServingAmountExpression.containsOperation(row[0].string!) == row[1].bool, "\(row.value ?? "")")
        }
    }

    @Test func shownAmountsMatchSharedExamples() throws {
        let shared = try SharedExample.load("serving-amounts")
        try #require(!shared.shown.list.isEmpty)
        for row in shared.shown.list {
            #expect(ServingUnitEditor.formatQuantity(row[0].double!) == row[1].string)
        }
    }

    @Test func unitRepairsMatchSharedExamples() throws {
        for row in try SharedExample.load("serving-amounts").repairs.list {
            #expect(ServingUnitRepairPolicy.shouldRepair(
                requiresFallback: row.noUnits.bool!, servingSizeIsKnown: row.weightKnown.bool!,
                calories: row.calories.double!, protein: row.protein.double!, carbs: row.carbs.double!, fat: row.fat.double!
            ) == row.ask.bool, "\(row.value ?? "")")
        }
    }

    @Test func recipeServingsMatchSharedExamples() throws {
        let shared = try SharedExample.load("serving-amounts")
        for row in shared.splitAvailable.list {
            #expect(RecipeServings.isAvailable(
                ingredientCount: row[0].int!, totalGrams: row[1].double!, servingSizeIsKnown: row[2].bool!
            ) == row[3].bool, "\(row.value ?? "")")
        }
        for row in shared.loggedPortions.list {
            let options = row[0].strings.map { ServingUnitOption(unit: $0, gramsPerUnit: 100) }
            #expect(RecipeServings.isLoggedPortion(options: options) == row[1].bool, "\(row.value ?? "")")
        }
        for row in shared.splits.list {
            let split = RecipeServings.split(options: units(row.units), totalGrams: row.grams.double!, servings: row.servings.int!)
            #expect(split.servings == row.expected.servings.int)
            expect(split, row.expected, "\(row.value ?? "")")
        }
        for row in shared.splitEdits.list {
            let name = Comment(rawValue: row.name.string!)
            let edit = RecipeServings.keepingSplit(
                displayedIngredients: row.portion.list.map {
                    MealIngredient(name: $0[0].string!, grams: $0[1].double!, calories: $0[2].int!, protein: $0[3].double!, carbs: $0[4].double!, fat: $0[5].double!)
                },
                scale: row.scale.double!, servings: row.servings.int!, options: units(row.units), selectedUnitID: row.selected.string!
            )
            #expect((edit == nil) == row.expected.isNull, name)
            guard let edit, !row.expected.isNull else { continue }
            let recipe = row.expected.recipe.list
            #expect(edit.ingredients.map(\.name) == recipe.map { $0[0].string! }, name)
            for (actual, expected) in zip(edit.ingredients, recipe) {
                #expect(actual.calories == expected[2].int, name)
                for (value, index) in [(actual.grams, 1), (actual.protein, 3), (actual.carbs, 4), (actual.fat, 5)] {
                    #expect(isClose(value, expected[index].double), name)
                }
            }
            expect(edit.split, row.expected, name)
        }
    }

    @Test func resizedPortionsMatchSharedExamples() throws {
        for row in try SharedExample.load("serving-amounts").portions.list {
            let from = row.from.list.map { $0.double! }
            let result = IngredientPortion(grams: from[0], calories: from[1], protein: from[2], carbs: from[3], fat: from[4])
                .resized(to: row.grams.double!)
            let actual = result.map { [$0.grams, $0.calories, $0.protein, $0.carbs, $0.fat] }
            #expect((actual == nil) == row.expected.isNull, "\(row.value ?? "")")
            for (value, expected) in zip(actual ?? [], row.expected.list) {
                #expect(isClose(value, expected.double, within: 1e-5), "\(row.value ?? "")")
            }
        }
    }

    private func units(_ list: SharedExample) -> [ServingUnitOption] {
        list.list.map { ServingUnitOption(unit: $0[0].string!, gramsPerUnit: $0[1].double!) }
    }

    private func expect(_ split: RecipeServingSplit, _ expected: SharedExample, _ name: Comment) {
        #expect(split.options.map(\.unit) == expected.units.list.map { $0[0].string! }, name)
        for (option, unit) in zip(split.options, expected.units.list) {
            #expect(isClose(option.gramsPerUnit, unit[1].double), name)
        }
        #expect(split.selectedUnitID == expected.selected.string, name)
        #expect(isClose(split.servingSizeGrams, expected.grams.double), name)
        #expect(split.quantityText == expected.amount.string, name)
    }
}
