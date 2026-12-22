package com.apoorvdarshan.calorietracker.ui.workouts

import android.content.res.Resources
import androidx.compose.runtime.staticCompositionLocalOf
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.ExerciseItem
import org.json.JSONObject

/** Presentation only: filter selections, saved workouts and imports retain their canonical keys. */
internal class ExerciseLabels(
    private val names: Map<String, String> = emptyMap(),
    private val terms: Map<String, String> = emptyMap()
) {
    fun name(id: String, fallback: String): String = names[id] ?: fallback
    fun term(value: String): String = terms[value] ?: value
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
        fun load(resources: Resources): ExerciseLabels {
            val raw = resources.openRawResource(R.raw.exercise_labels).bufferedReader().use { it.readText() }
            val json = JSONObject(raw)
            fun entries(key: String): Map<String, String> {
                val values = json.optJSONObject(key) ?: return emptyMap()
                return values.keys().asSequence().associateWith(values::getString)
            }
            // The app's own words for missing data; the rest of the terms come from the exercise dataset.
            val missing = mapOf(
                "Unspecified" to resources.getString(R.string.exercise_unspecified),
                "None" to resources.getString(R.string.exercise_no_muscles),
                "Database metadata" to resources.getString(R.string.exercise_database_metadata)
            )
            return ExerciseLabels(entries("names"), missing + entries("terms"))
        }
    }
}

internal val LocalExerciseLabels = staticCompositionLocalOf { ExerciseLabels() }
