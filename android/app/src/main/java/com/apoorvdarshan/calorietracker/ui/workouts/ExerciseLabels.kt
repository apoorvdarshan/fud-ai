package com.apoorvdarshan.calorietracker.ui.workouts

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.ExerciseItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Presentation only: filter selections, saved workouts and imports retain their canonical keys. */
internal class ExerciseLabels(
    private val names: Map<String, String> = emptyMap(),
    private val terms: Map<String, String> = emptyMap(),
    private val trainingDays: Map<String, String> = emptyMap()
) {
    fun name(id: String, fallback: String): String = names[id] ?: fallback
    fun term(value: String): String = terms[value] ?: value

    /** A training day such as "Push", or one library muscle when the split has no days. */
    fun splitGroup(title: String, isMuscle: Boolean): String =
        trainingDays[title].takeUnless { isMuscle } ?: term(title)

    fun muscles(values: List<String>, fallback: String): String =
        if (values.isEmpty()) term(fallback) else values.joinToString(", ", transform = ::term)

    fun summary(item: ExerciseItem): String = listOf(item.category, item.force, item.mechanic)
        .filterNot { it == "Unspecified" }.joinToString(" - ", transform = ::term)
        .ifEmpty { term("Database metadata") }

    fun searchRank(item: ExerciseItem, query: String): Int? {
        val needle = query.trim()
        if (needle.isEmpty()) return null
        val label = names[item.id]
        return when {
            label.equals(needle, ignoreCase = true) -> 0
            label?.startsWith(needle, ignoreCase = true) == true -> 1
            label?.contains(needle, ignoreCase = true) == true -> 2
            terms[item.equipment] == needle || terms[item.category] == needle ||
                item.primaryMuscles.any { terms[it] == needle } -> 4
            else -> null
        }
    }

    companion object {
        /** Kept apart from the terms: "Push" is also a force, and "Chest" also a muscle. */
        private val trainingDayStrings = mapOf(
            "Push" to R.string.workout_day_push,
            "Pull" to R.string.workout_day_pull,
            "Legs" to R.string.workout_day_legs,
            "Core" to R.string.workout_day_core,
            "Upper" to R.string.workout_day_upper,
            "Lower" to R.string.workout_day_lower,
            "Chest" to R.string.workout_day_chest,
            "Back" to R.string.workout_day_back,
            "Shoulders" to R.string.workout_day_shoulders,
            "Arms" to R.string.workout_day_arms,
            "Chest + Back" to R.string.workout_day_chest_back,
            "Shoulders + Arms" to R.string.workout_day_shoulders_arms,
            "Accessory/Core" to R.string.workout_day_accessory_core,
            "Biceps + Triceps" to R.string.workout_day_biceps_triceps,
            "Quads + Hamstrings/Glutes" to R.string.workout_day_quads_hamstrings_glutes,
            "Shoulders + Lats/Traps" to R.string.workout_day_shoulders_lats_traps,
            "Core/Accessory" to R.string.workout_day_core_accessory,
            "Strength/Compound" to R.string.workout_day_strength_compound,
            "Accessory/Hypertrophy" to R.string.workout_day_accessory_hypertrophy
        )

        fun load(resources: Resources): ExerciseLabels {
            val raw = resources.openRawResource(R.raw.exercise_labels).bufferedReader().use { it.readText() }
            val json = JSONObject(raw)
            fun entries(key: String): Map<String, String> {
                val values = json.optJSONObject(key) ?: return emptyMap()
                return values.keys().asSequence().associateWith(values::getString)
            }
            // The app's own words; the exercise dataset has the other terms, and wins where it has these too.
            val appTerms = mapOf(
                "Beginner" to resources.getString(R.string.exercise_level_beginner),
                "Intermediate" to resources.getString(R.string.exercise_level_intermediate),
                "Expert" to resources.getString(R.string.exercise_level_expert),
                "Body Part" to resources.getString(R.string.workout_filter_body_part),
                "Unspecified" to resources.getString(R.string.exercise_unspecified),
                "None" to resources.getString(R.string.exercise_no_muscles),
                "Database metadata" to resources.getString(R.string.exercise_database_metadata)
            )
            val datasetTerms = entries("terms")
            return ExerciseLabels(
                names = entries("names"),
                terms = appTerms + datasetTerms,
                trainingDays = trainingDayStrings.mapValues { (title, id) -> datasetTerms[title] ?: resources.getString(id) }
            )
        }
    }
}

/** The labels in the app's language, read off the main thread; the English names until then. */
@Composable
internal fun rememberExerciseLabels(): ExerciseLabels {
    val resources = LocalResources.current
    val locales = LocalConfiguration.current.locales.toLanguageTags()
    return produceState(ExerciseLabels(), resources, locales) {
        value = withContext(Dispatchers.IO) { ExerciseLabels.load(resources) }
    }.value
}

internal val LocalExerciseLabels = staticCompositionLocalOf { ExerciseLabels() }
