package com.apoorvdarshan.calorietracker.services.ai

import android.util.Log
import com.apoorvdarshan.calorietracker.BuildConfig
import com.apoorvdarshan.calorietracker.models.FoodNutrient
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Answers one of [CoachAppData.toolNames], or null for another tool. */
fun interface CoachAppDataReader {
    suspend fun answer(name: String, from: String?, to: String?): Map<String, Any?>?
}

/**
 * The lookups Coach and Live Voice have beyond the logs in [CoachTools]: nutrition against goals,
 * water, steps, watch workouts, measurements, saved foods, insights and the app guide.
 *
 * Their names, descriptions and the guide are in `coach_app_tools.json`, which Android reads from
 * iOS's resources. This part turns plain values into the answers; [CoachAppDataSource] reads the
 * stores. shared/coach-data/examples.json has the answers both apps must give.
 */
object CoachAppData {
    const val ASSET_NAME = "coach_app_tools.json"

    // MARK: - Catalog

    @Suppress("EnumEntryName")
    @Serializable
    enum class DateRange { none, optional, required }

    @Serializable
    data class Tool(val name: String, val description: String, val range: DateRange)

    @Serializable
    data class Topic(val topic: String, val how: String? = null, val android: String? = null)

    @Serializable
    data class Catalog(val tools: List<Tool> = emptyList(), val guide: List<Topic> = emptyList())

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var loaded: Lazy<Catalog> = lazy { error("CoachAppData.install has not been called") }

    /** The app passes its asset, unit tests the file. Read once, on first use, from any thread. */
    fun install(readText: () -> String) {
        loaded = lazy { json.decodeFromString(Catalog.serializer(), readText()) }
    }

    /** A file that can't be read fails a debug build. A release build only goes without these tools. */
    val catalog: Catalog
        get() = runCatching { loaded.value }.getOrElse {
            if (BuildConfig.DEBUG) throw IllegalStateException("$ASSET_NAME could not be read", it)
            Log.e("CoachAppData", "$ASSET_NAME could not be read", it)
            Catalog()
        }

    val toolNames: List<String> get() = catalog.tools.map { it.name }

    fun description(name: String): String? = catalog.tools.firstOrNull { it.name == name }?.description

    fun parameterSchema(name: String): Map<String, Any>? {
        val tool = catalog.tools.firstOrNull { it.name == name } ?: return null
        if (tool.range == DateRange.none) return mapOf("type" to "object", "properties" to emptyMap<String, Any>())
        val optional = if (tool.range == DateRange.optional) "Optional " else ""
        return buildMap {
            put("type", "object")
            put(
                "properties",
                mapOf(
                    "from" to mapOf("type" to "string", "description" to "${optional}ISO date yyyy-MM-dd, inclusive start"),
                    "to" to mapOf("type" to "string", "description" to "${optional}ISO date yyyy-MM-dd, inclusive end")
                )
            )
            if (tool.range == DateRange.required) put("required", listOf("from", "to"))
        }
    }

    // MARK: - Dates

    /** The days asked for, both included. Never past today, and a year at most. */
    data class Days(val from: LocalDate, val to: LocalDate, val today: LocalDate) {
        val count: Int get() = (to.toEpochDay() - from.toEpochDay() + 1).toInt()

        operator fun contains(day: String): Boolean = day in from.toString()..to.toString()

        companion object {
            const val MAXIMUM = 366L
            const val USUAL = 30L

            fun of(from: String?, to: String?, today: LocalDate): Days {
                val end = parse(to) ?: today
                val start = parse(from) ?: minOf(end, today).minusDays(USUAL - 1)
                val last = minOf(maxOf(start, end), today)
                val first = minOf(start, end, last)
                return Days(maxOf(first, last.minusDays(MAXIMUM - 1)), last, today)
            }

            private fun parse(text: String?): LocalDate? =
                text?.trim()?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        }
    }

    // MARK: - What the answers are made from

    @Serializable
    data class Nutrition(
        val calories: Int,
        val protein: Int,
        val carbs: Int,
        val fat: Int,
        val goals: List<Goal>,
        val days: List<Day>
    ) {
        /** [key] has its unit, as in `get_food_entries`: "fiber_g". [isLimit]: a most, like sodium, instead of an aim. */
        @Serializable
        data class Goal(val key: String, val amount: Double, val isLimit: Boolean)

        /** [nutrients] has only those known for some food of the day. */
        @Serializable
        data class Day(
            val day: String,
            val calories: Int,
            val protein: Double,
            val carbs: Double,
            val fat: Double,
            val nutrients: Map<String, Double>
        )
    }

