package com.apoorvdarshan.calorietracker.models

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

@Serializable
data class MealIngredient(
    val name: String,
    val grams: Double,
    val calories: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val imageFilename: String? = null,
    val additionalImageFilenames: List<String> = emptyList(),
    val emoji: String? = null,
    val aiAllergens: List<String> = emptyList(),
    /**
     * The USDA FoodData Central description whose values these calories and macros are, for
     * the estimated weight (#762). Null for the model's own estimate and for values edited by hand.
     */
    val referenceFood: String? = null
) {
    val allImageFilenames: List<String>
        get() = (listOfNotNull(imageFilename) + additionalImageFilenames).distinct()

    fun scaled(factor: Double): MealIngredient = copy(
        grams = grams * factor,
        calories = (calories * factor).roundToInt(),
        protein = protein * factor,
        carbs = carbs * factor,
        fat = fat * factor
    )
}

/**
 * [edited] keeps its USDA mark only when the user changed nothing but the weight (#762): the
 * same name, and calories and macros that still follow the old ones by weight. Mirrors iOS
 * MealIngredient.referenceFood(keptFrom:edited:).
 */
fun MealIngredient.referenceFoodKeptFrom(original: MealIngredient): String? {
    val reference = original.referenceFood ?: return null
    if (original.grams <= 0 || name != original.name) return null
    val factor = grams / original.grams
    val follows = abs(calories - (original.calories * factor).roundToInt()) <= 1 &&
        abs(protein - original.protein * factor) <= 0.1 &&
        abs(carbs - original.carbs * factor) <= 0.1 &&
        abs(fat - original.fat * factor) <= 0.1
    return reference.takeIf { follows }
}

data class MealIngredientTotals(
    val grams: Double,
    val calories: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double
)

fun List<MealIngredient>.totals(): MealIngredientTotals = MealIngredientTotals(
    grams = sumOf { it.grams },
    calories = sumOf { it.calories },
    protein = sumOf { it.protein },
    carbs = sumOf { it.carbs },
    fat = sumOf { it.fat }
)
