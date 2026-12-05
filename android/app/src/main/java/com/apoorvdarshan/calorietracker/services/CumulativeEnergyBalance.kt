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
    /** The maintenance each day is measured against. */
    val maintenance: Int,
    /** Deficit still needed to get from the current weight to the goal weight; null without
     *  a goal weight, when maintaining, or once it is reached. */
    val remainingToGoal: Int?,
) {
    /** Positive is a deficit, negative a surplus. */
    val total: Int get() = points.lastOrNull()?.second ?: 0

    /** What the total amounts to in body fat. Signed like [total]. */
    val equivalentKg: Double get() = total / GoalEnergyMath.KILOCALORIES_PER_KILOGRAM
    val daysCounted: Int get() = points.size

    companion object {
        fun build(
            dailyCalories: List<Pair<LocalDate, Int>>,
            maintenance: Int,
            goal: WeightGoal,
            currentKg: Double?,
            goalKg: Double?,
        ): CumulativeEnergyBalance {
            var running = 0
            val points = dailyCalories.filter { it.second > 0 }.sortedBy { it.first }.map { (date, calories) ->
                running += maintenance - calories
                date to running
            }
            val kgToGo = when {
                currentKg == null || goalKg == null -> null
                goal == WeightGoal.LOSE -> currentKg - goalKg
                goal == WeightGoal.GAIN -> goalKg - currentKg
                else -> null
            }
            val remaining = kgToGo?.takeIf { it > 0 }?.let { (it * GoalEnergyMath.KILOCALORIES_PER_KILOGRAM).roundToInt() }
            return CumulativeEnergyBalance(points, maintenance, remaining)
        }
    }
}
