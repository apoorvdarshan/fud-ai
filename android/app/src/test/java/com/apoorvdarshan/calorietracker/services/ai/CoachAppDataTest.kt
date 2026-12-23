package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.OptionalNutrient
import com.apoorvdarshan.calorietracker.models.SupplementalNutrient
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.google.gson.GsonBuilder
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `shared/coach-data/examples.json`: iOS's `CoachAppDataTests` follows the same examples. */
class CoachAppDataTest {
    private val today = LocalDate.parse("2026-12-23")
    private val zone = ZoneId.of("Asia/Kolkata")

    init {
        SharedAiPrompts.install()
    }

    @Test
    fun rangesMatchTheSharedExamples() {
        for (example in SharedExample.load("coach-data")["ranges"].list) {
            val days = CoachAppData.Days.of(example["from"].orNull?.string, example["to"].orNull?.string, today)
            assertEquals(example["about"].string, example["result"].strings, listOf("${days.from}", "${days.to}"))
        }
    }

    @Test
    fun answersMatchTheSharedExamples() {
        val examples = SharedExample.load("coach-data")["answers"].list
        assertEquals(CoachAppData.toolNames.toSet(), examples.map { it["tool"].string }.toSet() + "get_app_guide")
        for (example in examples) {
            fun <T> input(type: DeserializationStrategy<T>): T = Json.decodeFromJsonElement(type, example["input"].value)
            val from = example["from"].orNull?.string
            val to = example["to"].orNull?.string
            val days = CoachAppData.Days.of(from, to, today)
            val answer = when (val tool = example["tool"].string) {
                "get_nutrition_totals" -> CoachAppData.answer(input(CoachAppData.Nutrition.serializer()), days)
                "get_water_history" -> CoachAppData.answer(input(CoachAppData.Water.serializer()), days)
                "get_steps" -> CoachAppData.answer(input(CoachAppData.Steps.serializer()), days)
                "get_health_workouts" -> CoachAppData.answer(input(CoachAppData.HealthWorkouts.serializer()), days)
                "get_body_measurements" -> CoachAppData.answer(
                    input(ListSerializer(CoachAppData.Measurement.serializer())),
                    days.takeUnless { from == null && to == null }
                )
                "get_saved_foods" -> CoachAppData.answer(input(CoachAppData.SavedFoods.serializer()))
                "get_insights" -> CoachAppData.answer(input(CoachAppData.Insights.serializer()))
                else -> error(tool)
            }
            assertEquals(
                example["about"].string,
                canonical(example["answer"].value),
                canonical(Json.parseToJsonElement(GsonBuilder().serializeNulls().create().toJson(answer)))
            )
        }
    }

    /** 200 and 200.0 are the same number, and the order of fields doesn't matter. */
    private fun canonical(value: JsonElement): JsonElement = when (value) {
        is JsonObject -> JsonObject(value.mapValues { canonical(it.value) })
        is JsonArray -> JsonArray(value.map(::canonical))
        is JsonNull -> value
        is JsonPrimitive -> value.takeIf { it.isString }?.let { it } ?: value.doubleOrNull?.let(::JsonPrimitive) ?: value
    }

    @Test
    fun everyToolIsDescribedAndOfferedOnlyWithItsData() {
        assertEquals(8, CoachAppData.toolNames.size)
        assertTrue(CoachAppData.toolNames.none { it in CoachTools.TOOL_NAMES })
        for (name in CoachAppData.toolNames) {
            assertTrue(name, CoachTools.toolDescription(name).length > 40)
            assertEquals(name, "object", CoachTools.parameterSchemaFor(name)["type"])
        }
        assertEquals(listOf("from", "to"), CoachTools.parameterSchemaFor("get_steps")["required"])
        assertFalse(CoachTools.parameterSchemaFor("get_body_measurements").containsKey("required"))
        assertEquals(emptyMap<String, Any>(), CoachTools.parameterSchemaFor("get_insights")["properties"])

        assertFalse("get_steps" in tools(null).availableToolNames)
        val names = tools { _, _, _ -> null }.availableToolNames
        assertEquals(CoachTools.TOOL_NAMES + CoachAppData.toolNames, names)
        // The hosted proxy takes 32 functions from Coach; two more are its proposal cards.
        assertTrue(names.size + CoachTools.PROPOSAL_TOOL_NAMES.size <= 32)
    }

    @Test
    fun coachAsksTheDataFirstAndKeepsItsOwnTools() = runBlocking {
        val tools = tools { name, from, to -> if (name == "get_steps") mapOf("asked" to "$from $to") else null }
        assertEquals(
            """{"asked":"2026-12-01 2026-12-07"}""",
            tools.run("get_steps", mapOf("from" to "2026-12-01", "to" to "2026-12-07"))
        )
        assertTrue(tools.run("get_data_summary", emptyMap<String, Any?>()).contains("weights"))
        assertTrue(tools.run("get_nothing", emptyMap<String, Any?>()).contains("Unknown tool"))
    }

