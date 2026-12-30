package com.apoorvdarshan.calorietracker.models

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.apoorvdarshan.calorietracker.ui.progress.cardioRateTicks
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.util.Locale

class CardioDistanceTest {
    private val shared by lazy {
        var dir = File(".").absoluteFile
        while (!File(dir, "shared/cardio/activities.json").exists()) dir = dir.parentFile ?: error("activities.json not found")
        Json.parseToJsonElement(File(dir, "shared/cardio/activities.json").readText()).jsonObject
    }
    private val rates = mapOf(
        "pace" to CardioRate.PACE, "speed" to CardioRate.SPEED, "pace100" to CardioRate.PACE_100, "pace500" to CardioRate.PACE_500
    )
    private val json = Json { ignoreUnknownKeys = true }
    private val today = LocalDate.of(2026, 12, 30)

    @Test
    fun theSportsAreTheOnesInTheSharedFile() {
        val expected = shared.getValue("activities").jsonArray.map { it.jsonObject }.associate {
            it.getValue("id").jsonPrimitive.content to
                (it.getValue("sport").jsonPrimitive.content to rates.getValue(it.getValue("rate").jsonPrimitive.content))
        }
        assertEquals(expected, CardioDistance.sports.mapValues { (_, sport) -> sport.name.lowercase() to sport.rate })
    }

    @Test
    fun theSharedExamplesShowTheSame() {
        shared.getValue("examples").jsonArray.map { it.jsonObject }.forEach { example ->
            val rate = rates.getValue(example.getValue("rate").jsonPrimitive.content)
            val value = CardioDistance.rateValue(
                rate, example.getValue("distanceMeters").jsonPrimitive.double, example.getValue("seconds").jsonPrimitive.double,
                metric = !example.getValue("imperial").jsonPrimitive.boolean
            )!!
            assertEquals("$example", example.getValue("shown").jsonPrimitive.content, CardioDistance.rateText(rate, value, Locale.US))
        }
    }

    @Test
    fun aRateNeedsADistanceAndATimeThatCanBeRight() {
        for (meters in listOf(null, 0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, 1_000_000.1)) {
            assertNull(CardioDistance.rateValue(CardioRate.PACE, meters, 600.0, true))
        }
        for (seconds in listOf(null, 0.0, -1.0, Double.NaN)) {
            assertNull(CardioDistance.rateValue(CardioRate.SPEED, 5_000.0, seconds, true))
        }
        assertEquals(1_000_000.0, CardioDistance.valid(1_000_000.0)!!, 0.0)
    }

    @Test
    fun aDistanceIsTypedInItsSportsUnit() {
        val miles = CardioDistance.unit(CardioSport.RUN, metric = false)
        assertEquals(1_609.344, CardioDistance.metersFromInput("1", miles)!!, 1e-9)
        assertEquals(CardioDistanceUnit.YARDS, CardioDistance.unit(CardioSport.SWIM, metric = false))
        assertEquals(CardioDistanceUnit.METERS, CardioDistance.unit(CardioSport.ROW, metric = false))
        val km = CardioDistanceUnit.KILOMETERS
        assertEquals("5.25", CardioDistance.sanitizeInput("5,257", "5,25", km))
        assertEquals("5.", CardioDistance.sanitizeInput("5.", "5", km))
        assertEquals("150", CardioDistance.sanitizeInput("1.5a0", "15", CardioDistanceUnit.METERS))
        assertEquals("999", CardioDistance.sanitizeInput("9999", "999", km))
        assertEquals("12", CardioDistance.sanitizeInput("\u0661\u0662", "", km))
        assertNull(CardioDistance.metersFromInput("", km))
        assertNull(CardioDistance.metersFromInput("0.0", km))
        assertNull(CardioDistance.metersFromInput(".", km))
        assertEquals("5.25", CardioDistance.input(5_250.0, km))
        assertEquals("100", CardioDistance.input(100_000.0, km))
        assertEquals("", CardioDistance.input(null, km))
    }

