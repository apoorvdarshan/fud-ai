package com.apoorvdarshan.calorietracker.services.chatgptlink

import com.apoorvdarshan.calorietracker.models.DiaryDay
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.models.MealMicronutrientSnapshot
import com.apoorvdarshan.calorietracker.models.NutrientGroup
import com.apoorvdarshan.calorietracker.models.OptionalNutrient
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.services.voice.VoiceArguments
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.Base64

/** Everything in the app that is copied, read at one moment. */
internal class ChatGptLinkSnapshot(
    /** Logged food, without what is planned for later days. */
    val foods: List<FoodEntry>,
    /** Null while water tracking is off. */
    val water: List<WaterEntry>?,
    val profile: UserProfile?,
    val nutrientGoals: OptionalNutrientGoals = OptionalNutrientGoals.Default,
    val waterGoalMl: Int = 0,
    val dayStartMinutes: Int = 0,
    val appVersion: String = "",
    val now: Instant = Instant.now(),
    val zone: ZoneId = ZoneId.systemDefault()
)

/** What ChatGPT can see, as shared/chatgpt-link/README.md writes it. */
internal object ChatGptLinkContents {
    const val DAYS = 90L

    /** The nutrients of `log_meal` in computer_link_tools.json. */
    val nutrients: List<FoodNutrient> = FoodNutrient.entries.filter { it.group != NutrientGroup.SUPPLEMENTS }

    /** The last 90 days up to the diary's today, by date. A day with nothing in it is there too. */
    fun days(snapshot: ChatGptLinkSnapshot): Map<String, String> {
        val zone = snapshot.zone
        val today = DiaryDay.today(snapshot.now, zone, snapshot.dayStartMinutes)
        val first = today.minusDays(DAYS - 1)
        val start = first.atStartOfDay(zone).toInstant()
        // What other apps saved in Health Connect is never copied. Fud AI's own food that a
        // reinstall brought back from there has no origin, so it is copied like any other.
        val foods = snapshot.foods.filter { it.healthConnectOrigin == null && !it.timestamp.isBefore(start) }
            .groupBy { it.timestamp.atZone(zone).toLocalDate() }
        val water = snapshot.water?.filter { it.source == null && !it.date.isBefore(start) }
            ?.groupBy({ it.date.atZone(zone).toLocalDate() }, { it.milliliters })
        return (0 until DAYS).map(first::plusDays).associate { day ->
            day.toString() to day(foods[day].orEmpty(), water?.let { it[day].orEmpty().sum() }, zone)
        }
    }

    private fun day(foods: List<FoodEntry>, waterMl: Int?, zone: ZoneId): String = buildJsonObject {
        put("foods", JsonArray(foods.sortedWith(compareBy({ it.timestamp }, { it.id })).map { food(it, zone) }))
        // A day with nothing in it says nothing about water either.
        if (waterMl != null && (waterMl > 0 || foods.isNotEmpty())) put("water_ml", waterMl)
    }.toString()

    private fun food(entry: FoodEntry, zone: ZoneId): JsonObject = buildJsonObject {
        put("id", entry.id.toString())
        put("name", entry.name)
        put("meal", VoiceArguments.mealWireValue(entry.mealType))
        put("time", VoiceArguments.formatTime(entry.timestamp.atZone(zone).toLocalTime()))
        if (entry.hasKnownServingSize) amount("grams", entry.servingSizeGrams)
        amount("calories", entry.calories.toDouble())
        amount("protein_g", entry.protein)
        amount("carbs_g", entry.carbs)
        amount("fat_g", entry.fat)
        val amounts = MealMicronutrientSnapshot.from(entry)
        put("nutrients", buildJsonObject { nutrients.forEach { amount(it.storageKey, amounts[it]) } })
    }

    fun fingerprint(text: String): String =
        Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).copyOf(12))

    fun state(snapshot: ChatGptLinkSnapshot, writes: Boolean): String = buildJsonObject {
        put("platform", "android")
        put("app", snapshot.appVersion)
        put("time_zone", snapshot.zone.id)
        put("day_start_minutes", snapshot.dayStartMinutes)
        put("writes", writes)
        put("goals", buildJsonObject {
            snapshot.profile?.let {
                put("calories", it.effectiveCalories)
                put("protein_g", it.effectiveProtein)
                put("carbs_g", it.effectiveCarbs)
                put("fat_g", it.effectiveFat)
            }
            put("nutrients", buildJsonObject {
                OptionalNutrient.entries.filter { it.food in nutrients }.forEach {
                    // The app shows no goal of 0.
                    val goal = snapshot.nutrientGoals.goalFor(it)
                    if (goal > 0) amount(it.food.storageKey, goal)
                }
            })
        })
        if (snapshot.water != null) put("water", buildJsonObject { put("goal_ml", snapshot.waterGoalMl) })
    }.toString()

    /** At most 2 decimals, and none for a whole number. */
    private fun JsonObjectBuilder.amount(key: String, value: Double?) {
        if (value == null || !value.isFinite()) return
        val rounded = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP)
        val isWhole = rounded.stripTrailingZeros().scale() <= 0
        put(key, if (isWhole) JsonPrimitive(rounded.toLong()) else JsonPrimitive(rounded.toDouble()))
    }
}
