package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.R
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

/** The headings of the long nutrient lists, in the order they are shown. */
enum class NutrientGroup(val titleRes: Int) {
    DETAILED(R.string.nutrition_section_detailed),
    VITAMINS(R.string.nutrition_section_vitamins),
    MINERALS(R.string.nutrition_section_minerals),
    SUPPLEMENTS(R.string.nutrition_section_supplements);

    val nutrients: List<FoodNutrient> get() = FoodNutrient.entries.filter { it.group == this }
}

/**
 * Every nutrient a food can have beyond calories, macros and amino acids, in the order lists show
 * them. The rules are in `shared/nutrients/README.md`; iOS follows the same.
 *
 * The names match those of [OptionalNutrient] and [HomeTopNutrient]. [jsonKey] is the key in the
 * AI's answer, [storageKey] the one in [FoodEntry.supplementalNutrients] for nutrients without a
 * field of their own.
 */
enum class FoodNutrient(
    val group: NutrientGroup,
    val storageKey: String,
    val jsonKey: String,
    val unit: String,
    val displayNameRes: Int,
    /** Foods have very little of it, so it is kept to 0.001 and shown with up to two decimals. */
    val isTrace: Boolean = false
) {
    SUGAR(NutrientGroup.DETAILED, "sugar", "sugar", "g", R.string.nutrition_label_sugar),
    ADDED_SUGAR(NutrientGroup.DETAILED, "addedSugar", "added_sugar", "g", R.string.nutrition_label_added_sugar),
    FIBER(NutrientGroup.DETAILED, "fiber", "fiber", "g", R.string.nutrition_label_fiber),
    SATURATED_FAT(NutrientGroup.DETAILED, "saturatedFat", "saturated_fat", "g", R.string.nutrition_label_saturated_fat),
    MONOUNSATURATED_FAT(NutrientGroup.DETAILED, "monounsaturatedFat", "monounsaturated_fat", "g", R.string.nutrition_label_mono_fat),
    POLYUNSATURATED_FAT(NutrientGroup.DETAILED, "polyunsaturatedFat", "polyunsaturated_fat", "g", R.string.nutrition_label_poly_fat),
    TRANS_FAT(NutrientGroup.DETAILED, "transFat", "trans_fat", "g", R.string.nutrition_label_trans_fat),
    OMEGA3(NutrientGroup.DETAILED, "omega3", "omega_3", "g", R.string.nutrition_label_omega3),
    CHOLESTEROL(NutrientGroup.DETAILED, "cholesterol", "cholesterol", "mg", R.string.nutrition_label_cholesterol),
    CAFFEINE(NutrientGroup.DETAILED, "caffeine", "caffeine", "mg", R.string.nutrition_label_caffeine),

    VITAMIN_A(NutrientGroup.VITAMINS, "vitaminA", "vitamin_a", "mcg", R.string.nutrition_label_vitamin_a),
    THIAMIN(NutrientGroup.VITAMINS, "thiamin", "thiamin", "mg", R.string.nutrition_label_vitamin_b1, isTrace = true),
    RIBOFLAVIN(NutrientGroup.VITAMINS, "riboflavin", "riboflavin", "mg", R.string.nutrition_label_vitamin_b2, isTrace = true),
    NIACIN(NutrientGroup.VITAMINS, "niacin", "niacin", "mg", R.string.nutrition_label_vitamin_b3, isTrace = true),
    PANTOTHENIC_ACID(NutrientGroup.VITAMINS, "pantothenicAcid", "pantothenic_acid", "mg", R.string.nutrition_label_vitamin_b5, isTrace = true),
    VITAMIN_B6(NutrientGroup.VITAMINS, "vitaminB6", "vitamin_b6", "mg", R.string.nutrition_label_vitamin_b6, isTrace = true),
    VITAMIN_B12(NutrientGroup.VITAMINS, "vitaminB12", "vitamin_b12", "mcg", R.string.nutrition_label_vitamin_b12),
    VITAMIN_C(NutrientGroup.VITAMINS, "vitaminC", "vitamin_c", "mg", R.string.nutrition_label_vitamin_c),
    VITAMIN_D(NutrientGroup.VITAMINS, "vitaminD", "vitamin_d", "mcg", R.string.nutrition_label_vitamin_d),
    VITAMIN_E(NutrientGroup.VITAMINS, "vitaminE", "vitamin_e", "mg", R.string.nutrition_label_vitamin_e),
    VITAMIN_K(NutrientGroup.VITAMINS, "vitaminK", "vitamin_k", "mcg", R.string.nutrition_label_vitamin_k),
    FOLATE(NutrientGroup.VITAMINS, "folate", "folate", "mcg", R.string.nutrition_label_folate),
    BIOTIN(NutrientGroup.VITAMINS, "biotin", "biotin", "mcg", R.string.nutrition_label_biotin, isTrace = true),
    CHOLINE(NutrientGroup.VITAMINS, "choline", "choline", "mg", R.string.nutrition_label_choline, isTrace = true),

    SODIUM(NutrientGroup.MINERALS, "sodium", "sodium", "mg", R.string.nutrition_label_sodium),
    POTASSIUM(NutrientGroup.MINERALS, "potassium", "potassium", "mg", R.string.nutrition_label_potassium),
    CALCIUM(NutrientGroup.MINERALS, "calcium", "calcium", "mg", R.string.nutrition_label_calcium),
    IRON(NutrientGroup.MINERALS, "iron", "iron", "mg", R.string.nutrition_label_iron),
    MAGNESIUM(NutrientGroup.MINERALS, "magnesium", "magnesium", "mg", R.string.nutrition_label_magnesium),
    ZINC(NutrientGroup.MINERALS, "zinc", "zinc", "mg", R.string.nutrition_label_zinc),
    PHOSPHORUS(NutrientGroup.MINERALS, "phosphorus", "phosphorus", "mg", R.string.nutrition_label_phosphorus, isTrace = true),
    SELENIUM(NutrientGroup.MINERALS, "selenium", "selenium", "mcg", R.string.nutrition_label_selenium, isTrace = true),
    COPPER(NutrientGroup.MINERALS, "copper", "copper", "mg", R.string.nutrition_label_copper, isTrace = true),
    MANGANESE(NutrientGroup.MINERALS, "manganese", "manganese", "mg", R.string.nutrition_label_manganese, isTrace = true),
    IODINE(NutrientGroup.MINERALS, "iodine", "iodine", "mcg", R.string.nutrition_label_iodine, isTrace = true),

    CREATINE(NutrientGroup.SUPPLEMENTS, "creatine", "creatine", "g", R.string.nutrition_label_creatine),
    BETA_ALANINE(NutrientGroup.SUPPLEMENTS, "betaAlanine", "beta_alanine", "g", R.string.nutrition_label_beta_alanine),
    L_CITRULLINE(NutrientGroup.SUPPLEMENTS, "lCitrulline", "l_citrulline", "g", R.string.nutrition_label_l_citrulline),
    L_CARNITINE(NutrientGroup.SUPPLEMENTS, "lCarnitine", "l_carnitine", "g", R.string.nutrition_label_l_carnitine),
    L_ARGININE(NutrientGroup.SUPPLEMENTS, "lArginine", "l_arginine", "g", R.string.nutrition_label_l_arginine),
    TAURINE(NutrientGroup.SUPPLEMENTS, "taurine", "taurine", "g", R.string.nutrition_label_taurine),
    BETAINE(NutrientGroup.SUPPLEMENTS, "betaine", "betaine", "g", R.string.nutrition_label_betaine),
    HMB(NutrientGroup.SUPPLEMENTS, "hmb", "hmb", "g", R.string.nutrition_label_hmb);

    val unitRes: Int get() = nutrientUnitRes(unit) ?: R.string.unit_g

    /** "thiamin_mg": the name of an amount in its unit for Coach, and in diary files for [isTrace]. */
    val exportKey: String get() = "${jsonKey}_$unit"

    /** Guesses for biotin and iodine are poor, so lists only show them when a food has them. */
    val isRarelyKnown: Boolean get() = this == BIOTIN || this == IODINE

    /** The goal for it; mono- and polyunsaturated fat have none. */
    val goal: OptionalNutrient? get() = OptionalNutrient.entries.firstOrNull { it.name == name }

    /** Rounded the way it is saved: 0.001 for [isTrace], 0.1 for the others. */
    fun rounded(value: Double): Double = roundedTo(if (isTrace) 1_000.0 else 10.0, value)

    /** [grams] in [unit], rounded the way it is saved; food databases use grams for everything. */
    fun fromGrams(grams: Double): Double = rounded(
        when (unit) {
            "mg" -> grams * 1_000
            "mcg" -> grams * 1_000_000
            else -> grams
        }
    )

    /** What [foods] add up to, null (unknown, "—") when there are foods and none says. */
    fun total(foods: List<MealMicronutrientSnapshot>): Double? {
        if (foods.isEmpty()) return 0.0
        return foods.mapNotNull { it[this] }.takeIf { it.isNotEmpty() }?.sum()
    }

    companion object {
        /** The nutrients that came after the first ones; all are kept in the map. */
        val traces: List<FoodNutrient> = entries.filter { it.isTrace }

        private val byStorageKey = entries.associateBy { it.storageKey }

        fun fromStorageKey(key: String): FoodNutrient? = byStorageKey[key]
    }
}

