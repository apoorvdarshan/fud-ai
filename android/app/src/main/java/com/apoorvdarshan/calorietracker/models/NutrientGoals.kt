package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.R

import kotlinx.serialization.Serializable

enum class HomeTopNutrient(
    val storageKey: String,
    val displayName: String,
    val unit: String,
    val displayNameRes: Int,
    val unitRes: Int
) {
    PROTEIN("protein", "Protein", "g", R.string.nutrition_label_protein, R.string.unit_g),
    CARBS("carbs", "Carbs", "g", R.string.nutrition_label_carbs, R.string.unit_g),
    FAT("fat", "Fat", "g", R.string.nutrition_label_fat, R.string.unit_g),
    FIBER("fiber", "Fiber", "g", R.string.nutrition_label_fiber, R.string.unit_g),
    SUGAR("sugar", "Sugar", "g", R.string.nutrition_label_sugar, R.string.unit_g),
    ADDED_SUGAR("addedSugar", "Added Sugar", "g", R.string.nutrition_label_added_sugar, R.string.unit_g),
    SATURATED_FAT("saturatedFat", "Sat Fat", "g", R.string.nutrient_short_sat_fat, R.string.unit_g),
    CHOLESTEROL("cholesterol", "Cholesterol", "mg", R.string.nutrition_label_cholesterol, R.string.unit_mg),
    CAFFEINE("caffeine", "Caffeine", "mg", R.string.nutrition_label_caffeine, R.string.unit_mg),
    SODIUM("sodium", "Sodium", "mg", R.string.nutrition_label_sodium, R.string.unit_mg),
    POTASSIUM("potassium", "Potassium", "mg", R.string.nutrition_label_potassium, R.string.unit_mg),
    TRANS_FAT("transFat", "Trans Fat", "g", R.string.nutrition_label_trans_fat, R.string.unit_g),
    CALCIUM("calcium", "Calcium", "mg", R.string.nutrition_label_calcium, R.string.unit_mg),
    IRON("iron", "Iron", "mg", R.string.nutrition_label_iron, R.string.unit_mg),
    MAGNESIUM("magnesium", "Magnesium", "mg", R.string.nutrition_label_magnesium, R.string.unit_mg),
    ZINC("zinc", "Zinc", "mg", R.string.nutrition_label_zinc, R.string.unit_mg),
    VITAMIN_A("vitaminA", "Vit A", "mcg", R.string.nutrient_short_vit_a, R.string.unit_mcg),
    VITAMIN_C("vitaminC", "Vit C", "mg", R.string.nutrient_short_vit_c, R.string.unit_mg),
    VITAMIN_D("vitaminD", "Vit D", "mcg", R.string.nutrient_short_vit_d, R.string.unit_mcg),
    VITAMIN_B12("vitaminB12", "B12", "mcg", R.string.nutrient_short_b12, R.string.unit_mcg),
    VITAMIN_E("vitaminE", "Vit E", "mg", R.string.nutrient_short_vit_e, R.string.unit_mg),
    VITAMIN_K("vitaminK", "Vit K", "mcg", R.string.nutrient_short_vit_k, R.string.unit_mcg),
    FOLATE("folate", "Folate", "mcg", R.string.nutrition_label_folate, R.string.unit_mcg),
    OMEGA3("omega3", "Omega", "g", R.string.nutrient_short_omega, R.string.unit_g),
    CREATINE("creatine", "Creatine", "g", R.string.nutrition_label_creatine, R.string.unit_g),
    BETA_ALANINE("betaAlanine", "Beta-Alanine", "g", R.string.nutrition_label_beta_alanine, R.string.unit_g),
    L_CITRULLINE("lCitrulline", "L-Citrulline", "g", R.string.nutrition_label_l_citrulline, R.string.unit_g),
    L_CARNITINE("lCarnitine", "L-Carnitine", "g", R.string.nutrition_label_l_carnitine, R.string.unit_g),
    L_ARGININE("lArginine", "L-Arginine", "g", R.string.nutrition_label_l_arginine, R.string.unit_g),
    TAURINE("taurine", "Taurine", "g", R.string.nutrition_label_taurine, R.string.unit_g),
    BETAINE("betaine", "Betaine", "g", R.string.nutrition_label_betaine, R.string.unit_g),
    HMB("hmb", "HMB", "g", R.string.nutrition_label_hmb, R.string.unit_g),
    THIAMIN("thiamin", "B1", "mg", R.string.nutrient_short_b1, R.string.unit_mg),
    RIBOFLAVIN("riboflavin", "B2", "mg", R.string.nutrient_short_b2, R.string.unit_mg),
    NIACIN("niacin", "B3", "mg", R.string.nutrient_short_b3, R.string.unit_mg),
    PANTOTHENIC_ACID("pantothenicAcid", "B5", "mg", R.string.nutrient_short_b5, R.string.unit_mg),
    VITAMIN_B6("vitaminB6", "B6", "mg", R.string.nutrient_short_b6, R.string.unit_mg),
    BIOTIN("biotin", "Biotin", "mcg", R.string.nutrition_label_biotin, R.string.unit_mcg),
    CHOLINE("choline", "Choline", "mg", R.string.nutrition_label_choline, R.string.unit_mg),
    PHOSPHORUS("phosphorus", "Phosphorus", "mg", R.string.nutrition_label_phosphorus, R.string.unit_mg),
    SELENIUM("selenium", "Selenium", "mcg", R.string.nutrition_label_selenium, R.string.unit_mcg),
    COPPER("copper", "Copper", "mg", R.string.nutrition_label_copper, R.string.unit_mg),
    MANGANESE("manganese", "Manganese", "mg", R.string.nutrition_label_manganese, R.string.unit_mg),
    IODINE("iodine", "Iodine", "mcg", R.string.nutrition_label_iodine, R.string.unit_mcg);

    /** The same nutrient on a food; null for the three macros. */
    val food: FoodNutrient? get() = FoodNutrient.entries.firstOrNull { it.name == name }

    fun current(entries: List<FoodEntry>): Double = when (this) {
        PROTEIN -> entries.sumOf { it.protein }
        CARBS -> entries.sumOf { it.carbs }
        FAT -> entries.sumOf { it.fat }
        FIBER -> entries.sumOf { it.fiber ?: 0.0 }
        SUGAR -> entries.sumOf { it.sugar ?: 0.0 }
        ADDED_SUGAR -> entries.sumOf { it.addedSugar ?: 0.0 }
        SATURATED_FAT -> entries.sumOf { it.saturatedFat ?: 0.0 }
        CHOLESTEROL -> entries.sumOf { it.cholesterol ?: 0.0 }
        CAFFEINE -> entries.sumOf { it.caffeine ?: 0.0 }
        SODIUM -> entries.sumOf { it.sodium ?: 0.0 }
        POTASSIUM -> entries.sumOf { it.potassium ?: 0.0 }
        TRANS_FAT -> entries.sumOf { it.transFat ?: 0.0 }
        CALCIUM -> entries.sumOf { it.calcium ?: 0.0 }
        IRON -> entries.sumOf { it.iron ?: 0.0 }
        MAGNESIUM -> entries.sumOf { it.magnesium ?: 0.0 }
        ZINC -> entries.sumOf { it.zinc ?: 0.0 }
        VITAMIN_A -> entries.sumOf { it.vitaminA ?: 0.0 }
        VITAMIN_C -> entries.sumOf { it.vitaminC ?: 0.0 }
        VITAMIN_D -> entries.sumOf { it.vitaminD ?: 0.0 }
        VITAMIN_B12 -> entries.sumOf { it.vitaminB12 ?: 0.0 }
        VITAMIN_E -> entries.sumOf { it.vitaminE ?: 0.0 }
        VITAMIN_K -> entries.sumOf { it.vitaminK ?: 0.0 }
        FOLATE -> entries.sumOf { it.folate ?: 0.0 }
        OMEGA3 -> entries.sumOf { it.omega3 ?: 0.0 }
        else -> entries.sumOf { it.supplementalNutrients[storageKey] ?: 0.0 }
    }

    fun goal(profile: UserProfile?, optionalGoals: OptionalNutrientGoals): Double = when (this) {
        PROTEIN -> (profile?.effectiveProtein ?: 150).toDouble()
        CARBS -> (profile?.effectiveCarbs ?: 220).toDouble()
        FAT -> (profile?.effectiveFat ?: 70).toDouble()
        else -> optionalGoals.goalFor(OptionalNutrient.valueOf(name))
    }

    companion object {
        /** All of them the way lists show them: the macros (null), then each group. */
        val sections: List<Pair<NutrientGroup?, List<HomeTopNutrient>>> =
            entries.groupBy { it.food?.group }.toList()
                .sortedBy { (group, _) -> group?.ordinal ?: -1 }
                .map { (group, nutrients) -> group to nutrients.sortedBy { it.food?.ordinal ?: -1 } }

        val DefaultSelection = listOf(PROTEIN, CARBS, FAT, FIBER)
        val DefaultStorageValue = DefaultSelection.joinToString(",") { it.storageKey }

        /** How many the Nutrients widget can list. */
        const val WIDGET_LIMIT = 8
        val DefaultWidgetSelection = listOf(PROTEIN, CARBS, FAT, FIBER, SUGAR, SATURATED_FAT, SODIUM, CHOLESTEROL)

        private val byStorageKey = entries.associateBy { it.storageKey }
        private val byName = entries.associateBy { it.name }

        fun fromStorageKey(key: String): HomeTopNutrient? = byStorageKey[key]

        /** The same nutrient as [food]; null for mono- and polyunsaturated fat. */
        fun of(food: FoodNutrient): HomeTopNutrient? = byName[food.name]

        private fun parse(raw: String?): List<HomeTopNutrient> = raw
            ?.split(",")
            ?.mapNotNull { part -> part.trim().let { byStorageKey[it] ?: byName[it] } }
            .orEmpty()

        fun fromStorage(raw: String?): List<HomeTopNutrient> = normalized(parse(raw))

        /** The picks for the Nutrients widget, in the order they were chosen. */
        fun widgetFromStorage(raw: String?): List<HomeTopNutrient> = normalizedForWidget(parse(raw))

        fun widgetToStorage(selection: List<HomeTopNutrient>): String =
            normalizedForWidget(selection).joinToString(",") { it.storageKey }

        private fun normalizedForWidget(selection: List<HomeTopNutrient>): List<HomeTopNutrient> =
            selection.distinct().take(WIDGET_LIMIT).ifEmpty { DefaultWidgetSelection }

        fun toStorage(selection: List<HomeTopNutrient>): String =
            normalized(selection).joinToString(",") { it.storageKey }

        fun normalized(selection: List<HomeTopNutrient>): List<HomeTopNutrient> =
            selection.distinct().take(4).ifEmpty { DefaultSelection }

        /** Nutrient pillars on Home (water is a separate fixed card when tracking is on). */
        fun displayedOnHome(selection: List<HomeTopNutrient>): List<HomeTopNutrient> =
            normalized(selection)
    }
}

