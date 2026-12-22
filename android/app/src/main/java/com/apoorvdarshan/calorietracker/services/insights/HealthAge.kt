package com.apoorvdarshan.calorietracker.services.insights

import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.Gender
import kotlin.math.abs
import kotlin.math.floor

/**
 * What the health age estimate reads. Optional values are null when unknown, and a number
 * that is not a real measurement (negative, NaN, infinite) counts as unknown too.
 */
data class HealthAgeInput(
    /** The whole number of years the app already shows for the profile. */
    val ageYears: Int,
    val sex: Gender,
    val heightCm: Double,
    val weightKg: Double,
    val activityLevel: ActivityLevel,
    /** 0 to 1, like the profile and the body fat entries. */
    val bodyFatFraction: Double? = null,
    val startWeightKg: Double? = null,
    val workoutMinutesPerWeek: Double? = null,
    val stepsPerDay: Double? = null,
    /** The unrounded diet quality period score, 0 to 100. */
    val dietQualityScore: Double? = null,
    /** Average intake on logged days divided by the daily goal. */
    val waterGoalRatio: Double? = null,
    /** They train without logging it here, so few workouts or steps say nothing against the
     *  stated activity level. */
    val trainsOutsideApp: Boolean = false
)

enum class HealthAgeUnavailableReason(val key: String) {
    UNDER_18("under18"),
    MISSING_BODY("missingBody")
}

enum class HealthAgeWeightSource(val key: String) {
    BMI("bmi"),
    BODY_FAT("bodyFat")
}

enum class HealthAgeActivitySource(val key: String) {
    ACTIVITY_LEVEL("activityLevel"),
    WORKOUTS("workouts"),
    STEPS("steps")
}

sealed interface HealthAgeResult {
    data class Unavailable(val reason: HealthAgeUnavailableReason) : HealthAgeResult

    /**
     * Every number is as displayed: years rounded to one decimal (halves away from zero),
     * [wholeYears] to the whole year (halves up). Negative years are younger.
     */
    data class Estimate(
        val healthAge: Double,
        val wholeYears: Int,
        val difference: Double,
        val bmi: Double,
        val totalYears: Double,
        val weightYears: Double,
        val weightSource: HealthAgeWeightSource,
        val activityYears: Double,
        val activitySource: HealthAgeActivitySource,
        val dietYears: Double,
        val dietUsed: Boolean,
        val waterYears: Double,
        val waterUsed: Boolean,
        /** The part of the estimate the weight change since the first weigh-in explains;
         *  null without a starting weight. */
        val sinceStartYears: Double?
    ) : HealthAgeResult
}

/**
 * The health age estimate: age plus years for weight, activity, diet and water. The rules
 * are the contract in shared/health-insights/README.md and
 * scripts/health_insights_reference.py, which the iOS app implements too; change them there
 * first. Pure: no storage, no UI. Not a medical assessment, and the app says so beside it.
 */
object HealthAge {
    const val MIN_ADULT_AGE = 18
    const val MIN_TOTAL_YEARS = -8.0
    const val MAX_TOTAL_YEARS = 12.0

    /** A logged signal can be at most this much worse than the stated activity level. */
    const val ACTIVITY_LEVEL_CREDIT = 1.0
    const val DIET_YEARS_PER_POINT = 0.06

    private class Anchor(val x: Double, val years: Double)

    private fun curve(vararg points: Pair<Double, Double>): List<Anchor> = points.map { Anchor(it.first, it.second) }

    private val bmiCurve = curve(
        15.0 to 4.0, 17.0 to 2.0, 18.5 to 0.5, 20.0 to 0.0, 25.0 to 0.0, 27.5 to 1.0,
        30.0 to 2.5, 35.0 to 5.0, 40.0 to 8.0, 45.0 to 10.0
    )
    private val bodyFatMale = curve(5.0 to 0.0, 20.0 to 0.0, 25.0 to 1.0, 30.0 to 2.5, 35.0 to 5.0, 40.0 to 8.0)
    private val bodyFatFemale = curve(12.0 to 0.0, 30.0 to 0.0, 35.0 to 1.0, 40.0 to 2.5, 45.0 to 5.0, 50.0 to 8.0)
    private val workoutMinutes = curve(0.0 to 2.0, 60.0 to 0.5, 150.0 to -1.5, 300.0 to -3.0, 450.0 to -3.5)
    private val steps = curve(2000.0 to 2.0, 4000.0 to 0.5, 7000.0 to -1.5, 10000.0 to -3.0, 12500.0 to -3.5)
    private val water = curve(0.25 to 0.5, 0.5 to 0.0, 1.0 to -0.5)

    private fun activityLevelYears(level: ActivityLevel): Double = when (level) {
        ActivityLevel.SEDENTARY -> 1.5
        ActivityLevel.LIGHT -> 0.0
        ActivityLevel.MODERATE -> -1.0
        ActivityLevel.ACTIVE -> -2.0
        ActivityLevel.VERY_ACTIVE -> -2.5
        ActivityLevel.EXTRA_ACTIVE -> -2.5
    }

