package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.ui.home.isListed
import com.apoorvdarshan.calorietracker.ui.settings.scaledGoal
import java.time.Instant
import java.util.Locale
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the examples in shared/nutrients don't say about foods, days and goals. */
class FoodNutrientTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun food(sugar: Double? = null, vararg map: Pair<String, Double>) = FoodEntry(
        name = "Oat bar", calories = 170, protein = 2.0, carbs = 20.0, fat = 9.5, source = FoodSource.MANUAL,
        timestamp = Instant.ofEpochSecond(1_754_389_800), sugar = sugar, servingSizeGrams = 35.0, supplementalNutrients = mapOf(*map),
    )

    private fun snapshots(vararg foods: FoodEntry) = foods.map { MealMicronutrientSnapshot.from(it) }

    // Saved data

    @Test
    fun aFoodSavedBeforeTheNewNutrientsStillOpensAndDoesNotKnowThem() {
        val old = """{"id":"a1b2c3d4-0000-4000-8000-00000000000a","name":"Toast","calories":80,"protein":3.0,"carbs":14.0,
            "fat":1.0,"timestamp":1754389800000,"source":"manual","fiber":0.0,"supplementalNutrients":{"creatine":3.0}}"""
        val nutrients = MealMicronutrientSnapshot.from(json.decodeFromString(FoodEntry.serializer(), old))
        assertEquals(0.0, nutrients[FoodNutrient.FIBER]!!, 0.0)
        assertEquals(3.0, nutrients[FoodNutrient.CREATINE]!!, 0.0)
        for (nutrient in FoodNutrient.traces) assertNull(nutrient.name, nutrients[nutrient])
        assertNull(nutrients[FoodNutrient.SUGAR])
    }

    @Test
    fun goalsSavedBeforeTheNewNutrientsKeepTheirValuesAndGetTheDefaults() {
        val goals = json.decodeFromString(OptionalNutrientGoals.serializer(), """{"fiber":41,"supplementalNutrients":{"creatine":5}}""")
        assertEquals(41.0, goals.goalFor(OptionalNutrient.FIBER), 0.0)
        assertEquals(5.0, goals.goalFor(OptionalNutrient.CREATINE), 0.0)
        assertEquals(1.2, goals.goalFor(OptionalNutrient.THIAMIN), 0.0)
        assertEquals(550.0, goals.goalFor(OptionalNutrient.CHOLINE), 0.0)
    }

    @Test
    fun aFoodKeepsNewNutrientsLabelExtrasAndMarksWhenSavedAndLoggedAgain() {
        val food = food(null, "copper" to 0.125, "label.mcg.Chromium" to 3.5, "estimated.copper" to 1.0)
        val saved = json.decodeFromString(FoodEntry.serializer(), json.encodeToString(FoodEntry.serializer(), food))
        assertEquals(food, saved)
        assertEquals(food.supplementalNutrients, saved.duplicatedForLogging(food.timestamp).supplementalNutrients)
    }

    @Test
    fun everyNutrientReadsBackWhatWasSetAndNothingElse() {
        for (nutrient in FoodNutrient.entries) {
            val one = MealMicronutrientSnapshot().with(nutrient, 2.0)
            assertEquals(nutrient.name, listOf(nutrient), FoodNutrient.entries.filter { one[it] != null })
            val entry = food().withMicros(one)
            assertEquals(nutrient.name, one, MealMicronutrientSnapshot.from(entry))
            assertEquals(nutrient.name, MealMicronutrientSnapshot(), one.with(nutrient, null))
        }
    }

    @Test
    fun everyListHasEveryNutrientOnce() {
        assertEquals(43, FoodNutrient.entries.size)
        assertEquals(FoodNutrient.entries.toSet(), NutrientGroup.entries.flatMap { it.nutrients }.toSet())
        assertEquals(
            OptionalNutrient.entries.toSet(),
            NutrientGroup.entries.flatMap { it.nutrients }.mapNotNull { it.goal }.toSet(),
        )
        val picker = HomeTopNutrient.sections.flatMap { it.second }
        assertEquals(HomeTopNutrient.entries.size, picker.size)
        assertEquals(HomeTopNutrient.entries.toSet(), picker.toSet())
    }

    // Scaling

    @Test
    fun amountsScaleAndMarksDoNot() {
        val food = snapshots(
            food(8.0, "copper" to 0.125, "leucine" to 0.011, "creatine" to 5.0, "label.mcg.Chromium" to 3.5, "estimated.copper" to 1.0)
        ).single()
        val half = food.scaled(0.5).rounded()
        assertEquals(4.0, half.sugar!!, 0.0)
        assertEquals(
            mapOf("copper" to 0.063, "leucine" to 0.006, "creatine" to 2.5, "label.mcg.Chromium" to 1.75, "estimated.copper" to 1.0),
            half.supplementalNutrients,
        )
        assertTrue(half.isEstimated(FoodNutrient.COPPER))
        assertEquals(1.0, food.stretched(100.0, 300.0).supplementalNutrients.getValue("estimated.copper"), 0.0)
        assertNull(half[FoodNutrient.IRON])
    }

    @Test
    fun aCombinedMealAddsUpWhatItsFoodsHave() {
        val meal = combineFoodEntries(
            listOf(
                food(3.0, "copper" to 0.1, "label.mcg.Chromium" to 2.0, "estimated.copper" to 1.0),
                food(null, "copper" to 0.25, "label.mcg.Chromium" to 1.5, "label.g.Starch" to 4.0),
            )
        )
        assertEquals(3.0, meal.sugar!!, 0.0)
        assertNull(meal.fiber)
        assertEquals(
            mapOf("copper" to 0.35, "label.mcg.Chromium" to 3.5, "estimated.copper" to 1.0, "label.g.Starch" to 4.0),
            meal.supplementalNutrients,
        )
    }

    // A day

    @Test
    fun aDayKnowsTheDifferenceBetweenUnknownAndNone() {
        assertEquals(0.0, FoodNutrient.SUGAR.total(emptyList())!!, 0.0)
        assertNull(FoodNutrient.SUGAR.total(snapshots(food(), food())))
        assertEquals(0.0, FoodNutrient.SUGAR.total(snapshots(food(), food(0.0)))!!, 0.0)
        assertEquals(5.5, FoodNutrient.SUGAR.total(snapshots(food(5.5), food()))!!, 0.0)
        assertNull(FoodNutrient.MONOUNSATURATED_FAT.total(snapshots(food())))
        assertNull(FoodNutrient.COPPER.total(snapshots(food())))
        assertEquals(0.0, FoodNutrient.COPPER.total(snapshots(food(null, "copper" to 0.0)))!!, 0.0)
    }

    @Test
    fun supplementsAreListedWhenEatenOrAimedForAndBiotinWhenKnown() {
        val goals = OptionalNutrientGoals.Default
        val plain = snapshots(food(null, "creatine" to 0.0))
        assertFalse(FoodNutrient.CREATINE.isListed(emptyList(), goals))
        assertFalse(FoodNutrient.CREATINE.isListed(plain, goals))
        assertTrue(FoodNutrient.CREATINE.isListed(snapshots(food(), food(null, "creatine" to 5.0)), goals))
        assertTrue(FoodNutrient.CREATINE.isListed(plain, goals.edited(OptionalNutrient.CREATINE, 5)))
        assertFalse(FoodNutrient.IODINE.isListed(plain, goals))
        assertTrue(FoodNutrient.IODINE.isListed(snapshots(food(null, "iodine" to 0.0)), goals))
        assertTrue(FoodNutrient.COPPER.isListed(emptyList(), goals))
    }

    @Test
    fun labelExtrasOfADayAddUpByNameAndUnit() {
        val totals = LabelNutrient.totals(
            listOf(
                mapOf("label.mcg.Chromium" to 3.5, "label.g.starch" to 1.0, "copper" to 0.1, "estimated.copper" to 1.0),
                mapOf("label.mcg.chromium" to 1.5, "label.mg.Chromium" to 2.0),
                mapOf("label.mg.Extr. of rosemary" to 2.0, "label.CFU.Culture" to 5.0),
            )
        )
        assertEquals(
            listOf(
                LabelNutrient("Chromium", "mcg") to 5.0,
                LabelNutrient("Chromium", "mg") to 2.0,
                LabelNutrient("Extr. of rosemary", "mg") to 2.0,
                LabelNutrient("starch", "g") to 1.0,
            ),
            totals,
        )
    }

    // Goals and amounts

    @Test
    fun goalsWithTenthsAreTypedShownAndSavedAsTheRealAmount() {
        assertEquals(12, scaledGoal("1.2", 10))
        assertEquals(12, scaledGoal("1,2", 10))
        assertEquals(12, scaledGoal(" ١٫٢ ", 10))
        assertEquals(20, scaledGoal("2", 10))
        for (text in listOf("", ".", "1.2.3", "-1", "one")) assertNull(text, scaledGoal(text, 10))

        val goals = OptionalNutrientGoals.Default.edited(OptionalNutrient.COPPER, 14)
        assertEquals(1.4, goals.goalFor(OptionalNutrient.COPPER), 0.0)
        assertEquals(1.4, HomeTopNutrient.COPPER.goal(null, goals), 0.0)
        // The AI has no say in it, so a new plan leaves it alone.
        assertEquals(1.4, goals.applying(OptionalNutrientGoals.Default).goalFor(OptionalNutrient.COPPER), 0.0)
        assertFalse(OptionalNutrient.COPPER.isInGoalCalculation)
        assertTrue(OptionalNutrient.IRON.isInGoalCalculation)
        assertEquals(2_300.0, HomeTopNutrient.SODIUM.goal(null, goals), 0.0)
    }

    @Test
    fun smallAmountsUseTheSeparatorsOfTheLanguage() {
        assertEquals("0,05", NutrientAmount.text(0.046, Locale.GERMANY))
        assertEquals("1.250", NutrientAmount.text(1250.04, Locale.GERMANY))
        assertEquals("1250", NutrientAmount.text(1250.04, Locale.GERMANY, grouped = false))
        assertEquals("1250,046", NutrientAmount.editText(1250.0456, Locale.GERMANY))
        assertEquals(1250.046, NutrientAmount.parse("1250,046")!!, 0.0)
    }

    @Test
    fun homeAndWidgetsAddUpTheNewNutrients() {
        val day = listOf(food(null, "copper" to 0.1), food(), food(null, "copper" to 0.046))
        assertEquals(0.146, HomeTopNutrient.COPPER.current(day), 1e-9)
        val copper = WidgetNutrient(id = "copper", label = "Copper", unit = "mg", value = 0.146, goal = 0.9)
        assertEquals(NutrientAmount.text(0.15), copper.amountText(copper.value))
        assertEquals(NutrientAmount.text(0.9), copper.amountText(copper.goal))
    }
}
