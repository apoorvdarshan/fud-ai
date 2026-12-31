package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.ui.workouts.ImportedHealthWorkoutRow
import com.apoorvdarshan.calorietracker.ui.workouts.importedWorkoutsTitle

/** Every imported session, newest first. Read-only: edits and deletions happen in the recording app. */
@Composable
internal fun ImportedWorkoutHistorySheet(
    workouts: List<ImportedHealthWorkout>,
    useMetricDistance: Boolean,
    onDismiss: () -> Unit
) = ProgressHistorySheet(
    importedWorkoutsTitle(workouts, R.string.health_workouts_title), workouts, { it.id }, onDismiss,
    // About Health Connect only.
    footnote = if (workouts.any { !it.isFromCoros }) stringResource(R.string.health_workouts_footnote) else null
) { workout ->
    ImportedHealthWorkoutRow(
        workout = workout,
        useMetricDistance = useMetricDistance,
        showDate = true,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
    )
}
