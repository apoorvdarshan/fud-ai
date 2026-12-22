package com.apoorvdarshan.calorietracker.services.insights

import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.Gender
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Every case in the shared vectors (shared/health-insights/vectors.json), which the iOS app checks too. */
class HealthInsightsVectorTest {
    private val vectors: JSONObject by lazy {
        val stream = javaClass.classLoader!!.getResourceAsStream("health_insights_vectors.json")
            ?: error("health_insights_vectors.json is missing from the test resources")
        JSONObject(stream.bufferedReader().use { it.readText() })
    }

    private fun entry(json: JSONObject): DietQualityEntry {
        val nutrients = DietNutrient.entries.mapNotNull { n ->
            if (json.has(n.key) && !json.isNull(n.key)) n to json.getDouble(n.key) else null
        }.toMap()
        // Every key in a vector entry must be one the engine knows, or a nutrient would go unread.
        val known = setOf("calories", "protein", "carbs", "fat") + DietNutrient.entries.map { it.key }
        json.keys().forEach { assertTrue("unknown vector key $it", it in known) }
        return DietQualityEntry(json.getDouble("calories"), json.getDouble("protein"), json.getDouble("carbs"), json.getDouble("fat"), nutrients)
    }

    private fun day(array: JSONArray): List<DietQualityFood> = (0 until array.length()).map { entry(array.getJSONObject(it)) }

    private fun component(key: String) = DietQualityComponent.entries.single { it.key == key }

    private fun assertComponents(name: String, expected: JSONObject, actual: Map<DietQualityComponent, Double>) {
        val keys = expected.keys().asSequence().toSet()
        assertEquals("$name components", keys, actual.keys.map { it.key }.toSet())
        for (key in keys) assertEquals("$name $key", expected.getDouble(key), actual.getValue(component(key)), 1e-6)
    }

    @Test
    fun everyDayVector() {
        val days = vectors.getJSONArray("dietQualityDays")
        assertEquals(17, days.length())
        for (i in 0 until days.length()) {
            val case = days.getJSONObject(i)
            val name = case.getString("name")
            val expected = case.getJSONObject("expected")
            val result = DietQuality.scoreDay(day(case.getJSONArray("entries")))
            if (expected.getBoolean("scored")) {
                val scored = result as? DietQualityDayResult.Scored ?: return fail("$name: expected a score, got $result")
                assertEquals(name, expected.getDouble("score"), scored.score, 1e-6)
                assertEquals(name, expected.getInt("rounded"), scored.rounded)
                assertComponents(name, expected.getJSONObject("components"), scored.components)
            } else {
                val unscored = result as? DietQualityDayResult.NotScored ?: return fail("$name: expected no score, got $result")
                assertEquals(name, expected.getString("reason"), unscored.reason.key)
            }
        }
    }

    @Test
    fun everyPeriodVector() {
        val periods = vectors.getJSONArray("dietQualityPeriods")
        assertEquals(5, periods.length())
        for (i in 0 until periods.length()) {
            val case = periods.getJSONObject(i)
            val name = case.getString("name")
            val expected = case.getJSONObject("expected")
            val daysJson = case.getJSONArray("days")
            val result = DietQuality.scorePeriod((0 until daysJson.length()).map { day(daysJson.getJSONArray(it)) })
            assertEquals(name, expected.getBoolean("available"), result.available)
            assertEquals(name, expected.getInt("scoredDays"), result.scoredDays)
            if (!result.available) {
                assertNull(result.score)
                assertNull(result.grade)
                continue
            }
            assertEquals(name, expected.getDouble("score"), result.score!!, 1e-6)
            assertEquals(name, expected.getInt("rounded"), result.rounded)
            assertEquals(name, expected.getString("grade"), result.grade!!.key)
            assertComponents(name, expected.getJSONObject("components"), result.components)
            assertEquals(name, expected.optString("lowest").ifEmpty { null }, result.lowest?.key)
        }
    }

    private fun input(json: JSONObject): HealthAgeInput {
        fun optional(key: String): Double? = if (json.has(key) && !json.isNull(key)) json.getDouble(key) else null
        return HealthAgeInput(
            ageYears = json.getInt("ageYears"),
            sex = Gender.entries.single { it.name.lowercase() == json.getString("sex") },
            heightCm = json.getDouble("heightCm"),
            weightKg = json.getDouble("weightKg"),
            activityLevel = when (json.getString("activityLevel")) {
                "sedentary" -> ActivityLevel.SEDENTARY
                "light" -> ActivityLevel.LIGHT
                "moderate" -> ActivityLevel.MODERATE
                "active" -> ActivityLevel.ACTIVE
                "veryActive" -> ActivityLevel.VERY_ACTIVE
                "extraActive" -> ActivityLevel.EXTRA_ACTIVE
                else -> error("unknown activity level")
            },
            bodyFatFraction = optional("bodyFatFraction"),
            startWeightKg = optional("startWeightKg"),
            workoutMinutesPerWeek = optional("workoutMinutesPerWeek"),
            stepsPerDay = optional("stepsPerDay"),
            dietQualityScore = optional("dietQualityScore"),
            waterGoalRatio = optional("waterGoalRatio")
        )
    }