    @Test
    fun aTimeIsTypedInHoursMinutesAndSeconds() {
        assertEquals(3_930.0, CardioTimeInput("1", "5", "30").totalSeconds!!, 0.0)
        assertEquals(5_400.0, CardioTimeInput(minutes = "90").totalSeconds!!, 0.0)
        assertEquals(86_400.0, CardioTimeInput(hours = "999").totalSeconds!!, 0.0)
        assertNull(CardioTimeInput("0", "00", "").totalSeconds)
        assertEquals(CardioTimeInput("1", "05", "30"), CardioTimeInput.from(3_930.9))
        assertEquals(CardioTimeInput("", "25", "00"), CardioTimeInput.from(1_500.0))
        assertEquals(CardioTimeInput(), CardioTimeInput.from(0.0))
    }

    @Test
    fun recordsSavedBeforeDistanceStillLoad() {
        val planned = Json.encodeToString(PlannedExercise.serializer(), planned("Running_Outdoor", 5_000.0, 1_500.0))
        assertEquals(5_000.0, json.decodeFromString(PlannedExercise.serializer(), planned).distance!!, 0.0)
        val old = planned.replace(Regex(",\"distanceMeters\":[0-9.E]+"), "")
        assertTrue("distanceMeters" !in old)
        assertNull(json.decodeFromString(PlannedExercise.serializer(), old).distance)
        val bad = planned.replace(Regex("\"distanceMeters\":[0-9.E]+"), "\"distanceMeters\":-4.0")
        assertNull(json.decodeFromString(PlannedExercise.serializer(), bad).distance)
    }

    @Test
    fun importedTypesHaveTheirSport() {
        assertEquals(CardioSport.RUN, CardioDistance.importedSport(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL))
        assertEquals(CardioSport.WALK, CardioDistance.importedSport(ExerciseSessionRecord.EXERCISE_TYPE_HIKING))
        assertEquals(CardioSport.SWIM, CardioDistance.importedSport(ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER))
        assertNull(CardioDistance.importedSport(ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING))
    }

    // MARK: - Progress

    @Test
    fun aWorkoutThatWasAlsoImportedCountsOnce() {
        val plans = plans(
            today to listOf(planned("Running_Outdoor", 5_000.0, 1_500.0), planned("Running_Treadmill", 5_100.0, 1_600.0)),
            today.minusDays(1) to listOf(planned("Running_Outdoor", 5_000.0, null), planned("Bicycling", 5_000.0, 900.0))
        )
        val imported = listOf(imported("a", today, 5_200.0), imported("b", today.minusDays(1), 5_600.0))
        val entries = CardioDistanceProgress.entries(plans, emptyList(), imported, today)

        // The closest one of today is replaced; yesterday's differs by more than 10%, and the ride is another sport.
        assertEquals(
            listOf(5_000.0, 5_200.0),
            entries.filter { it.day == today }.map { it.meters }.sorted()
        )
        assertEquals(3, entries.count { it.day == today.minusDays(1) })
        assertEquals(listOf(CardioSport.RUN, CardioSport.RIDE), CardioDistanceProgress.sports(entries, today))
    }

    @Test
    fun completedWorkoutsOnlySpeakForDaysTheDiaryNoLongerHas() {
        val plans = plans(today to listOf(planned("Running_Outdoor", 5_000.0, 1_500.0)))
        val sessions = listOf(session(today, 4_000.0, 1), session(today.minusDays(2), 3_000.0, 1), session(today.minusDays(2), 3_500.0, 2))
        val entries = CardioDistanceProgress.entries(plans, sessions, emptyList(), today)
        assertEquals(listOf(3_500.0, 5_000.0), entries.map { it.meters })
    }

    @Test
    fun aDistanceOlderThanAYearOrStillToComeHidesTheSection() {
        val plans = plans(
            today.minusYears(1).minusDays(1) to listOf(planned("Running_Outdoor", 5_000.0, 1_500.0)),
            today.plusDays(1) to listOf(planned("Running_Outdoor", 5_000.0, 1_500.0)),
            today to listOf(planned("Bench_Press", 5_000.0, 1_500.0), planned("Running_Outdoor", null, 1_500.0))
        )
        assertTrue(CardioDistanceProgress.sports(CardioDistanceProgress.entries(plans, emptyList(), emptyList(), today), today).isEmpty())
    }