    private fun tools(appData: CoachAppDataReader?) =
        CoachTools(weights = emptyList(), bodyFats = emptyList(), foods = emptyList(), appData = appData)

    @Test
    fun theGuideHasAndroidDirectionsForEveryTopic() {
        val guide = CoachAppData.guide(mapOf("water_tracking" to true))
        @Suppress("UNCHECKED_CAST")
        val topics = guide["guide"] as List<Map<String, String>>
        assertEquals(CoachAppData.catalog.guide.size, topics.size)
        assertTrue(topics.any { it.getValue("how").contains("Health Connect") })
        assertTrue(topics.none { it.getValue("how").contains("Apple Health") || it.getValue("how").contains("iPhone") })
    }

    @Test
    fun aDaysFoodsAreAddedUpAndUnknownNutrientsLeftOut() {
        fun food(day: String, kcal: Int, fiber: Double?) = FoodEntry(
            name = "Food", calories = kcal, protein = 10.0, carbs = 20.0, fat = 5.0, fiber = fiber,
            timestamp = LocalDate.parse(day).atTime(23, 30).atZone(zone).toInstant(), source = FoodSource.MANUAL, mealType = MealType.LUNCH
        )
        val foods = listOf(
            food("2026-12-20", 100, 1.0), food("2026-12-21", 400, 8.0), food("2026-12-21", 600, null),
            food("2026-12-22", 300, null)
        )
        val days = CoachAppDataSource.nutritionDays(
            foods, CoachAppData.Days.of("2026-12-21", "2026-12-22", today), zone
        ).sortedBy { it.day }
        assertEquals(listOf("2026-12-21" to 1_000, "2026-12-22" to 300), days.map { it.day to it.calories })
        assertEquals(mapOf("fiber_g" to 8.0), days[0].nutrients)
        assertTrue(days[1].nutrients.isEmpty())
    }

    @Test
    fun everyGoalHasTheNameItsFoodsUse() {
        val everything = FoodEntry(
            name = "All", calories = 1, protein = 1.0, carbs = 1.0, fat = 1.0, source = FoodSource.MANUAL,
            sugar = 1.0, addedSugar = 1.0, fiber = 1.0, saturatedFat = 1.0, cholesterol = 1.0, caffeine = 1.0,
            sodium = 1.0, potassium = 1.0, transFat = 1.0, calcium = 1.0, iron = 1.0, magnesium = 1.0, zinc = 1.0,
            vitaminA = 1.0, vitaminC = 1.0, vitaminD = 1.0, vitaminB12 = 1.0, vitaminE = 1.0, vitaminK = 1.0,
            folate = 1.0, omega3 = 1.0,
            supplementalNutrients = (SupplementalNutrient.entries.map { it.storageKey } + FoodNutrient.traces.map { it.storageKey })
                .associateWith { 1.0 }
        )
        val known = CoachTools.nutrients(everything).keys
        val missing = OptionalNutrient.entries.map(CoachAppDataSource::goalKey).filterNot { it in known }
        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun theStreakStandsUntilTheDayIsOver() {
        fun days(vararg back: Long) = back.map { today.minusDays(it) }.toSet()
        assertEquals(0, CoachAppDataSource.streak(emptySet(), today))
        assertEquals(3, CoachAppDataSource.streak(days(0, 1, 2, 4), today))
        assertEquals(2, CoachAppDataSource.streak(days(1, 2, 4), today))
        assertEquals(0, CoachAppDataSource.streak(days(2, 3), today))
    }

    @Test
    fun coachIsToldTheMaintenanceTheAppShows() {
        val profile = UserProfile().copy(planMaintenance = 2_345, planMaintenanceFromLogs = true)
        val summary = CoachContext.summaryLines(
            profile = profile, weights = emptyList(), bodyFats = emptyList(), foods = emptyList(),
            heightMetric = true, weightMetric = true
        ).joinToString("\n")
        assertTrue(summary, "Maintenance the app shows: 2345 kcal/day, from their food and weight logs" in summary)
        val unplanned = CoachAppDataSource.maintenance(profile.copy(planMaintenance = null), emptyList(), emptyList())
        assertEquals(profile.maintenanceBreakdown.maintenanceCalories, unplanned.calories)
        assertFalse(unplanned.isFromLogs)
        assertNull(CoachAppData.parameterSchema("get_weight_history"))
    }
}
