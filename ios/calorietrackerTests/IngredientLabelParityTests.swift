import Foundation
import Testing
@testable import calorietracker

/// shared/ingredient-labels/examples.json, for the rules in its README.
@MainActor
struct IngredientLabelParityTests {
    @Test func labelsMatchSharedExamples() throws {
        let shared = try SharedExample.load("ingredient-labels")
        try #require(!shared.labels.list.isEmpty)
        for row in shared.labels.list {
            let name = Comment(rawValue: row.name.string!)
            let label = IngredientLabelParser.parse(row.text.string!, sensitivities: row.sensitivities.strings)
            #expect(label.items.map(marked) == row.items.strings, name)
            #expect(label.notes.map(marked) == row.notes.strings, name)
            #expect(label.paragraph.map(marked) == row.paragraph.string, name)
            let shown = label.items + label.notes + [label.paragraph].compactMap { $0 }
            #expect(shown.filter(\.matchesSensitivity).map(marked) == row.flagged.strings, name)
        }
        for row in shared.markings.list {
            #expect(IngredientLabelParser.markingAllergens(plain: row[0].string, markup: row[1].string) == row[2].string)
        }
    }

    @Test func allergenNamesMatchSharedExamples() throws {
        let shared = try SharedExample.load("ingredient-labels")
        try #require(!shared.names.list.isEmpty)
        for row in shared.names.list {
            #expect(CanonicalFoodAllergens.id(for: row[0].string!) == row[1].string, "\(row[0].string!)")
        }
        for row in shared.fromModel.list {
            #expect(CanonicalFoodAllergens.clean(row[0].strings) == row[1].strings)
        }
    }

    @Test func allergenChecksMatchSharedExamples() throws {
        let checks = try SharedExample.load("ingredient-labels").checks.list
        try #require(!checks.isEmpty)
        let results: [AllergenAssessment: String] = [
            .declaredAllergenMatch: "declared", .mayContain: "mayContain", .possibleAllergen: "possible", .unableToAssess: "unknown"
        ]
        for check in checks {
            let name = Comment(rawValue: check.name.string!)
            let entry = FoodEntry(
                name: check["food"].string ?? "Plain meal", calories: 100, protein: 1, carbs: 1, fat: 1, source: .manual,
                ingredients: check["ingredients"].list.map {
                    MealIngredient(name: $0[0].string!, grams: 1, calories: 1, protein: 0, carbs: 0, fat: 0, aiAllergens: $0[1].strings)
                },
                productMetadata: FoodProductMetadata(
                    barcode: "1", ingredientsText: check["label"].string,
                    allergens: check["allergens"].strings, traces: check["traces"].strings, labels: [], categories: []
                ),
                aiAllergens: check["modelAllergens"].strings
            )
            let analysis = entry.allergenAnalysis(for: check.sensitivities.strings)
            #expect(results[analysis.assessment] == check.result.string, name)
            #expect(analysis.matchedSensitivities == check.matched.strings, name)
            #expect(analysis.evidence == [check.source.string].compactMap { $0 }.map { LocalizedDisplayText.text($0) }, name)
        }
    }

    /// The entry with its allergens marked the way Open Food Facts does it.
    private func marked(_ item: IngredientLabelItem) -> String {
        item.segments.map { $0.isAllergen ? "_\($0.text)_" : $0.text }.joined()
    }
}
