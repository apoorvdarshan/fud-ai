package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.AminoAcidEstimates
import com.apoorvdarshan.calorietracker.models.CanonicalFoodAllergens
import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.models.OptionalNutrient
import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.models.FoodProductMetadata
import com.apoorvdarshan.calorietracker.models.totals
import com.apoorvdarshan.calorietracker.models.SupplementalNutrient
import com.apoorvdarshan.calorietracker.models.SupplementalNutrients
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.services.EmpiricalMaintenance
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round
import kotlin.math.roundToInt

/** Result of AI food-photo / text analysis. */
@Serializable
data class FoodAnalysis(
    val name: String,
    val calories: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val servingSizeGrams: Double,
    val emoji: String? = null,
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
    val omega3: Double? = null,
    val servingUnitOptions: List<ServingUnitOption> = emptyList(),
    val selectedServingUnit: String? = null,
    val selectedServingQuantity: Double? = null,
    /** False for restored/legacy totals whose original food mass is unavailable. */
    val servingSizeIsKnown: Boolean = true,
    val customNote: String? = null,
    val progressiveMeal: Boolean = false,
    val ingredients: List<MealIngredient> = emptyList(),
    val productMetadata: FoodProductMetadata? = null,
    val aiAllergens: List<String> = emptyList(),
    /**
     * For a single food (no ingredients): the USDA FoodData Central description whose values
     * replaced the model's estimate (#762). Shown on the fresh review only, never stored.
     */
    val referenceFood: String? = null
) {
    /** When the model also returned a breakdown, the header macros are the sum of that list. */
    fun withIngredientMacroTotals(): FoodAnalysis {
        if (ingredients.isEmpty()) return this
        val totals = ingredients.totals()
        return copy(
            calories = totals.calories,
            protein = totals.protein,
            carbs = totals.carbs,
            fat = totals.fat
        )
    }
}

/** Per-100g nutrition-label reading. Scaled to a real serving via [scaled]. */
data class NutritionLabelAnalysis(
    val name: String,
    val caloriesPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val servingSizeGrams: Double? = null,
    val sugarPer100g: Double? = null,
    val addedSugarPer100g: Double? = null,
    val fiberPer100g: Double? = null,
    val saturatedFatPer100g: Double? = null,
    val monounsaturatedFatPer100g: Double? = null,
    val polyunsaturatedFatPer100g: Double? = null,
    val cholesterolPer100g: Double? = null,
    val caffeinePer100g: Double? = null,
    val supplementalNutrientsPer100g: Map<String, Double> = emptyMap(),
    val sodiumPer100g: Double? = null,
    val potassiumPer100g: Double? = null,
    val transFatPer100g: Double? = null,
    val calciumPer100g: Double? = null,
    val ironPer100g: Double? = null,
    val magnesiumPer100g: Double? = null,
    val zincPer100g: Double? = null,
    val vitaminAPer100g: Double? = null,
    val vitaminCPer100g: Double? = null,
    val vitaminDPer100g: Double? = null,
    val vitaminB12Per100g: Double? = null,
    val vitaminEPer100g: Double? = null,
    val vitaminKPer100g: Double? = null,
    val folatePer100g: Double? = null,
    val omega3Per100g: Double? = null,
    val servingUnitOptions: List<ServingUnitOption> = emptyList(),
    val aiAllergens: List<String> = emptyList()
) {
    fun scaled(toGrams: Double): FoodAnalysis {
        val scale = toGrams / 100.0
        fun s(v: Double?) = v?.let { round(it * scale * 10) / 10 }
        val selectedOption = servingUnitOptions.firstOrNull()
        return FoodAnalysis(
            name = name,
            calories = (caloriesPer100g * scale).toInt(),
            protein = proteinPer100g * scale,
            carbs = carbsPer100g * scale,
            fat = fatPer100g * scale,
            servingSizeGrams = toGrams,
            sugar = s(sugarPer100g),
            addedSugar = s(addedSugarPer100g),
            fiber = s(fiberPer100g),
            saturatedFat = s(saturatedFatPer100g),
            monounsaturatedFat = s(monounsaturatedFatPer100g),
            polyunsaturatedFat = s(polyunsaturatedFatPer100g),
            cholesterol = s(cholesterolPer100g),
            caffeine = s(caffeinePer100g),
            supplementalNutrients = SupplementalNutrients.rounded(supplementalNutrientsPer100g, scale),
            sodium = s(sodiumPer100g),
            potassium = s(potassiumPer100g),
            transFat = s(transFatPer100g),
            calcium = s(calciumPer100g),
            iron = s(ironPer100g),
            magnesium = s(magnesiumPer100g),
            zinc = s(zincPer100g),
            vitaminA = s(vitaminAPer100g),
            vitaminC = s(vitaminCPer100g),
            vitaminD = s(vitaminDPer100g),
            vitaminB12 = s(vitaminB12Per100g),
            vitaminE = s(vitaminEPer100g),
            vitaminK = s(vitaminKPer100g),
            folate = s(folatePer100g),
            omega3 = s(omega3Per100g),
            servingUnitOptions = servingUnitOptions,
            selectedServingUnit = selectedOption?.unit,
            selectedServingQuantity = selectedOption?.quantityFor(toGrams),
            aiAllergens = aiAllergens
        )
    }
}