    @Serializable
    data class Amount(val day: String, val amount: Int)

    @Serializable
    data class Water(val isTracked: Boolean, val goalMl: Int, val days: List<Amount>)

    @Serializable
    data class Steps(val isConnected: Boolean, val days: List<Amount>)

    @Serializable
    data class HealthWorkouts(val isConnected: Boolean, val workouts: List<Workout>) {
        @Serializable
        data class Workout(
            val day: String,
            /** Null when only the day is known. */
            val time: String? = null,
            val activity: String,
            val minutes: Int,
            val calories: Int? = null,
            val distanceMeters: Double? = null,
            val source: String? = null
        )
    }

    /** [values]: "waist_cm" and the other sites, then the figures worked out from them. */
    @Serializable
    data class Measurement(val day: String, val values: Map<String, Double>, val frame: String? = null)

    @Serializable
    data class SavedFoods(val favorites: List<Food>, val repeating: List<Repeating>, val planned: List<Planned>) {
        @Serializable
        data class Food(
            val name: String,
            val calories: Int,
            val protein: Double,
            val carbs: Double,
            val fat: Double,
            val serving: String? = null
        )

        /** [weekdays]: 1 = Monday ... 7 = Sunday. */
        @Serializable
        data class Repeating(
            val food: Food,
            val meal: String,
            val weekdays: List<Int>,
            val minuteOfDay: Int,
            val isPaused: Boolean
        )

        @Serializable
        data class Planned(val food: Food, val meal: String, val day: String)
    }

    @Serializable
    data class Insights(
        val streakDays: Int,
        val hasLoggedToday: Boolean,
        val maintenance: Int,
        val maintenanceFromLogs: Boolean,
        val calorieGoal: Int,
        /** False: off in Settings. */
        val isDietShown: Boolean,
        val dietLast7Days: Diet? = null,
        val dietLast28Days: Diet? = null,
        val isHealthAgeShown: Boolean,
        val healthAge: HealthAge? = null,
        val challenge: Challenge
    ) {
        @Serializable
        data class Diet(val score: Int, val grade: String, val scoredDays: Int, val weakest: String? = null)

        @Serializable
        data class HealthAge(val years: Int, val age: Int, val factors: List<Factor>) {
            /** [isKnown] is false while there is nothing logged to judge it by. */
            @Serializable
            data class Factor(val name: String, val years: Double, val isKnown: Boolean)
        }

        @Serializable
        data class Challenge(val isJoined: Boolean, val weekStart: String, val points: Points, val lastWeekTotal: Int) {
            @Serializable
            data class Points(val workouts: Int, val nutrition: Int, val logging: Int, val water: Int) {
                val total: Int get() = workouts + nutrition + logging + water
            }
        }
    }

    // MARK: - Answers

    /** Longer ranges give the averages and leave out each day's other nutrients. */
    const val LONGEST_RANGE_WITH_NUTRIENTS = 31
    private const val MAXIMUM_ROWS = 200
    private const val MAXIMUM_SAVED_FOODS = 60

    fun answer(nutrition: Nutrition, range: Days): Map<String, Any?> {
        val days = nutrition.days.filter { it.day in range }.sortedBy { it.day }
        val answer = bounds(range)
        answer["current_goals"] = linkedMapOf(
            "calories" to nutrition.calories,
            "protein_g" to nutrition.protein,
            "carbs_g" to nutrition.carbs,
            "fat_g" to nutrition.fat,
            "nutrients" to nutrition.goals.filter { it.amount > 0 || it.isLimit }.associate {
                it.key to linkedMapOf("amount" to whole(it.amount), "type" to if (it.isLimit) "limit" else "target")
            }
        )
        answer["days_with_food"] = days.size
        val averaged = finished(days, range.today) { it.day }
        if (averaged.isNotEmpty()) {
            fun average(value: (Nutrition.Day) -> Double): Double = averaged.sumOf(value) / averaged.size
            val averages = linkedMapOf<String, Any?>(
                "calories" to rounded(average { it.calories.toDouble() }).toInt(),
                "protein_g" to tenth(average { it.protein }),
                "carbs_g" to tenth(average { it.carbs }),
                "fat_g" to tenth(average { it.fat })
            )
            averaged.flatMapTo(sortedSetOf()) { it.nutrients.keys }.forEach { key ->
                averages[key] = nutrient(key, average { it.nutrients[key] ?: 0.0 })
            }
            answer["average_per_day_with_food"] = averages
            answer["average_leaves_out_today"] = averaged.size < days.size
        }
        val showsNutrients = range.count <= LONGEST_RANGE_WITH_NUTRIENTS
        answer["days"] = days.map { day ->
            linkedMapOf<String, Any?>(
                "date" to day.day,
                "calories" to day.calories,
                "protein_g" to tenth(day.protein),
                "carbs_g" to tenth(day.carbs),
                "fat_g" to tenth(day.fat)
            ).apply { if (showsNutrients) day.nutrients.forEach { (key, value) -> putIfAbsent(key, nutrient(key, value)) } }
        }
        return answer
    }