enum class OptionalNutrient(
    val displayName: String,
    val unit: String,
    val defaultGoal: Int,
    val displayNameRes: Int,
    val unitRes: Int,
    /** Goals are saved as whole numbers; one that needs tenths is saved times 10. */
    val goalScale: Int = 1
) {
    SUGAR("Sugar", "g", 50, R.string.nutrition_label_sugar, R.string.unit_g),
    ADDED_SUGAR("Added Sugar", "g", 25, R.string.nutrition_label_added_sugar, R.string.unit_g),
    FIBER("Fiber", "g", 30, R.string.nutrition_label_fiber, R.string.unit_g),
    SATURATED_FAT("Saturated Fat", "g", 20, R.string.nutrition_label_saturated_fat, R.string.unit_g),
    CHOLESTEROL("Cholesterol", "mg", 300, R.string.nutrition_label_cholesterol, R.string.unit_mg),
    CAFFEINE("Caffeine", "mg", 400, R.string.nutrition_label_caffeine, R.string.unit_mg),
    SODIUM("Sodium", "mg", 2300, R.string.nutrition_label_sodium, R.string.unit_mg),
    POTASSIUM("Potassium", "mg", 3500, R.string.nutrition_label_potassium, R.string.unit_mg),
    TRANS_FAT("Trans Fat", "g", 0, R.string.nutrition_label_trans_fat, R.string.unit_g),
    CALCIUM("Calcium", "mg", 1000, R.string.nutrition_label_calcium, R.string.unit_mg),
    IRON("Iron", "mg", 18, R.string.nutrition_label_iron, R.string.unit_mg),
    MAGNESIUM("Magnesium", "mg", 400, R.string.nutrition_label_magnesium, R.string.unit_mg),
    ZINC("Zinc", "mg", 11, R.string.nutrition_label_zinc, R.string.unit_mg),
    VITAMIN_A("Vitamin A", "mcg", 900, R.string.nutrition_label_vitamin_a, R.string.unit_mcg),
    VITAMIN_C("Vitamin C", "mg", 90, R.string.nutrition_label_vitamin_c, R.string.unit_mg),
    VITAMIN_D("Vitamin D", "mcg", 20, R.string.nutrition_label_vitamin_d, R.string.unit_mcg),
    VITAMIN_B12("Vitamin B12", "mcg", 3, R.string.nutrition_label_vitamin_b12, R.string.unit_mcg),
    VITAMIN_E("Vitamin E", "mg", 15, R.string.nutrition_label_vitamin_e, R.string.unit_mg),
    VITAMIN_K("Vitamin K", "mcg", 120, R.string.nutrition_label_vitamin_k, R.string.unit_mcg),
    FOLATE("Folate", "mcg", 400, R.string.nutrition_label_folate, R.string.unit_mcg),
    OMEGA3("Omega-3", "g", 2, R.string.nutrition_label_omega3, R.string.unit_g),
    CREATINE("Creatine", "g", 0, R.string.nutrition_label_creatine, R.string.unit_g),
    BETA_ALANINE("Beta-Alanine", "g", 0, R.string.nutrition_label_beta_alanine, R.string.unit_g),
    L_CITRULLINE("L-Citrulline", "g", 0, R.string.nutrition_label_l_citrulline, R.string.unit_g),
    L_CARNITINE("L-Carnitine", "g", 0, R.string.nutrition_label_l_carnitine, R.string.unit_g),
    L_ARGININE("L-Arginine", "g", 0, R.string.nutrition_label_l_arginine, R.string.unit_g),
    TAURINE("Taurine", "g", 0, R.string.nutrition_label_taurine, R.string.unit_g),
    BETAINE("Betaine", "g", 0, R.string.nutrition_label_betaine, R.string.unit_g),
    HMB("HMB", "g", 0, R.string.nutrition_label_hmb, R.string.unit_g),
    THIAMIN("Vitamin B1", "mg", 12, R.string.nutrition_label_vitamin_b1, R.string.unit_mg, goalScale = 10),
    RIBOFLAVIN("Vitamin B2", "mg", 13, R.string.nutrition_label_vitamin_b2, R.string.unit_mg, goalScale = 10),
    NIACIN("Vitamin B3", "mg", 16, R.string.nutrition_label_vitamin_b3, R.string.unit_mg),
    PANTOTHENIC_ACID("Vitamin B5", "mg", 5, R.string.nutrition_label_vitamin_b5, R.string.unit_mg),
    VITAMIN_B6("Vitamin B6", "mg", 17, R.string.nutrition_label_vitamin_b6, R.string.unit_mg, goalScale = 10),
    BIOTIN("Biotin", "mcg", 30, R.string.nutrition_label_biotin, R.string.unit_mcg),
    CHOLINE("Choline", "mg", 550, R.string.nutrition_label_choline, R.string.unit_mg),
    PHOSPHORUS("Phosphorus", "mg", 1250, R.string.nutrition_label_phosphorus, R.string.unit_mg),
    SELENIUM("Selenium", "mcg", 55, R.string.nutrition_label_selenium, R.string.unit_mcg),
    COPPER("Copper", "mg", 9, R.string.nutrition_label_copper, R.string.unit_mg, goalScale = 10),
    MANGANESE("Manganese", "mg", 23, R.string.nutrition_label_manganese, R.string.unit_mg, goalScale = 10),
    IODINE("Iodine", "mcg", 150, R.string.nutrition_label_iodine, R.string.unit_mcg);

    val food: FoodNutrient get() = FoodNutrient.valueOf(name)

    /** The AI works out goals for the first nutrients only; the later ones keep the user's. */
    val isInGoalCalculation: Boolean get() = !food.isTrace

    /** A saved goal as the real amount: 12 is 1.2 mg. */
    fun goalAmount(saved: Int): Double = saved / goalScale.toDouble()

    fun goalText(saved: Int): String = NutrientAmount.text(goalAmount(saved))
}