data class HealthEnergyGoalSuggestion(
    val calories: Int,
    val reason: String? = null
)

/** AI-computed daily targets returned by FoodAnalysisService.calculateGoals. */
data class GoalCalculation(
    val calories: Int,
    val protein: Int,
    val carbs: Int,
    val fat: Int,
    val reason: String? = null,
    val maintenance: Int? = null,
    val nutrients: OptionalNutrientGoals? = null,
    /** Whether the maintenance came from the user's own food and weight logs. */
    val fromLogs: Boolean = false
) {
    fun appliedTo(profile: UserProfile) = profile.recalculatedFromFormulas().copy(
        customCalories = calories, customProtein = protein, customCarbs = carbs,
        customFat = fat, planMaintenance = maintenance,
        planMaintenanceFromLogs = fromLogs.takeIf { maintenance != null }
    )

    companion object {
        /** Enough logs beat everything else. Until then, Energy Burn, then the profile formula. */
        fun ownMaintenance(profile: UserProfile, measured: Int?, learned: Int? = null): Int =
            listOfNotNull(learned, profile.startingEnergyBurn(measured), profile.tdee.toInt())
                .firstOrNull { it in 800..6000 } ?: profile.tdee.toInt().coerceIn(800, 6000)

        fun local(profile: UserProfile, measured: Int?, learned: Int?): GoalCalculation {
            val maintenance = ownMaintenance(profile, measured, learned)
            val calories = (maintenance + profile.calorieAdjustment).coerceIn(800, 6000)
            // Match the 4/4/9 sum exactly, including when a low target leaves little room.
            val minimumFat = 10 + (calories - 10) % 4
            val protein = profile.proteinGoal.coerceIn(10, minOf(500, (calories - minimumFat * 9) / 4))
            val capacity = minOf(400, (calories - protein * 4) / 9)
            val fat = (minimumFat..capacity step 4).minBy { abs(it - profile.fatGoal) }
            return GoalCalculation(calories, protein, (calories - protein * 4 - fat * 9) / 4, fat,
                maintenance = maintenance, fromLogs = learned == maintenance)
        }
    }
}

internal data class ParsedFoodResponse(
    val analysis: FoodAnalysis,
    val shouldRequestServingUnitFallback: Boolean
)

internal data class ParsedNutritionLabelResponse(
    val analysis: NutritionLabelAnalysis,
    val shouldRequestServingUnitFallback: Boolean
)

internal data class ServingUnitOptionsParseResult(
    val options: List<ServingUnitOption>,
    val shouldRequestFallback: Boolean
)

internal object FoodJsonParser {

    fun extractJson(text: String): String {
        var cleaned = text.trim()

        val openFence = cleaned.indexOf("```json", ignoreCase = true)
            .takeIf { it >= 0 }
            ?: cleaned.indexOf("```").takeIf { it >= 0 }
        if (openFence != null) {
            val after = if (cleaned.regionMatches(openFence, "```json", 0, 7, ignoreCase = true)) openFence + 7 else openFence + 3
            cleaned = cleaned.substring(after)
            val closeFence = cleaned.lastIndexOf("```")
            if (closeFence >= 0) cleaned = cleaned.substring(0, closeFence)
        }
        cleaned = cleaned.trim()

        val firstBrace = cleaned.indexOf('{')
        if (firstBrace < 0) return cleaned
        var depth = 0
        var inString = false
        var escape = false
        var endIndex = -1
        for (i in firstBrace until cleaned.length) {
            val ch = cleaned[i]
            if (escape) { escape = false; continue }
            if (ch == '\\') { escape = true; continue }
            if (ch == '"') { inString = !inString; continue }
            if (inString) continue
            if (ch == '{') depth++
            else if (ch == '}') {
                depth--
                if (depth == 0) { endIndex = i + 1; break }
            }
        }
        return if (endIndex > firstBrace) cleaned.substring(firstBrace, endIndex) else cleaned
    }

