package com.apoorvdarshan.calorietracker.models

import androidx.annotation.StringRes
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.ExerciseItem
import com.apoorvdarshan.calorietracker.services.ai.AiPrompts
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.time.LocalDate
import java.util.UUID

/** Editable, uncommitted AI output. Diary writes only happen after validation and review. */
@Serializable
data class WorkoutTextDraft(val date: String, val exercises: List<WorkoutTextExercise>) {
    fun planned(library: List<ExerciseItem>, today: LocalDate = LocalDate.now()): List<PlannedExercise> {
        val day = LocalDate.parse(date)
        requireWorkout(!day.isAfter(today), R.string.workout_text_error_date, "Choose today or an earlier date.")
        requireWorkout(exercises.size in 1..30, R.string.workout_text_error_exercise_count, "Add between 1 and 30 exercises.")
        return exercises.map { entry ->
            val item = entry.exerciseId?.let { id ->
                library.find { it.id == id } ?: throw WorkoutTextException(R.string.workout_text_error_exercise_missing, "Exercise not found. Describe the exercise again.")
            }
            requireWorkout(entry.name.isNotBlank() && entry.name.length <= 120, R.string.workout_text_error_name, "Enter an activity name.")
            val minutes = entry.minutes.takeIf { it.isNotBlank() }?.let {
                it.replace(',', '.').toDoubleOrNull()?.takeIf { n -> n.isFinite() && n > 0 && n <= 1440 }
                    ?: throw WorkoutTextException(R.string.workout_text_error_duration, "Duration must be between 0 and 1,440 minutes.")
            }
            requireWorkout(entry.sets.size <= 12, R.string.workout_text_error_set_count, "Use at most 12 sets per exercise.")
            requireWorkout(entry.unit in listOf("kg", "lbs"), R.string.workout_text_error_unit, "Choose kg or lbs.")
            val intensity = WorkoutIntensity.entries.find { it.name.lowercase() == entry.intensity }
                ?: throw WorkoutTextException(R.string.workout_text_error_effort, "Choose light, moderate, or vigorous effort.")
            val sets = entry.sets.map { set ->
                val reps = set.reps.toIntOrNull()
                if (reps == null) throw missingDetails(entry, item)
                requireWorkout(reps in 1..999, R.string.workout_text_error_reps, "Enter 1–999 reps for each set.")
                val weight = set.weight.takeIf { it.isNotBlank() }?.let {
                    it.replace(',', '.').toDoubleOrNull()?.takeIf { n -> n.isFinite() && n in 0.0..1500.0 }
                        ?: throw WorkoutTextException(R.string.workout_text_error_weight, "Enter a valid weight between 0 and 1,500.")
                }
                val rpe = set.rpe.takeIf { it.isNotBlank() }?.replace(',', '.')?.toDoubleOrNull()
                requireWorkout(set.rpe.isBlank() || (rpe != null && rpe.isFinite() && rpe in 1.0..10.0), R.string.workout_text_error_rpe, "Enter an RPE from 1 to 10.")
                PlannedSet(weight = weight?.toString().orEmpty(), reps = reps.toString(),
                    rpe = rpe?.toString().orEmpty(), rpeScale = rpe?.let { WorkoutRpeScale.STRENGTH },
                    weightUnit = WorkoutWeightUnit.fromStorage(entry.unit))
            }
            if (minutes == null && sets.isEmpty()) throw missingDetails(entry, item)
            if (item == null && (minutes == null || sets.isNotEmpty())) {
                throw WorkoutClarification(
                    "Which variation of ${entry.name} did you do?",
                    listOf("Barbell", "Dumbbells", "Machine"),
                    R.string.workout_text_question_variation, entry.exerciseId, entry.name
                )
            }
            val base = item?.let(PlannedExercise::from) ?: PlannedExercise(
                itemId = "custom_activity_${entry.id}", name = entry.name.trim(), level = "",
                imagePaths = emptyList(), force = "", mechanic = "", category = "cardio",
                equipment = "", primaryMuscles = emptyList(), secondaryMuscles = emptyList(), instructions = emptyList()
            )
            if (base.isCardio && minutes == null) throw missingDetails(entry, item)
            base.copy(id = UUID.fromString(entry.id), sets = sets,
                distanceMeters = CardioDistance.valid(entry.distanceMeters)?.takeIf { CardioDistance.sport(base.itemId) != null },
                timer = minutes?.let { ExerciseTimer(accumulatedSeconds = it * 60, savedDurationSeconds = it * 60, intensity = intensity) })
        }
    }

