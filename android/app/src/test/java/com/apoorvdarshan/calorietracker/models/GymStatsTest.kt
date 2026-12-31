package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.rows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

/** shared/gym-stats/cases.json, for the rules in its README. */
class GymStatsTest {
    private val shared = SharedExample.load("gym-stats", "cases.json")
    private val tolerance = shared["tolerance"].double
    private val today = LocalDate.of(2026, 12, 2)

    private val state = WorkoutPersistedState(
        completedSessions = shared.rows("days").map { day ->
            session(day["date"].date, day["exercises"].list.map { exercise ->
                CompletedExercise(
                    itemId = exercise["itemID"].string,
                    name = exercise["name"].string,
                    targetMuscles = exercise["targetMuscles"].strings,
                    equipment = "",
                    sets = exercise["sets"].list.map {
                        set(it["weight"].string, it["reps"].string, WorkoutWeightUnit.fromStorage(it["weightUnit"].string))
                    }
                )
            })
        }
    )
    private val cardio = shared.rows("days").flatMap { it["exercises"].list }
        .filter { it["cardio"].bool }.map { it["itemID"].string }.toSet()
    private val days = GymStats.days(state, cardio, today)

    private fun set(weight: String, reps: String, unit: WorkoutWeightUnit = WorkoutWeightUnit.KG) =
        CompletedSet(setNumber = 1, weight = weight, weightUnit = unit, reps = reps, rpe = "")

    private fun session(date: LocalDate, exercises: List<CompletedExercise>, calories: Int? = 100, at: Long = 0) = WorkoutSession(
        diaryDateKey = date.toString(), startedAt = Instant.EPOCH, completedAt = Instant.ofEpochSecond(at),
        exercises = exercises, caloriesBurned = calories
    )

    private fun bench(vararg sets: CompletedSet) = CompletedExercise(
        itemId = "Bench", name = "Bench Press", targetMuscles = listOf("Chest"), equipment = "", sets = sets.toList()
    )

    private fun daysOf(vararg sessions: WorkoutSession) =
        GymStats.days(WorkoutPersistedState(completedSessions = sessions.toList()), emptySet(), today)

    @Test
    fun weeksMatchTheSharedCases() {
        for (case in shared.rows("weeks")) {
            val weeks = GymStats.weeks(
                days, case["from"].date, case["to"].date, DayOfWeek.valueOf(case["firstDay"].string.uppercase())
            )
            val expected = case.rows("expected")
            assertEquals(expected.map { it["start"].date }, weeks.map { it.start })
            expected.zip(weeks).forEach { (row, week) ->
                assertEquals("$row", row["workouts"].double, week.totals.workouts, 0.0)
                assertEquals("$row", row["sets"].double, week.totals.sets, 0.0)
                assertEquals("$row", row["volumeKg"].double, week.totals.volumeKg, tolerance)
            }
        }
    }

    @Test
    fun musclesMatchTheSharedCases() {
        val muscles = GymStats.muscles(days, weeks = 2.0)
        assertEquals(shared["musclesSets"].fields.mapValues { it.value.int }, muscles.associate { it.name to it.sets })
        assertEquals(listOf("Chest", "Biceps", "Lats", "Glutes", "Quadriceps"), muscles.map { it.name })
        assertEquals(3.5, muscles.first().setsPerWeek, 0.0)
    }

    @Test
    fun exercisesMatchTheSharedCases() {
        val cases = shared["exercises"].fields
        assertTrue(cases.isNotEmpty())
        for ((key, expected) in cases) {
            val withId = days.any { day -> day.exercises.any { it.itemId == key } }
            val stats = GymStats.exercise(days, if (withId) key else "", key)!!
            assertEquals(key, expected["chart"].string == "estimatedMax", stats.chartsEstimatedMax)
            assertEquals(key, expected.rows("points").map { it["date"].date }, stats.points.map { it.date })
            expected.rows("points").zip(stats.points).forEach { (row, point) ->
                assertEquals("$key $row", row["value"].double, point.value, tolerance)
            }
            val records = expected["records"]
            fun check(name: String, record: GymRecord?, value: String, set: Boolean) {
                val row = records.optional(name)
                if (row == null) return assertNull("$key $name", record)
                assertEquals("$key $name", row["date"].date, record!!.date)
                assertEquals("$key $name", row[value].double, record.value, tolerance)
                if (!set) return
                assertEquals("$key $name", row["reps"].int, record.set!!.reps)
                assertEquals("$key $name", row["weightKg"].orNull?.double ?: 0.0, record.set.weightKg ?: 0.0, tolerance)
            }
            check("heaviest", stats.records.heaviest, "weightKg", set = true)
            check("bestEstimated", stats.records.bestEstimated, "weightKg", set = false)
            check("mostReps", stats.records.mostReps, "reps", set = true)
            check("bestVolume", stats.records.bestVolume, "volumeKg", set = false)
        }
    }