    fun parseFood(text: String): FoodAnalysis = parseFoodResponse(text).analysis

    /**
     * @param referenceFoods the USDA catalog while the opt-in setting is on (#762): a food the
     *   model named that matches exactly one USDA food takes its calories and macros from it.
     *   Null leaves the model's numbers untouched.
     */
    fun parseFoodResponse(text: String, referenceFoods: ReferenceFoodCatalog? = null): ParsedFoodResponse {
        val extractedJson = extractJson(text)
        val json = runCatching { JSONObject(extractedJson) }.getOrNull()
            ?: throw AiError.InvalidResponse
        val name = json.optString("name").takeIf { it.isNotEmpty() } ?: throw AiError.InvalidResponse
        // Rejected when missing, as on iOS: filled in as 0, the meal would be logged as 0 kcal.
        val calories = optDouble(json, "calories")?.toInt() ?: throw AiError.InvalidResponse
        val protein = optDouble(json, "protein") ?: throw AiError.InvalidResponse
        val carbs = optDouble(json, "carbs") ?: throw AiError.InvalidResponse
        val fat = optDouble(json, "fat") ?: throw AiError.InvalidResponse
        val responseServingSizeGrams = optDouble(json, "serving_size_grams")
        val servingSizeGrams = responseServingSizeGrams ?: 1.0
        val unitOptionsResult = parseServingUnitOptionsResult(extractedJson, responseServingSizeGrams)
        val unitOptions = unitOptionsResult.options
        val selectedOption = unitOptions.firstOrNull()
        fun optDouble(key: String): Double? =
            optDouble(json, key)
        // The breakdown is validated on the model's own numbers; USDA values replace them after.
        val estimates = parseIngredientEstimates(
            extractedJson,
            mealCalories = calories,
            mealGrams = responseServingSizeGrams
        )
        var ingredients = estimates.map { it.ingredient }
        var singleFood: ReferencePortion? = null
        var referenceNutrients = emptyMap<String, Double>()
        if (referenceFoods != null) {
            val portions = mutableListOf<ReferencePortion>()
            if (estimates.isNotEmpty()) {
                ingredients = estimates.map { estimate ->
                    // Only a weight the model gave itself: a weight estimated from the
                    // calories would make the energy check circular.
                    val food = referenceFoods.food(estimate.usda, estimate.listedGrams, estimate.calories)
                    val grams = estimate.listedGrams
                    if (food == null || grams == null) return@map estimate.ingredient
                    val portion = ReferencePortion(food, grams)
                    portions.add(portion)
                    estimate.ingredient.copy(
                        calories = portion.calories,
                        protein = portion.protein,
                        carbs = portion.carbs,
                        fat = portion.fat,
                        referenceFood = food.description
                    )
                }
            } else if (!listsIngredients(extractedJson)) {
                // A single food. A meal whose breakdown was dropped as unreliable is not one,
                // so its meal-level name is ignored like any other meal's.
                singleFood = referenceFoods.food(
                    json.opt("usda") as? String,
                    responseServingSizeGrams,
                    optDouble("calories") ?: calories.toDouble()
                )?.let { ReferencePortion(it, servingSizeGrams) }
                singleFood?.let(portions::add)
            }
            // Other nutrients change only when everything was matched.
            if (portions.size == maxOf(1, estimates.size)) {
                referenceNutrients = referenceFoods.nutrients(portions)
            }
        }
        fun nutrient(key: String): Double? = referenceNutrients[key] ?: optDouble(key)
        val analysis = FoodAnalysis(
            name = name,
            calories = singleFood?.calories ?: calories,
            protein = singleFood?.protein ?: protein,
            carbs = singleFood?.carbs ?: carbs,
            fat = singleFood?.fat ?: fat,
            servingSizeGrams = servingSizeGrams,
            emoji = json.optString("emoji").takeIf { it.isNotEmpty() },
            sugar = nutrient("sugar"),
            addedSugar = optDouble("added_sugar"),
            fiber = nutrient("fiber"),
            saturatedFat = nutrient("saturated_fat"),
            monounsaturatedFat = nutrient("monounsaturated_fat"),
            polyunsaturatedFat = nutrient("polyunsaturated_fat"),
            cholesterol = nutrient("cholesterol"),
            caffeine = nutrient("caffeine"),
            supplementalNutrients = SupplementalNutrient.values().mapNotNull { nutrient ->
                optDouble(nutrient.apiKey)?.let { nutrient.storageKey to it }
            }.toMap() + traces { nutrient(it) } +
                AminoAcidEstimates.parse(extractedJson, limitGrams = responseServingSizeGrams) +
                LabelNutrients.parse(extractedJson, "other_nutrients"),
            sodium = optDouble("sodium"),
            potassium = nutrient("potassium"),
            transFat = nutrient("trans_fat"),
            calcium = nutrient("calcium"),
            iron = nutrient("iron"),
            magnesium = nutrient("magnesium"),
            zinc = nutrient("zinc"),
            vitaminA = nutrient("vitamin_a"),
            vitaminC = nutrient("vitamin_c"),
            vitaminD = nutrient("vitamin_d"),
            vitaminB12 = nutrient("vitamin_b12"),
            vitaminE = nutrient("vitamin_e"),
            vitaminK = nutrient("vitamin_k"),
            folate = nutrient("folate"),
            omega3 = nutrient("omega_3"),
            ingredients = ingredients,
            servingUnitOptions = unitOptions,
            selectedServingUnit = if (responseServingSizeGrams == null) "serving" else selectedOption?.unit,
            selectedServingQuantity = if (responseServingSizeGrams == null) 1.0 else selectedOption?.quantityFor(servingSizeGrams),
            servingSizeIsKnown = responseServingSizeGrams != null,
            aiAllergens = allergenIds(json.optJSONArray("allergens")),
            referenceFood = singleFood?.food?.description
        ).withIngredientMacroTotals().withReferenceSupplementalNutrients(referenceNutrients)
        return ParsedFoodResponse(
            analysis = analysis,
            shouldRequestServingUnitFallback = unitOptionsResult.shouldRequestFallback
        )
    }

