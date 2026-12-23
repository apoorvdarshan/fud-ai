package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis
import java.util.UUID

/** Map a diary food to one ingredient line (nested ingredients stay collapsed). */
fun FoodEntry.toMealIngredient(): MealIngredient = MealIngredient(
    name = name,
    grams = servingSizeGrams?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0,
    calories = calories,
    protein = protein,
    carbs = carbs,
    fat = fat,
    imageFilename = allImageFilenames.firstOrNull(),
    additionalImageFilenames = allImageFilenames.drop(1),
    emoji = emoji,
    aiAllergens = CanonicalFoodAllergens.clean(aiAllergens + ingredients.flatMap { it.aiAllergens })
)

/**
 * Map an analysis result to one ingredient line (nested ingredients stay collapsed). An unknown
 * weight stays 0 g, like [FoodEntry.toMealIngredient]: such an analysis carries a serving count
 * (a saved label restored without its mass) or a placeholder in [FoodAnalysis.servingSizeGrams].
 */
fun FoodAnalysis.toMealIngredient(): MealIngredient = MealIngredient(
    name = name,
    grams = servingSizeGrams.takeIf { servingSizeIsKnown && it.isFinite() && it > 0.0 } ?: 0.0,
    calories = calories,
    protein = protein,
    carbs = carbs,
    fat = fat,
    emoji = emoji,
    aiAllergens = CanonicalFoodAllergens.clean(aiAllergens + ingredients.flatMap { it.aiAllergens }),
    // A single food matched as a whole keeps its USDA mark as an ingredient (#762).
    referenceFood = referenceFood.takeIf { ingredients.isEmpty() }
)

/** Recompute parent macros from an ingredient list. */
fun FoodEntry.withIngredients(ingredients: List<MealIngredient>): FoodEntry {
    val totals = ingredients.totals()
    return copy(
        calories = totals.calories,
        protein = totals.protein,
        carbs = totals.carbs,
        fat = totals.fat,
        servingSizeGrams = totals.grams.takeIf { it > 0 } ?: servingSizeGrams,
        servingUnitOptions = emptyList(),
        selectedServingUnit = null,
        selectedServingQuantity = null,
        ingredients = ingredients
    )
}

object CombinedMeal {
    /** The defaults are English; the app passes the translated words. */
    fun combinedName(
        entries: List<FoodEntry>,
        unnamed: String = "Combined meal",
        withMore: (names: String, more: Int) -> String = { names, more -> "$names + $more more" }
    ): String {
        val names = entries.map { it.name.trim() }.filter { it.isNotEmpty() }
        if (names.isEmpty()) return unnamed
        if (names.size <= 3) return names.joinToString(" + ")
        return withMore(names.take(2).joinToString(" + "), names.size - 2)
    }

    fun combineFoodEntries(entries: List<FoodEntry>, name: String = combinedName(entries)): FoodEntry {
        require(entries.size >= 2) { "Combine requires at least two food entries" }
        val ingredients = entries.map { it.toMealIngredient() }
        val totals = ingredients.totals()
        val latest = entries.maxByOrNull { it.timestamp } ?: entries.first()
        val filenames = entries.flatMap { it.allImageFilenames }.distinct()
        return FoodEntry(
            id = UUID.randomUUID(),
            name = name,
            calories = totals.calories,
            protein = totals.protein,
            carbs = totals.carbs,
            fat = totals.fat,
            timestamp = latest.timestamp,
            imageFilename = filenames.firstOrNull(),
            additionalImageFilenames = filenames.drop(1),
            emoji = entries.firstNotNullOfOrNull { it.emoji },
            source = FoodSource.MANUAL,
            healthConnectOrigin = entries.firstNotNullOfOrNull { it.healthConnectOrigin },
            mealType = latest.mealType,
            servingSizeGrams = totals.grams.takeIf { it > 0 },
            ingredients = ingredients
        ).withMicros(MealMicronutrientSnapshot.sum(entries.map { MealMicronutrientSnapshot.from(it) }))
    }
}

fun combineFoodEntries(
    entries: List<FoodEntry>,
    name: String = CombinedMeal.combinedName(entries)
): FoodEntry = CombinedMeal.combineFoodEntries(entries, name)
