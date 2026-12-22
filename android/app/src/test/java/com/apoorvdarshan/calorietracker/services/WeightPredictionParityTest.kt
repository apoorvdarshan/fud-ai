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
    private data class Target(val kg: Double, val isGoal: Boolean, val days: Int?, val earliest: Int? = null, val latest: Int? = null)

    @Serializable
    private data class Goal(val status: String, val days: Int? = null, val earliest: Int? = null, val latest: Int? = null)

    @Serializable
    private data class Extra(val kcal: Double, val days: Int, val isGoal: Boolean)

    @Serializable
    private data class Habit(
        val intake: Double,
        val balance: Double,
        val todayBalance: Double,
        val levelOffKg: Double,
        val worse: Boolean,
        val nextDays: Int?,
        val goal: Goal,
        val next: Target?,
    )

    @Serializable
    private data class Expected(
        val status: String,
        val completeDays: Int,
        val weighInDays: Int,
        val startKg: Double? = null,
        val todayKg: Double? = null,
        val dailyBalance: Double? = null,
        val todayBalance: Double? = null,
        val margin: Double? = null,
        val levelOffKg: Double? = null,
        val direction: Int? = null,
        val next: Target? = null,
        val goal: Goal? = null,
        val todayExtra: Extra? = null,
        val habit: Habit? = null,
        val home: String? = null,
    )

    @Serializable
    private data class Example(
        val name: String,
        val intake: List<Int?>,
        val weighIns: List<List<Double>>,
        val maintenance: Double,
        val margin: Double,
        val activityFactor: Double,
        val plan: Double,
        val today: Double,
        val partial: Map<String, Int>? = null,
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

    private fun status(goal: Goal): WeightPrediction.GoalStatus = when (goal.status) {
        "reached" -> WeightPrediction.GoalStatus.Reached
        "away" -> WeightPrediction.GoalStatus.Away
        "levelsOff" -> WeightPrediction.GoalStatus.LevelsOff
        "beyondHorizon" -> WeightPrediction.GoalStatus.BeyondHorizon
        "onTrack" -> WeightPrediction.GoalStatus.OnTrack(goal.days!!, goal.earliest, goal.latest)
        else -> WeightPrediction.GoalStatus.None
    }

    @Test
    fun forecastsMatchSharedExamples() {
        val examples = examples()
        assertTrue(examples.isNotEmpty())
        for (example in examples) {
            val days = example.intake.mapIndexed { index, calories ->
                val ago = example.intake.size - index
                EmpiricalMaintenance.Day(today.minusDays(ago.toLong()), calories ?: example.partial?.get(ago.toString()) ?: 0, calories != null)
            }
            val weighIns = example.weighIns.map { EmpiricalMaintenance.WeighIn(today.minusDays(it[0].toLong()), it[1]) }
            val result = WeightPrediction.compute(
                WeightPrediction.Inputs(
                    days, weighIns, example.maintenance, example.margin, example.activityFactor,
                    example.plan, example.today, example.goal, example.goalKg, example.unit == "lb",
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
            assertEquals(name, expected.todayBalance!!, forecast.todayBalance, 1e-5)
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

            assertEquals(name, status(expected.goal!!), forecast.goal)

            val extra = expected.todayExtra
            if (extra == null) {
                assertNull(name, forecast.todayExtra)
            } else {
                val actual = forecast.todayExtra!!
                assertEquals(name, extra.kcal, actual.kilocalories, 1e-5)
                assertEquals(name, extra.days, actual.days)
                assertEquals(name, extra.isGoal, actual.isGoal)
            }

            val habit = expected.habit!!
            val actual = forecast.habit
            assertEquals(name, habit.intake, actual.intake, 1e-5)
            assertEquals(name, habit.balance, actual.dailyBalance, 1e-5)
            assertEquals(name, habit.todayBalance, actual.todayBalance, 1e-5)
            assertEquals(name, habit.levelOffKg, actual.levelOffKg, 1e-5)
            assertEquals(name, habit.worse, actual.worse)
            assertEquals(name, habit.nextDays, actual.nextDays)
            assertEquals(name, status(habit.goal), actual.goal)
            assertEquals(name, habit.next == null, actual.next == null)
            habit.next?.let {
                assertEquals(name, it.kg, actual.next!!.kg, 1e-5)
                assertEquals(name, it.isGoal, actual.next!!.isGoal)
                assertEquals(name, it.days, actual.next!!.days)
            }
            val home = when (forecast.homeLine) {
                is WeightPrediction.HomeLine.Plan -> "plan"
                is WeightPrediction.HomeLine.Habit -> "habit"
                WeightPrediction.HomeLine.Steady -> "steady"
            }
            assertEquals(name, expected.home, home)

            // The curve before today joins the weigh-in, where the chart's dashed line starts.
            assertEquals(name, forecast.startKg, forecast.weight(-forecast.todayOffset.toDouble()), 1e-9)
        }
    }

    @Test
    fun storeForecastFollowsThePlanAndWarnsAboutTodayAndTheHabit() {
        val zone = ZoneOffset.UTC
        val profile = UserProfile(weightKg = 84.0, goal = WeightGoal.LOSE, goalWeightKg = 78.0, customCalories = 1500)
        // Three 500 kcal meals a day for three weeks, 650 kcal meals in the last week, a
        // 2,400 kcal lunch today, and a scale falling half a kilo a week.
        val foods = (1..28).flatMap { ago ->
            val day = today.minusDays(ago.toLong()).atStartOfDay(zone).toInstant()
            listOf(8L, 13L, 19L).map { hour ->
                FoodEntry(
                    name = "Meal", calories = if (ago <= 7) 650 else 500,
                    protein = 30.0, carbs = 60.0, fat = 20.0,
                    timestamp = day.plusSeconds(hour * 3600), source = FoodSource.TEXT_INPUT
                )
            }
        } + FoodEntry(
            name = "Lunch", calories = 2400, protein = 80.0, carbs = 250.0, fat = 110.0,
            timestamp = today.atStartOfDay(zone).toInstant().plusSeconds(12 * 3600), source = FoodSource.TEXT_INPUT
        )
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
        // From tomorrow the plan applies; today counts what was eaten.
        assertEquals(900.0, forecast.todayBalance - forecast.dailyBalance, 1e-9)
        val extra = forecast.todayExtra!!
        assertEquals(900.0, extra.kilocalories, 1e-9)
        assertTrue(extra.days >= 1)
        assertTrue(extra.isGoal)
        // The last three weeks averaged 1,650 kcal, over the 1,500 plan, so the goal comes later at that pace.
        val habit = forecast.habit
        assertTrue(habit.worse)
        assertEquals(1650.0, habit.intake, 1e-9)
        val planDays = (forecast.goal as WeightPrediction.GoalStatus.OnTrack).days
        val habitDays = (habit.goal as WeightPrediction.GoalStatus.OnTrack).days
        assertTrue(habitDays > planDays)
        assertTrue(summary.goalShiftDays != null)

        val locked = WeightPrediction.make(profile, emptyList(), weights, usesPounds = false, today = today, zone = zone)
        assertEquals(WeightPrediction.Result.Locked(0, 8), locked)
    }
}
