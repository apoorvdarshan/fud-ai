package com.apoorvdarshan.calorietracker.ui.progress

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.GymComparison
import com.apoorvdarshan.calorietracker.models.GymMuscle
import com.apoorvdarshan.calorietracker.models.GymOverview
import com.apoorvdarshan.calorietracker.models.GymStats
import com.apoorvdarshan.calorietracker.models.GymTotals
import com.apoorvdarshan.calorietracker.models.GymTrainedExercise
import com.apoorvdarshan.calorietracker.models.GymWeek
import com.apoorvdarshan.calorietracker.models.WorkoutWeightUnit
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.AppEmptyState
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppRow
import com.apoorvdarshan.calorietracker.ui.components.AppSecondaryButton
import com.apoorvdarshan.calorietracker.ui.components.GlassSegmentedControl
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import com.apoorvdarshan.calorietracker.ui.workouts.GymText
import com.apoorvdarshan.calorietracker.ui.workouts.LocalExerciseLabels
import com.apoorvdarshan.calorietracker.ui.workouts.WorkoutExerciseHistoryRequest
import java.text.Collator

/** The rest are behind "Show all". */
private const val ShownExercises = 8

private enum class GymMetric(@get:StringRes val label: Int) {
    WORKOUTS(R.string.progress_metric_workouts),
    SETS(R.string.workout_metric_sets),
    VOLUME(R.string.gym_volume);

    fun of(totals: GymTotals): Double = when (this) {
        WORKOUTS -> totals.workouts
        SETS -> totals.sets
        VOLUME -> totals.volumeKg
    }

    fun text(value: Double, unit: WorkoutWeightUnit): String =
        if (this == VOLUME) GymText.volume(value, unit) else GymText.number(value)
}

/** Strength training over time (#881): the weeks, the muscles and the exercises, a card each (iOS GymStatsSection). */
internal fun LazyListScope.strengthSection(
    overview: GymOverview,
    unit: WorkoutWeightUnit,
    onOpen: (WorkoutExerciseHistoryRequest) -> Unit
) {
    item(key = "strength.weeks") { AppCard { StrengthWeeks(overview, unit) } }
    if (overview.muscles.isNotEmpty()) item(key = "strength.muscles") { AppCard { MuscleSets(overview.muscles) } }
    if (overview.exercises.isNotEmpty()) item(key = "strength.exercises") {
        AppCard { TrainedExercises(overview.exercises, onOpen) }
    }
}

@Composable
private fun StrengthWeeks(overview: GymOverview, unit: WorkoutWeightUnit) {
    var metric by rememberSaveable { mutableStateOf(GymMetric.WORKOUTS) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AppCardHeader(stringResource(R.string.gym_strength))
        ThisWeekTable(overview.comparison, unit)
        if (overview.weeks.isEmpty()) {
            AppEmptyState(
                Icons.Filled.FitnessCenter, stringResource(R.string.gym_no_training), color = AppMeaning.EnergyBurn
            )
        } else {
            GlassSegmentedControl(
                options = GymMetric.entries, selected = metric,
                label = { stringResource(it.label) }, onSelect = { metric = it }
            )
            StrengthChart(overview.weeks, metric, unit)
            ProgressNote(stringResource(R.string.gym_chart_note))
            if (metric == GymMetric.VOLUME) ProgressNote(stringResource(R.string.gym_volume_note))
        }
    }
}