/** Something else a nutrition label prints, such as chromium, kept as `label.mcg.Chromium`. */
data class LabelNutrient(val name: String, val unit: String) {
    val storageKey: String get() = "$PREFIX$unit.$name"

    companion object {
        const val PREFIX = "label."
        const val MAX_COUNT = 20
        const val MAX_NAME_LENGTH = 60
        val UNITS = listOf("g", "mg", "mcg", "IU")

        /** Null for any other key. A name may have dots of its own. */
        fun fromStorageKey(key: String): LabelNutrient? {
            if (!key.startsWith(PREFIX)) return null
            val unit = key.removePrefix(PREFIX).substringBefore('.', missingDelimiterValue = "")
            val name = key.removePrefix(PREFIX).substringAfter('.', missingDelimiterValue = "")
            return if (unit in UNITS && name.isNotEmpty()) LabelNutrient(name, unit) else null
        }

        /** What the labels of [foods] add, by name. The same name and unit add up. */
        fun totals(foods: List<Map<String, Double>>): List<Pair<LabelNutrient, Double>> {
            val totals = linkedMapOf<LabelNutrient, Pair<LabelNutrient, Double>>()
            for ((key, value) in foods.flatMap { it.entries }) {
                val nutrient = fromStorageKey(key) ?: continue
                val same = nutrient.copy(name = nutrient.name.lowercase(Locale.ROOT))
                val (shown, sum) = totals[same] ?: (nutrient to 0.0)
                totals[same] = shown to sum + value
            }
            return totals.values.sortedWith(compareBy({ it.first.name.lowercase(Locale.ROOT) }, { it.first.unit }))
        }
    }
}

