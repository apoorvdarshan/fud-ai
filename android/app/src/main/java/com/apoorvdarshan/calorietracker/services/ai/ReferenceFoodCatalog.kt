package com.apoorvdarshan.calorietracker.services.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

/** Settings > App Preferences > Product Information > USDA Reference Values (#762). */
object ReferenceFoodSettings {
    /** The asset both apps bundle; Android reads iOS's copy (see app/build.gradle.kts). */
    const val ASSET_NAME = "reference_foods.tsv"

    /** Appended to the food-analysis prompts only while the setting is on. */
    val prompt: String get() = AiPrompts.text("food.usda_names")

    /**
     * Users who never opt in keep exactly the same prompt. The instruction follows the
     * allergen one after a blank line, as on iOS.
     */
    fun prompt(base: String, enabled: Boolean): String = if (enabled) AiPrompts.joined(base, prompt) else base
}

/** One USDA SR Legacy food. Every amount is per 100 g edible portion. */
internal class ReferenceFood(
    val fdcId: Int,
    val description: String,
    val kcal: Double,
    val protein: Double,
    val fat: Double,
    val carbs: Double,
    /** In [ReferenceFoodCatalog.NUTRIENT_COLUMNS] order; NaN where USDA lists no value. */
    private val nutrients: DoubleArray,
    /** Description tokens outside parentheses, in order (duplicates kept). */
    internal val core: IntArray,
    /** Tokens found only inside parentheses, such as "(ghee)". */
    internal val aside: IntArray,
    /** Core tokens before the first comma: "oil" for "Oil, olive, salad or cooking". */
    internal val head: IntArray
) {
    /** A value of 0 is real; null means USDA lists none. */
    fun nutrient(column: String): Double? {
        val index = ReferenceFoodCatalog.NUTRIENT_COLUMNS.indexOf(column)
        return if (index < 0) null else nutrients[index].takeUnless { it.isNaN() }
    }
}

/** A matched food and the weight the model estimated for it. */
internal class ReferencePortion(val food: ReferenceFood, val grams: Double) {
    val calories: Int get() = ReferenceFoodCatalog.roundedWhole(ReferenceFoodCatalog.amount(food.kcal, grams))
    val protein: Double get() = ReferenceFoodCatalog.roundedTenth(ReferenceFoodCatalog.amount(food.protein, grams))
    val carbs: Double get() = ReferenceFoodCatalog.roundedTenth(ReferenceFoodCatalog.amount(food.carbs, grams))
    val fat: Double get() = ReferenceFoodCatalog.roundedTenth(ReferenceFoodCatalog.amount(food.fat, grams))
}

/**
 * The nutrients a food keeps in [FoodAnalysis.supplementalNutrients], by column, with their key
 * there; the unit is the catalog's. They round to three decimals: one food often has only
 * hundredths of a milligram.
 */
private val SUPPLEMENTAL_KEYS = mapOf(
    "thiamin" to "thiamin",
    "riboflavin" to "riboflavin",
    "niacin" to "niacin",
    "pantothenic_acid" to "pantothenicAcid",
    "vitamin_b6" to "vitaminB6",
    "choline" to "choline",
    "phosphorus" to "phosphorus",
    "selenium" to "selenium",
    "copper" to "copper",
    "manganese" to "manganese"
)

/**
 * This analysis with [totals], what [ReferenceFoodCatalog.nutrients] returned, over the model's
 * values in its map. A nutrient that is not in [totals] and every other key stay as they are.
 */
internal fun FoodAnalysis.withReferenceSupplementalNutrients(totals: Map<String, Double>): FoodAnalysis {
    val replaced = SUPPLEMENTAL_KEYS.mapNotNull { (column, key) -> totals[column]?.let { key to it } }
    return if (replaced.isEmpty()) this else copy(supplementalNutrients = supplementalNutrients + replaced)
}

/**
 * USDA SR Legacy foods bundled with the app, and the rules that decide whether a name the
 * model returned means exactly one of them (#762). The rules, the file format and the shared
 * examples are in `shared/reference-foods/README.md`; `scripts/build_reference_foods.py` is
 * the reference implementation and iOS's `ReferenceFoodCatalog` mirrors this one. Plain
 * Kotlin, so unit tests build it from the file's text.
 */
