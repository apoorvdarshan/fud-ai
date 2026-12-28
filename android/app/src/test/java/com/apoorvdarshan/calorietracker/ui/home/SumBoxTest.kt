package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.models.SumRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Typing sums the way a person does, key by key. */
class SumBoxTest {
    private var numbers = IngredientNumbers.of(MealIngredient("Rice", 100.0, 131, 2.7, 28.3, 0.3), EnergyUnit.KCAL)

    private fun box(rule: SumRule, shown: String, onEdit: (String) -> Unit) =
        SumBox("box", SumBox.cursorBehind(shown)).also {
            it.rule = rule
            it.onEdit = onEdit
        }

    private fun weightBox() = box(SumRule.ingredientWeight, numbers.grams) { numbers = numbers.withWeight(it) }

    /** Empties the box, then types [keys]. */
    private fun SumBox.typeKeys(keys: String) {
        replace("")
        keys.forEach { replace(draft.text + it) }
    }

    @Test
    fun aSumInTheWeightScalesFromTheOriginalNumbers() {
        val before = numbers.base
        val box = weightBox()
        val seen = mutableListOf<String>()
        box.typeKeys("250")
        "−30".forEach {
            box.replace(box.draft.text + it)
            seen += numbers.calories
        }
        // Nothing to work out after "−", then 247 g and 220 g of the original 131 kcal per 100 g.
        assertEquals(listOf("328", "324", "288"), seen)
        assertEquals(before, numbers.base)
        assertEquals("220", numbers.grams)
        assertEquals(listOf("5.9", "62.3", "0.7"), listOf(numbers.protein, numbers.carbs, numbers.fat))
        // Saved as it is, without "=".
        assertEquals(220.0, numbers.portion()!!.grams, 0.0)
        box.workOut()
        assertEquals("220", box.draft.text)
        assertEquals("288", numbers.calories)
    }

    @Test
    fun aSumInCaloriesBecomesTheNewBase() {
        val box = box(SumRule.energy, numbers.calories) { numbers = numbers.copy(calories = it).rebased() }
        box.typeKeys("250−50")
        assertEquals(200.0, numbers.base.calories, 0.0)
        assertEquals("400", numbers.withWeight("200").calories)
    }

    @Test
    fun anUnfinishedSumIsHeldBackAndLeavingGoesToTheLastAmount() {
        val calculator = CalculatorState()
        val box = weightBox()
        calculator.box = box
        for (sum in listOf("250−", "250÷0")) {
            box.typeKeys(sum)
            assertTrue(sum, calculator.hasUnfinishedSum)
            assertNull(box.result)
            assertEquals(sum, "250", numbers.grams)
            // "=" waits, Done and leaving go back.
            box.workOut()
            assertEquals(sum, box.draft.text)
            box.value = numbers.grams
            box.finish()
            assertEquals("250", box.draft.text)
            assertFalse(calculator.hasUnfinishedSum)
        }
        calculator.box = null
        assertFalse(calculator.hasUnfinishedSum)
    }

    @Test
    fun onlyAnOperatorLeavesAnUnknownNutrientUnknown() {
        val edits = mutableListOf<String>()
        val box = box(SumRule.nutrient { it }, "") { edits += it }
        box.replace("−")
        box.finish()
        assertEquals("", box.draft.text)
        assertEquals(emptyList<String>(), edits)
    }

    @Test
    fun manualEntryKeepsOperatorsAndStillDropsTheRest() {
        assertEquals("250−30", filterWholeInput("250−30 kcal"))
        assertEquals("250×1.5", filterWholeInput("250×1.5"))
        assertEquals("15", filterWholeInput("1.5"))
        assertEquals("1,5+2", filterDecimalInput("1,5+2 g"))
    }
}
