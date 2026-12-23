package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.models.MealMicronutrientSnapshot
import com.apoorvdarshan.calorietracker.models.NutrientAmount
import com.apoorvdarshan.calorietracker.models.OptionalNutrient
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.rows
import com.apoorvdarshan.calorietracker.ui.settings.generalAdultUpperLimit
import com.apoorvdarshan.calorietracker.ui.settings.pickerRange
import com.apoorvdarshan.calorietracker.ui.settings.pickerStep
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** shared/nutrients/examples.json, for the rules in its README. */
class NutrientParityTest {
    private val shared = SharedExample.load("nutrients")

    init {
        SharedAiPrompts.install()
    }

    @Test
    fun theNutrientsMatchSharedExamples() {
        assertEquals(shared.rows("nutrients").map { it["storageKey"].string }, FoodNutrient.traces
            .sortedBy { nutrient -> OptionalNutrient.entries.indexOf(nutrient.goal) }.map { it.storageKey })
        for (row in shared.rows("nutrients")) {
            val key = row["storageKey"].string
            val nutrient = checkNotNull(FoodNutrient.fromStorageKey(key))
            val goal = checkNotNull(nutrient.goal)
            val scale = row["goalScale"].int
            assertEquals(key, row["jsonKey"].string, nutrient.jsonKey)
            assertEquals(key, row["exportKey"].string, nutrient.exportKey)
            assertEquals(key, row["unit"].string, nutrient.unit)
            assertEquals(key, row["unit"].string, goal.unit)
            assertEquals(key, row["name"].string, goal.displayName)
            assertEquals(key, scale, goal.goalScale)
            assertEquals(key, row["storedGoal"].int, goal.defaultGoal)
            assertEquals(key, row["defaultGoal"].double, OptionalNutrientGoals.Default.goalFor(goal), 0.0)
            assertEquals(key, row["min"].double, goal.goalAmount(goal.pickerRange().first), 0.0)
            assertEquals(key, row["max"].double, goal.goalAmount(goal.pickerRange().last), 0.0)
            assertEquals(key, row["step"].double, goal.goalAmount(goal.pickerStep()), 0.0)
            assertEquals(key, row["upperLimit"].orNull?.double, goal.generalAdultUpperLimit()?.let(goal::goalAmount))
            assertEquals(key, row["estimated"].bool, nutrient in MissingNutrients.ESTIMABLE)
            assertEquals(key, row["estimated"].bool, !nutrient.isRarelyKnown)
        }
    }

    @Test
    fun goalsMatchSharedExamples() {
        for (row in shared.rows("goals")) {
            val nutrient = checkNotNull(checkNotNull(FoodNutrient.fromStorageKey(row[0].string)).goal)
            val goals = OptionalNutrientGoals.Default.withValue(nutrient, row[1].int)
            assertEquals(row[0].string, row[2].double, goals.goalFor(nutrient), 0.0)
        }
    }

    @Test
    fun knownNamesMatchSharedExamples() {
        for (name in shared.rows("knownNames")) assertTrue(name.string, LabelNutrients.isKnown(name.string))
        for (name in shared.rows("otherNames")) assertFalse(name.string, LabelNutrients.isKnown(name.string))
    }

    @Test
    fun labelNutrientsMatchSharedExamples() {
        for (row in shared.rows("labelNutrients")) {
            assertEquals(
                row["name"].string,
                row["expected"].fields.mapValues { it.value.double },
                LabelNutrients.parse(row["input"].value, row["factor"].double),
            )
        }
    }

    @Test
    fun amountsMatchSharedExamples() {
        for (row in shared.rows("amounts")) {
            assertEquals(row[1].string, NutrientAmount.text(row[0].double, Locale.US))
        }
    }

    @Test
    fun theEstimableNutrientsMatchSharedExamples() {
        assertEquals(shared["estimable"].strings, MissingNutrients.ESTIMABLE.map { it.jsonKey })
    }

    @Test
    fun theEstimatePromptMatchesSharedExamples() {
        val example = shared["estimatePrompt"]
        val food = food(example["food"])
        val values = example["values"].fields.mapValues { it.value.string }
        assertEquals(values, food.promptValues())
        for (value in values.values) assertTrue(value, value in food.prompt())

        val unknown = food.copy(grams = null, nutrients = MealMicronutrientSnapshot()).promptValues()
        for ((slot, text) in example["unknownWeight"].fields) assertEquals(slot, text.string, unknown[slot])
    }

    @Test
    fun estimatesMatchSharedExamples() {
        for (row in shared.rows("estimates")) {
            val name = row["name"].string
            val food = food(row["food"])
            assertEquals(name, row["asked"].strings, food.asked.map { it.jsonKey })
            assertEquals(
                name,
                row["expected"].fields.mapValues { it.value.double },
                food.estimates(row["response"].value as JsonObject).mapKeys { it.key.jsonKey },
            )
        }
    }

    private fun food(row: SharedExample) = MissingNutrients(
        name = row.optional("name")?.string ?: "Food",
        grams = row["grams"].orNull?.double,
        calories = row["calories"].int,
        protein = row["protein"].double,
        carbs = row["carbs"].double,
        fat = row["fat"].double,
        nutrients = row["known"].fields.entries.fold(MealMicronutrientSnapshot()) { all, (key, amount) ->
            all.with(FoodNutrient.entries.first { it.jsonKey == key }, amount.double)
        },
    )
}