/** This week's three numbers, each beside the average of the four weeks before. */
@Composable
private fun ThisWeekTable(comparison: GymComparison, unit: WorkoutWeightUnit) {
    val thisWeek = stringResource(R.string.challenge_weekly_breakdown)
    val average = stringResource(R.string.cardio_four_week_average)
    val hasAverage = comparison.average != null
    val stacks = stacksForLargeText
    Column(verticalArrangement = Arrangement.spacedBy(if (stacks) 12.dp else 8.dp)) {
        if (!stacks) Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.clearAndSetSemantics {}) {
            Spacer(Modifier.weight(1f))
            ColumnTitle(thisWeek, Modifier.weight(1f))
            if (hasAverage) ColumnTitle(average, Modifier.weight(1f))
        }
        GymMetric.entries.forEach { metric ->
            val name = stringResource(metric.label)
            val now = metric.text(metric.of(comparison.thisWeek), unit)
            val before = comparison.average?.let { metric.text(metric.of(it), unit) }
            val spoken = "$name. $thisWeek: $now" + if (before == null) "" else ". $average: $before"
            val row = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }
            if (stacks) Column(row) {
                Text(name, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                StackedValue(thisWeek, now, AppColors.Calorie)
                if (before != null) StackedValue(average, before, MaterialTheme.colorScheme.onSurface)
            } else Row(row, verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
                NumberText(now, AppColors.Calorie, Modifier.weight(1f))
                if (before != null) NumberText(before, progressGrey, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ColumnTitle(text: String, modifier: Modifier) =
    Text(text, modifier.padding(start = 8.dp), color = progressGrey, fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.End)

@Composable
private fun StackedValue(title: String, value: String, color: Color) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), color = progressGrey, fontSize = 13.sp, lineHeight = 18.sp)
        NumberText(value, color)
    }

@Composable
private fun NumberText(value: String, color: Color, modifier: Modifier = Modifier) =
    Text(
        value, modifier, color = color,
        style = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
        fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold,
        // End would follow the text, and "17,610 kg" is left-to-right on every screen.
        textAlign = if (LocalLayoutDirection.current == LayoutDirection.Ltr) TextAlign.Right else TextAlign.Left
    )

@Composable
private fun StrengthChart(weeks: List<GymWeek>, metric: GymMetric, unit: WorkoutWeightUnit) {
    val color = AppMeaning.EnergyBurn
    val values = remember(weeks, metric, unit) {
        weeks.map { week -> metric.of(week.totals).let { if (metric == GymMetric.VOLUME) GymStats.inUnit(it, unit) else it } }
    }
    // Up to 3 at least, so a count never gets a line between two whole numbers.
    val ticks = remember(values) { niceAxisTicks(0.0, values.max().coerceAtLeast(3.0), count = 5, coverBounds = true) }
    WeekChart(
        remember(weeks) { weeks.map { it.start } }, ticks, ::formatTick,
        title = stringResource(metric.label),
        hasValue = { weeks[it].totals.workouts > 0 },
        valueText = { metric.text(metric.of(weeks[it].totals), unit) }
    ) { centre, slot, selected ->
        drawBars(values.map { it / ticks.last() }, centre, slot, color, selected)
    }
}

@Composable
private fun MuscleSets(muscles: List<GymMuscle>) {
    val labels = LocalExerciseLabels.current
    val named = remember(muscles, labels) {
        val byName = compareBy<Pair<String, GymMuscle>, String>(Collator.getInstance()) { it.first }
        muscles.map { labels.term(it.name) to it }
            .sortedWith(compareByDescending<Pair<String, GymMuscle>> { it.second.sets }.then(byName))
    }
    val most = named.first().second.sets.toFloat()
    val color = AppMeaning.EnergyBurn
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppCardHeader(stringResource(R.string.gym_muscle_sets))
        named.forEach { (name, muscle) ->
            Column(
                Modifier.semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(name, Modifier.weight(1f), fontSize = 15.sp, lineHeight = 20.sp)
                    Text(GymText.number(muscle.setsPerWeek), fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))) {
                    Box(Modifier.widthIn(min = 6.dp).fillMaxWidth(muscle.sets / most).fillMaxHeight().clip(CircleShape).background(color))
                }
            }
        }
        ProgressNote(stringResource(R.string.gym_muscle_note))
    }
}

/** Every exercise of the time range, the one trained last first. */
@Composable
private fun TrainedExercises(exercises: List<GymTrainedExercise>, onOpen: (WorkoutExerciseHistoryRequest) -> Unit) {
    var showsAll by rememberSaveable { mutableStateOf(false) }
    val dateFormat = remember { mediumDateFormatter() }
    AppCardHeader(stringResource(R.string.gym_exercises), Modifier.padding(bottom = 4.dp))
    exercises.take(if (showsAll) exercises.size else ShownExercises).forEachIndexed { index, exercise ->
        if (index > 0) HorizontalDivider(thickness = 0.7.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
        AppRow(
            LocalExerciseLabels.current.name(exercise.itemId, exercise.name),
            Modifier.clickable(role = Role.Button) { onOpen(WorkoutExerciseHistoryRequest(exercise.itemId, exercise.name)) },
            subtitle = dateFormat.format(exercise.lastDay)
        ) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), modifier = Modifier.size(20.dp)
            )
        }
    }
    if (!showsAll && exercises.size > ShownExercises) {
        AppSecondaryButton(stringResource(R.string.gym_show_all), { showsAll = true }, Modifier.padding(top = 8.dp))
    }
}
