package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodPlanning
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.services.EmpiricalMaintenance
import com.apoorvdarshan.calorietracker.services.wrapped.Wrapped2026
import com.apoorvdarshan.calorietracker.ui.progress.computeProgressFoodRangeStats
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Test

/** Planned food (#840) stays out of everything that reports what was eaten, until its day comes. */
class LoggedFoodEntriesTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 23)
    private val tomorrow = today.plusDays(1)

    @Test
    fun plannedFoodJoinsWhenTheDayChangesAndNotBefore() = runBlocking {
        val eaten = food("Oats", today)
        val planned = food("Dal", tomorrow)
        val day = MutableStateFlow(today)
        val logged = loggedFoodEntries(MutableStateFlow(listOf(planned, eaten)), day) {
            FoodPlanning.endOfDay(day.value, zone)
        }
        val seen = MutableStateFlow<List<List<String>>>(emptyList())
        val job = launch { logged.collect { entries -> seen.value += listOf(entries.map { it.name }) } }

        withTimeout(5_000) { seen.first { it.size == 1 } }
        day.value = tomorrow // midnight, with the app left open
        withTimeout(5_000) { seen.first { it.size == 2 } }
        job.cancel()

        assertEquals(listOf(listOf("Oats"), listOf("Dal", "Oats")), seen.value)
    }

    @Test
    fun everyReaderSharesOneResultPerChangeAndDay() = runBlocking {
        val stored = MutableStateFlow(listOf(food("Dal", tomorrow), food("Oats", today)))
        val logged = loggedFoodEntries(stored, MutableStateFlow(Unit)) { FoodPlanning.endOfDay(today, zone) }

        val first = logged.first()
        assertSame(first, logged.first())

        stored.value += food("Toast", today)
        assertEquals(listOf("Oats", "Toast"), logged.first().map { it.name })
    }

    @Test
    fun recentAndFrequentFoodsLeavePlansOut() {
        val now = today.atTime(20, 0).atZone(zone).toInstant()
        val entries = listOf(
            food("Oats", today.minusDays(1)), food("Oats", today),
            food("Dal", today), food("Dal", tomorrow), food("Dal", today.plusDays(2)),
            food("Pizza", tomorrow)
        )

        assertEquals(setOf(today.minusDays(1), today), recentFoods(entries, 30, now, zone).map(::day).toSet())
        assertEquals(
            mapOf("Oats" to 2, "Dal" to 1),
            frequentFoods(entries, 90, now, zone).associate { it.name to it.count }
        )
        // Two days later the plans were eaten.
        assertEquals(
            mapOf("Dal" to 3, "Oats" to 2, "Pizza" to 1),
            frequentFoods(entries, 90, now.plusSeconds(2 * 86_400), zone).associate { it.name to it.count }
        )
    }

    @Test
    fun plansChangeAveragesStreakAndMaintenanceOnlyOnceTheirDayComes() {
        val eaten = (0L..27L).flatMap { back ->
            listOf(
                food("Breakfast", today.minusDays(back), LocalTime.of(8, 0), 700),
                food("Lunch", today.minusDays(back), LocalTime.of(13, 0), 900),
                food("Dinner", today.minusDays(back), LocalTime.of(20, 0), 800)
            )
        }
        val plans = (1L..14L).flatMap { ahead ->
            listOf(8, 13, 20).map { hour -> food("Feast", today.plusDays(ahead), LocalTime.of(hour, 0), 2_000) }
        }
        val before = report(eaten, today)
        assertNotNull(before.maintenance)
        assertEquals(before, report(FoodPlanning.loggedEntries(eaten + plans, today, zone), today))

        val later = today.plusDays(10)
        val after = report(FoodPlanning.loggedEntries(eaten + plans, later, zone), later)
        assertNotEquals(before.averageProtein, after.averageProtein)
        assertEquals(before.streak + 10, after.streak)
        assertNotEquals(before.maintenance, after.maintenance)
    }

    private data class Report(val averageProtein: Double, val days: Int, val streak: Int, val maintenance: Int?)

    /** Averages over every day there is food for, so a plan let through would show up. */
    private fun report(foods: List<FoodEntry>, today: LocalDate): Report {
        val profile = UserProfile(weightKg = 80.0)
        val weights = (0L..40L).map { back ->
            WeightEntry(date = today.minusDays(back).atTime(7, 0).atZone(zone).toInstant(), weightKg = 80.0 + if (back % 2 == 0L) 0.2 else -0.2)
        }
        val averages = computeProgressFoodRangeStats(foods, 60, today.plusDays(14), zone, profile, OptionalNutrientGoals())
        return Report(
            averageProtein = averages.avgProtein,
            days = averages.dailyCalories.size,
            streak = Wrapped2026.longestStreak(foods.map(::day).distinct().sorted())?.days ?: 0,
            maintenance = EmpiricalMaintenance.estimate(profile, foods, weights, today, zone)?.calories
        )
    }

    private fun day(entry: FoodEntry): LocalDate = entry.timestamp.atZone(zone).toLocalDate()

    private fun food(name: String, day: LocalDate, time: LocalTime = LocalTime.NOON, calories: Int = 300) = FoodEntry(
        name = name, calories = calories, protein = calories / 20.0, carbs = calories / 10.0, fat = calories / 30.0,
        timestamp = Instant.from(day.atTime(time).atZone(zone)), source = FoodSource.MANUAL
    )
}
