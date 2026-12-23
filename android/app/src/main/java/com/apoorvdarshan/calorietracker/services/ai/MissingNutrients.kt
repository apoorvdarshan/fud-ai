package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.models.MealMicronutrientSnapshot
import com.apoorvdarshan.calorietracker.models.NutrientAmount
import com.apoorvdarshan.calorietracker.models.SupplementalNutrients
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * "Estimate Missing Nutrients": what the AI is asked about a food whose label or barcode doesn't
 * list everything, and what of its answer is kept. The rules are in `shared/nutrients/README.md`.
 */
data class MissingNutrients(
    val name: String,
    /** Null when the food's weight isn't known. */
    val grams: Double?,
    val calories: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    /** What the food has in this amount. */
    val nutrients: MealMicronutrientSnapshot
) {
    /** What the AI is asked for, in the order of [ESTIMABLE]. */
    val asked: List<FoodNutrient> get() = missingIn(nutrients)

    fun prompt(): String = AiPrompts.text("food.missing_nutrients", *promptValues().toList().toTypedArray())

    internal fun promptValues(): Map<String, String> = mapOf(
        "name" to name,
        "amount" to (grams?.let { "${NutrientAmount.plain(it)} g" } ?: "one serving, weight not known"),
        "calories" to calories.toString(),
        "macros" to "${NutrientAmount.plain(protein)} g protein, ${NutrientAmount.plain(carbs)} g carbs, " +
            "${NutrientAmount.plain(fat)} g fat",
        "known" to ESTIMABLE.mapNotNull { nutrient ->
            nutrients[nutrient]?.let { "${nutrient.jsonKey} ${NutrientAmount.plain(it)} ${nutrient.unit}" }
        }.joinToString(", ").ifEmpty { "none" },
        "missing_keys" to asked.joinToString(",", "{", "}") { "\"${it.jsonKey}\":0.0" }
    )

    /**
     * The usable estimates in the AI's answer for this amount. An amount heavier than the food is
     * left out, and parts of the fat and carbs are at most as much as those.
     */
    fun estimates(response: JsonObject): Map<FoodNutrient, Double> {
        val answered = asked.mapNotNull { nutrient ->
            LabelNutrients.number(response[nutrient.jsonKey])
                ?.takeIf { it >= 0 && (grams == null || inGrams(nutrient, it) <= grams) }
                ?.let { nutrient to it }
        }.toMap()
        val sugar = nutrients.sugar ?: answered[FoodNutrient.SUGAR]?.coerceAtMost(carbs)
        return answered.mapValues { (nutrient, value) ->
            val limit = when (nutrient) {
                FoodNutrient.SATURATED_FAT, FoodNutrient.MONOUNSATURATED_FAT, FoodNutrient.POLYUNSATURATED_FAT,
                FoodNutrient.TRANS_FAT, FoodNutrient.OMEGA3 -> fat
                FoodNutrient.SUGAR -> carbs
                FoodNutrient.ADDED_SUGAR -> minOf(sugar ?: carbs, carbs)
                else -> Double.MAX_VALUE
            }
            nutrient.rounded(value.coerceAtMost(limit))
        }
    }

    /** [estimates] in the text of an answer. Throws when it has none, so the user can try again. */
    fun parse(text: String): Map<FoodNutrient, Double> {
        val json = runCatching { Json.parseToJsonElement(FoodJsonParser.extractJson(text)) as? JsonObject }.getOrNull()
            ?: throw AiError.InvalidResponse
        return estimates(json).ifEmpty { throw AiError.InvalidResponse }
    }

    private fun inGrams(nutrient: FoodNutrient, amount: Double): Double = when (nutrient.unit) {
        "mg" -> amount / 1_000
        "mcg" -> amount / 1_000_000
        else -> amount
    }

    companion object {
        /** Everything the AI can estimate, in the order the prompts name it. */
        val ESTIMABLE: List<FoodNutrient> = listOf(
            FoodNutrient.SUGAR, FoodNutrient.ADDED_SUGAR, FoodNutrient.FIBER, FoodNutrient.SATURATED_FAT,
            FoodNutrient.MONOUNSATURATED_FAT, FoodNutrient.POLYUNSATURATED_FAT, FoodNutrient.TRANS_FAT,
            FoodNutrient.CHOLESTEROL, FoodNutrient.CAFFEINE, FoodNutrient.SODIUM, FoodNutrient.POTASSIUM,
            FoodNutrient.CALCIUM, FoodNutrient.IRON, FoodNutrient.MAGNESIUM, FoodNutrient.ZINC,
            FoodNutrient.VITAMIN_A, FoodNutrient.VITAMIN_C, FoodNutrient.VITAMIN_D, FoodNutrient.VITAMIN_B12,
            FoodNutrient.VITAMIN_E, FoodNutrient.VITAMIN_K, FoodNutrient.FOLATE, FoodNutrient.THIAMIN,
            FoodNutrient.RIBOFLAVIN, FoodNutrient.NIACIN, FoodNutrient.PANTOTHENIC_ACID, FoodNutrient.VITAMIN_B6,
            FoodNutrient.CHOLINE, FoodNutrient.PHOSPHORUS, FoodNutrient.SELENIUM, FoodNutrient.COPPER,
            FoodNutrient.MANGANESE, FoodNutrient.OMEGA3
        )

        fun missingIn(nutrients: MealMicronutrientSnapshot): List<FoodNutrient> =
            ESTIMABLE.filter { nutrients[it] == null }

        /**
         * [nutrients] with [estimates] added to what is still unknown, each with its mark.
         * Estimates are for [scale] times the amounts kept in [nutrients].
         */
        fun adding(
            estimates: Map<FoodNutrient, Double>,
            nutrients: MealMicronutrientSnapshot,
            scale: Double
        ): MealMicronutrientSnapshot = estimates.entries.fold(nutrients) { all, (nutrient, value) ->
            if (scale <= 0 || all[nutrient] != null) return@fold all
            val filled = all.with(nutrient, value / scale)
            filled.copy(
                supplementalNutrients = filled.supplementalNutrients +
                    (SupplementalNutrients.estimatedKey(nutrient) to 1.0)
            )
        }
    }
}
