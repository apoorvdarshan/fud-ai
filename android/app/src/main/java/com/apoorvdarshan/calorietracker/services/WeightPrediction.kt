package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.GoalEnergyMath
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * When the next whole kilogram or pound comes off (or goes on), and when the goal weight is
 * reached, from logged food, weigh-ins and maintenance. The rules and shared test cases are in
 * shared/weight-forecast; the iOS app's `WeightPrediction` follows the same rules.
 */
object WeightPrediction {
    const val POUNDS_PER_KILOGRAM = 2.20462
    const val INTAKE_WINDOW_DAYS = 21
    const val MINIMUM_INTAKE_DAYS = 7
    const val WEIGHT_WINDOW_DAYS = 60
    const val MINIMUM_WEIGH_IN_DAYS = 2
    const val TREND_WINDOW_DAYS = 21
    const val TREND_MINIMUM_POINTS = 3
    const val TREND_MINIMUM_SPAN_DAYS = 7
    const val STEADY_KILOCALORIES = 50.0
    const val HORIZON_DAYS = 730
    private const val KCAL_PER_KG = GoalEnergyMath.KILOCALORIES_PER_KILOGRAM

    data class Inputs(
        val days: List<EmpiricalMaintenance.Day>,
        val weighIns: List<EmpiricalMaintenance.WeighIn>,
        /** Maintenance at the current weight, kcal a day, and how far off it may be. */
        val maintenance: Double,
        val maintenanceMargin: Double,
        val activityFactor: Double,
        val goal: WeightGoal,
        val goalKg: Double?,
        val usesPounds: Boolean,
    )

    /** A weight the forecast reaches, as days from today. Null where it is not reached. */
    data class Target(val kg: Double, val isGoal: Boolean, val days: Int?, val earliest: Int?, val latest: Int?)

    sealed interface GoalStatus {
        data object None : GoalStatus
        data object Reached : GoalStatus
        data object Away : GoalStatus
        data class OnTrack(val days: Int, val earliest: Int?, val latest: Int?) : GoalStatus
        data object LevelsOff : GoalStatus
        data object BeyondHorizon : GoalStatus
    }

    data class Forecast(
        val completeDays: Int,
        val weighInDays: Int,
        /** The day of the last weigh-in, where the curve starts. */
        val startDate: LocalDate,
        val startKg: Double,
        val todayKg: Double,
        /** Days from the last weigh-in to today. */
        val todayOffset: Int,
        val dailyBalance: Double,
        /** The daily balance's uncertainty: the range uses `dailyBalance ± margin`. */
        val margin: Double,
        /** Kcal a day that maintenance moves for each kilogram of weight. */
        val slope: Double,
        val levelOffKg: Double,
        /** −1 losing, 1 gaining, 0 holding steady. */
        val direction: Int,
        val next: Target?,
        val goal: GoalStatus,
    ) {
        /** Weight [daysFromToday] days from today, with the balance moved by [marginShift] margins. */
        fun weight(daysFromToday: Double, marginShift: Double = 0.0): Double {
            val balance = dailyBalance + marginShift * margin
            val t = todayOffset + daysFromToday
            return startKg + (balance / slope) * (1 - exp(-slope * t / KCAL_PER_KG))
        }
    }

    sealed interface Result {
        data class Locked(val completeDays: Int, val weighInDays: Int) : Result
        data class Ready(val forecast: Forecast) : Result
    }

    val Result.forecast: Forecast? get() = (this as? Result.Ready)?.forecast

