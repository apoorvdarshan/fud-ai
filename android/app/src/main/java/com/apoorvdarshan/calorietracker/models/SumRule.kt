package com.apoorvdarshan.calorietracker.models

import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * What a number box for food makes of a sum like "250−30". The result is written the way the box
 * writes its numbers. A negative one is never accepted.
 */
class SumRule(
    /** Calories and nutrients can be 0, a weight can't. */
    private val allowsZero: Boolean = true,
    private val format: (Double) -> String
) {
    /**
     * [text] itself, or its result when it is a sum. Null for a sum that can't be used: it is
     * unfinished, divides by zero or gives an amount the box doesn't take.
     */
    fun settled(text: String): String? {
        if (text.none(ServingAmountExpression::isOperator)) return text
        // Any digits, and a comma or a point in every language, like the boxes take them.
        val sum = text.map { char ->
            when {
                char == ',' || char == '٫' -> '.'
                char.isDigit() -> '0' + Character.digit(char, 10)
                else -> char
            }
        }.joinToString("")
        val value = ServingAmountExpression.evaluate(sum, Locale.US) ?: return null
        // 0.3−0.1−0.2 comes out a hair below zero.
        if (value < -1e-9 || value >= Int.MAX_VALUE) return null
        val result = format(value.coerceAtLeast(0.0))
        return result.takeIf { allowsZero || (NutrientAmount.parse(it) ?: 0.0) > 0 }
    }

    /** What "=" would give, while [text] has something to work out. */
    fun result(text: String): String? =
        if (ServingAmountExpression.containsOperation(text)) settled(text) else null

    companion object {
        /** Calories or kilojoules. */
        val energy = SumRule { it.roundToInt().toString() }

        val macro = SumRule(format = ::oneDecimal)

        val ingredientWeight = SumRule(allowsZero = false, format = ::oneDecimal)

        /** What one of a unit weighs. */
        val unitWeight = SumRule(allowsZero = false, format = ServingUnitOption::formatQuantity)

        /** Protein, carbs, fat and fiber of a food entered by hand. */
        val manualAmount = SumRule(format = ServingUnitOption::formatQuantity)

        /** A nutrient, with [rounded] as it is saved. */
        fun nutrient(rounded: (Double) -> Double) = SumRule { NutrientAmount.editText(rounded(it)) }

        private fun oneDecimal(value: Double) = MacroValueFormatter.string((value * 10).roundToLong() / 10.0)
    }
}
