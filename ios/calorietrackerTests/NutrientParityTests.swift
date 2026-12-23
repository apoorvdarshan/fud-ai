import Foundation
import Testing
@testable import calorietracker

/// `shared/nutrients/examples.json`, for the rules in its README.
@MainActor
struct NutrientParityTests {
    private static let shared = try! SharedExample.load("nutrients")

    @Test func theNutrientsAreTheSharedOnes() {
        let rows = Self.shared.nutrients.list
        #expect(rows.map { $0.storageKey.string } == FoodNutrient.mapped.map(\.rawValue))
        for (row, nutrient) in zip(rows, FoodNutrient.mapped) {
            #expect(nutrient.jsonKey == row.jsonKey.string)
            #expect(FoodNutrient(jsonKey: nutrient.jsonKey) == nutrient)
            #expect(nutrient.exportKey == row.exportKey.string)
            #expect(nutrient.displayName == LocalizedDisplayText.text(row.name.string!))
            #expect(nutrient.unit == row.unit.string)
            #expect(FoodNutrient.estimable.contains(nutrient) == row.estimated.bool)

            guard let goal = nutrient.optionalNutrient else { Issue.record("\(nutrient) has no goal"); continue }
            let scale = Double(row.goalScale.int!)
            #expect(goal.goalScale == row.goalScale.int)
            #expect(goal.defaultGoal == row.storedGoal.int)
            #expect(OptionalNutrientGoals.defaults.goal(for: goal) == row.defaultGoal.double)
            #expect(Double(goal.range.lowerBound) / scale == row.min.double)
            #expect(Double(goal.range.upperBound) / scale == row.max.double)
            #expect(Double(goal.step) / scale == row.step.double)
            #expect(goal.generalAdultUpperLimit.map { Double($0) / scale } == row.upperLimit.double)
        }
    }

    @Test func goalsAreSavedAsWholeNumbers() {
        for row in Self.shared.goals.list {
            let nutrient = OptionalNutrient(rawValue: row[0].string!)!
            let goals = OptionalNutrientGoals.defaults.settingGoal(row[1].int!, for: nutrient)
            #expect(goals.savedGoal(for: nutrient) == row[1].int)
            #expect(goals.goal(for: nutrient) == row[2].double, "\(nutrient)")
        }
    }

    @Test func namesOnALabelAreRecognized() {
        for name in Self.shared.knownNames.strings { #expect(LabelNutrient.isKnown(name), "\(name)") }
        for name in Self.shared.otherNames.strings { #expect(!LabelNutrient.isKnown(name), "\(name)") }
    }

    @Test func whatElseALabelPrintsIsKept() {
        for example in Self.shared.labelNutrients.list {
            let map = NutrientMap.rounded(LabelNutrient.parse(example.input.value), scaledBy: example.factor.double!)
            #expect(map == example.expected.fields.mapValues { $0.double! }, "\(example.name.string!)")
        }
    }

    @Test func amountsShowTheSameDecimals() {
        for row in Self.shared.amounts.list {
            #expect(NutrientAmount.text(row[0].double!, locale: Locale(identifier: "en_US")) == row[1].string)
        }
    }

    @Test func theSameNutrientsAreEstimated() {
        #expect(FoodNutrient.estimable.map(\.jsonKey) == Self.shared.estimable.strings)
    }

    @Test func thePromptDescribesTheFood() {
        let example = Self.shared.estimatePrompt
        let values = food(example.food).promptValues
        #expect(values == example.values.fields.mapValues { $0.string! })

        let unknown = MissingNutrients(
            name: "Soup", grams: nil, calories: 90, protein: 3, carbs: 10, fat: 4, nutrients: MealMicronutrientSnapshot()
        ).promptValues
        #expect(unknown["amount"] == example.unknownWeight.amount.string)
        #expect(unknown["known"] == example.unknownWeight.known.string)
    }

    @Test func answersAreCheckedTheSameWay() {
        for example in Self.shared.estimates.list {
            let food = food(example.food)
            #expect(food.missing.map(\.jsonKey) == example.asked.strings, "\(example.name.string!)")
            let estimates = food.estimates(from: example.response.value as! [String: Any])
            let byKey = Dictionary(uniqueKeysWithValues: estimates.map { ($0.jsonKey, $1) })
            #expect(byKey == example.expected.fields.mapValues { $0.double! }, "\(example.name.string!)")
        }
    }

    private func food(_ row: SharedExample) -> MissingNutrients {
        var nutrients = MealMicronutrientSnapshot()
        for (key, amount) in row.known.fields { nutrients[FoodNutrient(jsonKey: key)!] = amount.double! }
        return MissingNutrients(
            name: row["name"].string ?? "Food", grams: row.grams.double, calories: row.calories.int!,
            protein: row.protein.double!, carbs: row.carbs.double!, fat: row.fat.double!, nutrients: nutrients
        )
    }
}