    private fun missingDetails(entry: WorkoutTextExercise, item: ExerciseItem?): Nothing {
        val name = entry.name.trim().ifBlank { "that exercise" }
        if (item?.category.equals("cardio", ignoreCase = true)) {
            throw WorkoutClarification("How many minutes of $name did you do?", listOf("10", "20", "30", "45"),
                R.string.workout_text_question_minutes, entry.exerciseId, name)
        }
        throw WorkoutClarification("How many sets and reps of $name did you do?", listOf("3x10", "3x8", "3x12"),
            R.string.workout_text_question_sets, entry.exerciseId, name)
    }

    companion object {
        fun parse(response: String, library: List<ExerciseItem>, today: LocalDate = LocalDate.now()): WorkoutTextDraft {
            val start = response.indexOf('{'); val end = response.lastIndexOf('}')
            requireWorkout(start >= 0 && end >= start, R.string.workout_text_error_unreadable, "Could not read the workout. Please try again.")
            val root = Json.parseToJsonElement(response.substring(start, end + 1)).jsonObject
            val question = root["question"]?.jsonPrimitive?.contentOrNull
            if (!question.isNullOrBlank()) throw WorkoutClarification(question,
                (root["options"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty())
            val entries = root.getValue("exercises").jsonArray
            val draft = WorkoutTextDraft(root.getValue("date").jsonPrimitive.content, entries.map { value ->
                val obj = value.jsonObject
                fun field(key: String) = obj[key]?.jsonPrimitive?.contentOrNull.orEmpty()
                val exerciseId = field("exercise_id").ifBlank { null }
                val item = library.find { it.id == exerciseId }
                WorkoutTextExercise(exerciseId = exerciseId, name = item?.name ?: field("name"),
                    minutes = field("minutes"),
                    distanceMeters = CardioDistance.fromKilometers((obj["distance_km"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull(), exerciseId),
                    unit = field("unit"), intensity = field("intensity").ifBlank { "moderate" },
                    sets = obj.getValue("sets").jsonArray.map { set ->
                        WorkoutTextSet(weight = set.jsonObject["weight"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            reps = set.jsonObject["reps"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            rpe = set.jsonObject["rpe"]?.jsonPrimitive?.contentOrNull.orEmpty())
                    })
            })
            draft.planned(library, today)
            return draft
        }

        // Keep the catalog within small on-device context windows. Exact token matches
        // rank first; cardio and common movements provide useful fallback candidates.
        fun candidates(description: String, library: List<ExerciseItem>): List<ExerciseItem> {
            val expanded = description.lowercase(java.util.Locale.ROOT)
                .replace("skipping", "rope jumping").replace("jogging", "running")
            val words = Regex("[\\p{L}]{3,}").findAll(expanded).map { it.value }.toSet() -
                setOf("the", "and", "sets", "reps", "minutes", "hours", "yesterday", "today")
            val common = listOf("bench press", "squat", "deadlift", "push-up", "pull-up", "lunge", "plank", "dumbbell curl")
            return library.map { item ->
                val name = "${item.name} ${item.id.replace('_', ' ')} ${item.equipment} ${item.primaryMuscles.joinToString(" ")}".lowercase(java.util.Locale.ROOT)
                val matches = words.sumOf { if (name.contains(it)) it.length * 10 else 0 }
                val fallback = if (item.category.equals("cardio", true)) 2 else if (common.any(name::contains)) 1 else 0
                item to matches + fallback
            }.filter { it.second > 0 }.sortedByDescending { it.second }.take(60).map { it.first }
        }

        fun searchPrompt(description: String): String =
            AiPrompts.text("workout.search", "description_json" to JsonPrimitive(description))

        fun searchQueries(response: String, fallback: String): List<String> = runCatching {
            val start = response.indexOf('{'); val end = response.lastIndexOf('}')
            Json.parseToJsonElement(response.substring(start, end + 1)).jsonObject.getValue("queries").jsonArray
                .map { it.jsonPrimitive.content.trim().take(160) }.filter { it.isNotBlank() }.take(30)
                .ifEmpty { listOf(fallback) }
        }.getOrElse { listOf(fallback) }

        fun searchResults(queries: List<String>, library: List<ExerciseItem>): List<ExerciseItem> {
            val ranked = queries.take(30).map { candidates(it, library).take(12) }
            return (0 until 12).flatMap { rank -> ranked.mapNotNull { it.getOrNull(rank) } }
                .distinctBy { it.id }.take(60)
        }

        fun prompt(description: String, selectedDate: LocalDate, unit: WorkoutWeightUnit, library: List<ExerciseItem>, searchQueries: List<String> = listOf(description)): String {
            val catalog = searchResults(searchQueries, library).joinToString("\n") {
                "${it.id} | ${it.name} | equipment: ${it.equipment} | muscles: ${it.primaryMuscles.joinToString()}"
            }
            return AiPrompts.text(
                "workout.draft",
                "today" to LocalDate.now(),
                "selected_date" to selectedDate,
                "weight_unit" to unit.storageValue,
                "catalog" to catalog,
                "description_json" to JsonPrimitive(description)
            )
        }
    }
}

@Serializable
data class WorkoutTextExercise(
    val id: String = UUID.randomUUID().toString(), val exerciseId: String?, val name: String,
    val minutes: String = "", val unit: String = "kg", val intensity: String = "moderate", val sets: List<WorkoutTextSet> = emptyList(),
    val distanceMeters: Double? = null
)
@Serializable
data class WorkoutTextSet(val id: String = UUID.randomUUID().toString(), val weight: String = "", val reps: String = "", val rpe: String = "")

/** A problem with the workout. The English message goes to the voice assistant; screens show [messageRes]. */
class WorkoutTextException(@param:StringRes val messageRes: Int, message: String) : IllegalArgumentException(message)

private fun requireWorkout(valid: Boolean, @StringRes messageRes: Int, message: String) {
    if (!valid) throw WorkoutTextException(messageRes, message)
}

/**
 * Clarification is a conversation turn, not a failed request. A question the app asks itself has
 * a [questionRes] for screens to show with the exercise's name; the AI's own questions have none.
 */
class WorkoutClarification(
    question: String,
    options: List<String> = emptyList(),
    @param:StringRes val questionRes: Int? = null,
    val exerciseId: String? = null,
    val exerciseName: String = ""
) : IllegalArgumentException(question.take(500)) {
    val options: List<String> = options.map { it.trim().take(80) }.filter { it.isNotBlank() }.distinct().take(4)
        .ifEmpty { listOf("Barbell", "Dumbbells", "Machine", "Seated", "Standing")
            .filter { question.contains(it, ignoreCase = true) }.take(4) }
}

@Serializable
data class WorkoutFollowUp(val question: String, val answer: String)

@Serializable
data class WorkoutConversation(val original: String, val turns: List<WorkoutFollowUp> = emptyList()) {
    fun answering(question: String, answer: String): WorkoutConversation {
        requireWorkout(answer.isNotBlank() && answer.length <= 500, R.string.workout_text_error_answer_length, "Reply in up to 500 characters.")
        requireWorkout(turns.size < 6, R.string.workout_text_error_too_many_replies, "Please start over with the details gathered so far.")
        return copy(turns = turns + WorkoutFollowUp(question.take(500), answer.trim()))
    }
    fun requestDescription(): String = if (turns.isEmpty()) original else buildJsonObject {
        put("original_workout", original)
        putJsonArray("follow_ups") { turns.forEach { turn -> add(buildJsonObject {
            put("question", turn.question); put("answer", turn.answer)
        }) } }
    }.toString()
}
