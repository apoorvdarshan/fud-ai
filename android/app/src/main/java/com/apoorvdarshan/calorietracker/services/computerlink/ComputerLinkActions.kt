package com.apoorvdarshan.calorietracker.services.computerlink

import android.util.Log
import androidx.annotation.StringRes
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.BodyMeasurement
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.FastingSession
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.DiaryDay
import com.apoorvdarshan.calorietracker.models.FoodPlanning
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.models.PlannedExercise
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.models.WorkoutTextDraft
import com.apoorvdarshan.calorietracker.services.voice.LiveProvider
import com.apoorvdarshan.calorietracker.services.voice.LiveToolCall
import com.apoorvdarshan.calorietracker.services.voice.ToolArgs
import com.apoorvdarshan.calorietracker.services.voice.ToolError
import com.apoorvdarshan.calorietracker.services.voice.ToolFailure
import com.apoorvdarshan.calorietracker.services.voice.ToolResults
import com.apoorvdarshan.calorietracker.services.voice.VoiceAppPorts
import com.apoorvdarshan.calorietracker.services.voice.VoiceArguments
import com.apoorvdarshan.calorietracker.services.voice.VoiceCard
import com.apoorvdarshan.calorietracker.services.voice.VoiceChange
import com.apoorvdarshan.calorietracker.services.voice.VoiceSessionContext
import com.apoorvdarshan.calorietracker.services.voice.VoiceToolExecutor
import com.apoorvdarshan.calorietracker.services.voice.VoiceToolExecutor.Companion.round1
import com.apoorvdarshan.calorietracker.services.voice.VoiceToolSpec
import com.apoorvdarshan.calorietracker.services.voice.fail
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Period
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

/** What the person is asked to allow. The screen puts it in their language and units. */
sealed interface ComputerLinkChange {
    val isDelete: Boolean

    data class Assistant(val change: VoiceChange) : ComputerLinkChange {
        override val isDelete get() = change is VoiceChange.DeleteFood
    }
    data class Delete(val entry: ComputerLinkEntry) : ComputerLinkChange {
        override val isDelete get() = true
    }
    data class Set(@param:StringRes val name: Int, val value: Value) : ComputerLinkChange {
        override val isDelete get() = false
    }

    sealed interface Value {
        data class Text(val text: String) : Value
        data class Resource(@param:StringRes val id: Int) : Value
        data class Weight(val kilograms: Double) : Value
        data class WeeklyChange(val kilograms: Double) : Value
        data class Height(val centimeters: Int) : Value
        data class Percent(val percent: Double) : Value
        data class Day(val date: LocalDate) : Value
    }
}

/** Something `list_entries` lists and `delete_entry` deletes. */
sealed interface ComputerLinkEntry {
    val id: UUID

    data class Water(val entry: WaterEntry) : ComputerLinkEntry { override val id get() = entry.id }
    data class Weight(val entry: WeightEntry) : ComputerLinkEntry { override val id get() = entry.id }
    data class BodyFat(val entry: BodyFatEntry) : ComputerLinkEntry { override val id get() = entry.id }
    data class Measurement(val entry: BodyMeasurement) : ComputerLinkEntry { override val id get() = entry.id }
    data class Fast(val session: FastingSession, val seconds: Long) : ComputerLinkEntry { override val id get() = session.id }
    data class Exercise(val exercise: PlannedExercise, val day: LocalDate) : ComputerLinkEntry { override val id get() = exercise.id }
}

internal typealias ComputerLinkAsk = suspend (ComputerLinkChange) -> ComputerLinkAnswer

/**
 * What a connected computer can do in the app. Actions the voice assistant already has run
 * through its executor; the ones only a computer has are here.
 */
