package com.apoorvdarshan.calorietracker.services.ai

import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.models.BodyMeasurement
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.testing.FudAITestState
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What Coach and Live Voice read from the app's real stores. */
@RunWith(AndroidJUnit4::class)
class CoachAppDataSourceTest {
    private val container
        get() = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FudAIApp).container
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.now(zone)

    private fun noon(daysAgo: Long) = today.minusDays(daysAgo).atTime(12, 0).atZone(zone).toInstant()

    private fun food(name: String, kcal: Int, daysAgo: Long) = FoodEntry(
        name = name, calories = kcal, protein = 20.0, carbs = 30.0, fat = 10.0, fiber = 6.0,
        timestamp = noon(daysAgo), source = FoodSource.MANUAL, mealType = MealType.LUNCH
    )

    private suspend fun ask(tool: String, vararg arguments: Pair<String, String>): JSONObject {
        val tools = CoachTools(
            weights = emptyList(), bodyFats = emptyList(), foods = emptyList(), appData = CoachAppDataSource(container)
        )
        return JSONObject(tools.run(tool, JSONObject(mapOf(*arguments)))).also { assertFalse("$tool: $it", it.has("error")) }
    }

    @Test
    fun everyLookupAnswersFromTheAppsStores() = runBlocking {
        FudAITestState.reset()
        val week = arrayOf("from" to today.minusDays(6).toString(), "to" to today.toString())
        // Nothing logged yet: every tool still answers.
        CoachAppData.toolNames.forEach { ask(it, *week) }

        container.foodRepository.addEntry(food("Oats", 400, daysAgo = 1))
        container.foodRepository.addEntry(food("Rice", 600, daysAgo = 1))
        container.foodRepository.addEntry(food("Soup", 300, daysAgo = -1))
        container.waterRepository.add(WaterEntry(date = noon(1), milliliters = 750))
        container.bodyMeasurementRepository.addEntry(BodyMeasurement(date = noon(1), waistCm = 84.5))
        container.prefs.updateImportedHealthWorkouts {
            listOf(
                ImportedHealthWorkout(
                    id = "run", exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, startedAt = noon(1),
                    endedAt = noon(1).plusSeconds(1_800), durationSeconds = 1_800, activeCalories = 300,
                    distanceMeters = 5_000.0, sourcePackage = "com.garmin", sourceName = "Garmin Connect",
                    diaryDateKey = today.minusDays(1).toString()
                )
            )
        }

        val day = ask("get_nutrition_totals", *week).getJSONArray("days")
        assertEquals("planned food is not eaten yet", 1, day.length())
        assertEquals(1_000, day.getJSONObject(0).getInt("calories"))
        assertEquals(12.0, day.getJSONObject(0).getDouble("fiber_g"), 0.0)

        assertEquals(750, ask("get_water_history", *week).getInt("average_ml"))

        val run = ask("get_health_workouts", *week).getJSONArray("workouts").getJSONObject(0)
        assertEquals("Running", run.getString("activity"))
        assertEquals("12:00", run.getString("time"))
        assertEquals(5.0, run.getDouble("distance_km"), 0.0)

        val measured = ask("get_body_measurements").getJSONArray("measurements").getJSONObject(0)
        assertEquals(84.5, measured.getDouble("waist_cm"), 0.0)

        val planned = ask("get_saved_foods").getJSONArray("planned").getJSONObject(0)
        assertEquals("Soup", planned.getString("name"))
        assertEquals("lunch", planned.getString("meal"))

        val insights = ask("get_insights")
        assertEquals(1, insights.getInt("logging_streak_days"))
        assertFalse(insights.getBoolean("food_logged_today"))
        assertTrue(insights.getJSONObject("energy").getInt("estimated_maintenance_calories") > 0)

        val guide = ask("get_app_guide")
        assertTrue(guide.getJSONArray("guide").length() > 30)
        assertEquals("off", guide.getJSONObject("settings_now").getJSONObject("reminders").getString("water"))
    }
}
