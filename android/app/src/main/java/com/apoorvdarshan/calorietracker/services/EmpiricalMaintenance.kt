package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.GoalEnergyMath
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Maintenance calories worked out from what actually happened: what was eaten, and what
 * the scale did over the same weeks. Energy that was eaten and did not turn into weight
 * was burned, so
 *
 *     maintenance = average intake − (weight change per day × 7,700 kcal per kg)
 *
 * Weight is noisy from day to day (water, salt, time of day), so the change is the slope
 * of a line fitted through every weigh-in in the window, not the difference between two of
 * them, and the estimate comes with how far off it may be. Nothing is reported from too
 * little data, or from data that leaves it too uncertain. Kept in step with the iOS app's
 * `EmpiricalMaintenance`.
 */
data class EmpiricalMaintenance(
    /** The best estimate: what the data says, weighed against the profile formula by how
     *  sure each is. With weeks of steady logging the data decides it. */
    val calories: Int,
    /** What the data alone says, before the formula is weighed in. */
    val caloriesFromDataAlone: Int,
    /** About two times in three the true figure is within this of [calories]. */
    val margin: Int,
    /** The days the estimate looks back over. */
    val windowDays: Int,
    /** Days in the window whose food diary looks complete. */
    val completeDays: Int,
    /** Days in the window with a weigh-in. */
    val weighInDays: Int,
    /** Weight change over the window as the fitted line has it, per week. */
    val weeklyChangeKg: Double,
) {
    /** One completed calendar day of the diary. [isComplete] is false for a day with
     *  nothing logged, or too little to be the whole day. */
    data class Day(val date: LocalDate, val calories: Int, val isComplete: Boolean)

    data class WeighIn(val date: LocalDate, val kg: Double)

    companion object {
        /** The windows tried, in days. The one that pins today's figure down best is used. */
        val WINDOWS = listOf(28, 42, 56, 90)

        /** Older weeks say less about today: someone may have started or stopped training. A
         *  window pays this many kcal for each of its days when they are compared. */
        const val DRIFT_PER_DAY = 1.0

        const val MINIMUM_COMPLETE_DAYS = 14

        /** At least this share of a window's days has to have a complete diary. */
        const val MINIMUM_COVERAGE = 0.6
        const val MINIMUM_WEIGH_IN_DAYS = 5

        /** The weigh-ins have to reach across at least this share of the window. */
        const val MINIMUM_WEIGHT_SPAN = 0.7

        /** Beyond this the data says too little to be shown as a figure. */
        const val LARGEST_MARGIN_FROM_DATA = 300.0

        /** How far the profile formula is typically off for one person, as a share of it. */
        const val FORMULA_SPREAD = 0.12

        /**
         * @param days completed calendar days, in any order. Today is ignored: its diary is
         *   still being written.
         * @param weighIns every weigh-in, today's included.
         * @param formulaCalories maintenance from the profile (BMR × activity).
         */
        fun estimate(days: List<Day>, weighIns: List<WeighIn>, formulaCalories: Double, today: LocalDate = LocalDate.now()): EmpiricalMaintenance? {
            if (formulaCalories <= 0) return null
            class Fit(val tdee: Double, val error: Double, val window: Int, val complete: Int, val weighed: Int, val slope: Double)
            var best: Fit? = null
            var bestScore = Double.POSITIVE_INFINITY

            for (window in WINDOWS) {
                val start = today.minusDays(window.toLong())
                val inWindow = days.filter { it.isComplete && !it.date.isBefore(start) && it.date.isBefore(today) }
                if (inWindow.size < MINIMUM_COMPLETE_DAYS) continue

                // One point a day: several weigh-ins on a day are one measurement of it.
                val points = weighIns
                    .filter { !it.date.isBefore(start) && !it.date.isAfter(today) }
                    .groupBy { it.date }
                    .map { (date, readings) -> ChronoUnit.DAYS.between(start, date).toDouble() to readings.map { it.kg }.average() }
                    .sortedBy { it.first }
                if (points.size < MINIMUM_WEIGH_IN_DAYS) continue
                val firstX = points.first().first
                val lastX = points.last().first
                if (lastX - firstX < max(14.0, window * MINIMUM_WEIGHT_SPAN)) continue

                // Intake and weight have to be about the same days: only the diary between
                // the first weigh-in and the last counts, and it has to cover those days.
                val complete = inWindow.filter { ChronoUnit.DAYS.between(start, it.date).toDouble() in firstX..lastX }
                if (complete.size < MINIMUM_COMPLETE_DAYS || complete.size < (lastX - firstX + 1) * MINIMUM_COVERAGE) continue

                val n = points.size.toDouble()
                val meanX = points.sumOf { it.first } / n
                val meanY = points.sumOf { it.second } / n
                val spreadX = points.sumOf { (it.first - meanX) * (it.first - meanX) }
                if (spreadX <= 0) continue
                val slope = points.sumOf { (it.first - meanX) * (it.second - meanY) } / spreadX
                val residual = points.sumOf { (x, y) ->
                    val off = y - (meanY + slope * (x - meanX))
                    off * off
                }
                // With too few points to see the scatter, a day-to-day swing of half a kilo is assumed.
                val scatter = if (points.size > 2) max(residual / (n - 2), 0.15 * 0.15) else 0.5 * 0.5
                val slopeError = sqrt(scatter / spreadX)

                val intakes = complete.map { it.calories.toDouble() }
                val intake = intakes.average()
                val intakeSpread = intakes.sumOf { (it - intake) * (it - intake) } / max(1, intakes.size - 1)
                val intakeError = sqrt(intakeSpread / intakes.size)

                val tdee = intake - slope * GoalEnergyMath.KILOCALORIES_PER_KILOGRAM
                val slopeKcal = slopeError * GoalEnergyMath.KILOCALORIES_PER_KILOGRAM
                val error = sqrt(intakeError * intakeError + slopeKcal * slopeKcal)
                val drift = window * DRIFT_PER_DAY
                val score = sqrt(error * error + drift * drift)
                if (score < bestScore) {
                    bestScore = score
                    best = Fit(tdee, error, window, complete.size, points.size, slope)
                }
            }

            val fit = best ?: return null
            if (fit.error > LARGEST_MARGIN_FROM_DATA) return null
            // A figure this far from the formula means the diary or the scale is off, not the person.
            if (fit.tdee / formulaCalories !in 0.6..1.7) return null

            // Two estimates of one thing, each weighed by how sure it is.
            val formulaError = formulaCalories * FORMULA_SPREAD
            val dataWeight = 1 / (fit.error * fit.error)
            val formulaWeight = 1 / (formulaError * formulaError)
            val combined = (fit.tdee * dataWeight + formulaCalories * formulaWeight) / (dataWeight + formulaWeight)
            val margin = sqrt(1 / (dataWeight + formulaWeight))

            fun toTens(value: Double): Int = (value / 10).roundToInt() * 10
            return EmpiricalMaintenance(
                calories = toTens(combined),
                caloriesFromDataAlone = toTens(fit.tdee),
                margin = max(10, toTens(margin)),
                windowDays = fit.window,
                completeDays = fit.complete,
                weighInDays = fit.weighed,
                weeklyChangeKg = (fit.slope * 7 * 100).roundToInt() / 100.0,
            )
        }

        /** From an evidence pack already built for a goal calculation. */
        fun estimate(evidence: GoalEvidence, formulaCalories: Double, today: LocalDate = evidence.endDate.plusDays(1)): EmpiricalMaintenance? =
            estimate(
                days = evidence.nutritionDays.map { Day(it.date, it.calories, it.completeness == NutritionDayCompleteness.LIKELY_COMPLETE) },
                weighIns = evidence.weights.map { WeighIn(it.date, it.weightKg) },
                formulaCalories = formulaCalories,
                today = today,
            )

        /** A date before the first saved change has no genuine update time. Estimate it
         * with the measurements available then and the current profile settings. */
        fun reconstructedCalories(
            date: LocalDate, profile: UserProfile, foods: List<FoodEntry>,
            weights: List<WeightEntry>, bodyFat: List<BodyFatEntry>, zone: ZoneId = ZoneId.systemDefault()
        ): Int {
            val end = date.plusDays(1).atStartOfDay(zone).toInstant()
            val readings = weights.filter { it.date < end }
            val prior = profile.copy(
                weightKg = readings.maxByOrNull { it.date }?.weightKg ?: profile.weightKg,
                bodyFatPercentage = if (bodyFat.isEmpty()) profile.bodyFatPercentage
                    else bodyFat.filter { it.date < end }.maxByOrNull { it.date }?.bodyFatFraction
            )
            return estimate(prior, foods, readings, date, zone)?.calories ?: prior.maintenanceBreakdown.maintenanceCalories
        }

        /** From the diary and the weight history, with the same idea of a complete diary
         *  day as the goal evidence. */
        fun estimate(
            profile: UserProfile,
            foods: List<FoodEntry>,
            weights: List<WeightEntry>,
            today: LocalDate = LocalDate.now(),
            zone: ZoneId = ZoneId.systemDefault(),
        ): EmpiricalMaintenance? {
            val evidence = GoalEvidenceBuilder.build(profile, foods, weights, emptyList(), emptyList(), emptyList(), emptyList(), today, zone)
            return estimate(
                days = evidence.nutritionDays.map { Day(it.date, it.calories, it.completeness == NutritionDayCompleteness.LIKELY_COMPLETE) },
                // Today's weigh-in counts; the evidence pack's own list stops at yesterday for some uses.
                weighIns = weights.map { WeighIn(it.date.atZone(zone).toLocalDate(), it.weightKg) },
                formulaCalories = profile.tdee,
                today = today,
            )
        }
    }
}
