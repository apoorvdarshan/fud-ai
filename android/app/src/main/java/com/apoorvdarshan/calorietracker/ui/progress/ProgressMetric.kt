package com.apoorvdarshan.calorietracker.ui.progress

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Percent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning

enum class ProgressMetric(@get:StringRes internal val label: Int, internal val icon: ImageVector) {
    WEIGHT(R.string.progress_metric_weight, Icons.Filled.MonitorWeight),
    BODY_FAT(R.string.progress_metric_body_fat, Icons.Filled.Percent),
    WORKOUTS(R.string.progress_metric_workouts, Icons.Filled.FitnessCenter),
    STEPS(R.string.progress_metric_steps, Icons.AutoMirrored.Filled.DirectionsWalk);

    internal val color: Color
        @Composable get() = when (this) {
            WEIGHT, BODY_FAT -> AppMeaning.Body
            WORKOUTS, STEPS -> AppMeaning.EnergyBurn
        }
}

/** Stable preference order; conditional metrics disappear without reordering the remaining tabs. */
internal fun availableProgressMetrics(
    bodyFatAvailable: Boolean,
    workoutHistoryAvailable: Boolean,
    stepsAvailable: Boolean = false
): List<ProgressMetric> = buildList {
    add(ProgressMetric.WEIGHT)
    if (bodyFatAvailable) add(ProgressMetric.BODY_FAT)
    if (workoutHistoryAvailable) add(ProgressMetric.WORKOUTS)
    if (stepsAvailable) add(ProgressMetric.STEPS)
}