    @Test
    fun everyHealthAgeVector() {
        val people = vectors.getJSONArray("healthAge")
        assertEquals(20, people.length())
        for (i in 0 until people.length()) {
            val case = people.getJSONObject(i)
            val name = case.getString("name")
            val expected = case.getJSONObject("expected")
            val result = HealthAge.estimate(input(case.getJSONObject("input")))
            if (!expected.getBoolean("available")) {
                val unavailable = result as? HealthAgeResult.Unavailable ?: return fail("$name: expected no estimate")
                assertEquals(name, expected.getString("reason"), unavailable.reason.key)
                continue
            }
            val e = result as? HealthAgeResult.Estimate ?: return fail("$name: expected an estimate, got $result")
            // Displayed values are rounded on both platforms, so they must match exactly.
            assertEquals(name, expected.getDouble("healthAge"), e.healthAge, 0.0)
            assertEquals(name, expected.getInt("wholeYears"), e.wholeYears)
            assertEquals(name, expected.getDouble("difference"), e.difference, 0.0)
            assertEquals(name, expected.getDouble("bmi"), e.bmi, 0.0)
            assertEquals(name, expected.getDouble("totalYears"), e.totalYears, 0.0)
            val factors = expected.getJSONObject("factors")
            val weight = factors.getJSONObject("weight")
            assertEquals(name, weight.getDouble("years"), e.weightYears, 0.0)
            assertEquals(name, weight.getString("source"), e.weightSource.key)
            val activity = factors.getJSONObject("activity")
            assertEquals(name, activity.getDouble("years"), e.activityYears, 0.0)
            assertEquals(name, activity.getString("source"), e.activitySource.key)
            val diet = factors.getJSONObject("diet")
            assertEquals(name, diet.getDouble("years"), e.dietYears, 0.0)
            assertEquals(name, diet.getBoolean("used"), e.dietUsed)
            val water = factors.getJSONObject("water")
            assertEquals(name, water.getDouble("years"), e.waterYears, 0.0)
            assertEquals(name, water.getBoolean("used"), e.waterUsed)
            if (expected.isNull("sinceStartYears")) assertNull(name, e.sinceStartYears)
            else assertEquals(name, expected.getDouble("sinceStartYears"), e.sinceStartYears!!, 0.0)
        }
    }

    @Test
    fun roundingNeverShowsNegativeZero() {
        assertEquals(0.0, HealthAge.round1(-0.04), 0.0)
        assertTrue("no -0.0", 1.0 / HealthAge.round1(-0.04) > 0)
        assertEquals(-0.1, HealthAge.round1(-0.05), 0.0)
        assertEquals(0.1, HealthAge.round1(0.05), 0.0)
        assertEquals(3, HealthAge.roundHalfUp(2.5))
        assertEquals(-2, HealthAge.roundHalfUp(-2.5))
    }

    @Test
    fun fewLoggedWorkoutsDoNotCountAgainstSomeoneWhoTrainsElsewhere() {
        fun estimate(input: HealthAgeInput) = HealthAge.estimate(input) as HealthAgeResult.Estimate
        val base = HealthAgeInput(40, Gender.MALE, 180.0, 80.0, ActivityLevel.ACTIVE)
        val stated = estimate(base).activityYears
        val few = base.copy(workoutMinutesPerWeek = 4.0, stepsPerDay = 2_000.0)
        assertTrue(estimate(few).activityYears > stated)
        assertEquals(stated, estimate(few.copy(trainsOutsideApp = true)).activityYears, 0.0)
        // Plenty logged still counts in their favour.
        val logged = estimate(few.copy(trainsOutsideApp = true, workoutMinutesPerWeek = 600.0))
        assertEquals(HealthAgeActivitySource.WORKOUTS, logged.activitySource)
        assertTrue(logged.activityYears < stated)
    }

    @Test
    fun invalidInputIsUnknownNotACrash() {
        val base = HealthAgeInput(30, Gender.FEMALE, 165.0, 60.0, ActivityLevel.LIGHT)
        assertEquals(HealthAgeUnavailableReason.MISSING_BODY, (HealthAge.estimate(base.copy(weightKg = Double.NaN)) as HealthAgeResult.Unavailable).reason)
        assertEquals(HealthAgeUnavailableReason.MISSING_BODY, (HealthAge.estimate(base.copy(heightCm = -1.0)) as HealthAgeResult.Unavailable).reason)
        val noisy = HealthAge.estimate(base.copy(stepsPerDay = Double.NaN, dietQualityScore = Double.POSITIVE_INFINITY, waterGoalRatio = Double.NaN, startWeightKg = 0.0))
            as HealthAgeResult.Estimate
        assertEquals(HealthAgeActivitySource.ACTIVITY_LEVEL, noisy.activitySource)
        assertFalse(noisy.dietUsed)
        assertFalse(noisy.waterUsed)
        assertNull(noisy.sinceStartYears)
        // Body fat outside 2% to 70% is ignored.
        val heavy = base.copy(weightKg = 80.0)
        assertEquals(HealthAgeWeightSource.BMI, (HealthAge.estimate(heavy.copy(bodyFatFraction = 0.01)) as HealthAgeResult.Estimate).weightSource)
        // Negative or NaN nutrients read as nothing rather than breaking the day.
        val odd = DietQuality.scoreDay(listOf(DietQualityEntry(800.0, 40.0, 90.0, 25.0, mapOf(DietNutrient.FIBER to Double.NaN, DietNutrient.SODIUM to -5.0))))
        assertTrue(odd is DietQualityDayResult.NotScored)
        assertEquals(DietQualityUnscoredReason.TOO_FEW_CALORIES,
            (DietQuality.scoreDay(listOf(DietQualityEntry(-900.0, 0.0, 0.0, 0.0))) as DietQualityDayResult.NotScored).reason)
    }
}