class ComputerLinkActions internal constructor(
    app: VoiceAppPorts,
    private val extra: ComputerLinkPorts,
    private val catalog: ComputerLinkCatalog,
    assistantCatalog: List<VoiceToolSpec>
) {
    private val ports: VoiceAppPorts = ComputerLinkAppPorts(app)
    private val executor = VoiceToolExecutor(
        ports = ports,
        catalog = catalog.assistantSpecs(assistantCatalog),
        context = VoiceSessionContext(LiveProvider.GEMINI, confirmSaves = false, autoCapture = false)
    )
    private var nextCall = 1

    internal fun availableTools(): List<ComputerLinkCatalog.Tool> {
        val hasWorkouts = ports.workoutDiaryEnabled()
        return catalog.tools.filter { hasWorkouts || !it.needsWorkoutDiary }
    }

    internal suspend fun run(name: String, arguments: JsonObject, ask: ComputerLinkAsk): JsonObject {
        val tool = catalog.tools.firstOrNull { it.name == name }
            ?: return ToolResults.error(ToolError.UNSUPPORTED, "Unknown tool $name.")
        if (tool.needsWorkoutDiary && !ports.workoutDiaryEnabled()) {
            return ToolResults.error(ToolError.WORKOUT_DIARY_OFF, "The workout diary is turned off.")
        }
        // Only a tap on the phone confirms anything.
        val args = ToolArgs(JsonObject(arguments.filter { (key, value) -> value !is JsonNull && key != "user_confirmed" }))
        return answer(name) {
            when (name) {
                "log_meal" -> logMeal(args)
                "log_saved_food" -> execute("log_food", args.raw, ask)
                "update_food_entry" -> updateFood(args, ask)
                "favorite_food" -> favoriteFood(args)
                "log_measurement" -> logMeasurement(args)
                "log_workout" -> logWorkout(args)
                "list_entries" -> listEntries(args)
                "delete_entry" -> deleteEntry(args, ask)
                "get_settings" -> settings(ask)
                "update_setting" -> updateSetting(args, ask)
                "update_profile" -> updateProfile(args, ask)
                else -> execute(name, args.raw, ask)
            }
        }
    }

    /**
     * A change the person already agreed to in ChatGPT, so nothing asks again. What it adds gets
     * the ids it brought, and is skipped when the diary has them (shared/chatgpt-link/README.md).
     */
    internal suspend fun runAgreed(name: String, arguments: JsonObject): JsonObject = answer(name) {
        val args = ToolArgs(JsonObject(arguments.filterValues { it !is JsonNull }))
        when (name) {
            "log_meal" -> logMeal(args, (args.raw["entry_ids"] as? JsonArray).orEmpty().map { uuid((it as? JsonPrimitive)?.contentOrNull) })
            "log_water" -> logWater(args)
            "update_food_entry" -> updateFood(args) { ComputerLinkAnswer.ALLOWED }
            "delete_food_entry" -> execute(name, args.raw) { ComputerLinkAnswer.ALLOWED }
            else -> fail(ToolError.UNSUPPORTED, "ChatGPT can't use $name.")
        }
    }

    private suspend fun answer(name: String, action: suspend () -> JsonObject): JsonObject = try {
        action()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (refused: Refused) {
        refused.result
    } catch (failure: ToolFailure) {
        failure.result
    } catch (error: Exception) {
        Log.w(TAG, "$name failed", error)
        ToolResults.error(ToolError.UNSUPPORTED, "That didn't work. Please try again.")
    }

    // MARK: - Asking

    private class Refused(val result: JsonObject) : Exception()

    private suspend fun execute(name: String, arguments: JsonObject, ask: ComputerLinkAsk): JsonObject {
        suspend fun call(args: JsonObject) = executor.execute(LiveToolCall("computer_${nextCall++}", name, args))
        val result = call(arguments)
        executor.expireUndoCards()
        if ((result["error"] as? JsonPrimitive)?.contentOrNull != ToolError.CONFIRMATION_REQUIRED.wireValue) return result
        val card = executor.cards.value.last { it is VoiceCard.Confirmation } as VoiceCard.Confirmation
        try {
            confirm(ComputerLinkChange.Assistant(card.change), ask)
        } finally {
            executor.dismissCard(card.id)
        }
        return call(JsonObject(arguments + ("user_confirmed" to JsonPrimitive(true))))
    }

    /** Returns only when the person allowed it. */
    private suspend fun confirm(change: ComputerLinkChange, ask: ComputerLinkAsk) {
        when (ask(change)) {
            ComputerLinkAnswer.ALLOWED -> Unit
            ComputerLinkAnswer.DECLINED -> throw Refused(buildJsonObject {
                put("ok", false)
                put("error", "declined")
                put("message", "The user chose Don't Allow on the phone. Nothing changed.")
            })
            ComputerLinkAnswer.NO_ANSWER -> fail(ToolError.TIMEOUT, "Nobody answered on the phone in time. Nothing changed.")
        }
    }

    // MARK: - Food

    private suspend fun logMeal(args: ToolArgs, agreedIds: List<UUID>? = null): JsonObject {
        val foods = (args.raw["foods"] as? JsonArray)?.map { it as? JsonObject }
        if (foods == null || foods.size !in 1..20) fail(ToolError.INVALID_ARGUMENTS, "Give 1 to 20 foods.")
        val today = ports.foodToday()
        val date = args.string("date")?.let { day(it, today) } ?: today
        if (!FoodPlanning.isOpen(date, today)) {
            fail(ToolError.INVALID_ARGUMENTS, "Food can be planned up to ${FoodPlanning.MAX_DAYS_AHEAD} days after today.")
        }
        val time = args.string("time")?.let {
            VoiceArguments.parseTime(it) ?: fail(ToolError.INVALID_ARGUMENTS, "time must be HH:mm (24-hour).")
        }
        if (!FoodPlanning.isPlanned(date, today) && ports.activeFast() != null) fail(ToolError.UNSUPPORTED, FAST_IS_RUNNING)
        val timestamp = DiaryDay.tonight(date, time, ports.now(), ports.zone()) ?: timestamp(date, time)
        val meal = args.string("meal")?.let {
            VoiceArguments.parseMeal(it) ?: fail(ToolError.INVALID_ARGUMENTS, "meal must be breakfast, lunch, dinner or snack.")
        } ?: ports.mealForTime(DiaryDay.clock(timestamp, ports.now(), ports.zone()).atZone(ports.zone()).toLocalTime())

        if (agreedIds != null && (agreedIds.size != foods.size || agreedIds.distinct().size != foods.size)) {
            fail(ToolError.INVALID_ARGUMENTS, "Give one entry_id for each food.")
        }
        // Every food is checked before the first one is saved.
        val checked = foods.mapIndexed { index, food ->
            try {
                food(ToolArgs(food ?: JsonObject(emptyMap()))).copy(timestamp = timestamp, mealType = meal)
            } catch (failure: ToolFailure) {
                fail(failure.error, "Food ${index + 1}: ${failure.message}")
            }
        }
        val entries = if (agreedIds == null) checked else {
            val logged = ports.foodEntries().mapTo(mutableSetOf()) { it.id }
            checked.zip(agreedIds) { food, id -> food.copy(id = id) }.filterNot { it.id in logged }
        }
        val saved = JsonArray(entries.mapIndexed { index, entry ->
            if (!ports.addFoodEntry(entry)) {
                return ToolResults.error(ToolError.UNSUPPORTED, "Saved $index of ${entries.size} foods, then saving stopped. $FAST_IS_RUNNING") {
                    putJsonArray("entry_ids") { entries.take(index).forEach { add(JsonPrimitive(it.id.toString())) } }
                }
            }
            JsonPrimitive(entry.id.toString())
        })
        val day = ports.foodEntries().filter { localDate(it.timestamp) == date }
        val goal = ports.profile()?.effectiveCalories
        return ToolResults.ok {
            put("entry_ids", saved)
            put("meal", VoiceArguments.mealWireValue(meal))
            put("date", VoiceArguments.formatDate(date))
            put("day_totals", buildJsonObject {
                put("calories", day.sumOf { it.calories })
                put("protein_g", round1(day.sumOf { it.protein }))
                put("carbs_g", round1(day.sumOf { it.carbs }))
                put("fat_g", round1(day.sumOf { it.fat }))
                goal?.let { put("calorie_goal", it) }
            })
        }
    }

    /** Water whose id, date and time were already given in ChatGPT. */
    private suspend fun logWater(args: ToolArgs): JsonObject {
        val id = uuid(args.string("entry_id"))
        val milliliters = VoiceArguments.waterMilliliters(args.requireNumber("amount"), args.requireString("unit"))
        if (milliliters == null || milliliters > VoiceToolExecutor.MAX_WATER_ML) fail(ToolError.INVALID_ARGUMENTS, "That isn't an amount of water.")
        val today = ports.foodToday()
        val date = args.string("date")?.let { day(it, today) } ?: today
        if (date > today) fail(ToolError.INVALID_ARGUMENTS, "The date can't be in the future.")
        val time = args.string("time")?.let(VoiceArguments::parseTime)
        val timestamp = DiaryDay.tonight(date, time, ports.now(), ports.zone()) ?: timestamp(date, time)
        val isNew = ports.waterEntries().none { it.id == id }
        if (isNew) ports.addWater(WaterEntry(id = id, date = timestamp, milliliters = milliliters))
        return ToolResults.ok {
            put("entry_id", id.toString())
            if (isNew) put("water_ml", milliliters)
        }
    }

    private fun uuid(raw: String?): UUID =
        raw?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: fail(ToolError.INVALID_ARGUMENTS, "An entry id is a UUID.")

    private fun food(food: ToolArgs): FoodEntry {
        fun amount(key: String, most: Double): Double {
            val value = food.requireNumber(key)
            if (value < 0 || value > most) fail(ToolError.INVALID_ARGUMENTS, "$key must be between 0 and ${most.toInt()}.")
            return value
        }
        val grams = food.number("grams")
        if (grams != null && (grams <= 0 || grams > 10_000)) fail(ToolError.INVALID_ARGUMENTS, "grams must be between 0 and 10000.")
        return withNutrients(
            FoodEntry(
                name = food.requireString("name").take(120),
                calories = amount("calories", 10_000.0).roundToInt(),
                protein = amount("protein_g", 1_000.0),
                carbs = amount("carbs_g", 1_000.0),
                fat = amount("fat_g", 1_000.0),
                emoji = food.string("emoji")?.takeIf { it.length <= 16 && it.none(Char::isLetterOrDigit) },
                source = FoodSource.MANUAL,
                servingSizeGrams = grams
            ),
            nutrients(food)
        )
    }

    private fun nutrients(args: ToolArgs): Map<String, Double> {
        val given = args.obj("nutrients") ?: return emptyMap()
        return given.filterValues { it !is JsonNull }.keys.associateWith { key ->
            if (key !in NUTRIENTS && key !in catalog.supplementalNutrients) {
                fail(ToolError.INVALID_ARGUMENTS, "$key isn't a nutrient Fud AI keeps.")
            }
            ToolArgs(given).requireNumber(key).also {
                if (it < 0 || it > 100_000) fail(ToolError.INVALID_ARGUMENTS, "$key must be a number from 0 to 100000.")
            }
        }
    }

    private fun withNutrients(entry: FoodEntry, amounts: Map<String, Double>): FoodEntry =
        amounts.entries.fold(entry) { food, (key, amount) ->
            NUTRIENTS[key]?.invoke(food, amount) ?: food.copy(supplementalNutrients = food.supplementalNutrients + (key to amount))
        }

    private suspend fun updateFood(args: ToolArgs, ask: ComputerLinkAsk): JsonObject {
        val id = findFood(args).id
        val amounts = nutrients(args)
        val others = JsonObject(args.raw - "nutrients")
        if (amounts.isEmpty()) return execute("update_food_entry", others, ask)
        val result = if (others.size > 1) execute("update_food_entry", others, ask) else ToolResults.ok()
        if (!ToolResults.isOk(result)) return result
        ports.updateFoodEntry(withNutrients(findFood(args), amounts))
        return JsonObject(result + mapOf(
            "entry_id" to JsonPrimitive(id.toString()),
            "updated_nutrients" to JsonArray(amounts.keys.sorted().map(::JsonPrimitive))
        ))
    }

    private suspend fun favoriteFood(args: ToolArgs): JsonObject {
        val entry = findFood(args)
        val wanted = args.bool("favorite") ?: true
        if (extra.isFavorite(entry) != wanted) extra.toggleFavorite(entry)
        return ToolResults.ok {
            put("name", entry.name)
            put("favorite", wanted)
        }
    }

    private suspend fun findFood(args: ToolArgs): FoodEntry {
        val id = args.requireString("entry_id")
        return ports.foodEntries().firstOrNull { it.id.toString().equals(id, ignoreCase = true) }
            ?: fail(ToolError.NOT_FOUND, "No logged food has that entry_id.")
    }

    // MARK: - Body and workouts

    private suspend fun logMeasurement(args: ToolArgs): JsonObject {
        val site = SITES[args.string("site")] ?: fail(ToolError.INVALID_ARGUMENTS, "Unknown site.")
        val value = args.requireNumber("value")
        val centimeters = when (args.string("unit")) {
            "cm" -> value
            "in" -> value * 2.54
            else -> null
        }
        if (centimeters == null || centimeters !in 10.0..250.0) {
            fail(ToolError.INVALID_ARGUMENTS, "Give a value from 10 to 250 cm with unit cm or in.")
        }
        val date = loggingDay(args)
        if (date == ports.today()) extra.setMeasurement(site, centimeters)
        else extra.addMeasurement(BodyMeasurement(date = timestamp(date, null)).setting(site, centimeters))
        return ToolResults.ok {
            put("site", args.string("site"))
            put("cm", round1(centimeters))
            put("date", VoiceArguments.formatDate(date))
        }
    }

    private suspend fun logWorkout(args: ToolArgs): JsonObject {
        val exercises = (args.raw["exercises"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        if (exercises.isEmpty()) fail(ToolError.INVALID_ARGUMENTS, "Give at least one exercise.")
        val date = loggingDay(args)
        val rows = exercises.map { exercise ->
            val row = exercise.filterValues { it !is JsonNull }.toMutableMap()
            row.remove("catalog_id")?.let { row["exercise_id"] = it }
            row.getOrPut("unit") { JsonPrimitive("kg") }
            row.getOrPut("sets") { JsonArray(emptyList()) }
            JsonObject(row)
        }
        val library = extra.exerciseLibrary()
        val draft = try {
            WorkoutTextDraft.parse(buildJsonObject {
                put("date", VoiceArguments.formatDate(date))
                put("exercises", JsonArray(rows))
            }.toString(), library, ports.today()).also { extra.saveWorkout(it, library) }
        } catch (problem: IllegalArgumentException) {
            // Also a question, such as how many minutes it was.
            fail(ToolError.INVALID_ARGUMENTS, problem.message ?: "The workout couldn't be read.")
        }
        return ToolResults.ok {
            put("date", draft.date)
            put("exercises", JsonArray(draft.exercises.map { JsonPrimitive(it.name) }))
        }
    }

    // MARK: - Lists and deletes

    private suspend fun entries(args: ToolArgs): List<ComputerLinkEntry> = when (args.string("kind")) {
        "water" -> ports.waterEntries().map(ComputerLinkEntry::Water)
        "weight" -> extra.weights().map(ComputerLinkEntry::Weight)
        "body_fat" -> extra.bodyFats().map(ComputerLinkEntry::BodyFat)
        "measurement" -> extra.measurements().map(ComputerLinkEntry::Measurement)
        "fast" -> extra.fasts().map { ComputerLinkEntry.Fast(it, it.durationSeconds(ports.now())) }
        "workout_exercise" -> {
            if (!ports.workoutDiaryEnabled()) fail(ToolError.WORKOUT_DIARY_OFF, "The workout diary is turned off.")
            extra.exercises().map { (day, exercise) -> ComputerLinkEntry.Exercise(exercise, day) }
        }
        else -> fail(ToolError.INVALID_ARGUMENTS, "Unknown kind.")
    }

    private fun ComputerLinkEntry.instant(): Instant = when (this) {
        is ComputerLinkEntry.Water -> entry.date
        is ComputerLinkEntry.Weight -> entry.date
        is ComputerLinkEntry.BodyFat -> entry.date
        is ComputerLinkEntry.Measurement -> entry.date
        is ComputerLinkEntry.Fast -> session.startedAt
        is ComputerLinkEntry.Exercise -> day.atStartOfDay(ports.zone()).toInstant()
    }

    private suspend fun listEntries(args: ToolArgs): JsonObject {
        val from = day(args.requireString("from"))
        val to = day(args.requireString("to"))
        if (from > to) fail(ToolError.INVALID_ARGUMENTS, "from must not be after to.")
        val found = entries(args).filter { localDate(it.instant()) in from..to }.sortedByDescending { it.instant() }
        return ToolResults.ok {
            put("kind", args.string("kind"))
            put("count", found.size)
            put("entries", JsonArray(found.take(MAXIMUM_LISTED).map(::describe)))
        }
    }

    private fun describe(entry: ComputerLinkEntry): JsonObject = buildJsonObject {
        put("entry_id", entry.id.toString())
        put("date", VoiceArguments.formatDate(localDate(entry.instant())))
        if (entry !is ComputerLinkEntry.Exercise) {
            put("time", VoiceArguments.formatTime(entry.instant().atZone(ports.zone()).toLocalTime()))
        }
        when (entry) {
            is ComputerLinkEntry.Water -> put("ml", entry.entry.milliliters)
            is ComputerLinkEntry.Weight -> put("kg", round1(entry.entry.weightKg))
            is ComputerLinkEntry.BodyFat -> put("percent", round1(entry.entry.bodyFatFraction * 100))
            is ComputerLinkEntry.Measurement -> SITES.forEach { (name, site) ->
                entry.entry.value(site)?.let { put("${name}_cm", round1(it)) }
            }
            is ComputerLinkEntry.Fast -> {
                put("hours", round1(entry.seconds / 3600.0))
                put("goal_hours", entry.session.goalMinutes / 60.0)
                put("running", entry.session.isActive)
            }
            is ComputerLinkEntry.Exercise -> {
                put("name", entry.exercise.name)
                put("sets", entry.exercise.sets.size)
            }
        }
    }

    private suspend fun deleteEntry(args: ToolArgs, ask: ComputerLinkAsk): JsonObject {
        val id = args.requireString("entry_id")
        fun List<ComputerLinkEntry>.wanted() = firstOrNull { it.id.toString().equals(id, ignoreCase = true) }
        val entry = entries(args).wanted() ?: fail(ToolError.NOT_FOUND, "No ${args.string("kind")} entry has that entry_id.")
        confirm(ComputerLinkChange.Delete(entry), ask)
        when (entry) {
            is ComputerLinkEntry.Water -> ports.deleteWater(entry.id)
            is ComputerLinkEntry.Weight -> ports.deleteWeight(entry.id)
            is ComputerLinkEntry.BodyFat -> ports.deleteBodyFat(entry.id)
            is ComputerLinkEntry.Measurement -> extra.deleteMeasurement(entry.id)
            is ComputerLinkEntry.Fast -> ports.deleteFast(entry.id)
            is ComputerLinkEntry.Exercise -> extra.deleteExercise(entry.id, entry.day)
        }
        if (entries(args).wanted() != null) fail(ToolError.UNSUPPORTED, "It couldn't be deleted.")
        return ToolResults.ok { put("deleted_entry_id", entry.id.toString()) }
    }

    // MARK: - Settings and profile

    private suspend fun settings(ask: ComputerLinkAsk): JsonObject {
        val voice = execute("get_settings", JsonObject(emptyMap()), ask).filterKeys { !it.startsWith("assistant_") }
        val allowed = (voice["allowed"] as? JsonObject).orEmpty().filterKeys { !it.startsWith("assistant_") }
        val tracking = ports.trackingPrefs()
        val profile = ports.profile()
        return JsonObject(voice + buildJsonObject {
            put("allowed", JsonObject(allowed))
            put("water_tracking", tracking.waterEnabled)
            put("fasting_tracking", tracking.fastingEnabled)
            put("energy_unit", extra.energyUnit().storageValue)
            if (profile != null) put("profile", describe(profile))
        })
    }

    private fun describe(profile: UserProfile): JsonObject = buildJsonObject {
        profile.name?.let { put("name", it) }
        put("goal", profile.goal.name.lowercase(Locale.ROOT))
        put("activity_level", ACTIVITY_LEVELS.entries.first { it.value == profile.activityLevel }.key)
        put("height_cm", round1(profile.heightCm))
        put("weight_kg", round1(profile.weightKg))
        put("birthday", VoiceArguments.formatDate(localDate(profile.birthday)))
        put("sex", profile.gender.name.lowercase(Locale.ROOT))
        profile.goalWeightKg?.let { put("goal_weight_kg", round1(it)) }
        profile.weeklyChangeKg?.let { put("weekly_change_kg", it) }
        profile.goalBodyFatPercentage?.let { put("goal_body_fat_percent", round1(it * 100)) }
    }

    private suspend fun updateSetting(args: ToolArgs, ask: ComputerLinkAsk): JsonObject {
        val key = args.requireString("key")
        val raw = args.requireString("value")
        val value: JsonPrimitive
        when (key) {
            "energy_unit" -> {
                val unit = EnergyUnit.entries.firstOrNull { it.storageValue == raw.lowercase(Locale.ROOT) }
                    ?: fail(ToolError.INVALID_ARGUMENTS, "energy_unit must be kcal or kj.")
                confirm(ComputerLinkChange.Set(R.string.settings_energy_unit, ComputerLinkChange.Value.Resource(unit.symbolRes)), ask)
                extra.setEnergyUnit(unit)
                value = JsonPrimitive(unit.storageValue)
            }
            "water_tracking", "fasting_tracking" -> {
                val on = VoiceArguments.parseBoolean(raw) ?: fail(ToolError.INVALID_ARGUMENTS, "$key needs true or false.")
                val isWater = key == "water_tracking"
                confirm(
                    ComputerLinkChange.Set(
                        if (isWater) R.string.settings_water_tracking else R.string.settings_fasting_tracking,
                        ComputerLinkChange.Value.Resource(if (on) R.string.voice_on else R.string.voice_off)
                    ),
                    ask
                )
                if (isWater) extra.setWaterTracking(on) else extra.setFastingTracking(on)
                value = JsonPrimitive(on)
            }
            else -> {
                if (key.startsWith("assistant_")) fail(ToolError.UNSUPPORTED, "That setting can't be changed from a computer.")
                return execute("update_setting", args.raw, ask)
            }
        }
        return ToolResults.ok {
            put("key", key)
            put("value", value)
        }
    }

    /**
     * The same rules as Settings: an impossible goal weight is refused, and one that no longer
     * fits a new goal is cleared.
     */
    private suspend fun updateProfile(args: ToolArgs, ask: ComputerLinkAsk): JsonObject {
        val field = args.requireString("field")
        val text = args.requireString("value")
        val current = ports.profile() ?: fail(ToolError.UNSUPPORTED, "The profile isn't set up yet.")
        fun number() = args.requireNumber("value")
        fun invalid(message: String): Nothing = fail(ToolError.INVALID_ARGUMENTS, message)
        fun needsDirection() {
            if (current.goal == WeightGoal.MAINTAIN) {
                fail(ToolError.UNSUPPORTED, "The goal is to maintain. Change goal to lose or gain first.")
            }
        }

        val name: Int
        val shown: ComputerLinkChange.Value
        val apply: (UserProfile) -> UserProfile
        when (field) {
            "name" -> {
                if (text.length > 60) invalid("name must have 1 to 60 characters.")
                name = R.string.computer_link_name
                shown = ComputerLinkChange.Value.Text(text)
                apply = { it.copy(name = text) }
            }
            "goal" -> {
                val goal = WeightGoal.entries.firstOrNull { it.name.equals(text, ignoreCase = true) }
                    ?: invalid("goal must be lose, maintain or gain.")
                name = R.string.settings_weight_goal
                shown = ComputerLinkChange.Value.Resource(goal.displayNameRes)
                apply = { it.withGoal(goal) }
            }
            "goal_weight_kg" -> {
                needsDirection()
                val kilograms = number()
                if (kilograms !in 20.0..500.0 || !fits(kilograms, current.goal, current.weightKg)) {
                    val side = if (current.goal == WeightGoal.LOSE) "below" else "above"
                    invalid(String.format(Locale.ROOT, "goal_weight_kg must be %s the current weight of %.1f kg.", side, current.weightKg))
                }
                name = R.string.settings_goal_weight
                shown = ComputerLinkChange.Value.Weight(kilograms)
                apply = { it.copy(goalWeightKg = kilograms) }
            }
            "weekly_change_kg" -> {
                needsDirection()
                val kilograms = number()
                if (kilograms !in listOf(0.25, 0.5, 1.0)) invalid("weekly_change_kg must be 0.25, 0.5 or 1.")
                name = R.string.settings_weekly_change
                shown = ComputerLinkChange.Value.WeeklyChange(kilograms)
                apply = { it.copy(weeklyChangeKg = kilograms) }
            }
            "activity_level" -> {
                val level = ACTIVITY_LEVELS.entries.firstOrNull { it.key.equals(text, ignoreCase = true) }?.value
                    ?: invalid("activity_level must be one of ${ACTIVITY_LEVELS.keys.joinToString(", ")}.")
                name = R.string.settings_activity_level
                shown = ComputerLinkChange.Value.Resource(level.displayNameRes)
                apply = { it.copy(activityLevel = level) }
            }
            "height_cm" -> {
                val centimeters = number()
                if (centimeters !in 100.0..250.0) invalid("height_cm must be between 100 and 250.")
                name = R.string.settings_height
                shown = ComputerLinkChange.Value.Height(centimeters.roundToInt())
                apply = { it.copy(heightCm = centimeters) }
            }
            "birthday" -> {
                val day = day(text)
                if (Period.between(day, ports.today()).years !in 1..120) invalid("birthday must be yyyy-MM-dd.")
                name = R.string.settings_birthday
                shown = ComputerLinkChange.Value.Day(day)
                apply = { it.copy(birthday = day.atStartOfDay(ports.zone()).toInstant()) }
            }
            "sex" -> {
                val sex = Gender.choices.firstOrNull { it.name.equals(text, ignoreCase = true) } ?: invalid("sex must be male or female.")
                name = R.string.settings_gender
                shown = ComputerLinkChange.Value.Resource(sex.displayNameRes)
                apply = { it.copy(gender = sex) }
            }
            "goal_body_fat_percent" -> {
                if (current.bodyFatPercentage == null) fail(ToolError.UNSUPPORTED, "Log a body fat percentage first.")
                val percent = number()
                if (percent !in 2.0..75.0) invalid("goal_body_fat_percent must be between 2 and 75.")
                name = R.string.settings_goal_body_fat
                shown = ComputerLinkChange.Value.Percent(percent)
                apply = { it.copy(goalBodyFatPercentage = percent / 100) }
            }
            else -> invalid("Unknown field.")
        }
        confirm(ComputerLinkChange.Set(name, shown), ask)
        extra.updateProfile(apply)
        val updated = ports.profile()
        return ToolResults.ok {
            put("field", field)
            updated?.let { put("calorie_goal", it.effectiveCalories) }
            put("note", "Calorie and macro goals update when the user taps Recalculate in Settings, or by themselves when Adaptive Goals is on.")
        }
    }

    // MARK: - Values

    private fun day(raw: String, today: LocalDate = ports.today()): LocalDate = VoiceArguments.parseDate(raw, today)
        ?: fail(ToolError.INVALID_ARGUMENTS, "Dates are yyyy-MM-dd.")

    /** Today or an earlier day. */
    private fun loggingDay(args: ToolArgs): LocalDate {
        val date = args.string("date")?.let { day(it) } ?: return ports.today()
        if (date > ports.today()) fail(ToolError.INVALID_ARGUMENTS, "date must be yyyy-MM-dd, today or earlier.")
        return date
    }

    private fun timestamp(date: LocalDate, time: LocalTime?): Instant =
        if (time == null && date == ports.today()) ports.now()
        else date.atTime(time ?: ports.now().atZone(ports.zone()).toLocalTime()).atZone(ports.zone()).toInstant()

    private fun localDate(instant: Instant): LocalDate = instant.atZone(ports.zone()).toLocalDate()

    companion object {
        private const val TAG = "ComputerLink"
        private const val MAXIMUM_LISTED = 200
        private const val FAST_IS_RUNNING = "A fast is running. End the fast before logging food."

        private val SITES = mapOf(
            "neck" to BodyMeasurement.Site.NECK, "waist" to BodyMeasurement.Site.WAIST, "hips" to BodyMeasurement.Site.HIPS,
            "chest" to BodyMeasurement.Site.CHEST, "upperArm" to BodyMeasurement.Site.UPPER_ARM,
            "thigh" to BodyMeasurement.Site.THIGH, "calf" to BodyMeasurement.Site.CALF, "wrist" to BodyMeasurement.Site.WRIST
        )
        private val ACTIVITY_LEVELS = mapOf(
            "sedentary" to ActivityLevel.SEDENTARY, "light" to ActivityLevel.LIGHT, "moderate" to ActivityLevel.MODERATE,
            "active" to ActivityLevel.ACTIVE, "veryActive" to ActivityLevel.VERY_ACTIVE, "extraActive" to ActivityLevel.EXTRA_ACTIVE
        )

        /** The nutrients with a field of their own; the rest are supplemental. */
        internal val NUTRIENTS: Map<String, (FoodEntry, Double) -> FoodEntry> = mapOf(
            "fiber" to { food, amount -> food.copy(fiber = amount) },
            "sugar" to { food, amount -> food.copy(sugar = amount) },
            "addedSugar" to { food, amount -> food.copy(addedSugar = amount) },
            "saturatedFat" to { food, amount -> food.copy(saturatedFat = amount) },
            "monounsaturatedFat" to { food, amount -> food.copy(monounsaturatedFat = amount) },
            "polyunsaturatedFat" to { food, amount -> food.copy(polyunsaturatedFat = amount) },
            "transFat" to { food, amount -> food.copy(transFat = amount) },
            "omega3" to { food, amount -> food.copy(omega3 = amount) },
            "cholesterol" to { food, amount -> food.copy(cholesterol = amount) },
            "sodium" to { food, amount -> food.copy(sodium = amount) },
            "potassium" to { food, amount -> food.copy(potassium = amount) },
            "calcium" to { food, amount -> food.copy(calcium = amount) },
            "iron" to { food, amount -> food.copy(iron = amount) },
            "magnesium" to { food, amount -> food.copy(magnesium = amount) },
            "zinc" to { food, amount -> food.copy(zinc = amount) },
            "vitaminA" to { food, amount -> food.copy(vitaminA = amount) },
            "vitaminC" to { food, amount -> food.copy(vitaminC = amount) },
            "vitaminD" to { food, amount -> food.copy(vitaminD = amount) },
            "vitaminE" to { food, amount -> food.copy(vitaminE = amount) },
            "vitaminK" to { food, amount -> food.copy(vitaminK = amount) },
            "vitaminB12" to { food, amount -> food.copy(vitaminB12 = amount) },
            "folate" to { food, amount -> food.copy(folate = amount) },
            "caffeine" to { food, amount -> food.copy(caffeine = amount) }
        )

        private fun fits(target: Double, goal: WeightGoal, weight: Double): Boolean =
            if (goal == WeightGoal.LOSE) target < weight else target > weight

        private fun UserProfile.withGoal(goal: WeightGoal): UserProfile =
            if (goal == WeightGoal.MAINTAIN) copy(goal = goal, weeklyChangeKg = null, goalWeightKg = null)
            else copy(goal = goal, weeklyChangeKg = weeklyChangeKg ?: 0.5, goalWeightKg = goalWeightKg?.takeIf { fits(it, goal, weightKg) })
    }
}
