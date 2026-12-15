package com.apoorvdarshan.calorietracker.services.insights

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import com.apoorvdarshan.calorietracker.backup.CloudBackupArchive
import com.apoorvdarshan.calorietracker.backup.CloudBackupPolicy
import com.apoorvdarshan.calorietracker.backup.CloudBackupValue
import com.apoorvdarshan.calorietracker.data.HealthInsightsSettings
import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.CompletedExercise
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/** Gathering the health age inputs from made-up store data, the card's words, and the settings. */
class HealthInsightsInputTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val today: LocalDate = LocalDate.of(2026, 12, 15)
    private val window = HealthInsightsWindow.endingOn(today)
    private val profile = UserProfile(gender = Gender.MALE, heightCm = 178.0, weightKg = 80.0, activityLevel = ActivityLevel.MODERATE)

    private fun noon(day: LocalDate) = day.atTime(12, 0).atZone(zone).toInstant()
    private fun weight(day: LocalDate, kg: Double) = WeightEntry(date = noon(day), weightKg = kg)
    private fun session(day: LocalDate, minutes: Int) = WorkoutSession(
        diaryDateKey = day.toString(), startedAt = noon(day), completedAt = noon(day), durationSeconds = minutes * 60, exercises = emptyList()
    )
    private fun imported(day: LocalDate, minutes: Int) = ImportedHealthWorkout(
        id = "hc-$day-$minutes", exerciseType = 0, startedAt = noon(day), endedAt = noon(day).plusSeconds(minutes * 60L),
        durationSeconds = minutes * 60, sourcePackage = "com.example", diaryDateKey = day.toString()
    )

    // ── Window ──────────────────────────────────────────────────────

    @Test
    fun theWindowIs28DaysEndingToday() {
        assertEquals(today.minusDays(27), window.start)
        assertEquals(today, window.end)
        assertTrue(today.minusDays(27) in window)
        assertFalse(today.minusDays(28) in window)
        assertFalse(today.plusDays(1) in window)
    }

    // ── Weight and body fat ─────────────────────────────────────────

    @Test
    fun weightIsTheLatestEntryElseTheProfile() {
        assertEquals(80.0, HealthInsightsInputs.currentWeightKg(emptyList(), profile), 0.0)
        val weights = listOf(weight(today.minusDays(3), 84.0), weight(today, 82.5), weight(today.minusDays(40), 90.0))
        assertEquals(82.5, HealthInsightsInputs.currentWeightKg(weights, profile), 0.0)
    }

    @Test
    fun theStartingWeightNeedsTwoEntries14DaysApart() {
        assertNull(HealthInsightsInputs.startWeightKg(emptyList(), zone))
        assertNull(HealthInsightsInputs.startWeightKg(listOf(weight(today.minusDays(60), 90.0)), zone))
        // 13 days apart: not yet.
        assertNull(HealthInsightsInputs.startWeightKg(listOf(weight(today.minusDays(13), 90.0), weight(today, 88.0)), zone))
        // Exactly 14 days apart: the earliest counts, in any order.
        assertEquals(90.0, HealthInsightsInputs.startWeightKg(listOf(weight(today, 88.0), weight(today.minusDays(14), 90.0)), zone)!!, 0.0)
        // The earliest entry, not the first in the list.
        val many = listOf(weight(today.minusDays(5), 86.0), weight(today.minusDays(200), 101.0), weight(today, 85.0))
        assertEquals(101.0, HealthInsightsInputs.startWeightKg(many, zone)!!, 0.0)
    }

    @Test
    fun bodyFatIsTheLatestEntryElseTheProfile() {
        assertNull(HealthInsightsInputs.bodyFatFraction(emptyList(), profile))
        assertEquals(0.22, HealthInsightsInputs.bodyFatFraction(emptyList(), profile.copy(bodyFatPercentage = 0.22))!!, 0.0)
        val entries = listOf(BodyFatEntry(date = noon(today.minusDays(9)), bodyFatFraction = 0.25), BodyFatEntry(date = noon(today), bodyFatFraction = 0.19))
        assertEquals(0.19, HealthInsightsInputs.bodyFatFraction(entries, profile.copy(bodyFatPercentage = 0.30))!!, 0.0)
    }

    // ── Workouts ────────────────────────────────────────────────────

    @Test
    fun neverLoggingAWorkoutIsUnknownNotZero() {
        assertNull(HealthInsightsInputs.workoutMinutesPerWeek(emptyList(), emptyList(), window))
        // Logged before, but nothing in the window: zero minutes, which is known.
        assertEquals(0.0, HealthInsightsInputs.workoutMinutesPerWeek(listOf(session(today.minusDays(60), 45)), emptyList(), window)!!, 0.0)
        assertEquals(0.0, HealthInsightsInputs.workoutMinutesPerWeek(emptyList(), listOf(imported(today.minusDays(28), 30)), window)!!, 0.0)
    }

    @Test
    fun workoutMinutesAddInAppAndImportedSessionsInTheWindowOverFourWeeks() {
        val sessions = listOf(
            session(today, 60),
            session(window.start, 60),
            session(today.minusDays(28), 600), // a day before the window
            session(today.plusDays(1), 600)     // a future diary day
        )
        val imported = listOf(imported(today.minusDays(10), 120), imported(today.minusDays(40), 999))
        assertEquals((60 + 60 + 120) / 4.0, HealthInsightsInputs.workoutMinutesPerWeek(sessions, imported, window)!!, 1e-9)
        // A calculated-burn snapshot without saved timers adds nothing; an unreadable diary key is skipped.
        val snapshot = session(today, 0).copy(caloriesBurned = 300)
        val broken = session(today, 90).copy(diaryDateKey = "not a date")
        assertEquals(0.0, HealthInsightsInputs.workoutMinutesPerWeek(listOf(snapshot, broken), emptyList(), window)!!, 0.0)
    }

    @Test
    fun aBurnSnapshotCountsItsSavedTimersOnlyOnADayWithoutACompletedSession() {
        fun timed(seconds: Double?) = CompletedExercise(
            itemId = "running", name = "Running", targetMuscles = emptyList(), equipment = "", sets = emptyList(), durationSeconds = seconds
        )
        // The burn calculator saves the day with no session duration; the timers stay on its exercises.
        val snapshot = session(today, 0).copy(
            caloriesBurned = 300,
            healthSyncVersion = 2,
            exercises = listOf(timed(1_800.0), timed(600.0), timed(null), timed(Double.NaN), timed(-60.0))
        )
        assertEquals(40 / 4.0, HealthInsightsInputs.workoutMinutesPerWeek(listOf(snapshot), emptyList(), window)!!, 1e-9)
        // Only the day's newest snapshot counts.
        val older = snapshot.copy(healthSyncVersion = 1, exercises = listOf(timed(3_600.0)))
        assertEquals(40 / 4.0, HealthInsightsInputs.workoutMinutesPerWeek(listOf(older, snapshot), emptyList(), window)!!, 1e-9)
        // A completed session wins the day, even over a snapshot carrying a duration from Health.
        val completed = session(today, 45)
        val withDuration = snapshot.copy(durationSeconds = 3_600)
        assertEquals(45 / 4.0, HealthInsightsInputs.workoutMinutesPerWeek(listOf(withDuration, completed), emptyList(), window)!!, 1e-9)
    }

    // ── Steps ───────────────────────────────────────────────────────

    @Test
    fun stepsNeedHealthAccessAndSevenDays() {
        assertNull("Health Connect step access off", HealthInsightsInputs.stepsPerDay(null, window))
        val six = (0 until 6).map { today.minusDays(it.toLong()) to 8_000 }
        assertNull(HealthInsightsInputs.stepsPerDay(six, window))
        val seven = six + (today.minusDays(6) to 1_000)
        assertEquals((6 * 8_000 + 1_000) / 7.0, HealthInsightsInputs.stepsPerDay(seven, window)!!, 1e-9)
        // Days outside the window and days without steps do not count towards the seven.
        val outside = six + (today.minusDays(28) to 9_000) + (today.minusDays(7) to 0)
        assertNull(HealthInsightsInputs.stepsPerDay(outside, window))
    }

    // ── Water ───────────────────────────────────────────────────────

    @Test
    fun waterNeedsTrackingOnAndSevenLoggedDays() {
        fun drink(day: LocalDate, ml: Int) = WaterEntry(date = noon(day), milliliters = ml)
        val week = (0 until 7).flatMap { listOf(drink(today.minusDays(it.toLong()), 1_000), drink(today.minusDays(it.toLong()), 500)) }
        assertEquals(0.75, HealthInsightsInputs.waterGoalRatio(week, 2_000, trackingEnabled = true, window = window, zone = zone)!!, 1e-9)
        assertNull("tracking off", HealthInsightsInputs.waterGoalRatio(week, 2_000, trackingEnabled = false, window = window, zone = zone))
        assertNull("six days", HealthInsightsInputs.waterGoalRatio(week.drop(2), 2_000, true, window, zone))
        val withOld = week.drop(2) + drink(today.minusDays(28), 3_000)
        assertNull("a day outside the window", HealthInsightsInputs.waterGoalRatio(withOld, 2_000, true, window, zone))
        assertNull("no goal", HealthInsightsInputs.waterGoalRatio(week, 0, true, window, zone))
    }

    // ── Diet ────────────────────────────────────────────────────────

    private fun food(day: LocalDate, kcal: Int) = FoodEntry(
        name = "Lentil bowl", calories = kcal, protein = 30.0, carbs = 80.0, fat = 12.0, timestamp = noon(day), source = FoodSource.MANUAL,
        fiber = 14.0, addedSugar = 2.0, saturatedFat = 2.0, sodium = 600.0
    )

    @Test
    fun dietNeedsFiveScoredDaysInTheWindow() {
        val four = (0 until 4).map { food(today.minusDays(it.toLong()), 600) }
        assertNull(HealthInsightsInputs.dietQualityScore(four, window, zone))
        val withOutside = four + food(today.minusDays(28), 600) + food(today.minusDays(5), 400) // too small to score
        assertNull(HealthInsightsInputs.dietQualityScore(withOutside, window, zone))
        val five = four + food(today.minusDays(27), 600)
        val score = HealthInsightsInputs.dietQualityScore(five, window, zone)!!
        assertTrue(score in 0.0..100.0)
        assertEquals(DietQuality.scoreRange(five, window.start, window.end, zone, 5).score!!, score, 0.0)
    }

    @Test
    fun theInputJoinsEveryStore() {
        val input = HealthInsightsInputs.input(
            profile = profile.copy(bodyFatPercentage = 0.2), today = today, zone = zone,
            weights = listOf(weight(today.minusDays(20), 86.0), weight(today, 84.0)), bodyFats = emptyList(),
            sessions = listOf(session(today, 120)), imported = emptyList(), foods = emptyList(),
            stepDays = null, water = emptyList(), waterTrackingEnabled = true, waterGoalMl = 2_000, ageYears = 40
        )
        assertEquals(40, input.ageYears)
        assertEquals(84.0, input.weightKg, 0.0)
        assertEquals(86.0, input.startWeightKg!!, 0.0)
        assertEquals(0.2, input.bodyFatFraction!!, 0.0)
        assertEquals(30.0, input.workoutMinutesPerWeek!!, 0.0)
        assertNull(input.stepsPerDay)
        assertNull(input.dietQualityScore)
        assertNull(input.waterGoalRatio)
        val snapshot = HealthInsightsInputs.snapshot(input, waterTrackingEnabled = true)!!
        assertEquals(WaterReason.NotEnoughLogs, HealthInsightsFormat.waterReason(snapshot))
        assertEquals(DietReason.NotEnoughDays, HealthInsightsFormat.dietReason(snapshot))
        assertNull("under 18", HealthInsightsInputs.snapshot(input.copy(ageYears = 17), true))
        assertNull("no height", HealthInsightsInputs.snapshot(input.copy(heightCm = 0.0), true))
    }

    // ── Words on the card ───────────────────────────────────────────

    @Test
    fun signedYearsUseOneDecimalAndTheLocale() {
        assertEquals("+1.0", HealthInsightsFormat.signedYears(1.0, Locale.US))
        assertEquals("-1.5", HealthInsightsFormat.signedYears(-1.5, Locale.US))
        assertEquals("0.0", HealthInsightsFormat.signedYears(0.0, Locale.US))
        assertEquals("0.0", HealthInsightsFormat.signedYears(-0.04, Locale.US))
        assertEquals("-0.1", HealthInsightsFormat.signedYears(-0.05, Locale.US))
        assertEquals("+2.7", HealthInsightsFormat.signedYears(2.66, Locale.US))
        assertEquals("+1,2", HealthInsightsFormat.signedYears(1.2, Locale.GERMANY))
        assertEquals("27.1", HealthInsightsFormat.decimal1(27.08, Locale.US))
        assertEquals("8,200", HealthInsightsFormat.wholeNumber(8_200, Locale.US))
        assertEquals("8.200", HealthInsightsFormat.wholeNumber(8_200, Locale.GERMANY))
    }

    private fun snapshot(input: HealthAgeInput, water: Boolean = true) = HealthInsightsInputs.snapshot(input, water)!!
    private val base = HealthAgeInput(34, Gender.MALE, 178.0, 76.0, ActivityLevel.MODERATE)

    @Test
    fun reasonLinesFollowWhatTheEstimateUsed() {
        assertEquals(WeightReason.Bmi(24.0), HealthInsightsFormat.weightReason(snapshot(base)))
        val muscular = snapshot(base.copy(weightKg = 92.0, bodyFatFraction = 0.176))
        assertEquals(WeightReason.BodyFat(18), HealthInsightsFormat.weightReason(muscular))

        assertEquals(ActivityReason.Level, HealthInsightsFormat.activityReason(snapshot(base)))
        assertEquals(ActivityReason.Workouts(150), HealthInsightsFormat.activityReason(snapshot(base.copy(workoutMinutesPerWeek = 149.6))))
        assertEquals(ActivityReason.Steps(8_200), HealthInsightsFormat.activityReason(snapshot(base.copy(stepsPerDay = 8_200.0))))
        // A sparse log capped at the activity level reads as the activity level.
        assertEquals(ActivityReason.Level, HealthInsightsFormat.activityReason(snapshot(base.copy(activityLevel = ActivityLevel.ACTIVE, workoutMinutesPerWeek = 15.0))))

        assertEquals(DietReason.Score(72), HealthInsightsFormat.dietReason(snapshot(base.copy(dietQualityScore = 71.5))))
        assertEquals(DietReason.NotEnoughDays, HealthInsightsFormat.dietReason(snapshot(base)))

        assertEquals(WaterReason.Percent(80), HealthInsightsFormat.waterReason(snapshot(base.copy(waterGoalRatio = 0.8))))
        assertEquals(WaterReason.TrackingOff, HealthInsightsFormat.waterReason(snapshot(base, water = false)))
        assertEquals(WaterReason.NotEnoughLogs, HealthInsightsFormat.waterReason(snapshot(base)))
    }

    @Test
    fun theComparisonLineFollowsTheHeadline() {
        val estimate = snapshot(base).estimate // 33.0 at 34
        assertEquals(HealthAgeComparison.YOUNGER, HealthInsightsFormat.comparison(estimate, 34))
        assertEquals(HealthAgeComparison.MATCHES, HealthInsightsFormat.comparison(estimate, 33))
        assertEquals(HealthAgeComparison.OLDER, HealthInsightsFormat.comparison(estimate, 32))
        // 33.6 at 34 shows the whole year 34: it matches.
        val close = snapshot(base.copy(weightKg = 84.0, bodyFatFraction = 0.36)).estimate
        assertEquals(34, close.wholeYears)
        assertEquals(HealthAgeComparison.MATCHES, HealthInsightsFormat.comparison(close, 34))
    }

    // ── Settings ────────────────────────────────────────────────────

    @Test
    fun bothSwitchesAreOnByDefaultAndKeepAChoice() {
        assertTrue(HealthInsightsSettings.showHealthAge(emptyPreferences()))
        assertTrue(HealthInsightsSettings.showDietQualityScore(emptyPreferences()))
        val off = preferencesOf(booleanPreferencesKey("showHealthAge") to false, booleanPreferencesKey("showDietQualityScore") to false)
        assertFalse(HealthInsightsSettings.showHealthAge(off))
        assertFalse(HealthInsightsSettings.showDietQualityScore(off))
    }

    @Test
    fun aDriveBackupKeepsBothSwitches() {
        assertFalse(HealthInsightsSettings.SHOW_HEALTH_AGE in CloudBackupPolicy.excludedKeys)
        assertFalse(HealthInsightsSettings.SHOW_DIET_QUALITY_SCORE in CloudBackupPolicy.excludedKeys)
        val archive = File.createTempFile("health-insights", ".zip")
        try {
            CloudBackupArchive.pack(
                destination = archive,
                values = mapOf(
                    HealthInsightsSettings.SHOW_HEALTH_AGE to CloudBackupValue.bool(false),
                    HealthInsightsSettings.SHOW_DIET_QUALITY_SCORE to CloudBackupValue.bool(true)
                ),
                photos = emptyList(),
                exportedAt = "2026-12-15T12:00:00Z",
                appVersion = "test"
            )
            val values = CloudBackupArchive.readDocument(archive).payload.values
            assertEquals(false, values.getValue("showHealthAge").b)
            assertEquals(true, values.getValue("showDietQualityScore").b)
        } finally {
            archive.delete()
        }
    }
}