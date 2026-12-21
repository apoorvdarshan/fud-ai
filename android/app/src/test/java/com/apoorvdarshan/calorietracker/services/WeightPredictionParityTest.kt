package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.services.WeightPrediction.forecast
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** shared/weight-forecast/examples.json, worked out by its reference script. */
class WeightPredictionParityTest {
    @Serializable
    private data class Target(val kg: Double, val isGoal: Boolean, val days: Int?, val earliest: Int?, val latest: Int?)

    @Serializable
    private data class Goal(val status: String, val days: Int? = null, val earliest: Int? = null, val latest: Int? = null)

    @Serializable
    private data class Expected(
        val status: String,
        val completeDays: Int,
        val weighInDays: Int,
        val startKg: Double? = null,
        val todayKg: Double? = null,
        val dailyBalance: Double? = null,
        val margin: Double? = null,
        val levelOffKg: Double? = null,
        val direction: Int? = null,
        val next: Target? = null,
        val goal: Goal? = null,
    )

    @Serializable
    private data class Example(
        val name: String,
        val intake: List<Int?>,
        val weighIns: List<List<Double>>,
        val maintenance: Double,
        val margin: Double,
        val activityFactor: Double,
        val goal: WeightGoal,
        val goalKg: Double?,
        val unit: String,
        val expected: Expected,
    )

    private val today = LocalDate.of(2026, 12, 21)

    private fun examples(): List<Example> {
        var dir = File("").absoluteFile
        while (!File(dir, "shared/weight-forecast/examples.json").exists()) dir = dir.parentFile ?: error("shared/weight-forecast/examples.json not found")
        return Json { ignoreUnknownKeys = true }.decodeFromString(File(dir, "shared/weight-forecast/examples.json").readText())
    }

    @Test
    fun forecastsMatchSharedExamples() {
        val examples = examples()
        assertTrue(examples.isNotEmpty())
        for (example in examples) {
            val days = example.intake.mapIndexed { index, calories ->
                EmpiricalMaintenance.Day(today.minusDays((example.intake.size - index).toLong()), calories ?: 0, calories != null)
            }
            val weighIns = example.weighIns.map { EmpiricalMaintenance.WeighIn(today.minusDays(it[0].toLong()), it[1]) }
            val result = WeightPrediction.compute(
                WeightPrediction.Inputs(
                    days, weighIns, example.maintenance, example.margin, example.activityFactor,
                    example.goal, example.goalKg, example.unit == "lb",
                ),
                today,
            )
            val expected = example.expected
            val name = example.name
            if (expected.status != "ready") {
                assertEquals(name, WeightPrediction.Result.Locked(expected.completeDays, expected.weighInDays), result)
                continue
            }
            val forecast = result.forecast ?: error(name)
            assertEquals(name, expected.completeDays, forecast.completeDays)
            assertEquals(name, expected.weighInDays, forecast.weighInDays)
            assertEquals(name, expected.startKg!!, forecast.startKg, 1e-5)
            assertEquals(name, expected.todayKg!!, forecast.todayKg, 1e-5)
            assertEquals(name, expected.dailyBalance!!, forecast.dailyBalance, 1e-5)
            assertEquals(name, expected.margin!!, forecast.margin, 1e-5)
            assertEquals(name, expected.levelOffKg!!, forecast.levelOffKg, 1e-5)
            assertEquals(name, expected.direction, forecast.direction)
            assertEquals(name, forecast.todayKg, forecast.weight(0.0), 1e-9)

            val next = expected.next
            if (next == null) {
                assertNull(name, forecast.next)
            } else {
                val actual = forecast.next!!
                assertEquals(name, next.kg, actual.kg, 1e-5)
                assertEquals(name, next.isGoal, actual.isGoal)
                assertEquals(name, next.days, actual.days)
                assertEquals(name, next.earliest, actual.earliest)
                assertEquals(name, next.latest, actual.latest)
            }

            val goal = expected.goal!!
            val expectedGoal = when (goal.status) {
                "reached" -> WeightPrediction.GoalStatus.Reached
                "away" -> WeightPrediction.GoalStatus.Away
                "levelsOff" -> WeightPrediction.GoalStatus.LevelsOff
                "beyondHorizon" -> WeightPrediction.GoalStatus.BeyondHorizon
                "onTrack" -> WeightPrediction.GoalStatus.OnTrack(goal.days!!, goal.earliest, goal.latest)
                else -> WeightPrediction.GoalStatus.None
            }
            assertEquals(name, expectedGoal, forecast.goal)
        }
    }

    @Test
    fun storeForecastUsesCompleteDaysAndReportsTheWeeksShift() {
        val zone = ZoneOffset.UTC
        val profile = UserProfile(weightKg = 84.0, goal = WeightGoal.LOSE, goalWeightKg = 78.0)
        // Three 500 kcal meals a day for three weeks, 650 kcal meals in the last week, and a
        // scale falling half a kilo a week.
        val foods = (1..28).flatMap { ago ->
            val day = today.minusDays(ago.toLong()).atStartOfDay(zone).toInstant()
            listOf(8L, 13L, 19L).map { hour ->
                FoodEntry(
                    name = "Meal", calories = if (ago <= 7) 650 else 500,
                    protein = 30.0, carbs = 60.0, fat = 20.0,
                    timestamp = day.plusSeconds(hour * 3600), source = FoodSource.TEXT_INPUT
                )
            }
        }
        val weights = (28 downTo 0 step 4).map { ago ->
            WeightEntry(
                date = today.minusDays(ago.toLong()).atStartOfDay(zone).toInstant().plusSeconds(7 * 3600),
                weightKg = 84 - (28 - ago) * 0.5 / 7
            )
        }
        val summary = WeightPrediction.summary(profile, foods, weights, usesPounds = false, today = today, zone = zone)
        val forecast = summary.result.forecast!!
        assertTrue(forecast.completeDays >= 7)
        assertEquals(-1, forecast.direction)
        // Eating more this week than the week before moves the goal later.
        assertTrue(summary.goalShiftDays!! > 0)

        val locked = WeightPrediction.make(profile, emptyList(), weights, usesPounds = false, today = today, zone = zone)
        assertEquals(WeightPrediction.Result.Locked(0, 8), locked)
    }
}
