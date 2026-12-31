package com.apoorvdarshan.calorietracker.ui.workouts

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.AppIconTile
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.models.importedWorkoutTypeLabel
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Read-only sessions from Health Connect and COROS for the selected diary day (iOS ImportedHealthWorkoutDaySection). */
@Composable
internal fun ImportedHealthWorkoutDayCard(
    workouts: List<ImportedHealthWorkout>,
    useMetricDistance: Boolean,
    modifier: Modifier = Modifier
) {
    AppCard(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppIconTile(Icons.Filled.Watch, color = AppMeaning.EnergyBurn)
            AppCardHeader(importedWorkoutsTitle(workouts, R.string.settings_health_connect), Modifier.weight(1f))
            AppStatusTag(
                stringResource(R.string.health_workouts_imported_badge),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        workouts.forEach { workout ->
            ImportedHealthWorkoutRow(workout = workout, useMetricDistance = useMetricDistance)
        }
    }
}

/** [healthTitle], or the names of the sources once some of [workouts] came from COROS. */
@Composable
internal fun importedWorkoutsTitle(workouts: List<ImportedHealthWorkout>, @StringRes healthTitle: Int): String = when {
    workouts.none { it.isFromCoros } -> stringResource(healthTitle)
    workouts.all { it.isFromCoros } -> stringResource(R.string.coros_title)
    else -> stringResource(R.string.settings_health_connect) + " · " + stringResource(R.string.coros_title)
}

/** One imported session: type, active calories, duration · time range · distance · pace, and the recording app. */
@Composable
internal fun ImportedHealthWorkoutRow(
    workout: ImportedHealthWorkout,
    useMetricDistance: Boolean,
    modifier: Modifier = Modifier,
    showDate: Boolean = false
) {
    val zone = remember { ZoneId.systemDefault() }
    val timeFormatter = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()) }
    val dateFormatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()) }
    val duration = stringResource(R.string.outdoor_activity_minutes, workout.durationMinutes)
    val timeRange = if (!workout.startTimeKnown) null else "${timeFormatter.format(workout.startedAt.atZone(zone))} – " +
        timeFormatter.format(workout.endedAt.atZone(zone))
    val resources = LocalResources.current
    val sport = workout.cardioSport
    val distance = workout.distance?.let { CardioText.distance(resources, it, sport, useMetricDistance) }
    val rate = sport?.let {
        CardioText.rate(resources, it, workout.distance, workout.durationSeconds.toDouble(), useMetricDistance)
    }
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(importedWorkoutTypeLabel(workout.exerciseType)),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            workout.activeCalories?.let { kcal ->
                Text(
                    energyText(kcal),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Calorie
                )
            }
        }
        Text(
            listOfNotNull(duration, timeRange, distance, rate).joinToString(" · "),
            fontSize = 13.sp,
            color = secondary
        )
        if (showDate) {
            workout.diaryDate?.let { day ->
                Text(dateFormatter.format(day), fontSize = 13.sp, color = secondary)
            }
        }
        Text(
            workout.sourceSummary,
            fontSize = 12.sp,
            color = secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
