package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import com.apoorvdarshan.calorietracker.models.IngredientPortion
import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FoodDraftSaversTest {
    private val scope = object : SaverScope {
        override fun canBeSaved(value: Any): Boolean = true
    }

    private fun <T, S : Any> restore(saver: Saver<T, S>, value: T): T? {
        val saved = with(saver) { scope.save(value) } ?: error("Draft was not saved")
        return saver.restore(saved)
    }

    @Test
    fun ingredientEditorRestoresSelectedIndexAndAllMediaReferences() {
        val ingredient = MealIngredient(
            name = "Peanut butter", grams = 37.0, calories = 234,
            protein = 8.5, carbs = 8.6, fat = 18.5,
            imageFilename = "ingredient.jpg",
            additionalImageFilenames = listOf("label.jpg"), emoji = "🥜"
        )
        val target = IngredientEditorTarget(2, ingredient)
        assertEquals(target, restore(foodDraftSaver<IngredientEditorTarget?>(), target))
        assertEquals(listOf(ingredient), restore(foodDraftSaver<List<MealIngredient>>(), listOf(ingredient)))
        assertNull(restore(foodDraftSaver<IngredientEditorTarget?>(), null))
    }

    @Test
    fun reviewRestoresServingOptionsAndOptionalNutrientValues() {
        val options = listOf(ServingUnitOption.grams, ServingUnitOption.loggedServing(135.0))
        val nutrients = mapOf("selenium" to 12.3, "manganese" to 0.8)
        assertEquals(options, restore(foodDraftSaver<List<ServingUnitOption>>(), options))
        assertEquals(nutrients, restore(foodDraftSaver<Map<String, Double>>(), nutrients))
    }

    @Test
    fun loggedDateAndTimeSurviveSaveRestore() {
        val date = LocalDate.of(2025, 1, 3)
        val time = LocalTime.of(16, 45, 30)
        assertEquals(date, restore(LocalDateSaver, date))
        assertEquals(time, restore(LocalTimeSaver, time))
    }

    @Test
    fun ingredientKeepsEditedNutritionBaselineForWeightChangesAfterRestore() {
        // This baseline has already been rebased by a manual calorie/macro edit.
        val baseline = IngredientPortion(75.0, 123.0, 4.5, 11.2, 6.3)
        val numbers = IngredientNumbers("150", "246", "9", "22.4", "12.6", baseline)
        val restored = restore(IngredientNumbersSaver, numbers)!!
        assertEquals(numbers, restored)
        assertEquals("328", restored.withWeight("200").calories)
    }
}