    /** The prompts ask for at most this many entries; a longer list is dropped, never truncated. */
    private const val MAX_INGREDIENT_COUNT = 20
    /** Pure fat; a repaired weight that implies more energy per gram is not a real food. */
    private const val MAX_INGREDIENT_CALORIES_PER_GRAM = 9.0
    /** A list covering less than this share of the meal calories is missing dishes. */
    private const val MIN_INGREDIENT_CALORIE_COVERAGE = 0.5
    /** A list adding up to more than this share also counts something twice, such as a total row. */
    private const val MAX_INGREDIENT_CALORIE_COVERAGE = 1.5
    /** No single ingredient comes near this; a larger number is malformed and would saturate Int. */
    private const val MAX_INGREDIENT_VALUE = 100_000.0

    private class IngredientDraft(
        val name: String,
        val grams: Double?,
        val calories: Double,
        val protein: Double,
        val carbs: Double,
        val fat: Double,
        val allergenIds: List<String>,
        val usda: String?
    )

    /**
     * A validated ingredient with what a USDA match needs (#762): the name the model gave for
     * it, the weight the model listed (null when the app had to estimate it) and the model's
     * own calories before rounding.
     */
    private class IngredientEstimate(
        val ingredient: MealIngredient,
        val usda: String?,
        val listedGrams: Double?,
        val calories: Double
    )

    /** True when the response lists ingredients at all, valid or not. */
    private fun listsIngredients(text: String): Boolean =
        runCatching { (Json.parseToJsonElement(text) as? JsonObject)?.get("ingredients") as? JsonArray }
            .getOrNull()?.isNotEmpty() == true

    /**
     * The breakdown replaces the meal macros, so it must be complete or absent (#343): any
     * entry that cannot be kept or repaired drops the whole list and the model's meal totals
     * stay. Missing ingredient weights (common for screenshots of meal lists that only show
     * calories) are estimated from the meal weight left after the listed weights instead of
     * dropping the dish. Mirrors iOS GeminiService.parseIngredientBreakdown.
     */
    fun parseIngredients(
        text: String,
        mealCalories: Int,
        mealGrams: Double?
    ): List<MealIngredient> = parseIngredientEstimates(text, mealCalories, mealGrams).map { it.ingredient }

