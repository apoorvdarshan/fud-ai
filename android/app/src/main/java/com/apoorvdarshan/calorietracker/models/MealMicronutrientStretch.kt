package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis
import kotlin.math.roundToLong
import kotlinx.serialization.Serializable

/** Meal-level micro stretch used when ingredients change but micros are not per-ingredient. */
object MealMicronutrientStretch {
    fun factor(oldGrams: Double, newGrams: Double): Double? {
        if (oldGrams <= 0.0) return null
        if (newGrams <= 0.0) return 0.0
        return newGrams / oldGrams
    }

    fun scale(value: Double?, factor: Double): Double? = value?.let { it * factor }

    fun scale(values: Map<String, Double>, factor: Double): Map<String, Double> =
        SupplementalNutrients.scaled(values, factor)
}

/** Every nutrient of a food beyond calories and macros. Null means nobody knows, 0 means there is none. */
@Serializable
data class MealMicronutrientSnapshot(
    val sugar: Double? = null,
    val addedSugar: Double? = null,
    val fiber: Double? = null,
    val saturatedFat: Double? = null,
    val monounsaturatedFat: Double? = null,
    val polyunsaturatedFat: Double? = null,
    val cholesterol: Double? = null,
    val caffeine: Double? = null,
    val supplementalNutrients: Map<String, Double> = emptyMap(),
    val sodium: Double? = null,
    val potassium: Double? = null,
    val transFat: Double? = null,
    val calcium: Double? = null,
    val iron: Double? = null,
    val magnesium: Double? = null,
    val zinc: Double? = null,
    val vitaminA: Double? = null,
    val vitaminC: Double? = null,
    val vitaminD: Double? = null,
    val vitaminB12: Double? = null,
    val vitaminE: Double? = null,
    val vitaminK: Double? = null,
    val folate: Double? = null,
    val omega3: Double? = null
) {
    operator fun get(nutrient: FoodNutrient): Double? = when (nutrient) {
        FoodNutrient.SUGAR -> sugar
        FoodNutrient.ADDED_SUGAR -> addedSugar
        FoodNutrient.FIBER -> fiber
        FoodNutrient.SATURATED_FAT -> saturatedFat
        FoodNutrient.MONOUNSATURATED_FAT -> monounsaturatedFat
        FoodNutrient.POLYUNSATURATED_FAT -> polyunsaturatedFat
        FoodNutrient.CHOLESTEROL -> cholesterol
        FoodNutrient.CAFFEINE -> caffeine
        FoodNutrient.SODIUM -> sodium
        FoodNutrient.POTASSIUM -> potassium
        FoodNutrient.TRANS_FAT -> transFat
        FoodNutrient.CALCIUM -> calcium
        FoodNutrient.IRON -> iron
        FoodNutrient.MAGNESIUM -> magnesium
        FoodNutrient.ZINC -> zinc
        FoodNutrient.VITAMIN_A -> vitaminA
        FoodNutrient.VITAMIN_C -> vitaminC
        FoodNutrient.VITAMIN_D -> vitaminD
        FoodNutrient.VITAMIN_B12 -> vitaminB12
        FoodNutrient.VITAMIN_E -> vitaminE
        FoodNutrient.VITAMIN_K -> vitaminK
        FoodNutrient.FOLATE -> folate
        FoodNutrient.OMEGA3 -> omega3
        else -> supplementalNutrients[nutrient.storageKey]
    }

    /** Null makes the amount unknown again. */
    fun with(nutrient: FoodNutrient, value: Double?): MealMicronutrientSnapshot = when (nutrient) {
        FoodNutrient.SUGAR -> copy(sugar = value)
        FoodNutrient.ADDED_SUGAR -> copy(addedSugar = value)
        FoodNutrient.FIBER -> copy(fiber = value)
        FoodNutrient.SATURATED_FAT -> copy(saturatedFat = value)
        FoodNutrient.MONOUNSATURATED_FAT -> copy(monounsaturatedFat = value)
        FoodNutrient.POLYUNSATURATED_FAT -> copy(polyunsaturatedFat = value)
        FoodNutrient.CHOLESTEROL -> copy(cholesterol = value)
        FoodNutrient.CAFFEINE -> copy(caffeine = value)
        FoodNutrient.SODIUM -> copy(sodium = value)
        FoodNutrient.POTASSIUM -> copy(potassium = value)
        FoodNutrient.TRANS_FAT -> copy(transFat = value)
        FoodNutrient.CALCIUM -> copy(calcium = value)
        FoodNutrient.IRON -> copy(iron = value)
        FoodNutrient.MAGNESIUM -> copy(magnesium = value)
        FoodNutrient.ZINC -> copy(zinc = value)
        FoodNutrient.VITAMIN_A -> copy(vitaminA = value)
        FoodNutrient.VITAMIN_C -> copy(vitaminC = value)
        FoodNutrient.VITAMIN_D -> copy(vitaminD = value)
        FoodNutrient.VITAMIN_B12 -> copy(vitaminB12 = value)
        FoodNutrient.VITAMIN_E -> copy(vitaminE = value)
        FoodNutrient.VITAMIN_K -> copy(vitaminK = value)
        FoodNutrient.FOLATE -> copy(folate = value)
        FoodNutrient.OMEGA3 -> copy(omega3 = value)
        else -> copy(
            supplementalNutrients = if (value == null) supplementalNutrients - nutrient.storageKey
            else supplementalNutrients + (nutrient.storageKey to value)
        )
    }

    /** [with] for an amount typed by hand, which is no estimate any more. */
    fun edited(nutrient: FoodNutrient, value: Double?): MealMicronutrientSnapshot = with(nutrient, value).run {
        copy(supplementalNutrients = supplementalNutrients - SupplementalNutrients.estimatedKey(nutrient))
    }

    /** An amino acid typed by hand; null makes it unknown again. */
    fun edited(aminoAcid: AminoAcid, grams: Double?): MealMicronutrientSnapshot = copy(
        supplementalNutrients = if (grams == null) supplementalNutrients - aminoAcid.storageKey
        else supplementalNutrients + (aminoAcid.storageKey to grams)
    )

    fun isEstimated(nutrient: FoodNutrient): Boolean =
        SupplementalNutrients.estimatedKey(nutrient) in supplementalNutrients

    /** Every known amount times [factor], unrounded. Marks stay as they are. */
    fun scaled(factor: Double): MealMicronutrientSnapshot = map { it * factor }
        .copy(supplementalNutrients = MealMicronutrientStretch.scale(supplementalNutrients, factor))

    /** Rounded the way the edit screen saves another amount. */
    fun rounded(): MealMicronutrientSnapshot = map { (it * 10).roundToLong() / 10.0 }
        .copy(supplementalNutrients = SupplementalNutrients.rounded(supplementalNutrients))

    /** [change] on every nutrient with a field of its own. */
    private fun map(change: (Double) -> Double): MealMicronutrientSnapshot = copy(
        sugar = sugar?.let(change),
        addedSugar = addedSugar?.let(change),
        fiber = fiber?.let(change),
        saturatedFat = saturatedFat?.let(change),
        monounsaturatedFat = monounsaturatedFat?.let(change),
        polyunsaturatedFat = polyunsaturatedFat?.let(change),
        cholesterol = cholesterol?.let(change),
        caffeine = caffeine?.let(change),
        sodium = sodium?.let(change),
        potassium = potassium?.let(change),
        transFat = transFat?.let(change),
        calcium = calcium?.let(change),
        iron = iron?.let(change),
        magnesium = magnesium?.let(change),
        zinc = zinc?.let(change),
        vitaminA = vitaminA?.let(change),
        vitaminC = vitaminC?.let(change),
        vitaminD = vitaminD?.let(change),
        vitaminB12 = vitaminB12?.let(change),
        vitaminE = vitaminE?.let(change),
        vitaminK = vitaminK?.let(change),
        folate = folate?.let(change),
        omega3 = omega3?.let(change)
    )

    fun stretched(oldGrams: Double, newGrams: Double): MealMicronutrientSnapshot {
        val factor = MealMicronutrientStretch.factor(oldGrams, newGrams) ?: return this
        return scaled(factor)
    }

    companion object {
        fun from(entry: FoodEntry): MealMicronutrientSnapshot = MealMicronutrientSnapshot(
            sugar = entry.sugar,
            addedSugar = entry.addedSugar,
            fiber = entry.fiber,
            saturatedFat = entry.saturatedFat,
            monounsaturatedFat = entry.monounsaturatedFat,
            polyunsaturatedFat = entry.polyunsaturatedFat,
            cholesterol = entry.cholesterol,
            caffeine = entry.caffeine,
            supplementalNutrients = entry.supplementalNutrients,
            sodium = entry.sodium,
            potassium = entry.potassium,
            transFat = entry.transFat,
            calcium = entry.calcium,
            iron = entry.iron,
            magnesium = entry.magnesium,
            zinc = entry.zinc,
            vitaminA = entry.vitaminA,
            vitaminC = entry.vitaminC,
            vitaminD = entry.vitaminD,
            vitaminB12 = entry.vitaminB12,
            vitaminE = entry.vitaminE,
            vitaminK = entry.vitaminK,
            folate = entry.folate,
            omega3 = entry.omega3
        )

        fun from(analysis: FoodAnalysis): MealMicronutrientSnapshot = MealMicronutrientSnapshot(
            sugar = analysis.sugar,
            addedSugar = analysis.addedSugar,
            fiber = analysis.fiber,
            saturatedFat = analysis.saturatedFat,
            monounsaturatedFat = analysis.monounsaturatedFat,
            polyunsaturatedFat = analysis.polyunsaturatedFat,
            cholesterol = analysis.cholesterol,
            caffeine = analysis.caffeine,
            supplementalNutrients = analysis.supplementalNutrients,
            sodium = analysis.sodium,
            potassium = analysis.potassium,
            transFat = analysis.transFat,
            calcium = analysis.calcium,
            iron = analysis.iron,
            magnesium = analysis.magnesium,
            zinc = analysis.zinc,
            vitaminA = analysis.vitaminA,
            vitaminC = analysis.vitaminC,
            vitaminD = analysis.vitaminD,
            vitaminB12 = analysis.vitaminB12,
            vitaminE = analysis.vitaminE,
            vitaminK = analysis.vitaminK,
            folate = analysis.folate,
            omega3 = analysis.omega3
        )

        /** Several foods as one: known amounts add up, and what none of them knows stays unknown. */
        fun sum(foods: List<MealMicronutrientSnapshot>): MealMicronutrientSnapshot =
            FoodNutrient.entries.fold(
                MealMicronutrientSnapshot(
                    supplementalNutrients = SupplementalNutrients.sum(foods.map { it.supplementalNutrients })
                )
            ) { sum, nutrient -> sum.with(nutrient, nutrient.total(foods)) }
    }
}

