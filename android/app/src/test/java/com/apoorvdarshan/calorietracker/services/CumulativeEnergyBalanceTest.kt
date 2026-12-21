package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.WeightGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CumulativeEnergyBalanceTest {
    @Test
    fun weeklyChangesOnlyAffectTheDaysTheyApplyTo() {
        val balance = CumulativeEnergyBalance.build(
            listOf(day(0, 2100), day(1, 0), day(2, 2100)), 2700, WeightGoal.MAINTAIN, null, null,
            mapOf(start to 2000, start.plusDays(2) to 2400)
        )
        assertEquals(listOf(-100, 200), balance.points.map { it.second })
        assertEquals(2200, balance.maintenance)
    }

    private val start: LocalDate = LocalDate.of(2026, 12, 1)
    private fun day(offset: Long, calories: Int) = start.plusDays(offset) to calories

    @Test
    fun eachDayAddsItsDeficitToTheTotal() {
        val balance = CumulativeEnergyBalance.build(listOf(day(2, 2_600), day(0, 2_000), day(1, 2_100)), 2_400, WeightGoal.LOSE, 70.0, 65.0)
        assertEquals("in date order: a day over maintenance takes some back", listOf(400, 700, 500), balance.points.map { it.second })
        assertEquals(500, balance.total)
        assertEquals(3, balance.daysCounted)
        assertEquals(500 / 7_700.0, balance.equivalentKg, 0.0001)
        assertEquals("5 kg at 7,700 kcal each", 38_500, balance.remainingToGoal)
    }

    @Test
    fun daysWithNothingLoggedAreNotDaysOfEatingNothing() {
        val balance = CumulativeEnergyBalance.build(listOf(day(0, 2_000), day(1, 0), day(2, 2_000)), 2_400, WeightGoal.LOSE, 70.0, 65.0)
        assertEquals(listOf(400, 800), balance.points.map { it.second })
    }

    @Test
    fun aSurplusIsNegativeAndTheGoalDecidesWhatIsLeft() {
        val gaining = CumulativeEnergyBalance.build(listOf(day(0, 2_900), day(1, 2_900)), 2_400, WeightGoal.GAIN, 70.0, 72.0)
        assertEquals(-1_000, gaining.total)
        assertEquals(15_400, gaining.remainingToGoal)
        fun remaining(goal: WeightGoal, current: Double?, target: Double?) =
            CumulativeEnergyBalance.build(emptyList(), 2_400, goal, current, target).remainingToGoal
        assertNull(remaining(WeightGoal.MAINTAIN, 70.0, 65.0))
        assertNull(remaining(WeightGoal.LOSE, 70.0, null))
        assertNull("already there", remaining(WeightGoal.LOSE, 64.5, 65.0))
        assertNull(remaining(WeightGoal.LOSE, null, 65.0))
        val empty = CumulativeEnergyBalance.build(emptyList(), 2_400, WeightGoal.LOSE, 70.0, 65.0)
        assertTrue(empty.total == 0 && empty.points.isEmpty())
    }

    // Logged on the 1st, 2nd, 5th and 11th: a gap of two days and one of five.
    private val gappy = CumulativeEnergyBalance.build(
        listOf(day(0, 2_000), day(1, 2_600), day(4, 1_900), day(10, 2_100)), 2_400, WeightGoal.LOSE, 70.0, 65.0
    )

    @Test
    fun theNearestLoggedDayToADate() {
        assertEquals(0, gappy.indexNearest(start))
        assertEquals("before the first", 0, gappy.indexNearest(start.minusDays(3)))
        assertEquals("after the last", 3, gappy.indexNearest(start.plusDays(40)))
        assertEquals(1, gappy.indexNearest(start.plusDays(2)))
        assertEquals("the 4th is nearer the 5th", 2, gappy.indexNearest(start.plusDays(3)))
        assertEquals("a tie goes to the earlier day", 2, gappy.indexNearest(start.plusDays(7)))
        assertEquals(3, gappy.indexNearest(start.plusDays(8)))
        val none = CumulativeEnergyBalance.build(emptyList(), 2_400, WeightGoal.LOSE, null, null)
        assertNull(none.indexNearest(start))
        assertNull(none.indexNearest(10f, 100f))
    }

    @Test
    fun daysArePlacedByDateAndTheNearestOneIsFoundFromAnXPosition() {
        // Ten days across 100 px: 10 px a day.
        assertEquals(listOf(0f, 10f, 40f, 100f), gappy.points.indices.map { gappy.xOf(it, 100f) })
        assertEquals(0, gappy.indexNearest(0f, 100f))
        assertEquals(1, gappy.indexNearest(24f, 100f))
        assertEquals(2, gappy.indexNearest(26f, 100f))
        assertEquals(2, gappy.indexNearest(69f, 100f))
        assertEquals(3, gappy.indexNearest(71f, 100f))
        assertEquals("past either edge", 0, gappy.indexNearest(-30f, 100f))
        assertEquals(3, gappy.indexNearest(130f, 100f))
        // Each point's own x finds it again.
        gappy.points.indices.forEach { assertEquals(it, gappy.indexNearest(gappy.xOf(it, 320f), 320f)) }
    }

    @Test
    fun anInspectedDayReadsItsOwnRunningTotal() {
        assertEquals(listOf(400, 200, 700, 1_000), gappy.points.map { it.second })
        val day = gappy.indexNearest(start.plusDays(1))!!
        assertEquals(200, gappy.points[day].second)
        assertEquals(200 / 7_700.0, CumulativeEnergyBalance.equivalentKg(gappy.points[day].second), 0.0001)
        // A surplus on a day keeps its sign, so the header can say so.
        val turning = CumulativeEnergyBalance.build(listOf(day(0, 3_000), day(1, 1_800)), 2_400, WeightGoal.LOSE, 70.0, 65.0)
        assertEquals(listOf(-600, 0), turning.points.map { it.second })
        assertTrue(CumulativeEnergyBalance.equivalentKg(-600) < 0)
    }
}
