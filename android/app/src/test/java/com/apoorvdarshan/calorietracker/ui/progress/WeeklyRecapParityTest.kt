package com.apoorvdarshan.calorietracker.ui.progress

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.rows
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/** shared/weekly-recap/examples.json, for the rules in its README. */
class WeeklyRecapParityTest {
    private val shared = SharedExample.load("weekly-recap")

    private fun firstDay(weekStartsOn: SharedExample) = WeeklyRecapCalculator.firstDayOfWeek(weekStartsOn.string == "monday")

    @Test
    fun weekStartsMatchSharedExamples() {
        for (row in shared.rows("weekStarts")) {
            assertEquals("$row", row[3].date, WeeklyRecapCalculator.weekStart(row[0].date, row[1].int, firstDay(row[2])))
        }
    }

    @Test
    fun burnChangesInKilojoulesMatchSharedExamples() {
        for (row in shared.rows("burnChanges")) {
            val figures = WeeklyRecapCalculator.energyFigures(
                WeeklyRecapWeekStats(activeBurnCalories = row[0].int), WeeklyRecapWeekStats(activeBurnCalories = row[1].int),
                calorieGoal = 2_000, unit = EnergyUnit.KJ, locale = Locale.US,
            )
            assertEquals("$row", WeeklyRecapCalculator.signedChange(row[2].int, Locale.US), figures.activeBurnChange)
        }
    }

    @Test
    fun recapsMatchSharedExamples() {
        for (example in shared.rows("recaps")) {
            val name = example["name"].string
            val zone = ZoneId.of(example["zone"].string)
            fun list(key: String) = example.optional(key)?.list.orEmpty()
            fun at(time: SharedExample) = time.dateTime.atZone(zone).toInstant()
            val recap = WeeklyRecapCalculator.compute(
                foods = list("foods").map {
                    FoodEntry(name = "Food", calories = it[1].int, protein = it[2].double, carbs = 0.0, fat = 0.0, timestamp = at(it[0]), source = FoodSource.MANUAL)
                },
                workouts = list("workouts").map { WeeklyRecapWorkoutDay(it[0].date, it[1].orNull?.int) },
                weights = list("weights").map { WeightEntry(date = at(it[0]), weightKg = it[1].double) },
                calorieGoal = example["calorieGoal"].int,
                proteinGoal = example["proteinGoal"].int,
                today = example["now"].dateTime.toLocalDate(),
                offset = 0,
                firstDayOfWeek = firstDay(example["weekStartsOn"]),
                zone = zone,
            )
            val expected = example["expected"]
            assertEquals(name, expected["weekStart"].date, recap.weekStart)
            assertEquals(name, expected["weekEnd"].date, recap.weekEnd)
            for ((stats, week) in listOf(recap.current to expected["current"], recap.previous to expected["previous"])) {
                assertEquals(name, week["loggedDays"].int, stats.loggedDays)
                assertEquals(name, week["calorieTargetDays"].int, stats.calorieTargetDays)
                assertEquals(name, week["proteinGoalDays"].int, stats.proteinGoalDays)
                assertEquals(name, week["averageCalories"].orNull?.int, stats.averageCalories)
                assertEquals(name, week["workouts"].int, stats.workouts)
                assertEquals(name, week["burn"].int, stats.activeBurnCalories)
                assertEquals(name, week["weighIns"].int, stats.weighIns)
                assertEquals(name, week["weightChangeKg"].orNull != null, stats.weightChangeKg != null)
                assertEquals(name, week["weightChangeKg"].orNull?.double ?: 0.0, stats.weightChangeKg ?: 0.0, 1e-6)
                assertEquals(name, week["streak"].int, stats.longestLoggingStreak)
            }
            assertEquals(name, expected["highlights"].strings, recap.highlights.map(::text))
        }
    }

    private fun text(highlight: WeeklyRecapHighlight): String = when (highlight) {
        WeeklyRecapHighlight.LoggedEveryDay -> "loggedEveryDay"
        is WeeklyRecapHighlight.LoggingStreak -> "loggingStreak ${highlight.days}"
        is WeeklyRecapHighlight.MoreWorkouts -> "moreWorkouts ${highlight.count}"
        is WeeklyRecapHighlight.MoreCalorieTargetDays -> "moreCalorieTargetDays ${highlight.count}"
        is WeeklyRecapHighlight.MoreProteinGoalDays -> "moreProteinGoalDays ${highlight.count}"
        WeeklyRecapHighlight.AverageCaloriesOnTarget -> "averageCaloriesOnTarget"
        is WeeklyRecapHighlight.MoreLoggedDays -> "moreLoggedDays ${highlight.count}"
    }
}