    private fun parseIngredientEstimates(
        text: String,
        mealCalories: Int,
        mealGrams: Double?
    ): List<IngredientEstimate> {
        val json = runCatching { Json.parseToJsonElement(extractJson(text)) as? JsonObject }
            .getOrNull() ?: return emptyList()
        val array = json["ingredients"] as? JsonArray ?: return emptyList()
        if (array.isEmpty() || array.size > MAX_INGREDIENT_COUNT) return emptyList()
        val drafts = mutableListOf<IngredientDraft>()
        for (element in array) {
            val item = element as? JsonObject ?: return emptyList()
            val name = (item["name"] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content?.trim().orEmpty()
            val calories = jsonNumber(item["calories"]) ?: return emptyList()
            val protein = jsonNumber(item["protein"]) ?: return emptyList()
            val carbs = jsonNumber(item["carbs"]) ?: return emptyList()
            val fat = jsonNumber(item["fat"]) ?: return emptyList()
            if (name.isEmpty() || listOf(calories, protein, carbs, fat).any { it < 0 || it > MAX_INGREDIENT_VALUE }) {
                return emptyList()
            }
            val listedGrams = jsonNumber(item["grams"])
            // 0 is the prompt's placeholder for an unknown weight; a negative weight is malformed.
            if (listedGrams != null && (listedGrams < 0 || listedGrams > MAX_INGREDIENT_VALUE)) return emptyList()
            val grams = listedGrams?.takeIf { it > 0 }
            // Without a weight or calories there is nothing to estimate the weight from.
            if (grams == null && calories <= 0) return emptyList()
            val usda = (item["usda"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            drafts.add(IngredientDraft(name, grams, calories, protein, carbs, fat, allergenIds(item["allergens"] as? JsonArray), usda))
        }

        var gramsPerMissingCalorie = 0.0
        val missingCalories = drafts.filter { it.grams == null }.sumOf { it.calories }
        if (missingCalories > 0) {
            if (mealGrams == null || mealGrams <= 0) return emptyList()
            val remainingGrams = mealGrams - drafts.sumOf { it.grams ?: 0.0 }
            // The repaired weights must fit in the meal: when the listed weights leave no room
            // for the missing dishes, the numbers disagree and no repair is reliable.
            if (remainingGrams <= 0 || missingCalories / remainingGrams > MAX_INGREDIENT_CALORIES_PER_GRAM) {
                return emptyList()
            }
            gramsPerMissingCalorie = remainingGrams / missingCalories
        }

        val ingredients = drafts.map { draft ->
            IngredientEstimate(
                ingredient = MealIngredient(
                    name = draft.name,
                    grams = draft.grams ?: (round(draft.calories * gramsPerMissingCalorie * 10) / 10),
                    calories = draft.calories.roundToInt(),
                    protein = draft.protein,
                    carbs = draft.carbs,
                    fat = draft.fat,
                    aiAllergens = draft.allergenIds
                ),
                usda = draft.usda,
                listedGrams = draft.grams,
                calories = draft.calories
            )
        }
        if (mealCalories > 0) {
            val coverage = ingredients.sumOf { it.ingredient.calories }.toDouble() / mealCalories
            if (coverage < MIN_INGREDIENT_CALORIE_COVERAGE || coverage > MAX_INGREDIENT_CALORIE_COVERAGE) {
                return emptyList()
            }
        }
        return ingredients
    }

    fun parseLabel(text: String): NutritionLabelAnalysis = parseLabelResponse(text).analysis

    fun parseLabelResponse(text: String): ParsedNutritionLabelResponse {
        val extractedJson = extractJson(text)
        val json = runCatching { JSONObject(extractedJson) }.getOrNull()
            ?: throw AiError.InvalidResponse
        val name = json.optString("name").takeIf { it.isNotEmpty() } ?: throw AiError.InvalidResponse
        fun optDouble(key: String): Double? =
            optDouble(json, key)
        val servingSizeGrams = optDouble("serving_size_grams")
        val unitOptionsResult = parseServingUnitOptionsResult(extractedJson, servingSizeGrams)
        val analysis = NutritionLabelAnalysis(
            name = name,
            caloriesPer100g = optDouble("calories_per_100g") ?: throw AiError.InvalidResponse,
            proteinPer100g = optDouble("protein_per_100g") ?: throw AiError.InvalidResponse,
            carbsPer100g = optDouble("carbs_per_100g") ?: throw AiError.InvalidResponse,
            fatPer100g = optDouble("fat_per_100g") ?: throw AiError.InvalidResponse,
            servingSizeGrams = servingSizeGrams,
            sugarPer100g = optDouble("sugar_per_100g"),
            addedSugarPer100g = optDouble("added_sugar_per_100g"),
            fiberPer100g = optDouble("fiber_per_100g"),
            saturatedFatPer100g = optDouble("saturated_fat_per_100g"),
            monounsaturatedFatPer100g = optDouble("monounsaturated_fat_per_100g"),
            polyunsaturatedFatPer100g = optDouble("polyunsaturated_fat_per_100g"),
            cholesterolPer100g = optDouble("cholesterol_per_100g"),
            caffeinePer100g = optDouble("caffeine_per_100g"),
            supplementalNutrientsPer100g = SupplementalNutrient.values().mapNotNull { nutrient ->
                optDouble("${nutrient.apiKey}_per_100g")?.let { nutrient.storageKey to it }
            }.toMap() + traces { optDouble("${it}_per_100g") } +
                AminoAcidEstimates.parse(extractedJson, keySuffix = "_per_100g", limitGrams = 100.0) +
                LabelNutrients.parse(extractedJson, "other_nutrients_per_100g"),
            sodiumPer100g = optDouble("sodium_per_100g"),
            potassiumPer100g = optDouble("potassium_per_100g"),
            transFatPer100g = optDouble("trans_fat_per_100g"),
            calciumPer100g = optDouble("calcium_per_100g"),
            ironPer100g = optDouble("iron_per_100g"),
            magnesiumPer100g = optDouble("magnesium_per_100g"),
            zincPer100g = optDouble("zinc_per_100g"),
            vitaminAPer100g = optDouble("vitamin_a_per_100g"),
            vitaminCPer100g = optDouble("vitamin_c_per_100g"),
            vitaminDPer100g = optDouble("vitamin_d_per_100g"),
            vitaminB12Per100g = optDouble("vitamin_b12_per_100g"),
            vitaminEPer100g = optDouble("vitamin_e_per_100g"),
            vitaminKPer100g = optDouble("vitamin_k_per_100g"),
            folatePer100g = optDouble("folate_per_100g"),
            omega3Per100g = optDouble("omega_3_per_100g"),
            servingUnitOptions = unitOptionsResult.options,
            aiAllergens = allergenIds(json.optJSONArray("allergens"))
        )
        return ParsedNutritionLabelResponse(
            analysis = analysis,
            shouldRequestServingUnitFallback = unitOptionsResult.shouldRequestFallback
        )
    }

    /** The [FoodNutrient.traces] with an amount of 0 or more, read by their JSON key. */
    private fun traces(amount: (String) -> Double?): Map<String, Double> =
        FoodNutrient.traces.mapNotNull { nutrient ->
            amount(nutrient.jsonKey)?.takeIf { it >= 0 }?.let { nutrient.storageKey to it }
        }.toMap()

    fun parseServingUnitOptions(text: String, servingSizeGrams: Double?): List<ServingUnitOption> {
        return parseServingUnitOptionsResult(text, servingSizeGrams).options
    }

    private fun allergenIds(array: org.json.JSONArray?): List<String> =
        CanonicalFoodAllergens.clean(array?.let { (0 until it.length()).mapNotNull { i -> it.opt(i) as? String } }.orEmpty())

    private fun allergenIds(array: JsonArray?): List<String> =
        CanonicalFoodAllergens.clean(array.orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content })

    fun parseServingUnitOptionsResult(
        text: String,
        servingSizeGrams: Double?
    ): ServingUnitOptionsParseResult {
        val json = runCatching {
            Json.parseToJsonElement(extractJson(text)) as? JsonObject
        }.getOrNull()
            ?: throw AiError.InvalidResponse

        val rawOptions = when {
            "unit_options" in json -> json["unit_options"]
            "serving_unit_options" in json -> json["serving_unit_options"]
            else -> null
        } ?: return ServingUnitOptionsParseResult(
            options = emptyList(),
            shouldRequestFallback = true
        )
        val optionsArray = rawOptions as? JsonArray
            ?: return ServingUnitOptionsParseResult(
                options = emptyList(),
                shouldRequestFallback = true
            )

        val seen = mutableSetOf<String>()
        val options = mutableListOf<ServingUnitOption>()
        for (element in optionsArray) {
            val option = parseServingUnitOption(element, servingSizeGrams)
                ?: return ServingUnitOptionsParseResult(
                    options = emptyList(),
                    shouldRequestFallback = true
                )
            if (seen.add(option.id)) options.add(option)
        }
        return ServingUnitOptionsParseResult(
            options = options.take(4),
            shouldRequestFallback = false
        )
    }

    fun parseHealthEnergyGoalSuggestion(text: String): HealthEnergyGoalSuggestion {
        val json = runCatching { JSONObject(extractJson(text)) }.getOrNull()
            ?: throw AiError.InvalidResponse
        val calories = when (val value = json.opt("calories")) {
            is Number -> value.toDouble().roundToInt()
            is String -> value.toDoubleOrNull()?.roundToInt()
            else -> null
        } ?: throw AiError.InvalidResponse
        return HealthEnergyGoalSuggestion(
            calories = calories.coerceIn(800, 6000),
            reason = json.optString("reason").takeIf { it.isNotBlank() }
        )
    }

    fun parseAllergensFromLabReport(text: String): List<String> {
        val json = runCatching { JSONObject(extractJson(text)) }.getOrNull()
            ?: throw AiError.InvalidResponse
        val arr = json.optJSONArray("allergens") ?: throw AiError.InvalidResponse
        val seen = linkedSetOf<String>()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val raw = when (val value = arr.opt(i)) {
                    is String -> value.trim()
                    is Number -> value.toString().trim()
                    else -> continue
                }
                if (raw.isEmpty() || !seen.add(raw.lowercase())) continue
                add(raw)
            }
        }
    }

