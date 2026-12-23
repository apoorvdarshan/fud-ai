package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.GoalEnergyMath
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.exp

/**
 * The smooth line over the weigh-ins in Progress. The rules and shared test cases are in
 * shared/weight-trend; the iOS app's `WeightTrendLine` follows the same rules.
 */
object WeightTrendLine {
    private const val SMOOTHING_DAYS = 7.0
    private const val REACH_DAYS = 21
    private const val MINIMUM_POINTS = 5
    private const val MINIMUM_SPAN_DAYS = 14
    private const val WEEKLY_WINDOW_DAYS = 21L
    private const val WEEKLY_MINIMUM_POINTS = 3
    private const val WEEKLY_MINIMUM_SPAN_DAYS = 7

    /** [date] is the day's last weigh-in. */
    data class Point(val date: Instant, val kg: Double)

    private class Day(val x: Double, val y: Double, val last: Instant)
    private class Fit(val value: Double, val slope: Double)

    /** The trend on every day with a weigh-in, oldest first; empty from too little data. */
    fun line(weights: List<WeightEntry>, zone: ZoneId = ZoneId.systemDefault()): List<Point> {
        val days = days(weights, zone)
        if (days.size < MINIMUM_POINTS || days.last().x - days.first().x < MINIMUM_SPAN_DAYS) return emptyList()
        var first = 0
        var end = 0
        return days.map { day ->
            while (day.x - days[first].x > REACH_DAYS) first++
            while (end < days.size && days[end].x - day.x <= REACH_DAYS) end++
            val fit = fit(days.subList(first, end), day.x) { x ->
                val away = (x - day.x) / SMOOTHING_DAYS
                exp(-0.5 * away * away)
            }
            Point(day.last, fit.value)
        }
    }

    /** What the scale did over the last three weeks, in kilograms a week. */
    fun weeklyChangeKg(
        weights: List<WeightEntry>, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()
    ): Double? {
        val start = today.minusDays(WEEKLY_WINDOW_DAYS)
        val days = days(weights.filter { it.date.atZone(zone).toLocalDate() in start..today }, zone)
        if (days.size < WEEKLY_MINIMUM_POINTS || days.last().x - days.first().x < WEEKLY_MINIMUM_SPAN_DAYS) return null
        return fit(days, 0.0) { 1.0 }.slope * 7
    }

    /** One point a day, its average, oldest first. */
    private fun days(weights: List<WeightEntry>, zone: ZoneId): List<Day> =
        weights.groupBy { it.date.atZone(zone).toLocalDate() }.map { (day, entries) ->
            Day(day.toEpochDay().toDouble(), entries.sumOf { it.weightKg } / entries.size, entries.maxOf { it.date })
        }.sortedBy { it.x }

    /** The weighted least-squares line's value at [at], and its slope. */
    private fun fit(points: List<Day>, at: Double, weight: (Double) -> Double): Fit {
        // Counted from [at], so the large day numbers don't cost any precision.
        val total = points.sumOf { weight(it.x) }
        val meanX = points.sumOf { weight(it.x) * (it.x - at) } / total
        val meanY = points.sumOf { weight(it.x) * it.y } / total
        val spread = points.sumOf { weight(it.x) * (it.x - at - meanX) * (it.x - at - meanX) }
        if (spread < 1e-9) return Fit(meanY, 0.0)
        val slope = points.sumOf { weight(it.x) * (it.x - at - meanX) * (it.y - meanY) } / spread
        return Fit(meanY - slope * meanX, slope)
    }
}

/**
 * Today's weigh-in moved away from the goal, and the food since the last one explains at most
 * half of it. What is left is water, and people give up over it. The rules are in
 * shared/weight-trend too.
 */
data class WeightJump(
    val changeKg: Double,
    /** Days since the weigh-in it is compared with. */
    val days: Int,
    /** The food points the other way: under maintenance for a gain, over it for a loss. */
    val foodOpposes: Boolean,
) {
    companion object {
        private const val LONGEST_GAP_DAYS = 7
        private const val MINIMUM_KG = 0.5
        /** A bigger change is more likely another scale or a typo, and may be a health problem. */
        private const val LARGEST_SHARE = 0.03
        private const val KCAL_PER_KG = GoalEnergyMath.KILOCALORIES_PER_KILOGRAM

        /** [calories]: what was eaten on each day from the earlier weigh-in's to yesterday, null for
         *  a day whose diary is not complete. */
        fun check(
            fromKg: Double, toKg: Double, calories: List<Int?>, maintenance: Double, margin: Double, goal: WeightGoal
        ): WeightJump? {
            val eaten = calories.filterNotNull()
            if (!isSudden(fromKg, toKg, calories.size, goal) || eaten.size < calories.size) return null
            val change = toKg - fromKg
            val food = (if (change > 0) 1 else -1) * eaten.sumOf { it - maintenance } / KCAL_PER_KG
            if (food + margin * eaten.size / KCAL_PER_KG > abs(change) / 2) return null
            return WeightJump(change, eaten.size, foodOpposes = food <= 0)
        }

        private fun isSudden(fromKg: Double, toKg: Double, days: Int, goal: WeightGoal): Boolean {
            val change = toKg - fromKg
            if (days !in 1..LONGEST_GAP_DAYS || abs(change) < MINIMUM_KG - 1e-9 || abs(change) > fromKg * LARGEST_SHARE + 1e-9) return false
            return when (goal) {
                WeightGoal.LOSE -> change > 0
                WeightGoal.GAIN -> change < 0
                WeightGoal.MAINTAIN -> true
            }
        }

        fun make(
            profile: UserProfile,
            foods: List<FoodEntry>,
            weights: List<WeightEntry>,
            today: LocalDate = LocalDate.now(),
            zone: ZoneId = ZoneId.systemDefault(),
        ): WeightJump? {
            fun day(entry: WeightEntry) = entry.date.atZone(zone).toLocalDate()
            val latest = weights.filter { day(it) == today }.maxByOrNull { it.date } ?: return null
            val earlier = weights.filter { day(it) < today }.maxByOrNull { it.date } ?: return null
            val gap = ChronoUnit.DAYS.between(day(earlier), today).toInt()
            // The diary is only read when the scale has something to explain.
            if (!isSudden(earlier.weightKg, latest.weightKg, gap, profile.goal)) return null
            val basis = WeightPrediction.basis(profile, foods, weights, today, zone)
            val logged = basis.days.associateBy { it.date }
            val calories = (gap downTo 1).map { ago -> logged[today.minusDays(ago.toLong())]?.takeIf { it.isComplete }?.calories }
            return check(earlier.weightKg, latest.weightKg, calories, basis.maintenance, basis.margin, profile.goal)
        }
    }
}
