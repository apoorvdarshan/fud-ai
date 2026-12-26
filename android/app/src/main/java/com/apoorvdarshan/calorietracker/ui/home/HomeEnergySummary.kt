package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.models.HomeDeficitSource
import com.apoorvdarshan.calorietracker.services.DailyCalorieBalance
import com.apoorvdarshan.calorietracker.services.DailySummaryPolicy
import com.apoorvdarshan.calorietracker.services.health.HealthDailyEnergy

/** The energy rows beside Home's calorie dial. A null row is not shown. */
internal data class HomeEnergySummary(
    val maintenance: Int? = null,
    /** Deficit, surplus or balanced. */
    val balance: DailyCalorieBalance? = null,
    val burned: Int? = null,
    /** Shown only when the day's burned calories are not known. */
    val activeBurn: Int? = null
) {
    companion object {
        /** A planned day passes neither [maintenance] nor [healthEnergy], so it gets no rows. */
        fun of(
            source: HomeDeficitSource,
            eaten: Int,
            maintenance: Int?,
            healthEnergy: HealthDailyEnergy?,
            profileBmr: Int?
        ): HomeEnergySummary {
            val estimate = maintenance?.takeIf { it > 0 && source == HomeDeficitSource.ESTIMATED }
            val burned = if (source == HomeDeficitSource.BURNED && healthEnergy != null) {
                DailySummaryPolicy.resolveBurnedCalories(healthEnergy.totalCalories, healthEnergy.activeCalories, profileBmr)
            } else {
                healthEnergy?.totalCalories?.takeIf { it > 0 }
            }
            val base = if (source == HomeDeficitSource.BURNED) burned else estimate
            return HomeEnergySummary(
                maintenance = estimate,
                balance = base?.takeIf { eaten > 0 }?.let { DailySummaryPolicy.balance(eaten, it) },
                burned = burned,
                activeBurn = healthEnergy?.activeCalories?.takeIf { it > 0 && burned == null }
            )
        }
    }
}