    fun compute(inputs: Inputs, today: LocalDate = LocalDate.now()): Result {
        val intake = inputs.days.filter { day ->
            val ago = ChronoUnit.DAYS.between(day.date, today)
            day.isComplete && ago in 1..INTAKE_WINDOW_DAYS.toLong()
        }.map { it.calories.toDouble() }

        // x is days relative to today: −3 is three days ago.
        val points = inputs.weighIns
            .filter { ChronoUnit.DAYS.between(it.date, today) in 0..WEIGHT_WINDOW_DAYS.toLong() }
            .groupBy { it.date }
            .map { (date, readings) -> -ChronoUnit.DAYS.between(date, today).toDouble() to readings.map { it.kg }.average() }
            .sortedBy { it.first }
        if (intake.size < MINIMUM_INTAKE_DAYS || points.size < MINIMUM_WEIGH_IN_DAYS) {
            return Result.Locked(intake.size, points.size)
        }
        val last = points.last()

        val n = intake.size.toDouble()
        val mean = intake.sum() / n
        val variance = intake.sumOf { (it - mean) * (it - mean) } / (n - 1)
        val intakeError = sqrt(variance / n)

        val trend = points.filter { it.first >= -TREND_WINDOW_DAYS.toDouble() }
        val startKg = if (trend.size >= TREND_MINIMUM_POINTS && trend.last().first - trend.first().first >= TREND_MINIMUM_SPAN_DAYS) {
            val count = trend.size.toDouble()
            val meanX = trend.sumOf { it.first } / count
            val meanY = trend.sumOf { it.second } / count
            val spread = trend.sumOf { (it.first - meanX) * (it.first - meanX) }
            val slope = trend.sumOf { (it.first - meanX) * (it.second - meanY) } / spread
            meanY + slope * (last.first - meanX)
        } else {
            last.second
        }

        val slope = 10 * inputs.activityFactor
        val balance = mean - inputs.maintenance
        val margin = sqrt(intakeError * intakeError + inputs.maintenanceMargin * inputs.maintenanceMargin)
        val todayOffset = (-last.first).toInt()
        val todayKg = startKg + (balance / slope) * (1 - exp(-slope * todayOffset / KCAL_PER_KG))
        val direction = when {
            abs(balance) < STEADY_KILOCALORIES -> 0
            balance > 0 -> 1
            else -> -1
        }

        fun crossing(target: Double, balance: Double): Int? {
            val reach = balance / slope
            val gap = target - startKg
            if (balance == 0.0 || gap * balance <= 0 || abs(gap) >= abs(reach)) return null
            val t = -(KCAL_PER_KG / slope) * ln(1 - gap / reach)
            val day = ceil(t - 1e-9).toInt()
            if (day - todayOffset > HORIZON_DAYS) return null
            return max(1, day - todayOffset)
        }

        fun dates(target: Double): Triple<Int?, Int?, Int?> {
            val fast = balance + direction * margin
            val slow = balance - direction * margin
            return Triple(
                crossing(target, balance),
                crossing(target, fast),
                if (slow * direction > 0) crossing(target, slow) else null,
            )
        }

        val goalKg = inputs.goalKg
        val towardGoal = goalKg != null && when (inputs.goal) {
            WeightGoal.LOSE -> direction < 0 && goalKg < todayKg
            WeightGoal.GAIN -> direction > 0 && goalKg > todayKg
            WeightGoal.MAINTAIN -> false
        }

        val next = if (direction == 0) null else {
            val factor = if (inputs.usesPounds) POUNDS_PER_KILOGRAM else 1.0
            val shown = floor(todayKg * factor + 0.5) + direction
            var target = shown / factor
            var isGoal = false
            if (towardGoal && goalKg != null && (target - goalKg) * direction > 0) {
                target = goalKg
                isGoal = true
            }
            val (days, earliest, latest) = dates(target)
            Target(target, isGoal, days, earliest, latest)
        }

        val goal: GoalStatus = when {
            goalKg == null || inputs.goal == WeightGoal.MAINTAIN -> GoalStatus.None
            if (inputs.goal == WeightGoal.LOSE) todayKg <= goalKg else todayKg >= goalKg -> GoalStatus.Reached
            !towardGoal -> GoalStatus.Away
            else -> {
                val (days, earliest, latest) = dates(goalKg)
                when {
                    days != null -> GoalStatus.OnTrack(days, earliest, latest)
                    abs(goalKg - startKg) >= abs(balance / slope) -> GoalStatus.LevelsOff
                    else -> GoalStatus.BeyondHorizon
                }
            }
        }

        return Result.Ready(
            Forecast(
                completeDays = intake.size,
                weighInDays = points.size,
                startDate = today.minusDays(todayOffset.toLong()),
                startKg = startKg,
                todayKg = todayKg,
                todayOffset = todayOffset,
                dailyBalance = balance,
                margin = margin,
                slope = slope,
                levelOffKg = startKg + balance / slope,
                direction = direction,
                next = next,
                goal = goal,
            )
        )
    }

    /** The forecast now, and how many days its goal date moved since the forecast a week ago
     *  ([goalShiftDays] positive: later; null without a goal date then and now). */
    data class Summary(val result: Result, val goalShiftDays: Int?)

    fun summary(
        profile: UserProfile,
        foods: List<FoodEntry>,
        weights: List<WeightEntry>,
        usesPounds: Boolean,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Summary {
        val result = make(profile, foods, weights, usesPounds, today, zone)
        val days = (result.forecast?.goal as? GoalStatus.OnTrack)?.days ?: return Summary(result, null)
        // make leaves out anything logged after that day.
        val earlier = make(profile, foods, weights, usesPounds, today.minusDays(7), zone)
        val earlierDays = (earlier.forecast?.goal as? GoalStatus.OnTrack)?.days ?: return Summary(result, null)
        // Both counted from their own today, which are 7 days apart.
        return Summary(result, days + 7 - earlierDays)
    }

    fun make(
        profile: UserProfile,
        foods: List<FoodEntry>,
        weights: List<WeightEntry>,
        usesPounds: Boolean,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Result {
        val evidence = GoalEvidenceBuilder.build(profile, foods, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), today, zone)
        val days = evidence.nutritionDays.map {
            EmpiricalMaintenance.Day(it.date, it.calories, it.completeness == NutritionDayCompleteness.LIKELY_COMPLETE)
        }
        val weighIns = weights.map { EmpiricalMaintenance.WeighIn(it.date.atZone(zone).toLocalDate(), it.weightKg) }
            .filter { !it.date.isAfter(today) }
        val measured = EmpiricalMaintenance.estimate(days, weighIns, profile.tdee, today)
        val maintenance = measured?.calories?.toDouble() ?: (profile.planMaintenance ?: profile.tdee.toInt()).toDouble()
        val margin = measured?.margin?.toDouble() ?: (maintenance * EmpiricalMaintenance.FORMULA_SPREAD)
        return compute(
            Inputs(
                days = days,
                weighIns = weighIns,
                maintenance = maintenance,
                maintenanceMargin = margin,
                activityFactor = profile.activityLevel.multiplier,
                goal = profile.goal,
                goalKg = profile.goalWeightKg,
                usesPounds = usesPounds,
            ),
            today,
        )
    }
}