fun FoodEntry.withMicros(snapshot: MealMicronutrientSnapshot): FoodEntry = copy(
    sugar = snapshot.sugar,
    addedSugar = snapshot.addedSugar,
    fiber = snapshot.fiber,
    saturatedFat = snapshot.saturatedFat,
    monounsaturatedFat = snapshot.monounsaturatedFat,
    polyunsaturatedFat = snapshot.polyunsaturatedFat,
    cholesterol = snapshot.cholesterol,
    caffeine = snapshot.caffeine,
    supplementalNutrients = snapshot.supplementalNutrients,
    sodium = snapshot.sodium,
    potassium = snapshot.potassium,
    transFat = snapshot.transFat,
    calcium = snapshot.calcium,
    iron = snapshot.iron,
    magnesium = snapshot.magnesium,
    zinc = snapshot.zinc,
    vitaminA = snapshot.vitaminA,
    vitaminC = snapshot.vitaminC,
    vitaminD = snapshot.vitaminD,
    vitaminB12 = snapshot.vitaminB12,
    vitaminE = snapshot.vitaminE,
    vitaminK = snapshot.vitaminK,
    folate = snapshot.folate,
    omega3 = snapshot.omega3
)

fun FoodAnalysis.withMicros(snapshot: MealMicronutrientSnapshot): FoodAnalysis = copy(
    sugar = snapshot.sugar,
    addedSugar = snapshot.addedSugar,
    fiber = snapshot.fiber,
    saturatedFat = snapshot.saturatedFat,
    monounsaturatedFat = snapshot.monounsaturatedFat,
    polyunsaturatedFat = snapshot.polyunsaturatedFat,
    cholesterol = snapshot.cholesterol,
    caffeine = snapshot.caffeine,
    supplementalNutrients = snapshot.supplementalNutrients,
    sodium = snapshot.sodium,
    potassium = snapshot.potassium,
    transFat = snapshot.transFat,
    calcium = snapshot.calcium,
    iron = snapshot.iron,
    magnesium = snapshot.magnesium,
    zinc = snapshot.zinc,
    vitaminA = snapshot.vitaminA,
    vitaminC = snapshot.vitaminC,
    vitaminD = snapshot.vitaminD,
    vitaminB12 = snapshot.vitaminB12,
    vitaminE = snapshot.vitaminE,
    vitaminK = snapshot.vitaminK,
    folate = snapshot.folate,
    omega3 = snapshot.omega3
)

/** Review/Edit Food ingredient edits reset meal scale to 1.0, so micros must be rewritten. */
fun FoodEntry.applyingIngredientChanges(displayedIngredients: List<MealIngredient>): FoodEntry {
    val totals = displayedIngredients.totals()
    val stretched = MealMicronutrientSnapshot.from(this)
        .stretched(ingredients.totals().grams, totals.grams)
    return withMicros(stretched).copy(
        calories = totals.calories,
        protein = totals.protein,
        carbs = totals.carbs,
        fat = totals.fat,
        servingSizeGrams = totals.grams.takeIf { it > 0 } ?: servingSizeGrams,
        servingUnitOptions = emptyList(),
        selectedServingUnit = null,
        selectedServingQuantity = null,
        ingredients = displayedIngredients
    )
}