    /** Piecewise linear through the anchors and flat beyond the ends. */
    private fun interpolate(x: Double, anchors: List<Anchor>): Double {
        if (x <= anchors.first().x) return anchors.first().years
        for (index in 1 until anchors.size) {
            val from = anchors[index - 1]
            val to = anchors[index]
            if (x <= to.x) return from.years + (to.years - from.years) * (x - from.x) / (to.x - from.x)
        }
        return anchors.last().years
    }

    /** One decimal, halves away from zero; never returns -0.0. */
    fun round1(x: Double): Double {
        val value = floor(abs(x) * 10 + 0.5) / 10
        return if (x < 0 && value != 0.0) -value else value
    }

    fun roundHalfUp(x: Double): Int = floor(x + 0.5).toInt()

    fun bmi(weightKg: Double, heightCm: Double): Double {
        val meters = heightCm / 100.0
        return weightKg / (meters * meters)
    }

    /** A logged signal: null when unknown, negative or not a number, which no log can produce. */
    private fun Double?.known(): Double? = this?.takeIf { it.isFinite() && it >= 0.0 }

    fun estimate(input: HealthAgeInput): HealthAgeResult {
        val age = input.ageYears.toDouble()
        if (age < MIN_ADULT_AGE) return HealthAgeResult.Unavailable(HealthAgeUnavailableReason.UNDER_18)
        val height = input.heightCm
        val weight = input.weightKg
        if (!(height.isFinite() && weight.isFinite() && height > 0 && weight > 0)) {
            return HealthAgeResult.Unavailable(HealthAgeUnavailableReason.MISSING_BODY)
        }
        val bmi = bmi(weight, height)
        var weightYears = interpolate(bmi, bmiCurve)
        var weightSource = HealthAgeWeightSource.BMI
        val fat = input.bodyFatFraction
        // A lean build lifts the penalty a high BMI would give.
        if (fat != null && bmi >= 25 && fat >= 0.02 && fat <= 0.70) {
            val male = interpolate(fat * 100, bodyFatMale)
            val female = interpolate(fat * 100, bodyFatFemale)
            val fatYears = when (input.sex) {
                Gender.MALE -> male
                Gender.FEMALE -> female
                Gender.OTHER -> (male + female) / 2
            }
            if (fatYears < weightYears) {
                weightYears = fatYears
                weightSource = HealthAgeWeightSource.BODY_FAT
            }
        }

        val stated = activityLevelYears(input.activityLevel)
        var activityYears = stated
        var activitySource = HealthAgeActivitySource.ACTIVITY_LEVEL
        val workoutYears = input.workoutMinutesPerWeek.known()?.let { interpolate(it, workoutMinutes) }
        val stepYears = input.stepsPerDay.known()?.let { interpolate(it, steps) }
        // The better (lower) logged signal; workouts win a tie.
        val best: Pair<Double, HealthAgeActivitySource>? = when {
            workoutYears != null && (stepYears == null || workoutYears <= stepYears) ->
                workoutYears to HealthAgeActivitySource.WORKOUTS
            stepYears != null -> stepYears to HealthAgeActivitySource.STEPS
            else -> null
        }
        if (best != null) {
            val credit = if (input.trainsOutsideApp) 0.0 else ACTIVITY_LEVEL_CREDIT
            if (best.first <= stated + credit) {
                activityYears = best.first
                activitySource = best.second
            } else {
                activityYears = stated + credit
            }
        }

        val diet = input.dietQualityScore.known()
        val dietYears = if (diet != null) (50.0 - diet) * DIET_YEARS_PER_POINT else 0.0
        val waterRatio = input.waterGoalRatio.known()
        val waterYears = if (waterRatio != null) interpolate(waterRatio, water) else 0.0

        val total = maxOf(MIN_TOTAL_YEARS, minOf(MAX_TOTAL_YEARS, weightYears + activityYears + dietYears + waterYears))
        val value = maxOf(MIN_ADULT_AGE.toDouble(), age + total)
        val start = input.startWeightKg.known()?.takeIf { it > 0 }
        val sinceStart = start?.let { round1(interpolate(bmi, bmiCurve) - interpolate(bmi(it, height), bmiCurve)) }
        return HealthAgeResult.Estimate(
            healthAge = round1(value),
            wholeYears = roundHalfUp(value),
            difference = round1(value - age),
            bmi = round1(bmi),
            totalYears = round1(total),
            weightYears = round1(weightYears),
            weightSource = weightSource,
            activityYears = round1(activityYears),
            activitySource = activitySource,
            dietYears = round1(dietYears),
            dietUsed = diet != null,
            waterYears = round1(waterYears),
            waterUsed = waterRatio != null,
            sinceStartYears = sinceStart
        )
    }
}