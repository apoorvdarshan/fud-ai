package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.models.HomeDeficitSource
import com.apoorvdarshan.calorietracker.services.CalorieBalanceDirection
import com.apoorvdarshan.calorietracker.services.health.HealthDailyEnergy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeEnergySummaryTest {
    private val measured = HealthDailyEnergy(activeCalories = 500, totalCalories = 2_300)
    private val activeOnly = HealthDailyEnergy(activeCalories = 500, totalCalories = null)

    private fun summary(
        source: HomeDeficitSource,
        eaten: Int = 1_900,
        maintenance: Int? = 2_500,
        energy: HealthDailyEnergy? = measured,
        bmr: Int? = 1_600
    ) = HomeEnergySummary.of(source, eaten, maintenance, energy, bmr)

    private fun HomeEnergySummary.difference() = balance?.let { it.direction to it.differenceCalories }

    @Test
    fun `estimated compares the food with maintenance`() {
        val shown = summary(HomeDeficitSource.ESTIMATED)
        assertEquals(2_500, shown.maintenance)
        assertEquals(CalorieBalanceDirection.DEFICIT to 600, shown.difference())
        assertEquals(2_300, shown.burned)
        assertNull(shown.activeBurn)
        // Active calories stay a row of their own, never added to the BMR.
        val active = summary(HomeDeficitSource.ESTIMATED, energy = activeOnly)
        assertNull(active.burned)
        assertEquals(500, active.activeBurn)
        assertEquals(HomeEnergySummary(), summary(HomeDeficitSource.ESTIMATED, maintenance = 0, energy = null))
    }

    @Test
    fun `burned compares the food with the day's burned calories`() {
        val shown = summary(HomeDeficitSource.BURNED)
        assertNull(shown.maintenance)
        assertEquals(2_300, shown.burned)
        assertEquals(CalorieBalanceDirection.DEFICIT to 400, shown.difference())
        assertEquals(CalorieBalanceDirection.SURPLUS to 200, summary(HomeDeficitSource.BURNED, eaten = 2_500).difference())
        assertEquals(CalorieBalanceDirection.BALANCED to 0, summary(HomeDeficitSource.BURNED, eaten = 2_300).difference())
    }

    @Test
    fun `burned adds the BMR when only active calories are known`() {
        val shown = summary(HomeDeficitSource.BURNED, energy = activeOnly)
        assertEquals(2_100, shown.burned)
        assertNull(shown.activeBurn)
        assertEquals(CalorieBalanceDirection.DEFICIT to 200, shown.difference())
    }

    @Test
    fun `burned without burned calories shows no deficit`() {
        assertEquals(HomeEnergySummary(), summary(HomeDeficitSource.BURNED, energy = null))
        assertEquals(HomeEnergySummary(), summary(HomeDeficitSource.BURNED, energy = HealthDailyEnergy(0, null)))
        // The active calories stay, as with the estimate.
        assertEquals(HomeEnergySummary(activeBurn = 500), summary(HomeDeficitSource.BURNED, energy = activeOnly, bmr = null))
    }

    @Test
    fun `hidden keeps only the activity`() {
        assertEquals(HomeEnergySummary(burned = 2_300), summary(HomeDeficitSource.HIDDEN))
        assertEquals(HomeEnergySummary(activeBurn = 500), summary(HomeDeficitSource.HIDDEN, energy = activeOnly))
    }

    @Test
    fun `nothing eaten shows no deficit`() {
        assertEquals(HomeEnergySummary(maintenance = 2_500, burned = 2_300), summary(HomeDeficitSource.ESTIMATED, eaten = 0))
        assertEquals(HomeEnergySummary(burned = 2_300), summary(HomeDeficitSource.BURNED, eaten = 0))
    }

    @Test
    fun `a planned day shows nothing`() {
        for (source in HomeDeficitSource.entries) {
            assertEquals(HomeEnergySummary(), summary(source, maintenance = null, energy = null))
        }
    }
}
