package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import com.apoorvdarshan.calorietracker.ui.workouts.CardioText
import java.time.LocalDate

@Composable
internal fun AllWorkoutHistorySheet(
    entries: List<WorkoutSession>,
    useMetricDistance: Boolean,
    onRequestDelete: (WorkoutSession) -> Unit,
    onDismiss: () -> Unit
) {
    val resources = LocalResources.current
    val displayDate = remember { mediumDateFormatter() }
    val newestFirst = remember(entries) {
        entries.sortedWith(compareByDescending<WorkoutSession> { it.diaryDateKey }.thenByDescending { it.completedAt })
    }
    ProgressHistorySheet(stringResource(R.string.progress_workout_history), newestFirst, { it.id }, onDismiss) { entry ->
        ProgressHistoryRow(
            energyText(entry.caloriesBurned ?: 0),
            // The day, then a line for each exercise with a distance.
            (listOf(runCatching { LocalDate.parse(entry.diaryDateKey).format(displayDate) }.getOrDefault(entry.diaryDateKey)) +
                entry.exercises.mapNotNull { exercise ->
                    CardioText.summary(resources, exercise, useMetricDistance)
                        ?.let { "${CardioText.name(resources, exercise)} · $it" }
                }).joinToString("\n")
        ) { onRequestDelete(entry) }
    }
}
