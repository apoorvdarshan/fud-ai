package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.GoalEnergyMath
import com.apoorvdarshan.calorietracker.models.WeightGoal
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * The calorie deficit (or surplus) of a period, added up day by day. Fat loss follows the
 * total, not any one day: about 7,700 kcal for a kilogram. Only days with something logged
 * count; a day with nothing in the diary is not a day of eating nothing. Kept in step with
 * the iOS app's `CumulativeEnergyBalance`.
 */
data class CumulativeEnergyBalance(
    /** Maintenance minus intake, summed up to and including each day. Positive is a deficit. */
    val points: List<Pair<LocalDate, Int>>,
    /** Average maintenance across the logged days. */
    val maintenance: Int,
    /** Deficit still needed to get from the current weight to the goal weight; null without
     *  a goal weight, when maintaining, or once it is reached. */
    val remainingToGoal: Int?,
) {
    /** Positive is a deficit, negative a surplus. */
    val total: Int get() = points.lastOrNull()?.second ?: 0

    /** What the total amounts to in body fat. Signed like [total]. */
    val equivalentKg: Double get() = equivalentKg(total)
    val daysCounted: Int get() = points.size

    /** Days from the first logged day to the last, at least 1 so a chart has a width to share. */
    private val spanDays: Long
        get() = maxOf(1L, (points.lastOrNull()?.first?.toEpochDay() ?: 0L) - (points.firstOrNull()?.first?.toEpochDay() ?: 0L))

    /**
     * Where the day at [index] sits across a chart [width] wide: by its date, so days with
     * nothing logged leave their gap. A single day sits in the middle.
     */
    fun xOf(index: Int, width: Float): Float {
        if (points.size < 2) return width / 2f
        val first = points.first().first.toEpochDay()
        return ((points[index].first.toEpochDay() - first).toDouble() / spanDays * width).toFloat()
    }

    /** The logged day nearest [date] (the earlier one on a tie); null without any. */
    fun indexNearest(date: LocalDate): Int? = indexNearestEpochDay(date.toEpochDay().toDouble())

    /** The logged day nearest [x] on a chart [width] wide, placed as [xOf] places them. */
    fun indexNearest(x: Float, width: Float): Int? {
        if (points.isEmpty()) return null
        if (points.size < 2 || width <= 0f) return 0
        val fraction = (x / width).toDouble().coerceIn(0.0, 1.0)
        return indexNearestEpochDay(points.first().first.toEpochDay() + fraction * spanDays)
    }

    private fun indexNearestEpochDay(day: Double): Int? {
        if (points.isEmpty()) return null
        // Points are in date order: find the first on or after the day, then compare it
        // with the one before.
        var low = 0
        var high = points.size
        while (low < high) {
            val mid = (low + high) / 2
            if (points[mid].first.toEpochDay() < day) low = mid + 1 else high = mid
        }
        if (low == 0) return 0
        if (low == points.size) return points.size - 1
        val before = day - points[low - 1].first.toEpochDay()
        val after = points[low].first.toEpochDay() - day
        return if (after < before) low else low - 1
    }

    companion object {
        /** What a running total amounts to in body fat. Signed like the total. */
        fun equivalentKg(total: Int): Double = total / GoalEnergyMath.KILOCALORIES_PER_KILOGRAM

        fun build(
            dailyCalories: List<Pair<LocalDate, Int>>,
            maintenance: Int,
            goal: WeightGoal,
            currentKg: Double?,
            goalKg: Double?,
            maintenanceByDay: Map<LocalDate, Int> = emptyMap(),
        ): CumulativeEnergyBalance {
            var running = 0
            var sum = 0
            val points = dailyCalories.filter { it.second > 0 }.sortedBy { it.first }.map { (date, calories) ->
                val estimate = maintenanceByDay[date] ?: maintenance
                sum += estimate
                running += estimate - calories
                date to running
            }
            val kgToGo = when {
                currentKg == null || goalKg == null -> null
                goal == WeightGoal.LOSE -> currentKg - goalKg
                goal == WeightGoal.GAIN -> goalKg - currentKg
                else -> null
            }
            val remaining = kgToGo?.takeIf { it > 0 }?.let { (it * GoalEnergyMath.KILOCALORIES_PER_KILOGRAM).roundToInt() }
            return CumulativeEnergyBalance(points, if (points.isEmpty()) maintenance else sum / points.size, remaining)
        }
    }
}