    fun answer(water: Water, range: Days): Map<String, Any?> {
        val days = water.days.filter { it.day in range && it.amount > 0 }.sortedBy { it.day }
        val answer = bounds(range)
        answer["tracking_on"] = water.isTracked
        answer["goal_ml"] = water.goalMl
        answer["days_with_water"] = days.size
        answer["days_goal_reached"] = days.count { it.amount >= water.goalMl }
        answer.addAverage(days, "average_ml", range.today)
        answer["days"] = days.map {
            linkedMapOf("date" to it.day, "ml" to it.amount, "goal_reached" to (it.amount >= water.goalMl))
        }
        return answer
    }

    fun answer(steps: Steps, range: Days): Map<String, Any?> {
        val days = steps.days.filter { it.day in range && it.amount > 0 }.sortedBy { it.day }
        val answer = bounds(range)
        answer["connected"] = steps.isConnected
        if (!steps.isConnected) answer["note"] = NOT_CONNECTED
        answer["days_with_steps"] = days.size
        answer.addAverage(days, "average_steps", range.today)
        answer["days"] = days.map { linkedMapOf("date" to it.day, "steps" to it.amount) }
        return answer
    }

    fun answer(health: HealthWorkouts, range: Days): Map<String, Any?> {
        val workouts = health.workouts.filter { it.day in range }
            .sortedWith(compareBy({ it.day }, { it.time }, { it.activity }))
        val answer = bounds(range)
        answer["connected"] = health.isConnected
        if (!health.isConnected) answer["note"] = NOT_CONNECTED
        answer["count"] = workouts.size
        answer["total_minutes"] = workouts.sumOf { it.minutes }
        // The newest when there are too many to list.
        answer["workouts"] = workouts.takeLast(MAXIMUM_ROWS).map { workout ->
            linkedMapOf<String, Any?>(
                "date" to workout.day
            ).apply {
                workout.time?.let { put("time", it) }
                put("activity", workout.activity)
                put("minutes", workout.minutes)
                workout.calories?.let { put("calories", it) }
                workout.distanceMeters?.let { put("distance_km", rounded(it / 10) / 100) }
                workout.source?.let { put("source", it) }
            }
        }
        return answer
    }

    /** [range] null: every measurement. */
    fun answer(measurements: List<Measurement>, range: Days?): Map<String, Any?> {
        val found = measurements.filter { range == null || it.day in range }.sortedBy { it.day }
        val answer = range?.let(::bounds) ?: linkedMapOf()
        answer["count"] = found.size
        answer["measurements"] = found.takeLast(MAXIMUM_ROWS).map { measurement ->
            linkedMapOf<String, Any?>("date" to measurement.day).apply {
                measurement.values.forEach { (key, value) -> put(key, rounded(value * 100) / 100) }
                measurement.frame?.let { put("frame", it) }
            }
        }
        return answer
    }

    fun answer(saved: SavedFoods): Map<String, Any?> {
        fun row(food: SavedFoods.Food, vararg more: Pair<String, Any?>): Map<String, Any?> = linkedMapOf<String, Any?>(
            "name" to food.name,
            "calories" to food.calories,
            "protein_g" to tenth(food.protein),
            "carbs_g" to tenth(food.carbs),
            "fat_g" to tenth(food.fat)
        ).apply {
            food.serving?.let { put("serving", it) }
            putAll(more)
        }
        return linkedMapOf(
            "favorites_count" to saved.favorites.size,
            "favorites" to saved.favorites.take(MAXIMUM_SAVED_FOODS).map { row(it) },
            "repeating" to saved.repeating.map {
                row(
                    it.food, "meal" to it.meal, "days" to weekdayNames(it.weekdays),
                    "time" to clock(it.minuteOfDay), "paused" to it.isPaused
                )
            },
            "planned" to saved.planned.sortedBy { it.day }.take(MAXIMUM_ROWS).map {
                row(it.food, "meal" to it.meal, "date" to it.day)
            }
        )
    }

