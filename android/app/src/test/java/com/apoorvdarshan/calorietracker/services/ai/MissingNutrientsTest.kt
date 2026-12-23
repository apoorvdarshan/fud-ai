package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.models.MealMicronutrientSnapshot
import com.apoorvdarshan.calorietracker.models.SupplementalNutrients
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** What happens to an estimate after the answer; the answer itself is in [NutrientParityTest]. */
class MissingNutrientsTest {
    private val kept = MealMicronutrientSnapshot(sugar = 7.0, sodium = 0.0)
    private val answer = mapOf(FoodNutrient.IRON to 1.5, FoodNutrient.COPPER to 0.12, FoodNutrient.SUGAR to 40.0)

    @Test
    fun anEstimateForAScaledFoodIsRightAtEveryAmount() {
        // The food keeps 100 g, the screen shows 250 g, and the answer is for those.
        val filled = MissingNutrients.adding(answer, kept, scale = 2.5)
        val shown = filled.scaled(2.5).rounded()
        assertEquals(1.5, shown.iron!!, 0.0)
        assertEquals(0.12, shown[FoodNutrient.COPPER]!!, 0.0)
        val double = filled.scaled(5.0).rounded()
        assertEquals(3.0, double.iron!!, 0.0)
        assertEquals(0.24, double[FoodNutrient.COPPER]!!, 0.0)
        assertTrue(double.isEstimated(FoodNutrient.IRON) && double.isEstimated(FoodNutrient.COPPER))
    }

    @Test
    fun knownAmountsAndZerosStayAsTheyAre() {
        val filled = MissingNutrients.adding(answer + (FoodNutrient.SODIUM to 90.0), kept, scale = 1.0)
        assertEquals(7.0, filled.sugar!!, 0.0)
        assertEquals(0.0, filled.sodium!!, 0.0)
        assertEquals(listOf("copper", "iron"), SupplementalNutrients.estimated(filled.supplementalNutrients).map { it.jsonKey })
        assertEquals(kept, MissingNutrients.adding(answer, kept, scale = 0.0))
    }

    @Test
    fun editingAnEstimateRemovesItsMarkAndIsNotEstimatedAgain() {
        val filled = MissingNutrients.adding(answer, kept, scale = 1.0)
        val edited = filled.edited(FoodNutrient.IRON, 4.0)
        assertFalse(edited.isEstimated(FoodNutrient.IRON))
        assertTrue(edited.isEstimated(FoodNutrient.COPPER))
        assertFalse(FoodNutrient.IRON in MissingNutrients.missingIn(edited))

        val again = MissingNutrients.adding(answer, edited, scale = 1.0)
        assertEquals(edited, again)

        // An emptied field is unknown again, so it can be asked for again.
        val emptied = edited.edited(FoodNutrient.IRON, null)
        assertNull(emptied.iron)
        assertTrue(FoodNutrient.IRON in MissingNutrients.missingIn(emptied))
        assertTrue(MissingNutrients.adding(answer, emptied, scale = 1.0).isEstimated(FoodNutrient.IRON))
    }

    @Test
    fun anAnswerInsideOtherTextCountsAndOneWithoutAnythingFails() {
        val food = MissingNutrients("Oat bar", 35.0, 170, 2.0, 20.0, 9.5, kept)
        assertEquals(mapOf(FoodNutrient.IRON to 1.2), food.parse("Here you go:\n```json\n{\"iron\": 1.24, \"sugar\": 3}\n```"))
        for (text in listOf("", "Sorry, I can't.", "[1]", "{}", """{"iron":null}""", """{"sugar":3}""")) {
            assertThrows(text, AiError.InvalidResponse::class.java) { food.parse(text) }
        }
    }

    @Test
    fun foodAndLabelAnswersKeepTheNewNutrientsAndTheLabelsExtras() {
        val food = FoodJsonParser.parseFood(
            """{"name":"Oat bar","calories":170,"protein":2,"carbs":20,"fat":9.5,"serving_size_grams":35,
                "thiamin":0.092,"copper":0,"selenium":-1,"biotin":null,"choline":"12.5",
                "other_nutrients":[{"name":"Chromium","amount":3.5,"unit":"µg"},{"name":"Copper","amount":2,"unit":"mg"}]}"""
        )
        assertEquals(
            mapOf("thiamin" to 0.092, "copper" to 0.0, "choline" to 12.5, "label.mcg.Chromium" to 3.5),
            food.supplementalNutrients,
        )
        val label = FoodJsonParser.parseLabel(
            """{"name":"Oat bar","calories_per_100g":486,"protein_per_100g":6,"carbs_per_100g":57,"fat_per_100g":27,
                "serving_size_grams":35,"vitamin_b6_per_100g":0.4,"iodine_per_100g":20,
                "other_nutrients_per_100g":[{"name":"Polyols","amount":12,"unit":"g"}]}"""
        )
        assertEquals(
            mapOf("vitaminB6" to 0.14, "iodine" to 7.0, "label.g.Polyols" to 4.2),
            label.scaled(35.0).supplementalNutrients,
        )
    }
}
