package com.apoorvdarshan.calorietracker.services.insights

import com.apoorvdarshan.calorietracker.models.FoodEntry
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.floor

/**
 * The diet quality score (0 to 100): the nutrients in a day's logged food against general
 * dietary guidelines. The rules are the contract in shared/health-insights/README.md and
 * scripts/health_insights_reference.py, which the iOS app implements too; change them there
 * first. Pure: no storage, no UI.
 */
enum class DietQualityComponent(val key: String, val points: Int) {
    FIBER("fiber", 15),
    FAT_QUALITY("fatQuality", 15),
    MICRONUTRIENTS("micronutrients", 20),
    PROTEIN("protein", 10),
    OMEGA3("omega3", 5),
    ADDED_SUGAR("addedSugar", 15),
    SATURATED_FAT("saturatedFat", 10),
    SODIUM("sodium", 10)
}

/** A nutrient the score reads. [dailyValue] is the FDA Daily Value (21 CFR 101.9) of the
 *  vitamins and minerals; null for the others. */
enum class DietNutrient(val key: String, val dailyValue: Double? = null) {
    FIBER("fiber"),
    ADDED_SUGAR("addedSugar"),
    SATURATED_FAT("saturatedFat"),
    MONOUNSATURATED_FAT("monounsaturatedFat"),
    POLYUNSATURATED_FAT("polyunsaturatedFat"),
    TRANS_FAT("transFat"),
    SODIUM("sodium"),
    OMEGA3("omega3"),
    POTASSIUM("potassium", 4700.0),
    CALCIUM("calcium", 1300.0),
    IRON("iron", 18.0),
    MAGNESIUM("magnesium", 420.0),
    ZINC("zinc", 11.0),
    VITAMIN_A("vitaminA", 900.0),
    VITAMIN_C("vitaminC", 90.0),
    VITAMIN_D("vitaminD", 20.0),
    VITAMIN_E("vitaminE", 15.0),
    VITAMIN_K("vitaminK", 120.0),
    VITAMIN_B12("vitaminB12", 2.4),
    FOLATE("folate", 400.0)
}

/** One logged food as the score reads it. A nutrient the entry does not carry is null: a
 *  manual entry has macros only. */
interface DietQualityFood {
    val calories: Double
    val protein: Double
    val carbs: Double
    val fat: Double
    fun amount(nutrient: DietNutrient): Double?
}

/** A plain [DietQualityFood], for tests and the shared vectors. */
data class DietQualityEntry(
    override val calories: Double,
    override val protein: Double,
    override val carbs: Double,
    override val fat: Double,
    val nutrients: Map<DietNutrient, Double> = emptyMap()
) : DietQualityFood {
    override fun amount(nutrient: DietNutrient): Double? = nutrients[nutrient]
}

/** A diary entry read in place, so scoring years of food copies nothing. */
@JvmInline
value class FoodEntryDietFood(private val entry: FoodEntry) : DietQualityFood {
    override val calories: Double get() = entry.calories.toDouble()
    override val protein: Double get() = entry.protein
    override val carbs: Double get() = entry.carbs
    override val fat: Double get() = entry.fat
    override fun amount(nutrient: DietNutrient): Double? = when (nutrient) {
        DietNutrient.FIBER -> entry.fiber
        DietNutrient.ADDED_SUGAR -> entry.addedSugar
        DietNutrient.SATURATED_FAT -> entry.saturatedFat
        DietNutrient.MONOUNSATURATED_FAT -> entry.monounsaturatedFat
        DietNutrient.POLYUNSATURATED_FAT -> entry.polyunsaturatedFat
        DietNutrient.TRANS_FAT -> entry.transFat
        DietNutrient.SODIUM -> entry.sodium
        DietNutrient.OMEGA3 -> entry.omega3
        DietNutrient.POTASSIUM -> entry.potassium
        DietNutrient.CALCIUM -> entry.calcium
        DietNutrient.IRON -> entry.iron
        DietNutrient.MAGNESIUM -> entry.magnesium
        DietNutrient.ZINC -> entry.zinc
        DietNutrient.VITAMIN_A -> entry.vitaminA
        DietNutrient.VITAMIN_C -> entry.vitaminC
        DietNutrient.VITAMIN_D -> entry.vitaminD
        DietNutrient.VITAMIN_E -> entry.vitaminE
        DietNutrient.VITAMIN_K -> entry.vitaminK
        DietNutrient.VITAMIN_B12 -> entry.vitaminB12
        DietNutrient.FOLATE -> entry.folate
    }
}

