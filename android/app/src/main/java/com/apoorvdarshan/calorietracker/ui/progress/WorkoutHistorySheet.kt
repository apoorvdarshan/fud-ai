package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import java.time.LocalDate

@Composable
internal fun AllWorkoutHistorySheet(
    entries: List<WorkoutSession>,
    onRequestDelete: (WorkoutSession) -> Unit,
    onDismiss: () -> Unit
) {
    val displayDate = remember { mediumDateFormatter() }
    val newestFirst = remember(entries) {
        entries.sortedWith(compareByDescending<WorkoutSession> { it.diaryDateKey }.thenByDescending { it.completedAt })
    }
    ProgressHistorySheet(stringResource(R.string.progress_workout_history), newestFirst, { it.id }, onDismiss) { entry ->
        ProgressHistoryRow(
            energyText(entry.caloriesBurned ?: 0),
            runCatching { LocalDate.parse(entry.diaryDateKey).format(displayDate) }.getOrDefault(entry.diaryDateKey)
        ) { onRequestDelete(entry) }
    }
}
