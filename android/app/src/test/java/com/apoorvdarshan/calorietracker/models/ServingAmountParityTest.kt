package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.rows
import com.apoorvdarshan.calorietracker.services.ai.ServingUnitRepairPolicy
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/** shared/serving-amounts/examples.json, for the rules in its README. */
class ServingAmountParityTest {
    private val shared = SharedExample.load("serving-amounts")

    @Test
    fun typedAmountsMatchSharedExamples() {
        for (row in shared.rows("amounts")) {
            val result = ServingAmountExpression.evaluate(row[0].string, Locale.forLanguageTag(row[1].string.replace('_', '-')))
            assertClose("$row", row[2].orNull?.double, result)
        }
        for (row in shared.rows("operators")) {
            assertEquals("$row", row[2].string, ServingAmountExpression.appendOperator(row[0].string, row[1].string.single()))
        }
        for (row in shared.rows("operations")) {
            assertEquals("$row", row[1].bool, ServingAmountExpression.containsOperation(row[0].string))
        }
    }

    @Test
    fun shownAmountsMatchSharedExamples() {
        for (row in shared.rows("shown")) assertEquals(row[1].string, ServingUnitOption.formatQuantity(row[0].double))
    }

    @Test
    fun unitRepairsMatchSharedExamples() {
        for (row in shared.rows("repairs")) {
            val result = ServingUnitRepairPolicy.shouldRepair(
                shouldRequestFallback = row["noUnits"].bool, servingSizeIsKnown = row["weightKnown"].bool,
                calories = row["calories"].double, protein = row["protein"].double, carbs = row["carbs"].double, fat = row["fat"].double,
            )
            assertEquals("$row", row["ask"].bool, result)
        }
    }

    @Test
    fun recipeServingsMatchSharedExamples() {
        for (row in shared.rows("splitAvailable")) {
            assertEquals("$row", row[3].bool, RecipeServings.isAvailable(row[0].int, row[1].double, row[2].bool))
        }
        for (row in shared.rows("loggedPortions")) {
            assertEquals("$row", row[1].bool, RecipeServings.isLoggedPortion(row[0].strings.map { ServingUnitOption(it, 100.0) }))
        }
        for (row in shared.rows("splits")) {
            val split = RecipeServings.split(units(row["units"]), row["grams"].double, row["servings"].int)
            assertEquals("$row", row["expected"]["servings"].int, split.servings)
            assertSplit("$row", row["expected"], split)
        }
        for (row in shared.rows("splitEdits")) {
            val name = row["name"].string
            val edit = RecipeServings.keepingSplit(
                displayedIngredients = row["portion"].list.map {
                    MealIngredient(it[0].string, grams = it[1].double, calories = it[2].int, protein = it[3].double, carbs = it[4].double, fat = it[5].double)
                },
                scale = row["scale"].double, servings = row["servings"].int, options = units(row["units"]), selectedUnitId = row["selected"].string,
            )
            val expected = row["expected"].orNull
            assertEquals(name, expected != null, edit != null)
            if (expected == null || edit == null) continue
            val recipe = expected["recipe"].list
            assertEquals(name, recipe.map { it[0].string to it[2].int }, edit.ingredients.map { it.name to it.calories })
            for ((ingredient, actual) in recipe.zip(edit.ingredients)) {
                assertClose(name, ingredient[1].double, actual.grams)
                assertClose(name, ingredient[3].double, actual.protein)
                assertClose(name, ingredient[4].double, actual.carbs)
                assertClose(name, ingredient[5].double, actual.fat)
            }
            assertSplit(name, expected, edit.split)
        }
    }

    @Test
    fun resizedPortionsMatchSharedExamples() {
        for (row in shared.rows("portions")) {
            val (grams, calories, protein, carbs, fat) = row["from"].list.map { it.double }
            val result = IngredientPortion(grams, calories, protein, carbs, fat).resized(row["grams"].double)
            val expected = row["expected"].orNull?.list?.map { it.double }
            val actual = result?.let { listOf(it.grams, it.calories, it.protein, it.carbs, it.fat) }
            assertEquals("$row", expected?.size, actual?.size)
            expected.orEmpty().zip(actual.orEmpty()).forEach { (want, got) -> assertEquals("$row", want, got, 1e-5) }
        }
    }

    private fun units(list: SharedExample) = list.list.map { ServingUnitOption(it[0].string, it[1].double) }

    private fun assertClose(message: String, expected: Double?, actual: Double?) {
        assertEquals(message, expected != null, actual != null)
        if (expected != null && actual != null) assertEquals(message, expected, actual, 1e-6)
    }

    private fun assertSplit(name: String, expected: SharedExample, split: RecipeServingSplit) {
        val units = expected["units"].list
        assertEquals(name, units.map { it[0].string }, split.options.map { it.unit })
        units.zip(split.options).forEach { (unit, option) -> assertClose(name, unit[1].double, option.gramsPerUnit) }
        assertEquals(name, expected["selected"].string, split.selectedUnitId)
        assertClose(name, expected["grams"].double, split.servingGrams)
        assertEquals(name, expected["amount"].string, split.quantityText)
    }
}