enum class DietQualityUnscoredReason(val key: String) {
    TOO_FEW_CALORIES("tooFewCalories"),
    NOT_ENOUGH_DETAIL("notEnoughDetail")
}

sealed interface DietQualityDayResult {
    /** [score] is unrounded; [components] holds only the parts that could be judged, each 0 to 1. */
    data class Scored(
        val score: Double,
        val components: Map<DietQualityComponent, Double>
    ) : DietQualityDayResult {
        val rounded: Int get() = DietQuality.roundHalfUp(score)
    }

    data class NotScored(val reason: DietQualityUnscoredReason) : DietQualityDayResult
}

enum class DietQualityGrade(val key: String) {
    EXCELLENT("excellent"),
    GOOD("good"),
    FAIR("fair"),
    NEEDS_WORK("needsWork")
}

/**
 * A period's score. [score], [components] and [lowest] are only set when the period has
 * enough scored days; [scoredDays] always is. [lowest] is the part furthest from its
 * guideline, or null when every part is at its guideline.
 */
data class DietQualityPeriodResult(
    val scoredDays: Int,
    val score: Double? = null,
    val components: Map<DietQualityComponent, Double> = emptyMap(),
    val lowest: DietQualityComponent? = null
) {
    val available: Boolean get() = score != null
    val rounded: Int? get() = score?.let(DietQuality::roundHalfUp)
    val grade: DietQualityGrade? get() = rounded?.let(DietQuality::grade)
}

object DietQuality {
    /** A day with less logged energy is not scored. */
    const val MIN_DAY_KCAL = 500.0

    /** Share of the day's energy that must carry a nutrient before it is used. */
    const val MIN_COVERAGE = 0.6

    /** Points that must be scoreable before a day gets a score. */
    const val MIN_AVAILABLE_POINTS = 50

    /** Scored days a period needs. */
    const val MIN_SCORED_DAYS = 3

    /** Vitamins and minerals that must be judged before that part counts. */
    const val MIN_MICRONUTRIENTS = 4

    private val nutrients = DietNutrient.entries
    private val micronutrients = nutrients.filter { it.dailyValue != null }
    private val components = DietQualityComponent.entries

    fun roundHalfUp(value: Double): Int = floor(value + 0.5).toInt()

    fun grade(rounded: Int): DietQualityGrade = when {
        rounded >= 80 -> DietQualityGrade.EXCELLENT
        rounded >= 60 -> DietQualityGrade.GOOD
        rounded >= 40 -> DietQualityGrade.FAIR
        else -> DietQualityGrade.NEEDS_WORK
    }

    private fun clamp01(x: Double): Double = maxOf(0.0, minOf(1.0, x))

    /** 0 at [zero], 1 at [full], linear between; works whichever of the two is larger. */
    private fun ramp(x: Double, zero: Double, full: Double): Double = clamp01((x - zero) / (full - zero))

    /** An amount the diary could not really hold (negative, NaN, infinite) reads as nothing. */
    private fun amountOrZero(value: Double): Double = if (value.isFinite() && value > 0.0) value else 0.0

    /** A nutrient value that is not a real amount reads as "the entry does not carry it". */
    private fun DietQualityFood.carried(nutrient: DietNutrient): Double? =
        amount(nutrient)?.takeIf { it.isFinite() && it >= 0.0 }