    /**
     * @param learned maintenance from the user's own logs, when there is enough of them. The AI may
     *   place it within the margin, but not override it.
     * @param measuredTdee Energy Burn. Without enough logs the AI stays within 12% of it, or of the
     *   profile formula when it can't be used (shared/nutrition-goals).
     */
    fun parseGoalCalculation(
        text: String,
        profile: UserProfile? = null,
        combined: Boolean = false,
        learned: EmpiricalMaintenance? = null,
        measuredTdee: Int? = null
    ): GoalCalculation {
        val json = runCatching { Json.parseToJsonElement(extractJson(text)) as? JsonObject }
            .getOrNull() ?: throw AiError.InvalidResponse
        fun numberOf(key: String): Double? = (json[key] as? JsonPrimitive)
            ?.takeUnless { combined && it.isString }
            ?.content
            ?.toDoubleOrNull()
            ?.takeIf { it.isFinite() }
        val rawCalories = numberOf("calories") ?: throw AiError.InvalidResponse
        val rawProtein = numberOf("protein") ?: throw AiError.InvalidResponse
        val rawCarbs = numberOf("carbs") ?: throw AiError.InvalidResponse
        val rawFat = numberOf("fat") ?: throw AiError.InvalidResponse
        var maintenance: Int? = null
        var pulledIn = false
        var nutrients: OptionalNutrientGoals? = null
        var calories = rawCalories.roundToInt()
        if (combined) {
            val value = numberOf("maintenance") ?: throw AiError.InvalidResponse
            if (profile == null || value !in 800.0..6000.0 || value / profile.tdee !in 0.5..2.0) {
                throw AiError.InvalidResponse
            }
            val stated = value.roundToInt()
            val statedCalories = (stated + profile.calorieAdjustment).coerceIn(800, 6000)
            if (abs(statedCalories - rawCalories) > 10) throw AiError.InvalidResponse
            val anchor = learned?.calories ?: GoalCalculation.ownMaintenance(profile, measuredTdee)
            val margin = learned?.margin ?: (anchor * EmpiricalMaintenance.FORMULA_SPREAD).roundToInt()
            maintenance = stated.coerceIn(anchor - margin, anchor + margin)
            pulledIn = maintenance != stated
            calories = (maintenance + profile.calorieAdjustment).coerceIn(800, 6000)
            val targets = json["nutrients"] as? JsonObject ?: throw AiError.InvalidResponse
            nutrients = OptionalNutrient.values().filter { it.isInGoalCalculation }.fold(OptionalNutrientGoals.Default) { goals, nutrient ->
                val key = if (nutrient == OptionalNutrient.OMEGA3) "omega_3" else nutrient.name.lowercase()
                val number = (targets[key] as? JsonPrimitive)?.takeUnless { it.isString }
                    ?.content?.toDoubleOrNull() ?: throw AiError.InvalidResponse
                val lower = when (nutrient) {
                    OptionalNutrient.SUGAR, OptionalNutrient.ADDED_SUGAR, OptionalNutrient.CAFFEINE,
                    OptionalNutrient.SATURATED_FAT, OptionalNutrient.CHOLESTEROL -> 0.0
                    else -> nutrient.defaultGoal * 0.25
                }
                if (number != round(number) || number !in lower..(nutrient.defaultGoal * 2.0)) throw AiError.InvalidResponse
                goals.withValue(nutrient, number.toInt())
            }
        }
        if (rawCalories !in 800.0..6_000.0 || rawProtein !in 10.0..500.0 ||
            rawCarbs !in 0.0..1_500.0 || rawFat !in 10.0..400.0
        ) throw AiError.InvalidResponse
        val reportedMacroCalories = rawProtein * 4 + rawCarbs * 4 + rawFat * 9
        val allowedMismatch = maxOf(100.0, rawCalories * 0.15)
        if (kotlin.math.abs(reportedMacroCalories - rawCalories) > allowedMismatch) {
            throw AiError.InvalidResponse
        }

        var protein = minOf(rawProtein.roundToInt(), calories / 4)
        // Derive the stored carb value from the validated calories, protein and fat so the saved
        // plan satisfies 4P + 4C + 9F exactly after integer rounding.
        val requestedFat = rawFat.roundToInt()

        val requiredFatResidue = Math.floorMod(calories, 4)
        var fatCapacity = (calories - protein * 4) / 9
        while (fatCapacity < requiredFatResidue && protein > 0) {
            protein -= 1
            fatCapacity = (calories - protein * 4) / 9
        }
        fatCapacity = minOf(fatCapacity, 400)
        val targetFat = requestedFat.coerceAtMost(fatCapacity)
        val lowerFat = targetFat - Math.floorMod(targetFat - requiredFatResidue, 4)
        val upperFat = lowerFat + 4
        val fat = listOf(lowerFat, upperFat)
            .filter { it in 0..fatCapacity }
            .minByOrNull { kotlin.math.abs(it - targetFat) }
            ?: requiredFatResidue.coerceAtMost(fatCapacity)
        val carbs = (calories - protein * 4 - fat * 9) / 4
        if (protein < 10 || fat < 10 || carbs < 0) throw AiError.InvalidResponse
        if (profile != null) {
            val proteinReference = maxOf(10, profile.proteinGoal)
            val fatReference = maxOf(10, profile.fatGoal)
            val proteinRange = (proteinReference * 0.70).roundToInt()..(proteinReference * 1.30).roundToInt()
            val fatRange = (fatReference * 0.50).roundToInt()..(fatReference * 1.50).roundToInt()
            if (protein !in proteinRange || fat !in fatRange) throw AiError.InvalidResponse
            val calorieReference = profile.dailyCalories.coerceIn(800, 6_000)
            val calorieRange = maxOf(800, (calorieReference * 0.50).roundToInt())..
                minOf(6_000, (calorieReference * 2.00).roundToInt())
            if (calories !in calorieRange) throw AiError.InvalidResponse
        }
        return GoalCalculation(
            calories = calories,
            protein = protein,
            carbs = carbs.coerceIn(0, 1500),
            maintenance = maintenance, nutrients = nutrients, fromLogs = learned != null,
            fat = fat,
            // It may name the AI's own number, which is no longer the goal.
            reason = (json["reason"] as? JsonPrimitive)
                ?.takeIf { it.isString && !pulledIn }
                ?.content
                ?.takeIf { it.isNotBlank() }
        )
    }