internal class ReferenceFoodCatalog private constructor(
    val foods: List<ReferenceFood>,
    private val vocabulary: Map<String, Int>
) {
    /** The one food [name] means, or null when no food or more than one kind of food fits. */
    fun match(name: String): ReferenceFood? {
        val wanted = tokens(name).toSet().map {
            // A word no description uses cannot be covered by any food.
            vocabulary[it] ?: return null
        }.toIntArray()
        if (wanted.isEmpty()) return null

        val covering = foods.filter { food -> wanted.all { it in food.core || it in food.aside } }
        val headed = covering.filter { food -> food.head.isNotEmpty() && food.head.all { it in wanted } }
        val candidates = headed.ifEmpty { covering }
        if (candidates.isEmpty()) return null

        val with = vocabulary["with"]
        var best = candidates.first()
        var bestRank = rank(best, wanted, with)
        for (index in 1 until candidates.size) {
            val next = rank(candidates[index], wanted, with)
            if (next < bestRank) {
                best = candidates[index]
                bestRank = next
            }
        }
        return if (bestRank.extras == 0 || agree(candidates)) best else null
    }

    /** The food to use for a portion the model weighed and named, or null to keep its own numbers. */
    fun food(name: String?, grams: Double?, calories: Double): ReferenceFood? {
        if (name.isNullOrBlank() || grams == null || !grams.isFinite() || grams <= 0) return null
        val food = match(name) ?: return null
        return food.takeIf { densityIsPlausible(calories / grams * 100, it.kcal) }
    }

    /**
     * Each nutrient a complete match replaces, keyed by column: the sum over [portions], rounded
     * once. A nutrient one of the foods does not list is left out, so it stays the model's value.
     */
    fun nutrients(portions: List<ReferencePortion>): Map<String, Double> {
        if (portions.isEmpty()) return emptyMap()
        val totals = linkedMapOf<String, Double>()
        for (column in NUTRIENT_COLUMNS) {
            var sum = 0.0
            var listed = true
            for (portion in portions) {
                val value = portion.food.nutrient(column)
                if (value == null) {
                    listed = false
                    break
                }
                sum += amount(value, portion.grams)
            }
            if (listed) totals[column] = if (column in SUPPLEMENTAL_KEYS) roundedThousandth(sum) else roundedTenth(sum)
        }
        return totals
    }

    private class Rank(val extras: Int, val with: Int, val positions: Int, val fdcId: Int) : Comparable<Rank> {
        override fun compareTo(other: Rank): Int = compareValuesBy(
            this, other, { it.extras }, { it.with }, { it.positions }, { it.fdcId }
        )
    }

    private fun rank(food: ReferenceFood, wanted: IntArray, with: Int?): Rank {
        val extras = food.core.toSet() - wanted.toSet()
        val positions = wanted.sumOf { token ->
            // A token that is only inside parentheses counts as the core length.
            food.core.indexOf(token).takeIf { it >= 0 } ?: food.core.size
        }
        return Rank(extras.size, if (with != null && with in extras) 1 else 0, positions, food.fdcId)
    }

    companion object {
        val MACRO_COLUMNS = listOf("kcal", "protein", "fat", "carbs")

        /** The nutrients a complete match replaces. Sodium and added sugar are deliberately absent. */
        val NUTRIENT_COLUMNS = listOf(
            "fiber", "sugar", "saturated_fat", "monounsaturated_fat", "polyunsaturated_fat", "trans_fat",
            "cholesterol", "caffeine", "potassium", "calcium", "iron", "magnesium", "zinc",
            "vitamin_a", "vitamin_c", "vitamin_d", "vitamin_b12", "vitamin_e", "vitamin_k", "folate",
            "thiamin", "riboflavin", "niacin", "pantothenic_acid", "vitamin_b6", "choline",
            "phosphorus", "selenium", "copper", "manganese", "omega_3"
        )

        private val STOPWORDS = setOf("and", "or", "of", "the", "a")
        private const val MAX_ENERGY_RATIO = 1.25
        private const val LOW_ENERGY = 20.0
        private const val LOW_ENERGY_SPREAD = 5.0
        private const val MACRO_SPREAD_GRAMS = 2.0
        private const val MACRO_SPREAD_SHARE = 0.25
        private const val DENSITY_SLACK = 15.0
        private const val DENSITY_MIN_RATIO = 0.5
        private const val DENSITY_MAX_RATIO = 2.0

        /** The catalog in [tsv], or null when the text is not the expected file. */
        fun parse(tsv: String): ReferenceFoodCatalog? {
            val lines = tsv.split('\n').filter { it.isNotEmpty() }
            if (lines.isEmpty()) return null
            val header = lines.first().split('\t')
            val idColumn = header.indexOf("fdc_id")
            val descriptionColumn = header.indexOf("description")
            val macroIndexes = MACRO_COLUMNS.map { header.indexOf(it) }
            val nutrientIndexes = NUTRIENT_COLUMNS.map { header.indexOf(it) }
            if (idColumn < 0 || descriptionColumn < 0 || (macroIndexes + nutrientIndexes).any { it < 0 }) return null

            val vocabulary = HashMap<String, Int>()
            fun ids(text: String): IntArray =
                tokens(text).map { vocabulary.getOrPut(it) { vocabulary.size } }.toIntArray()

            val foods = ArrayList<ReferenceFood>(lines.size - 1)
            for (line in lines.drop(1)) {
                val cells = line.split('\t')
                if (cells.size != header.size) return null
                val fdcId = cells[idColumn].toIntOrNull() ?: return null
                val macros = macroIndexes.map { cells[it].toDoubleOrNull() ?: return null }
                val description = cells[descriptionColumn]
                val plain = withoutParentheses(description)
                val core = ids(plain)
                foods.add(
                    ReferenceFood(
                        fdcId = fdcId,
                        description = description,
                        kcal = macros[0],
                        protein = macros[1],
                        fat = macros[2],
                        carbs = macros[3],
                        // An empty cell means USDA lists no value; "0" is a real value.
                        nutrients = DoubleArray(nutrientIndexes.size) { cells[nutrientIndexes[it]].toDoubleOrNull() ?: Double.NaN },
                        core = core,
                        // Most descriptions have no parentheses, so they are not read a second time.
                        aside = if (plain.length == description.length) IntArray(0)
                        else ids(description).filter { it !in core }.distinct().toIntArray(),
                        head = ids(plain.substringBefore(',')).distinct().toIntArray()
                    )
                )
            }
            return if (foods.isEmpty()) null else ReferenceFoodCatalog(foods, vocabulary)
        }

        /** Lowercase ASCII letters and digits, split on everything else, stemmed, in order. */
        fun tokens(text: String): List<String> {
            val result = mutableListOf<String>()
            val current = StringBuilder()
            fun flush() {
                if (current.isNotEmpty()) {
                    val token = current.toString()
                    if (token !in STOPWORDS) result.add(stem(token))
                    current.setLength(0)
                }
            }
            for (char in text) {
                when (char) {
                    // Only ASCII is lowercased, never by locale: every other letter is a separator.
                    in 'A'..'Z' -> current.append(char + 32)
                    in 'a'..'z', in '0'..'9' -> current.append(char)
                    else -> flush()
                }
            }
            flush()
            return result
        }

        private fun stem(token: String): String = when {
            token.length <= 3 -> token
            token.endsWith("ies") -> token.dropLast(3) + "y"
            token.endsWith("oes") -> token.dropLast(2)
            token.endsWith("s") && !token.endsWith("ss") && !token.endsWith("us") -> token.dropLast(1)
            else -> token
        }

        /** Drops each "(...)" group; an unclosed "(" drops the rest of the text. */
        internal fun withoutParentheses(text: String): String {
            val result = StringBuilder()
            var depth = 0
            for (char in text) {
                when (char) {
                    '(' -> depth += 1
                    ')' -> depth = max(0, depth - 1)
                    else -> if (depth == 0) result.append(char)
                }
            }
            return result.toString()
        }

        /** True when every candidate would give about the same calories and macros. */
        private fun agree(foods: List<ReferenceFood>): Boolean {
            val low = foods.minOf { it.kcal }
            val high = foods.maxOf { it.kcal }
            if (low < LOW_ENERGY) {
                if (high - low > LOW_ENERGY_SPREAD) return false
            } else if (high / low > MAX_ENERGY_RATIO) {
                return false
            }
            val macros = listOf<(ReferenceFood) -> Double>({ it.protein }, { it.fat }, { it.carbs })
            return macros.all { macro ->
                val most = foods.maxOf(macro)
                most - foods.minOf(macro) <= max(MACRO_SPREAD_GRAMS, MACRO_SPREAD_SHARE * most)
            }
        }

        /**
         * Whether the model's own energy density is believable for the matched food. This is
         * what keeps raw rice from being applied to a cooked portion.
         */
        fun densityIsPlausible(aiPer100g: Double, referencePer100g: Double): Boolean {
            if (abs(referencePer100g - aiPer100g) <= DENSITY_SLACK) return true
            if (aiPer100g <= 0) return false
            return referencePer100g / aiPer100g in DENSITY_MIN_RATIO..DENSITY_MAX_RATIO
        }

        fun amount(per100g: Double, grams: Double): Double = per100g * grams / 100

        fun roundedTenth(value: Double): Double = floor(value * 10 + 0.5) / 10

        fun roundedThousandth(value: Double): Double = floor(value * 1000 + 0.5) / 1000

        fun roundedWhole(value: Double): Int = floor(value + 0.5).toInt()
    }
}

/**
 * Reads the bundled catalog once, on first use and off the main thread, and keeps it in
 * memory. A catalog that cannot be read is remembered as missing, which callers treat exactly
 * like the setting being off: it never fails an analysis.
 */
class ReferenceFoodCatalogLoader(private val readText: () -> String) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val loaded = lazy { runCatching { ReferenceFoodCatalog.parse(readText()) }.getOrNull() }

    /** True once a read has failed; the prompts then stop asking for USDA names. */
    val isUnavailable: Boolean get() = loaded.isInitialized() && loaded.value == null

    internal suspend fun catalog(): ReferenceFoodCatalog? = withContext(Dispatchers.Default) { loaded.value }

    /** The catalog takes a moment to read; start while the provider is still answering. */
    fun preload() {
        if (!loaded.isInitialized()) scope.launch { loaded.value }
    }
}
