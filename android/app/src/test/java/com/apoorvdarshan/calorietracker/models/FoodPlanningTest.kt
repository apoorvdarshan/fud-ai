package com.apoorvdarshan.calorietracker.models

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which days can be planned, and where planned food ends and eaten food begins (#840). */
class FoodPlanningTest {
    private val today = LocalDate.of(2026, 12, 23)

    @Test
    fun theFourteenthDayIsOpenAndTheFifteenthIsNot() {
        assertEquals(LocalDate.of(2027, 1, 6), FoodPlanning.lastDay(today))
        assertTrue(FoodPlanning.isOpen(today.minusYears(3), today))
        assertTrue(FoodPlanning.isOpen(today, today))
        assertTrue(FoodPlanning.isOpen(today.plusDays(14), today))
        assertFalse(FoodPlanning.isOpen(today.plusDays(15), today))
    }

    @Test
    fun onlyDaysAfterTodayArePlanned() {
        assertFalse(FoodPlanning.isPlanned(today.minusDays(1), today))
        assertFalse(FoodPlanning.isPlanned(today, today))
        assertTrue(FoodPlanning.isPlanned(today.plusDays(1), today))
    }

    @Test
    fun foodIsPlannedFromLocalMidnightOn() {
        for (zone in listOf("Asia/Kolkata", "America/Los_Angeles", "Pacific/Auckland").map(ZoneId::of)) {
            val midnight = today.plusDays(1).atStartOfDay(zone).toInstant()
            val lastToday = food(midnight.minusMillis(1))
            val firstTomorrow = food(midnight)
            val entries = listOf(firstTomorrow, lastToday)

            assertEquals(listOf(lastToday), FoodPlanning.loggedEntries(entries, today, zone))
            assertEquals(entries, FoodPlanning.loggedEntries(entries, today.plusDays(1), zone))
            val now = today.atTime(9, 0).atZone(zone).toInstant()
            assertFalse(FoodPlanning.isPlanned(lastToday, now, zone))
            assertTrue(FoodPlanning.isPlanned(firstTomorrow, now, zone))
        }
    }

    @Test
    fun theDayTheClocksGoBackIsAnHourLonger() {
        val zone = ZoneId.of("Europe/Berlin")
        val day = LocalDate.of(2026, 10, 25)
        val lateEvening = food(day.atTime(23, 30).atZone(zone).toInstant())

        assertEquals(24, ChronoUnit.HOURS.between(day.atStartOfDay(zone).toInstant(), lateEvening.timestamp))
        assertEquals(listOf(lateEvening), FoodPlanning.loggedEntries(listOf(lateEvening), day, zone))
    }

    @Test
    fun aDiaryWithoutPlansIsNotCopied() {
        val zone = ZoneId.of("UTC")
        val entries = listOf(food(today.atTime(8, 0).atZone(zone).toInstant()))
        assertSame(entries, FoodPlanning.loggedEntries(entries, today, zone))
    }

    @Test
    fun theWeekStripReachesTheLastDayFromAnyWeekday() {
        for (offset in 0L..6L) {
            val weekStart = today.minusDays(offset)
            val lastTile = weekStart.plusWeeks(FoodPlanning.WEEKS_AHEAD.toLong()).plusDays(6)
            assertFalse("offset $offset", lastTile.isBefore(FoodPlanning.lastDay(today)))
        }
    }

    // Copy from Day

    private val kolkata = ZoneId.of("Asia/Kolkata")

    @Test
    fun aCopyToAPlannedDayKeepsItsMealAndTime() {
        val source = today.minusDays(3)
        val target = today.plusDays(1)
        val day = listOf(
            food(at(source, 8, 10), MealType.BREAKFAST), food(at(source, 13, 5), MealType.LUNCH),
            food(at(source, 19, 35), MealType.DINNER), food(at(source, 23, 59), MealType.SNACK)
        )

        val copies = day.map { FoodPlanning.copyToDay(it, target, today, loggedAt = at(target, 2, 22), kolkata) }

        assertEquals(listOf(at(target, 8, 10), at(target, 13, 5), at(target, 19, 35), at(target, 23, 59)), copies.map { it.timestamp })
        assertEquals(day.map { it.mealType }, copies.map { it.mealType })
        assertTrue(copies.none { copy -> day.any { it.id == copy.id } })
    }

    @Test
    fun aCopyToTodayOrAPastDayTakesTheCurrentTimeAndMeal() {
        val entry = food(at(today.minusDays(5), 8, 10), MealType.OTHER)
        for (target in listOf(today, today.minusDays(2))) {
            assertNull(FoodPlanning.plannedCopyTime(entry.timestamp, target, today, kolkata))
            val loggedAt = at(target, 14, 22)
            val copy = FoodPlanning.copyToDay(entry, target, today, loggedAt, kolkata)
            assertEquals(loggedAt, copy.timestamp)
            assertEquals(MealType.currentMeal, copy.mealType)
        }
    }

    @Test
    fun aTimeTheClocksSkipMovesPastTheGapAndKeepsTheOrder() {
        // 02:00 to 03:00 doesn't exist in Berlin on 28 March 2027.
        val berlin = ZoneId.of("Europe/Berlin")
        val target = LocalDate.of(2027, 3, 28)
        val source = target.minusDays(1)
        fun copied(hour: Int, minute: Int) =
            FoodPlanning.plannedCopyTime(source.atTime(hour, minute).atZone(berlin).toInstant(), target, source, berlin)!!

        assertEquals(LocalTime.of(3, 0), copied(2, 30).atZone(berlin).toLocalTime())
        assertEquals(LocalTime.of(8, 0), copied(8, 0).atZone(berlin).toLocalTime())
        val times = listOf(copied(1, 50), copied(2, 30), copied(3, 10), copied(20, 0))
        assertEquals(times.sorted().distinct(), times)
        assertTrue(times.all { it.atZone(berlin).toLocalDate() == target })
    }

    @Test
    fun aCopyStaysOnADayWhoseMidnightIsSkippedOrThatHasAnHourTwice() {
        // Cairo's clocks go from 00:00 to 01:00 on 30 April 2027.
        val cairo = ZoneId.of("Africa/Cairo")
        val spring = LocalDate.of(2027, 4, 30)
        val lateSnack = spring.minusDays(1).atTime(0, 20).atZone(cairo).toInstant()
        assertEquals(
            spring.atTime(1, 0).atZone(cairo).toInstant(),
            FoodPlanning.plannedCopyTime(lateSnack, spring, spring.minusDays(1), cairo)
        )

        val berlin = ZoneId.of("Europe/Berlin")
        val autumn = LocalDate.of(2027, 10, 31)
        val dinner = autumn.minusDays(1).atTime(19, 30).atZone(berlin).toInstant()
        val copy = FoodPlanning.plannedCopyTime(dinner, autumn, autumn.minusDays(1), berlin)!!
        assertEquals(autumn.atTime(19, 30), copy.atZone(berlin).toLocalDateTime())
        assertEquals(25, ChronoUnit.HOURS.between(dinner, copy))
    }

    private fun at(day: LocalDate, hour: Int, minute: Int): Instant = day.atTime(hour, minute).atZone(kolkata).toInstant()

    private fun food(timestamp: Instant, mealType: MealType = MealType.SNACK) = FoodEntry(
        name = "Oats", calories = 300, protein = 10.0, carbs = 50.0, fat = 6.0,
        timestamp = timestamp, source = FoodSource.MANUAL, mealType = mealType
    )
}