    private fun parseServingUnitOption(
        element: JsonElement,
        servingSizeGrams: Double?
    ): ServingUnitOption? {
        val raw = element as? JsonObject ?: return null
        val unitValue = raw["unit"] as? JsonPrimitive ?: return null
        val unit = unitValue.takeIf { it.isString }
            ?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        val quantity = positiveJsonNumber(raw["quantity"]) ?: return null
        val gramsPerUnit = positiveJsonNumber(
            raw["grams_per_unit"] ?: raw["gramsPerUnit"]
        ) ?: return null
        val option = ServingUnitOption(
            unit = unit,
            gramsPerUnit = gramsPerUnit,
            quantity = quantity
        )
        if (!option.isValid || option.isGramUnit) return null
        if (!approximatelyRepresentsServing(quantity, gramsPerUnit, servingSizeGrams)) return null
        return option
    }

    private fun jsonNumber(value: JsonElement?): Double? {
        val primitive = value as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.content.toDoubleOrNull()?.takeUnless { it.isNaN() || it.isInfinite() }
    }

    private fun positiveJsonNumber(value: JsonElement?): Double? {
        val primitive = value as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        return primitive.content.toDoubleOrNull()
            ?.takeIf { it > 0 && !it.isNaN() && !it.isInfinite() }
    }

    private fun approximatelyRepresentsServing(
        quantity: Double,
        gramsPerUnit: Double,
        servingSizeGrams: Double?
    ): Boolean {
        val servingGrams = servingSizeGrams?.takeIf { it > 0 } ?: return true
        val representedGrams = quantity * gramsPerUnit
        val toleranceGrams = max(5.0, servingGrams * 0.15)
        return abs(representedGrams - servingGrams) <= toleranceGrams
    }

    private fun optDouble(json: JSONObject, key: String): Double? {
        if (!json.has(key) || json.isNull(key)) return null
        return when (val value = json.opt(key)) {
            is Number -> value.toDouble()
            is String -> value.toDoubleOrNull()
            else -> null
        }?.takeUnless { it.isNaN() || it.isInfinite() }
    }
}
