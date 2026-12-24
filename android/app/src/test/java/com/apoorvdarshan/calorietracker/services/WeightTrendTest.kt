package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.services.WeightPrediction.forecast
import com.apoorvdarshan.calorietracker.services.ai.CoachForecast
import com.apoorvdarshan.calorietracker.services.ai.SharedAiPrompts
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** shared/weight-trend/examples.json, worked out by its reference script, and what Coach is told. */
class WeightTrendTest {
    init {
        SharedAiPrompts.install()
    }

    @Serializable
    private data class Trend(
        val name: String,
        /** Days ago and kilograms, oldest first. */
        val weighIns: List<List<Double>>,
        val line: List<List<Double>>,
        val weeklyChangeKg: Double?,
    )

    @Serializable
    private data class Expected(val changeKg: Double, val days: Int, val foodOpposes: Boolean)

    @Serializable
    private data class Jump(
        val name: String,
        val weighIns: List<List<Double>>,
        /** Ends yesterday; null where the diary is not complete. */
        val intake: List<Int?>,
        val maintenance: Double,
        val margin: Double,
        val goal: WeightGoal,
        val expected: Expected?,
    )

    @Serializable
    private data class Examples(val trends: List<Trend>, val jumps: List<Jump>)

    private val zone = ZoneId.of("Europe/Berlin")
    private val today = LocalDate.of(2026, 11, 9)

    private fun examples(): Examples {
        var dir = File("").absoluteFile
        while (!File(dir, "shared/weight-trend/examples.json").exists()) dir = dir.parentFile ?: error("shared/weight-trend not found")
        return Json { ignoreUnknownKeys = true }.decodeFromString(File(dir, "shared/weight-trend/examples.json").readText())
    }

    private fun at(ago: Int, hour: Int = 8, minute: Int = 0) =
        today.minusDays(ago.toLong()).atTime(hour, minute).atZone(zone).toInstant()

    /** Readings of one day a minute apart, in their order. */
    private fun entries(weighIns: List<List<Double>>) =
        weighIns.mapIndexed { index, (ago, kg) -> WeightEntry(date = at(ago.toInt(), minute = index % 60), weightKg = kg) }

    @Test
    fun trendMatchesSharedExamples() {
        for (example in examples().trends) {
            val weights = entries(example.weighIns)
            val line = WeightTrendLine.line(weights.shuffled(), zone)
            assertEquals(example.name, example.line.size, line.size)
            line.zip(example.line).forEach { (point, expected) ->
                assertEquals(example.name, today.minusDays(expected[0].toLong()), point.date.atZone(zone).toLocalDate())
                assertEquals(example.name, expected[1], point.kg, 1e-5)
            }
            val weekly = WeightTrendLine.weeklyChangeKg(weights, today, zone)
            if (example.weeklyChangeKg == null) assertNull(example.name, weekly)
            else assertEquals(example.name, example.weeklyChangeKg, weekly!!, 1e-5)
        }
    }

    @Test
    fun jumpsMatchSharedExamples() {
        for (example in examples().jumps) {
            val latest = example.weighIns.lastOrNull { it[0] == 0.0 }
            val earlier = example.weighIns.last { it[0] > 0 }
            val gap = earlier[0].toInt()
            val jump = if (latest == null || gap > example.intake.size) null
            else WeightJump.check(earlier[1], latest[1], example.intake.takeLast(gap), example.maintenance, example.margin, example.goal)
            assertEquals(example.name, example.expected?.days, jump?.days)
            assertEquals(example.name, example.expected?.foodOpposes, jump?.foodOpposes)
            if (jump != null) assertEquals(example.name, example.expected!!.changeKg, jump.changeKg, 1e-5)
        }
    }

    private val profile = UserProfile(weightKg = 81.0, goal = WeightGoal.LOSE, goalWeightKg = 75.0, customCalories = 1_900)

    private fun diary(days: Int) = (1..days).flatMap { ago ->
        listOf(8, 13, 19).map { hour ->
            FoodEntry(
                name = "Meal", calories = 633, protein = 30.0, carbs = 60.0, fat = 20.0,
                timestamp = at(ago, hour), source = FoodSource.TEXT_INPUT
            )
        }
    }

    @Test
    fun aJumpIsReadFromTheDiaryAndCoachIsTold() {
        val weights = entries(listOf(listOf(12.0, 81.4), listOf(8.0, 81.0), listOf(4.0, 80.6), listOf(1.0, 80.2), listOf(0.0, 81.0)))
        val jump = WeightJump.make(profile, diary(14), weights, today, zone)!!
        assertEquals(1, jump.days)
        assertTrue(jump.foodOpposes)
        assertEquals(0.8, jump.changeKg, 1e-9)
        val lines = CoachForecast.lines(profile, diary(14), weights, weightMetric = true, today = today, zone = zone).joinToString("\n")
        assertTrue(lines, "Today's weigh-in is +0.8 kg from the last one" in lines)
        // Nothing logged yesterday: the food can't be judged.
        val gap = diary(14).filter { it.timestamp.atZone(zone).toLocalDate() != today.minusDays(1) }
        assertNull(WeightJump.make(profile, gap, weights, today, zone))
    }

    @Test
    fun coachGivesTheDatesOfTheProgressCard() {
        val weights = entries(listOf(listOf(12.0, 81.4), listOf(8.0, 81.0), listOf(4.0, 80.6), listOf(0.0, 80.2)))
        val forecast = WeightPrediction.summary(profile, diary(14), weights, usesPounds = false, today = today, zone = zone).result.forecast!!
        val goal = forecast.goal as WeightPrediction.GoalStatus.OnTrack
        val next = forecast.next!!
        val lines = CoachForecast.lines(profile, diary(14), weights, weightMetric = true, today = today, zone = zone).joinToString("\n")
        assertTrue(lines, "goal weight 75.0 kg around ${today.plusDays(goal.days.toLong())} (in ${goal.days} days" in lines)
        assertTrue(lines, "${String.format(Locale.US, "%.1f", next.kg)} kg around ${today.plusDays(next.days!!.toLong())}" in lines)
        goal.earliest?.let { assertTrue(lines, "${today.plusDays(it.toLong())} at the earliest" in lines) }
        assertFalse(lines, "{{" in lines)
        assertFalse(lines, "probably water" in lines)
    }

    @Test
    fun coachGivesNoDateWithoutEnoughLogs() {
        val lines = CoachForecast.lines(profile, diary(3), entries(listOf(listOf(2.0, 80.4))), weightMetric = true, today = today, zone = zone).joinToString("\n")
        assertTrue(lines, "3 of 7 fully logged days" in lines)
        assertTrue(lines, "1 of 2 days with a weigh-in" in lines)
        assertFalse(lines, "around" in lines)
    }
}