    fun scoreDay(entries: List<DietQualityFood>): DietQualityDayResult {
        var kcal = 0.0
        var protein = 0.0
        var carbs = 0.0
        var fat = 0.0
        val known = DoubleArray(nutrients.size)
        val total = DoubleArray(nutrients.size)
        for (entry in entries) {
            val calories = amountOrZero(entry.calories)
            kcal += calories
            protein += amountOrZero(entry.protein)
            carbs += amountOrZero(entry.carbs)
            fat += amountOrZero(entry.fat)
            for (nutrient in nutrients) {
                val amount = entry.carried(nutrient) ?: continue
                known[nutrient.ordinal] += calories
                total[nutrient.ordinal] += amount
            }
        }
        if (kcal < MIN_DAY_KCAL) return DietQualityDayResult.NotScored(DietQualityUnscoredReason.TOO_FEW_CALORIES)

        fun usable(nutrient: DietNutrient): Boolean = known[nutrient.ordinal] / kcal >= MIN_COVERAGE
        fun per1000(nutrient: DietNutrient): Double = total[nutrient.ordinal] / known[nutrient.ordinal] * 1000

        val parts = HashMap<DietQualityComponent, Double>()
        if (usable(DietNutrient.FIBER)) {
            parts[DietQualityComponent.FIBER] = clamp01(per1000(DietNutrient.FIBER) / 14.0)
        }
        if (usable(DietNutrient.SATURATED_FAT)) {
            val saturated: Double
            val unsaturated: Double
            if (usable(DietNutrient.MONOUNSATURATED_FAT) && usable(DietNutrient.POLYUNSATURATED_FAT)) {
                saturated = per1000(DietNutrient.SATURATED_FAT)
                unsaturated = per1000(DietNutrient.MONOUNSATURATED_FAT) + per1000(DietNutrient.POLYUNSATURATED_FAT)
            } else {
                // Unsaturated fat estimated as what is left of total fat, over the entries that
                // carry saturated fat.
                var saturatedSum = 0.0
                var unsaturatedSum = 0.0
                for (entry in entries) {
                    val entrySaturated = entry.carried(DietNutrient.SATURATED_FAT) ?: continue
                    val entryTrans = entry.carried(DietNutrient.TRANS_FAT) ?: 0.0
                    saturatedSum += entrySaturated
                    unsaturatedSum += maxOf(0.0, amountOrZero(entry.fat) - entrySaturated - entryTrans)
                }
                saturated = saturatedSum
                unsaturated = unsaturatedSum
            }
            if (saturated > 0) {
                parts[DietQualityComponent.FAT_QUALITY] = ramp(unsaturated / saturated, 1.2, 2.5)
            } else if (unsaturated > 0) {
                parts[DietQualityComponent.FAT_QUALITY] = 1.0
            }
            parts[DietQualityComponent.SATURATED_FAT] = ramp(per1000(DietNutrient.SATURATED_FAT) * 9 / 1000, 0.16, 0.08)
        }
        var adequacySum = 0.0
        var adequacyCount = 0
        for (nutrient in micronutrients) {
            val dailyValue = nutrient.dailyValue ?: continue
            if (total[nutrient.ordinal] >= dailyValue) {
                // The full Daily Value is already reached, whatever the rest of the day holds
                // (this is how a supplement counts).
                adequacySum += 1.0
                adequacyCount++
            } else if (usable(nutrient)) {
                adequacySum += minOf(1.0, per1000(nutrient) * 2 / dailyValue)
                adequacyCount++
            }
        }
        if (adequacyCount >= MIN_MICRONUTRIENTS) {
            parts[DietQualityComponent.MICRONUTRIENTS] = adequacySum / adequacyCount
        }
        var energy = 4 * protein + 4 * carbs + 9 * fat
        if (energy <= 0) energy = kcal
        parts[DietQualityComponent.PROTEIN] = clamp01((4 * protein / energy) / 0.15)
        if (usable(DietNutrient.OMEGA3)) {
            parts[DietQualityComponent.OMEGA3] = clamp01(per1000(DietNutrient.OMEGA3) / 0.8)
        }
        if (usable(DietNutrient.ADDED_SUGAR)) {
            parts[DietQualityComponent.ADDED_SUGAR] = ramp(per1000(DietNutrient.ADDED_SUGAR) * 4 / 1000, 0.26, 0.065)
        }
        if (usable(DietNutrient.SODIUM)) {
            parts[DietQualityComponent.SODIUM] = ramp(per1000(DietNutrient.SODIUM), 2000.0, 1100.0)
        }

        var available = 0
        var earned = 0.0
        val judged = LinkedHashMap<DietQualityComponent, Double>()
        for (component in components) {
            val value = parts[component] ?: continue
            available += component.points
            earned += component.points * value
            judged[component] = value
        }
        if (available < MIN_AVAILABLE_POINTS) {
            return DietQualityDayResult.NotScored(DietQualityUnscoredReason.NOT_ENOUGH_DETAIL)
        }
        return DietQualityDayResult.Scored(score = 100.0 * earned / available, components = judged)
    }

