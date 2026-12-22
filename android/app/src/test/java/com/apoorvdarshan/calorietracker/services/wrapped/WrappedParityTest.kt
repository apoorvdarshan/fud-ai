package com.apoorvdarshan.calorietracker.services.wrapped

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.rows
import com.apoorvdarshan.calorietracker.sharedName
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/** shared/wrapped/examples.json, for the rules in its README. */
class WrappedParityTest {
    private val shared = SharedExample.load("wrapped")

    @Test
    fun seasonEligibilityAndBadgesMatchSharedExamples() {
        for (row in shared.rows("seasonDays")) assertEquals("$row", row[1].bool, Wrapped2026.isInSeason(row[0].date))
        for (row in shared.rows("eligibility")) assertEquals("$row", row[2].bool, Wrapped2026.isEligible(row[0].bool, row[1].int))
        for (row in shared.rows("badges")) assertEquals("$row", row[1].string, RhythmBadge.forHour(row[0].int).sharedName)
        for (row in shared.rows("weightTrends")) {
            val trend = Wrapped2026.weightTrend(row["first"].double, row["last"].double, goal(row["goal"]), row["goalKg"].orNull?.double)
            assertEquals("$row", row["towardsGoal"].bool, trend == WeightTrend.TOWARDS_GOAL)
        }
    }

    @Test
    fun yearsMatchSharedExamples() {
        for (year in shared.rows("years")) {
            val name = year["name"].string
            val zone = ZoneId.of(year["zone"].string)
            val stats = Wrapped2026.compute(input(year, zone), year["now"].dateTime.atZone(zone).toInstant(), zone)
            val expected = year["expected"].orNull
            if (expected == null) {
                assertEquals(name, 0, stats.daysLogged)
                continue
            }
            assertEquals(name, expected["daysLogged"].int, stats.daysLogged)
            assertEquals(name, expected["meals"].int, stats.meals)
            assertEquals(name, expected["daysElapsed"].int, stats.daysElapsed)
            assertEquals(name, expected["percent"].int, stats.percentOfDays)
            assertEquals(name, expected["kcal"].int.toLong(), stats.totalKcal)
            assertEquals(name, expected["pizzas"].orNull?.int?.toLong(), stats.pizzas.takeIf { stats.totalKcal > 0 })
            assertEquals(name, expected["topFoods"].list.map { TopFood(it[0].string, it[1].int) }, stats.topFoods)
            assertEquals(name, expected["distinctFoods"].int, stats.distinctFoods)
            assertEquals(name, expected["favouriteMeal"].string, stats.favoriteMeal?.sharedName)
            assertEquals(name, expected["firstHour"].int, stats.firstLogHour)
            assertEquals(name, expected["badge"].string, stats.badge?.sharedName)
            assertEquals(name, expected["protein"].int.toLong(), stats.totalProteinGrams)
            assertEquals(name, expected["averageProtein"].int, stats.averageProteinGrams)
            assertEquals(name, expected["streak"].orNull?.let { Streak(it[0].int, it[1].date, it[2].date) }, stats.longestStreak.takeIf { stats.showsStreak })
            assertEquals(name, expected["busiestMonth"].list.map { it.int }, listOf(stats.busiestMonth?.value, stats.busiestMonthEntries))
            assertEquals(name, expected["water"].orNull?.let { WaterStats(it[0].int.toLong(), it[1].int, it[2].int) }, stats.water)
            assertEquals(name, expected["weight"].orNull?.get("weighIns")?.int, stats.weight?.weighIns)
            assertEquals(name, expected["weight"].orNull?.get("towardsGoal")?.bool, stats.weight?.let { it.trend == WeightTrend.TOWARDS_GOAL })
            assertEquals(name, expected["workouts"].orNull?.let { WorkoutStats(it[0].int, it[1].int.toLong()) }, stats.workouts)
            assertEquals(name, expected["personality"].string, stats.personality.sharedName)
            assertEquals(name, expected["cards"].strings, stats.cards.map { if (it == WrappedCard.FOOD) "ate" else it.sharedName })
        }
    }

    private fun goal(row: SharedExample) = WeightGoal.entries.first { it.sharedName == row.string }

    private fun input(year: SharedExample, zone: ZoneId): WrappedInput {
        fun list(key: String) = year.optional(key)?.list.orEmpty()
        fun at(time: LocalDateTime): Instant = time.atZone(zone).toInstant()
        fun food(time: LocalDateTime, name: String, kcal: Int, protein: Double, meal: String) = FoodEntry(
            name = name, calories = kcal, protein = protein, carbs = 0.0, fat = 0.0, timestamp = at(time),
            source = FoodSource.MANUAL, mealType = MealType.entries.first { it.sharedName == meal },
        )
        return WrappedInput(
            foods = list("foods").map { food(it[0].dateTime, it[1].string, it[2].int, it[3].double, it[4].string) } +
                list("foodRuns").flatMap { run ->
                    val start = run["start"].date.atTime(LocalTime.parse(run["time"].string))
                    (0 until run["days"].int).map {
                        food(start.plusDays(it.toLong()), run["name"].string.replace("#", "${it + 1}"), run["kcal"].int, run["protein"].double, run["meal"].string)
                    }
                },
            water = list("water").map { WaterEntry(date = at(it[0].dateTime), milliliters = it[1].int) },
            waterTrackingEnabled = year.optional("waterOn")?.bool ?: false,
            waterGoalMl = year.optional("waterGoal")?.int ?: 2_000,
            weights = list("weights").map { WeightEntry(date = at(it[0].dateTime), weightKg = it[1].double) },
            weightGoal = year.optional("goal")?.let(::goal) ?: WeightGoal.MAINTAIN,
            goalWeightKg = year.optional("goalKg")?.double,
            proteinGoal = year.optional("proteinGoal")?.int,
            workoutSessions = list("workouts").map {
                val time = at(it[0].date.atTime(18, 0))
                WorkoutSession(diaryDateKey = it[0].string, startedAt = time, completedAt = time, durationSeconds = it[1].int * 60, exercises = emptyList())
            },
        )
    }
}
