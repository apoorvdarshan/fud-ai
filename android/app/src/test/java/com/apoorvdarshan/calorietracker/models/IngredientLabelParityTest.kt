package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.rows
import org.junit.Assert.assertEquals
import org.junit.Test

/** shared/ingredient-labels/examples.json, for the rules in its README. */
class IngredientLabelParityTest {
    private val shared = SharedExample.load("ingredient-labels")

    @Test
    fun labelsMatchSharedExamples() {
        for (row in shared.rows("labels")) {
            val name = row["name"].string
            val label = IngredientLabelParser.parse(row["text"].string, row["sensitivities"].strings)
            assertEquals(name, row["items"].strings, label.items.map(::marked))
            assertEquals(name, row["notes"].strings, label.notes.map(::marked))
            assertEquals(name, row["paragraph"].orNull?.string, label.paragraph?.let(::marked))
            val shown = label.items + label.notes + listOfNotNull(label.paragraph)
            assertEquals(name, row["flagged"].strings, shown.filter { it.matchesSensitivity }.map(::marked))
        }
        for (row in shared.rows("markings")) {
            assertEquals("$row", row[2].orNull?.string, IngredientLabelParser.markingAllergens(row[0].orNull?.string, row[1].orNull?.string))
        }
    }

    @Test
    fun allergenNamesMatchSharedExamples() {
        for (row in shared.rows("names")) assertEquals("$row", row[1].orNull?.string, CanonicalFoodAllergens.idFor(row[0].string))
        for (row in shared.rows("fromModel")) assertEquals("$row", row[1].strings, CanonicalFoodAllergens.clean(row[0].strings))
    }

    @Test
    fun allergenChecksMatchSharedExamples() {
        val results = mapOf(
            "declared" to AllergenAssessment.DECLARED_ALLERGEN_MATCH, "mayContain" to AllergenAssessment.MAY_CONTAIN,
            "possible" to AllergenAssessment.POSSIBLE_ALLERGEN, "unknown" to AllergenAssessment.UNABLE_TO_ASSESS,
        )
        for (check in shared.rows("checks")) {
            fun strings(key: String) = check.optional(key)?.strings.orEmpty()
            val entry = FoodEntry(
                name = check.optional("food")?.string ?: "Plain meal", calories = 100, protein = 1.0, carbs = 1.0, fat = 1.0, source = FoodSource.MANUAL,
                ingredients = check.optional("ingredients")?.list.orEmpty().map {
                    MealIngredient(it[0].string, grams = 1.0, calories = 1, protein = 0.0, carbs = 0.0, fat = 0.0, aiAllergens = it[1].strings)
                },
                productMetadata = FoodProductMetadata(
                    barcode = "1", ingredientsText = check.optional("label")?.string, allergens = strings("allergens"), traces = strings("traces"),
                ),
                aiAllergens = strings("modelAllergens"),
            )
            val expected = AllergenAnalysis(results.getValue(check["result"].string), check["matched"].strings, listOfNotNull(check["source"].orNull?.string))
            assertEquals(check["name"].string, expected, entry.allergenAnalysis(check["sensitivities"].strings))
        }
    }

    /** The entry with its allergens marked the way Open Food Facts does it. */
    private fun marked(item: IngredientLabelItem): String = item.segments.joinToString("") { if (it.isAllergen) "_${it.text}_" else it.text }
}