    @Test
    fun cardioIsLeftOutWhereverItCameFrom() {
        assertNull(GymStats.exercise(days, "Run", "Running"))
        fun planned(id: String, category: String) = PlannedExercise(
            itemId = id, name = id, level = "", imagePaths = emptyList(), force = "", mechanic = "", category = category,
            equipment = "", primaryMuscles = emptyList(), secondaryMuscles = emptyList(), instructions = emptyList()
        )
        val state = WorkoutPersistedState(
            userExercises = listOf(planned("mine", "Cardio"), planned("lift", "Strength")),
            customActivities = listOf(planned("custom", "cardio")),
            dayPlans = mapOf("2026-12-01" to WorkoutDayPlan("2026-12-01", listOf(planned("planned", "Cardio"))))
        )
        assertEquals(setOf("library", "mine", "custom", "planned"), GymStats.cardioIds(state, setOf("library")))
    }

    @Test
    fun aDayUsesTheWorkoutTheLiftHistoryUses() {
        val day = LocalDate.of(2026, 12, 1)
        val state = WorkoutPersistedState(
            completedSessions = listOf(
                session(day, listOf(bench(set("100", "5"))), calories = null, at = 9),
                session(day, listOf(bench(set("60", "5"))), calories = 50, at = 1)
            )
        )
        val counted = GymStats.days(state, emptySet(), today).single().exercises.single().sets.single()
        assertEquals("60", ExerciseLiftHistory.history(state, "Bench", "", "2026-12-02").single().sets.single().weight)
        assertEquals(60.0, counted.weightKg!!, 0.0)
    }

    @Test
    fun theFourWeeksBeforeAreAveragedWithEmptyWeeksAsZero() {
        val comparison = GymStats.comparison(days, DayOfWeek.MONDAY, today)
        assertEquals(GymTotals(1.0, 4.0, 220.0), comparison.thisWeek)
        assertEquals(1.0, comparison.average!!.workouts, 0.0)
        assertEquals(3.0, comparison.average.sets, 0.0)
        assertEquals((1485.0 + 1428.816 + 1337.5) / 4, comparison.average.volumeKg, tolerance)
        assertNull(GymStats.comparison(days.takeLast(1), DayOfWeek.MONDAY, today).average)
    }

    @Test
    fun setsPerWeekUseTheRangeFromTheFirstWorkoutOn() {
        fun chest(start: LocalDate, end: LocalDate = today) =
            GymStats.overview(days, start, end, DayOfWeek.MONDAY, today).muscles.first { it.name == "Chest" }
        // 2 November to 2 December is 31 days.
        assertEquals(7 / (31 / 7.0), chest(today.minusDays(3_649)).setsPerWeek, 1e-9)
        assertEquals(3 / (14 / 7.0), chest(today.minusDays(13)).setsPerWeek, 1e-9)
        assertEquals(2.0, chest(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 3)).setsPerWeek, 1e-9)
    }

    @Test
    fun theExercisesOfARangeComeLatestFirst() {
        val overview = GymStats.overview(days, today.minusDays(29), today, DayOfWeek.MONDAY, today)
        assertEquals(listOf("my curl", "Pull-Up", "No Muscle", "Bench Press", "Squat"), overview.exercises.map { it.name })
        assertEquals(LocalDate.of(2026, 11, 25), overview.exercises[3].lastDay)
    }

    @Test
    fun theSectionNeedsACountedSetInTheLastYear() {
        assertTrue(GymStats.hasRecentWork(days, LocalDate.of(2027, 12, 1)))
        assertFalse(GymStats.hasRecentWork(days, LocalDate.of(2027, 12, 2)))
        assertTrue(daysOf(session(today, listOf(bench(set("80", ""), set("80", "0"), set("80", "5.5"))))).isEmpty())
        assertTrue(daysOf(session(today.plusDays(1), listOf(bench(set("80", "5"))))).isEmpty())
    }

    @Test
    fun theEarliestDayKeepsATieEvenWhenTheUnitsDiffer() {
        val first = LocalDate.of(2026, 11, 1)
        val stats = GymStats.exercise(
            daysOf(
                session(first, listOf(bench(set("100", "5")))),
                session(first.plusDays(1), listOf(bench(set("220.46226218", "5", WorkoutWeightUnit.LBS))))
            ),
            "Bench", ""
        )!!
        val records = with(stats.records) { listOf(heaviest, bestEstimated, mostReps, bestVolume) }
        assertEquals(List(4) { first }, records.map { it!!.date })
    }

    @Test
    fun setsOfMoreThanTwelveRepsHaveNoEstimate() {
        val stats = GymStats.exercise(daysOf(session(today, listOf(bench(set("40", "13"))))), "Bench", "")!!
        assertTrue(stats.chartsEstimatedMax)
        assertTrue(stats.points.isEmpty())
        assertNull(stats.records.bestEstimated)
        assertEquals(520.0, stats.records.bestVolume!!.value, 0.0)
    }

    @Test
    fun anExerciseLoggedTwiceInADayCountsWithAllItsSets() {
        val days = daysOf(session(today, listOf(bench(set("80", "5")), bench(set("60", "10")))))
        assertEquals(1000.0, GymStats.exercise(days, "Bench", "")!!.records.bestVolume!!.value, 0.0)
        assertEquals(2, GymStats.muscles(days, weeks = 1.0).single().sets)
        assertEquals(1, GymStats.exercises(days).size)
    }
}
