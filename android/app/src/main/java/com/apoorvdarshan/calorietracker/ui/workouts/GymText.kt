package com.apoorvdarshan.calorietracker.ui.workouts

import com.apoorvdarshan.calorietracker.models.GymStats
import com.apoorvdarshan.calorietracker.models.WorkoutWeightUnit
import java.math.RoundingMode
import java.text.NumberFormat

/** Weights with at most 1 decimal and volume without any, in the unit of the app. */
internal object GymText {
    fun number(value: Double, decimals: Int = 1): String = NumberFormat.getNumberInstance().apply {
        maximumFractionDigits = decimals
        roundingMode = RoundingMode.HALF_UP
    }.format(value)

    fun weight(kg: Double, unit: WorkoutWeightUnit): String =
        "${number(GymStats.inUnit(kg, unit))} ${unit.storageValue}"

    fun volume(kg: Double, unit: WorkoutWeightUnit): String =
        "${number(GymStats.inUnit(kg, unit), decimals = 0)} ${unit.storageValue}"
}
