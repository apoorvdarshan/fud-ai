package com.apoorvdarshan.calorietracker.services.challenge

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.data.WeeklyChallengeStoredState
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeAggregate
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeCategory
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboard
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboardRow
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePoints
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.rows
import com.apoorvdarshan.calorietracker.ui.progress.challengeInitials
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class WeeklyChallengePointsTest {
    private val monday = LocalDate.of(2026, 8, 24)
    private val sunday = monday.plusDays(6)

    @Test
    fun everyDayMatchesTheSharedExamples() {
        for (day in SharedExample.load("challenge").rows("days")) {
            val points = WeeklyChallengeAggregator.dayPoints(
                foodsLogged = day["foodsLogged"].int,
                calories = day["calories"].int.toLong(), calorieGoal = day["calorieGoal"].int,
                protein = day["protein"].int.toLong(), proteinGoal = day["proteinGoal"].int,
                workedOut = day["workout"].bool,
                waterMl = day["waterMl"].int.toLong(), waterGoalMl = day["waterGoalMl"].int
            )
            val expected = day["points"].let {
                WeeklyChallengePoints(it["activity"].int, it["nutrition"].int, it["consistency"].int, it["hydration"].int)
            }
            assertEquals(day["name"].string, expected, points)
            assertEquals(day["name"].string, day["total"].int, points.total)
        }
    }

    @Test
    fun aWeekIsItsSevenDaysUpToToday() {
        val inputs = inputs(
            // The Sunday before and the Monday after belong to other weeks.
            foods = listOf(monday.minusDays(1), monday, monday.plusDays(1), sunday, sunday.plusDays(1)).map { food(it) },
            burns = listOf(monday.minusDays(1), monday, monday, sunday.plusDays(1)).map { burn(it) }
        )
        val onTuesday = inputs.week(monday, monday.plusDays(1), ZoneOffset.UTC)
        assertEquals((0L..6L).map { monday.plusDays(it) }, onTuesday.days.map { it.date })
        assertEquals(listOf(85, 60, 0, 0, 0, 0, 0), onTuesday.days.map { it.points.total })
        assertEquals(WeeklyChallengePoints(activity = 25, nutrition = 80, consistency = 40), onTuesday.aggregate.points)

        val onSunday = inputs.week(monday, sunday, ZoneOffset.UTC)
        assertEquals(60, onSunday.days.last().points.total)
        // Looking back at last week, all of it counts and nothing of the new one.
        assertEquals(onSunday, inputs.weeks(sunday.plusDays(1), ZoneOffset.UTC).second)
        assertEquals(85, inputs.weeks(sunday.plusDays(1), ZoneOffset.UTC).first.points.total)
    }

    @Test
    fun totalsAlwaysPassTheServersChecks() {
        val inputs = inputs(
            foods = (0L..4L).map { food(monday.plusDays(it), calories = 1_400 + it.toInt() * 250, protein = 30.0 * it) },
            burns = listOf(burn(monday), burn(monday.plusDays(2))),
        ).copy(
            waterTrackingEnabled = true, waterGoalMl = 2_000,
            water = (0L..5L).map { WaterEntry(date = noon(monday.plusDays(it)), milliliters = 500 * it.toInt() + 1) }
        )
        val sent = inputs.week(monday, sunday, ZoneOffset.UTC).aggregate
        val points = requireNotNull(sent.points)
        assertEquals(25 * sent.activityDays, points.activity)
        assertEquals(20 * sent.consistencyDays, points.consistency)
        assert(points.nutrition <= 40 * sent.consistencyDays)
        assert(points.hydration in 15 * sent.hydrationDays..105)
        assertEquals(sent.activityDays + sent.nutritionDays + sent.consistencyDays + sent.hydrationDays, sent.overallPoints)
    }

    @Test
    fun healthConnectWorkoutsCountOnlyWhenSwitchedOnAndOnceADay() {
        val inputs = inputs(burns = listOf(burn(monday))).copy(
            healthWorkouts = listOf(monday, monday.plusDays(1), monday.plusDays(1), monday.minusDays(1), sunday).map(::imported)
        )
        val today = monday.plusDays(2)
        val off = inputs.week(monday, today, ZoneOffset.UTC).aggregate
        assertEquals(1, off.activityDays)
        assertEquals(25, off.points?.activity)

        val on = inputs.copy(countHealthWorkouts = true).week(monday, today, ZoneOffset.UTC).aggregate
        assertEquals(2, on.activityDays)
        assertEquals(50, on.points?.activity)
        // Their calories never leave the device.
        assertEquals(off.activityKcal, on.activityKcal)
    }

    @Test
    fun theSwitchIsOfferedWithHealthConnectOrImportedWorkouts() {
        assertFalse(inputs().canCountHealthWorkouts)
        assert(inputs().copy(healthConnected = true).canCountHealthWorkouts)
        assert(inputs().copy(healthWorkouts = listOf(imported(monday))).canCountHealthWorkouts)
    }

    @Test
    fun theBodyCarriesThePointsAndLeavesThemOutWhenUnknown() {
        val score = WeeklyChallengeAggregate.empty(monday).copy(points = WeeklyChallengePoints(25, 31, 20, 9))
        val body = WeeklyChallengeJson.codec.parseToJsonElement(WeeklyChallengeJson.encodeScore(score)).jsonObject
        assertEquals(
            mapOf("activity" to 25, "nutrition" to 31, "consistency" to 20, "hydration" to 9),
            body.getValue("points").jsonObject.mapValues { it.value.jsonPrimitive.int }
        )
        // Totals an older version left waiting: the server refuses "points": null.
        val old = WeeklyChallengeJson.encodeScore(score.copy(points = null))
        assertFalse("points\"" in old)
        assertNull(WeeklyChallengeJson.decode(WeeklyChallengeAggregate.serializer(), old).points)
    }

    @Test
    fun boardsSavedBeforePointsAreNeverShown() {
        val category = WeeklyChallengeCategory.OVERALL
        val oldKey = "$monday|overall"
        val state = WeeklyChallengeStoredState(
            cachedLeaderboards = mapOf(oldKey to WeeklyChallengeLeaderboard("$monday", category, "")),
            lastRefreshEpochMillis = mapOf(oldKey to 1L)
        )
        assertNull(state.cached(category, "$monday"))
        assertNull(state.refreshedAt(category, "$monday"))
        val board = WeeklyChallengeLeaderboard("$monday", category, "", scoring = WeeklyChallengeLeaderboard.POINTS)
        assertEquals(board, state.caching(board, 2L).cached(category, "$monday"))
    }

    @Test
    fun movementNeedsBothPlaces() {
        val row = WeeklyChallengeLeaderboardRow(
            rank = 4, participantId = "a", displayName = "Sample", score = 1, overallPoints = 1,
            activityDays = 0, nutritionDays = 0, consistencyDays = 0, hydrationDays = 0, activityKcal = 0
        )
        assertNull(row.placesGained)
        assertEquals(2, row.copy(previousRank = 6).placesGained)
        assertEquals(-1, row.copy(previousRank = 3).placesGained)
        assertNull(row.copy(rank = null, previousRank = 3).placesGained)
    }

    @Test
    fun initialsTakeTheFirstAndLastWord() {
        assertEquals("TK", challengeInitials("Theo K."))
        assertEquals("M", challengeInitials(" marisol "))
        assertEquals("LD", challengeInitials("Lotte van 'Dam"))
        assertEquals("?", challengeInitials("'"))
    }

    private fun inputs(foods: List<FoodEntry> = emptyList(), burns: List<WorkoutSession> = emptyList()) =
        WeeklyChallengeInputs(foods = foods, workoutBurns = burns, calorieGoal = 2_000, proteinGoal = 120)

    /** 60 points: on the calorie and the protein goal. */
    private fun food(date: LocalDate, calories: Int = 2_000, protein: Double = 120.0) = FoodEntry(
        name = "sample", calories = calories, protein = protein, carbs = 0.0, fat = 0.0,
        timestamp = noon(date), source = FoodSource.MANUAL
    )

    private fun burn(date: LocalDate) = WorkoutSession(
        diaryDateKey = date.toString(), startedAt = noon(date), completedAt = noon(date),
        exercises = emptyList(), caloriesBurned = 300
    )

    private fun imported(date: LocalDate) = ImportedHealthWorkout(
        id = "$date", exerciseType = 0, startedAt = noon(date), endedAt = noon(date), durationSeconds = 1_800,
        activeCalories = 400, sourcePackage = "sample", diaryDateKey = date.toString()
    )

    private fun noon(date: LocalDate) = date.atTime(12, 0).toInstant(ZoneOffset.UTC)
}
