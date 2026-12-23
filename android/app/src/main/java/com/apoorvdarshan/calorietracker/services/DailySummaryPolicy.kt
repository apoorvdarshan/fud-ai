package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.EnergyUnit
import kotlin.math.roundToInt

enum class CalorieBalanceDirection {
    DEFICIT,
    SURPLUS,
    BALANCED
}

internal data class DailyCalorieBalance(
    val eatenCalories: Int,
    val burnedCalories: Int,
    val differenceCalories: Int,
    val direction: CalorieBalanceDirection
)

/** Today's food against the goals, as the Daily Summary shows it. Energy is in the person's unit. */
internal data class DailySummaryLeft(
    val eatenEnergy: Int,
    val energyGoal: Int,
    val energyLeft: Int,
    /** Null when the summary shouldn't mention protein. */
    val proteinLeft: Int?
)

/** Pure nightly-summary math, separated from Android/Health Connect for JVM tests. */
internal object DailySummaryPolicy {
    fun resolveBurnedCalories(
        measuredTotalCalories: Int?,
        externalActiveCalories: Int,
        profileBmrCalories: Int?
    ): Int? {
        measuredTotalCalories?.takeIf { it > 0 }?.let { return it }
        val bmr = profileBmrCalories?.takeIf { it > 0 } ?: return null
        val active = externalActiveCalories.takeIf { it > 0 } ?: return null
        return bmr + active
    }

    fun balance(eatenCalories: Int, burnedCalories: Int): DailyCalorieBalance {
        val eaten = eatenCalories.coerceAtLeast(0)
        val burned = burnedCalories.coerceAtLeast(0)
        val signedDifference = burned - eaten
        val direction = when {
            signedDifference > 0 -> CalorieBalanceDirection.DEFICIT
            signedDifference < 0 -> CalorieBalanceDirection.SURPLUS
            else -> CalorieBalanceDirection.BALANCED
        }
        return DailyCalorieBalance(
            eatenCalories = eaten,
            burnedCalories = burned,
            differenceCalories = kotlin.math.abs(signedDifference),
            direction = direction
        )
    }

    /** Protein is only mentioned while calories are left too, so nobody is pushed to eat past
     *  their calorie goal. Same rule as iOS. */
    fun left(
        eatenCalories: Int,
        calorieGoal: Int,
        eatenProtein: Double,
        proteinGoal: Int,
        energyUnit: EnergyUnit
    ): DailySummaryLeft {
        val eaten = energyUnit.displayValue(eatenCalories)
        val goal = energyUnit.displayValue(calorieGoal)
        val energyLeft = (goal - eaten).coerceAtLeast(0)
        val proteinLeft = proteinGoal - eatenProtein.roundToInt()
        return DailySummaryLeft(
            eatenEnergy = eaten,
            energyGoal = goal,
            energyLeft = energyLeft,
            proteinLeft = proteinLeft.takeIf { energyLeft > 0 && it > 0 }
        )
    }
}