@Serializable
data class OptionalNutrientGoals(
    val sugar: Int = OptionalNutrient.SUGAR.defaultGoal,
    val addedSugar: Int = OptionalNutrient.ADDED_SUGAR.defaultGoal,
    val fiber: Int = OptionalNutrient.FIBER.defaultGoal,
    val saturatedFat: Int = OptionalNutrient.SATURATED_FAT.defaultGoal,
    val cholesterol: Int = OptionalNutrient.CHOLESTEROL.defaultGoal,
    val caffeine: Int = OptionalNutrient.CAFFEINE.defaultGoal,
    val sodium: Int = OptionalNutrient.SODIUM.defaultGoal,
    val potassium: Int = OptionalNutrient.POTASSIUM.defaultGoal,
    val transFat: Int = OptionalNutrient.TRANS_FAT.defaultGoal,
    val calcium: Int = OptionalNutrient.CALCIUM.defaultGoal,
    val iron: Int = OptionalNutrient.IRON.defaultGoal,
    val magnesium: Int = OptionalNutrient.MAGNESIUM.defaultGoal,
    val zinc: Int = OptionalNutrient.ZINC.defaultGoal,
    val vitaminA: Int = OptionalNutrient.VITAMIN_A.defaultGoal,
    val vitaminC: Int = OptionalNutrient.VITAMIN_C.defaultGoal,
    val vitaminD: Int = OptionalNutrient.VITAMIN_D.defaultGoal,
    val vitaminB12: Int = OptionalNutrient.VITAMIN_B12.defaultGoal,
    val vitaminE: Int = OptionalNutrient.VITAMIN_E.defaultGoal,
    val vitaminK: Int = OptionalNutrient.VITAMIN_K.defaultGoal,
    val folate: Int = OptionalNutrient.FOLATE.defaultGoal,
    val omega3: Int = OptionalNutrient.OMEGA3.defaultGoal,
    val supplementalNutrients: Map<String, Int> = emptyMap(),
    private val custom: Set<String>? = null
) {
    // Older saves didn't distinguish custom values from suggestions. Keep non-default values.
    private fun overrides() = custom ?: OptionalNutrient.values()
        .filter { valueFor(it) != it.defaultGoal }.map { it.name }.toSet()

    fun applying(suggestion: OptionalNutrientGoals): OptionalNutrientGoals {
        val keys = overrides()
        return OptionalNutrient.values().filter { it.name in keys }
            .fold(suggestion) { result, nutrient -> result.withValue(nutrient, valueFor(nutrient)) }
            .copy(custom = keys)
    }

    fun edited(nutrient: OptionalNutrient, value: Int): OptionalNutrientGoals {
        val keys = overrides()
        return withValue(nutrient, value).copy(
            custom = if (value == nutrient.defaultGoal) keys - nutrient.name else keys + nutrient.name
        )
    }

    fun valueFor(nutrient: OptionalNutrient): Int = when (nutrient) {
        OptionalNutrient.SUGAR -> sugar
        OptionalNutrient.ADDED_SUGAR -> addedSugar
        OptionalNutrient.FIBER -> fiber
        OptionalNutrient.SATURATED_FAT -> saturatedFat
        OptionalNutrient.CHOLESTEROL -> cholesterol
        OptionalNutrient.CAFFEINE -> caffeine
        OptionalNutrient.SODIUM -> sodium
        OptionalNutrient.POTASSIUM -> potassium
        OptionalNutrient.TRANS_FAT -> transFat
        OptionalNutrient.CALCIUM -> calcium
        OptionalNutrient.IRON -> iron
        OptionalNutrient.MAGNESIUM -> magnesium
        OptionalNutrient.ZINC -> zinc
        OptionalNutrient.VITAMIN_A -> vitaminA
        OptionalNutrient.VITAMIN_C -> vitaminC
        OptionalNutrient.VITAMIN_D -> vitaminD
        OptionalNutrient.VITAMIN_B12 -> vitaminB12
        OptionalNutrient.VITAMIN_E -> vitaminE
        OptionalNutrient.VITAMIN_K -> vitaminK
        OptionalNutrient.FOLATE -> folate
        OptionalNutrient.OMEGA3 -> omega3
        else -> supplementalNutrients[nutrient.food.storageKey] ?: nutrient.defaultGoal
    }

    /** The goal in the nutrient's own unit. */
    fun goalFor(nutrient: OptionalNutrient): Double = nutrient.goalAmount(valueFor(nutrient))

    fun withValue(nutrient: OptionalNutrient, value: Int): OptionalNutrientGoals {
        val safe = value.coerceIn(0, MaximumCustomGoal)
        return when (nutrient) {
            OptionalNutrient.SUGAR -> copy(sugar = safe)
            OptionalNutrient.ADDED_SUGAR -> copy(addedSugar = safe)
            OptionalNutrient.FIBER -> copy(fiber = safe)
            OptionalNutrient.SATURATED_FAT -> copy(saturatedFat = safe)
            OptionalNutrient.CHOLESTEROL -> copy(cholesterol = safe)
            OptionalNutrient.CAFFEINE -> copy(caffeine = safe)
            OptionalNutrient.SODIUM -> copy(sodium = safe)
            OptionalNutrient.POTASSIUM -> copy(potassium = safe)
            OptionalNutrient.TRANS_FAT -> copy(transFat = safe)
            OptionalNutrient.CALCIUM -> copy(calcium = safe)
            OptionalNutrient.IRON -> copy(iron = safe)
            OptionalNutrient.MAGNESIUM -> copy(magnesium = safe)
            OptionalNutrient.ZINC -> copy(zinc = safe)
            OptionalNutrient.VITAMIN_A -> copy(vitaminA = safe)
            OptionalNutrient.VITAMIN_C -> copy(vitaminC = safe)
            OptionalNutrient.VITAMIN_D -> copy(vitaminD = safe)
            OptionalNutrient.VITAMIN_B12 -> copy(vitaminB12 = safe)
            OptionalNutrient.VITAMIN_E -> copy(vitaminE = safe)
            OptionalNutrient.VITAMIN_K -> copy(vitaminK = safe)
            OptionalNutrient.FOLATE -> copy(folate = safe)
            OptionalNutrient.OMEGA3 -> copy(omega3 = safe)
            else -> copy(supplementalNutrients = supplementalNutrients + (nutrient.food.storageKey to safe))
        }
    }

    companion object {
        const val MaximumCustomGoal = 999_999
        val Default = OptionalNutrientGoals()
    }
}