    /** [days] is a list of days, each the foods logged that day. */
    fun scorePeriod(days: List<List<DietQualityFood>>, minimumScoredDays: Int = MIN_SCORED_DAYS): DietQualityPeriodResult =
        summarize(days.map(::scoreDay), minimumScoredDays)

    /** The period result of days that were already scored, so one pass over the diary can
     *  serve more than one window. */
    fun summarize(days: List<DietQualityDayResult>, minimumScoredDays: Int = MIN_SCORED_DAYS): DietQualityPeriodResult {
        val scored = days.filterIsInstance<DietQualityDayResult.Scored>()
        if (scored.size < minimumScoredDays.coerceAtLeast(1)) return DietQualityPeriodResult(scoredDays = scored.size)
        val score = scored.sumOf { it.score } / scored.size
        val means = LinkedHashMap<DietQualityComponent, Double>()
        for (component in components) {
            var sum = 0.0
            var count = 0
            for (day in scored) {
                val value = day.components[component] ?: continue
                sum += value
                count++
            }
            if (count > 0) means[component] = sum / count
        }
        // The component costing the most points; the first one wins a tie.
        var lowest: DietQualityComponent? = null
        var gap = 1e-9
        for (component in components) {
            val mean = means[component] ?: continue
            val lost = component.points * (1 - mean)
            if (lost > gap) {
                lowest = component
                gap = lost
            }
        }
        return DietQualityPeriodResult(scoredDays = scored.size, score = score, components = means, lowest = lowest)
    }

    /**
     * Every local day in [start]..[end] that has food, scored. Days are split in [zone], the
     * same way the rest of Progress buckets the diary.
     */
    fun scoreDays(
        foods: List<FoodEntry>,
        start: LocalDate,
        end: LocalDate,
        zone: ZoneId
    ): Map<LocalDate, DietQualityDayResult> {
        if (end < start) return emptyMap()
        val buckets = HashMap<LocalDate, MutableList<DietQualityFood>>()
        for (entry in foods) {
            val day = entry.timestamp.atZone(zone).toLocalDate()
            if (day < start || day > end) continue
            buckets.getOrPut(day) { ArrayList() }.add(FoodEntryDietFood(entry))
        }
        return buckets.mapValues { (_, entries) -> scoreDay(entries) }
    }

    /** The period score of the diary days in [start]..[end]. */
    fun scoreRange(
        foods: List<FoodEntry>,
        start: LocalDate,
        end: LocalDate,
        zone: ZoneId,
        minimumScoredDays: Int = MIN_SCORED_DAYS
    ): DietQualityPeriodResult {
        val days = scoreDays(foods, start, end, zone)
        // Oldest first, so the mean adds the days in one fixed order.
        return summarize(days.keys.sorted().map(days::getValue), minimumScoredDays)
    }
}