    fun answer(insights: Insights): Map<String, Any?> {
        fun diet(result: Insights.Diet?): Map<String, Any?> = if (result == null) {
            mapOf("not_enough_data" to true)
        } else {
            linkedMapOf<String, Any?>(
                "score_of_100" to result.score, "grade" to result.grade, "days_scored" to result.scoredDays
            ).apply { result.weakest?.let { put("weakest_part", it) } }
        }
        val off = mapOf("turned_off_in_settings" to true)
        val age = insights.healthAge
        val points = insights.challenge.points
        return linkedMapOf(
            "logging_streak_days" to insights.streakDays,
            "food_logged_today" to insights.hasLoggedToday,
            "energy" to linkedMapOf(
                "estimated_maintenance_calories" to insights.maintenance,
                "based_on" to if (insights.maintenanceFromLogs) "food and weight logs" else "profile details",
                "calorie_goal" to insights.calorieGoal,
                "goal_minus_maintenance" to insights.calorieGoal - insights.maintenance
            ),
            "diet_quality" to if (insights.isDietShown) {
                linkedMapOf("last_7_days" to diet(insights.dietLast7Days), "last_28_days" to diet(insights.dietLast28Days))
            } else {
                off
            },
            "health_age" to when {
                !insights.isHealthAgeShown -> off
                age == null -> mapOf("not_enough_data" to true)
                else -> linkedMapOf(
                    "health_age" to age.years,
                    "real_age" to age.age,
                    "years_added_by" to age.factors.filter { it.isKnown }.associate { it.name to tenth(it.years) },
                    "not_enough_data_for" to age.factors.filterNot { it.isKnown }.map { it.name }
                )
            },
            "challenge" to linkedMapOf(
                "joined" to insights.challenge.isJoined,
                "week_start" to insights.challenge.weekStart,
                "points_this_week" to points.total,
                "most_points_in_a_week" to 700,
                "points_by_habit" to linkedMapOf(
                    "workouts" to points.workouts, "calories_and_protein" to points.nutrition,
                    "logging_food" to points.logging, "water" to points.water
                ),
                "points_last_week" to insights.challenge.lastWeekTotal
            )
        )
    }

    fun guide(settings: Map<String, Any?>, topics: List<Topic> = catalog.guide): Map<String, Any?> = linkedMapOf(
        "settings_now" to settings,
        "guide" to topics.mapNotNull { topic ->
            (topic.android ?: topic.how)?.let { linkedMapOf("topic" to topic.topic, "how" to it) }
        }
    )

    // MARK: - Helpers

    private const val NOT_CONNECTED =
        "Health data is not connected. The user can turn it on in Settings → Health & Data."

    private fun bounds(range: Days): MutableMap<String, Any?> =
        linkedMapOf("from" to range.from.toString(), "to" to range.to.toString())

    /** Today is not over, so averages leave it out unless it is all there is. */
    private fun <T> finished(values: List<T>, today: LocalDate, day: (T) -> String): List<T> =
        values.filter { day(it) != today.toString() }.ifEmpty { values }

    private fun MutableMap<String, Any?>.addAverage(days: List<Amount>, key: String, today: LocalDate) {
        val averaged = finished(days, today) { it.day }
        if (averaged.isEmpty()) return
        this[key] = rounded(averaged.sumOf { it.amount.toDouble() } / averaged.size).toInt()
        this["average_leaves_out_today"] = averaged.size < days.size
    }

    /** Halves away from zero, as iOS rounds. */
    private fun rounded(value: Double): Double = floor(abs(value) + 0.5).let { if (value < 0 && it > 0) -it else it }

    private fun tenth(value: Double): Double = rounded(value * 10) / 10

    /** 30 rather than 30.0, but 1.2. */
    private fun whole(value: Double): Number = if (value == floor(value)) value.toInt() else value

    /** Foods have only thousandths of some nutrients, so those keep three decimals. */
    private fun nutrient(key: String, value: Double): Double =
        if (key in TENTHS) tenth(value) else rounded(value * 1_000) / 1_000

    private val TENTHS = FoodNutrient.entries.filterNot { it.isTrace }.map { it.exportKey }.toSet()

    /** Minutes after midnight as "07:30". */
    fun clock(minuteOfDay: Int): String = String.format(Locale.US, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)

    fun weekdayNames(weekdays: List<Int>): String {
        val days = weekdays.toSet()
        if (days.size >= 7) return "every day"
        return listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
            .filterIndexed { index, _ -> index + 1 in days }.joinToString(", ")
    }
}
