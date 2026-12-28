package com.apoorvdarshan.calorietracker.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Sums in the food number boxes, next to the ones in Quantity. */
class SumRuleTest {
    @Test
    fun nutrientsCanComeToZeroButWeightsCannot() {
        for (rule in listOf(SumRule.energy, SumRule.macro, SumRule.manualAmount, SumRule.nutrient { it })) {
            assertEquals("0", rule.settled("5−5"))
            assertEquals("0", rule.settled("0.3−0.1−0.2"))
        }
        for (rule in listOf(SumRule.ingredientWeight, SumRule.unitWeight)) {
            assertNull(rule.settled("5−5"))
            // Shown as 0, so it would be saved as 0.
            assertNull(rule.settled("1÷900"))
            assertEquals("220", rule.settled("250−30"))
        }
    }

    @Test
    fun unusableSumsHaveNoResult() {
        for (sum in listOf("250−", "−", "-5", "250−300", "250÷0", "250−+", "×2", "999999×999999")) {
            assertNull(sum, SumRule.energy.settled(sum))
            assertNull(sum, SumRule.ingredientWeight.settled(sum))
            assertNull(sum, SumRule.nutrient { it }.settled(sum))
        }
    }

    @Test
    fun resultsAreWrittenLikeTheBoxWritesItsNumbers() {
        assertEquals("33", SumRule.energy.settled("100÷3"))
        assertEquals("375", SumRule.energy.settled("250×1.5"))
        assertEquals("33.3", SumRule.macro.settled("100÷3"))
        assertEquals("33.3", SumRule.ingredientWeight.settled("100÷3"))
        assertEquals("1.33", SumRule.unitWeight.settled("4÷3"))
        assertEquals(0.333, NutrientAmount.parse(SumRule.nutrient(FoodNutrient.COPPER::rounded).settled("1÷3")!!)!!, 0.0)
        assertEquals(0.3, NutrientAmount.parse(SumRule.nutrient(FoodNutrient.FIBER::rounded).settled("1÷3")!!)!!, 0.0)
    }

    @Test
    fun takesCommaPointAndArabicNumbersInEveryLanguage() {
        assertEquals("4", SumRule.macro.settled("1,5+2.5"))
        assertEquals("4", SumRule.macro.settled("١٫٥+٢٫٥"))
    }

    @Test
    fun plainTextIsLeftAlone() {
        for (text in listOf("", "250", "7.50", "7,5", "1.2.3", "abc")) {
            assertEquals(text, SumRule.ingredientWeight.settled(text))
            assertNull(SumRule.ingredientWeight.result(text))
        }
    }
}