    @Test
    fun weeksFollowTheFirstDayAndTheirPaceIsTotalTimeByTotalDistance() {
        // 2026-12-30 is a Wednesday.
        val entries = listOf(
            entry(today, 5_000.0, 1_500.0), entry(today.minusDays(3), 10_000.0, 3_600.0), entry(today, 2_000.0, null),
            entry(today.minusDays(20), 4_000.0, 1_200.0)
        )
        val monday = CardioDistanceProgress.weeks(entries, CardioSport.RUN, today.minusDays(29), today, DayOfWeek.MONDAY)
        assertEquals(LocalDate.of(2026, 12, 7), monday.first().start)
        assertEquals(listOf(4_000.0, 0.0, 10_000.0, 7_000.0), monday.map { it.meters })
        assertEquals(300.0, monday.last().rate(CardioRate.PACE, metric = true)!!, 1e-9)
        assertNull(monday[1].rate(CardioRate.PACE, metric = true))

        // The Sunday run belongs to this week when weeks start on Sunday.
        val sunday = CardioDistanceProgress.weeks(entries, CardioSport.RUN, today.minusDays(29), today, DayOfWeek.SUNDAY)
        assertEquals(17_000.0, sunday.last().meters, 0.0)
        assertEquals(5_100.0 / 15, sunday.last().rate(CardioRate.PACE, metric = true)!!, 1e-9)

        // Four weeks before this one: 4 km and 10 km, the empty ones count as 0.
        val comparison = CardioDistanceProgress.comparison(entries, CardioSport.RUN, DayOfWeek.MONDAY, today)
        assertEquals(7_000.0, comparison.thisWeek, 0.0)
        assertEquals(3_500.0, comparison.average, 0.0)
        assertTrue(CardioDistanceProgress.weeks(entries, CardioSport.SWIM, today.minusDays(29), today, DayOfWeek.MONDAY).isEmpty())
    }

    @Test
    fun aWeekLongerThanOneWorkoutCanBeStillHasAPace() {
        val week = CardioDistanceWeek(today, 1_500_000.0, 1_500_000.0, 180_000.0)
        assertEquals(30.0, week.rate(CardioRate.SPEED, metric = true)!!, 1e-9)
    }

    @Test
    fun rateTicksCoverTheLineAndPutFasterOnTop() {
        listOf(listOf(300.0), listOf(290.0, 345.0), listOf(95.0, 1_900.0)).forEach { paces ->
            val ticks = cardioRateTicks(CardioRate.PACE, paces)
            assertTrue("$ticks", ticks.size in 2..6 && ticks == ticks.sorted())
            assertTrue("$ticks", paces.all { -it in ticks.first()..ticks.last() })
        }
        val speed = cardioRateTicks(CardioRate.SPEED, listOf(20.0))
        assertTrue("$speed", speed.size >= 2 && 20.0 in speed.first()..speed.last())
    }

    private fun entry(day: LocalDate, meters: Double, seconds: Double?) = CardioDistanceEntry(CardioSport.RUN, day, meters, seconds)

    private fun plans(vararg days: Pair<LocalDate, List<PlannedExercise>>) =
        days.associate { (day, exercises) -> day.toString() to WorkoutDayPlan(day.toString(), exercises) }

    private fun planned(id: String, meters: Double?, seconds: Double?) = PlannedExercise(
        itemId = id, name = id, level = "", imagePaths = emptyList(), force = "", mechanic = "", category = "cardio",
        equipment = "", primaryMuscles = emptyList(), secondaryMuscles = emptyList(), instructions = emptyList(),
        timer = seconds?.let { ExerciseTimer(accumulatedSeconds = it, savedDurationSeconds = it) }, distanceMeters = meters
    )

    private fun session(day: LocalDate, meters: Double, version: Int): WorkoutSession {
        val at = Instant.parse("${day}T12:00:00Z")
        return WorkoutSession(
            diaryDateKey = day.toString(), startedAt = at, completedAt = at, healthSyncVersion = version,
            exercises = listOf(
                CompletedExercise(
                    itemId = "Running_Outdoor", name = "Running", targetMuscles = emptyList(), equipment = "", sets = emptyList(),
                    durationSeconds = 1_500.0, distanceMeters = meters
                )
            )
        )
    }

    private fun imported(id: String, day: LocalDate, meters: Double): ImportedHealthWorkout {
        val at = Instant.parse("${day}T12:00:00Z")
        return ImportedHealthWorkout(
            id = id, exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, startedAt = at, endedAt = at.plusSeconds(1_500),
            durationSeconds = 1_500, activeCalories = null, distanceMeters = meters, sourcePackage = "com.strava",
            sourceName = "Strava", diaryDateKey = day.toString()
        )
    }
}