/** The text of a unit a nutrient can have; IU is written the same in every language. */
fun nutrientUnitRes(unit: String): Int? = when (unit) {
    "g" -> R.string.unit_g
    "mg" -> R.string.unit_mg
    "mcg" -> R.string.unit_mcg
    else -> null
}

/**
 * What the keys of [FoodEntry.supplementalNutrients] hold: grams for supplements and amino acids,
 * the nutrient's own unit for [FoodNutrient.traces], [LabelNutrient] amounts, and `estimated.`
 * marks, which are no amounts at all. Anything that scales or lists the map goes through here.
 */
object SupplementalNutrients {
    private const val ESTIMATED = "estimated."

    fun estimatedKey(nutrient: FoodNutrient): String = ESTIMATED + nutrient.jsonKey

    fun isEstimatedMark(key: String): Boolean = key.startsWith(ESTIMATED)

    /** The nutrients the AI filled in later, sorted by their JSON key. */
    fun estimated(values: Map<String, Double>): List<FoodNutrient> =
        FoodNutrient.entries.filter { estimatedKey(it) in values }.sortedBy { it.jsonKey }

    /** Only the supplements and amino acids, whose amounts are grams. */
    fun grams(values: Map<String, Double>): Map<String, Double> = values.filterKeys { key ->
        !isEstimatedMark(key) && !key.startsWith(LabelNutrient.PREFIX) &&
            FoodNutrient.fromStorageKey(key)?.isTrace != true
    }

    /** The amounts times [factor]; marks stay as they are. */
    fun scaled(values: Map<String, Double>, factor: Double): Map<String, Double> =
        values.mapValues { (key, value) -> if (isEstimatedMark(key)) value else value * factor }

    /** [scaled], rounded the way the amounts are saved and exported. */
    fun rounded(values: Map<String, Double>, factor: Double = 1.0): Map<String, Double> =
        scaled(values, factor).mapValues { (key, value) -> rounded(key, value) }

    /**
     * Supplements keep 0.1 g. One food often has only thousandths of the rest (a banana has about
     * 0.01 g tryptophan and 0.08 mg copper), so those keep 0.001 instead of becoming 0.
     */
    fun rounded(key: String, value: Double): Double = when {
        isEstimatedMark(key) -> value
        FoodNutrient.fromStorageKey(key)?.isTrace == false -> roundedTo(10.0, value)
        else -> roundedTo(1_000.0, value)
    }

    /** The maps of several foods as one: amounts add up, and a mark on any of them stays. */
    fun sum(foods: List<Map<String, Double>>): Map<String, Double> = buildMap {
        for ((key, value) in foods.flatMap { it.entries }) {
            put(key, if (isEstimatedMark(key)) value else (get(key) ?: 0.0) + value)
        }
    }
}

private fun roundedTo(steps: Double, value: Double): Double = (value * steps).roundToLong() / steps

/** Amounts of [FoodNutrient.traces] and [LabelNutrient] as text, and typed amounts as numbers. */
object NutrientAmount {
    /** Two decimals below 1 and one from there, halves up, without trailing zeros. */
    fun text(value: Double, locale: Locale = Locale.getDefault(), grouped: Boolean = true): String =
        format(value, if (value < 1) 2 else 1, locale, grouped)

    /** The whole saved amount for a text field, so it doesn't change under the user's hands. */
    fun editText(value: Double, locale: Locale = Locale.getDefault()): String =
        format(value, 3, locale, grouped = false)

    private fun format(value: Double, decimals: Int, locale: Locale, grouped: Boolean): String =
        NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = grouped
            minimumFractionDigits = 0
            maximumFractionDigits = decimals
            roundingMode = RoundingMode.HALF_UP
        }.format(BigDecimal.valueOf(value))

    /** For the AI and other machines: up to three decimals, without trailing zeros. */
    fun plain(value: Double): String =
        BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    /** A typed amount with a comma, a point or an Arabic separator and any digits; null if it is none. */
    fun parse(text: String): Double? = text.trim()
        .map { char ->
            when {
                char == ',' || char == '٫' -> '.'
                char.isDigit() -> '0' + Character.digit(char, 10)
                else -> char
            }
        }
        .joinToString("")
        .toDoubleOrNull()
        ?.takeIf { it.isFinite() && it >= 0 }
}
