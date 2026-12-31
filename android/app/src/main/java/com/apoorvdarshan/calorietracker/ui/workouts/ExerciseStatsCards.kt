package com.apoorvdarshan.calorietracker.ui.workouts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.GymExerciseStats
import com.apoorvdarshan.calorietracker.models.GymRecord
import com.apoorvdarshan.calorietracker.models.GymRecords
import com.apoorvdarshan.calorietracker.models.GymStats
import com.apoorvdarshan.calorietracker.models.WorkoutWeightUnit
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import com.apoorvdarshan.calorietracker.ui.progress.ProgressNote
import com.apoorvdarshan.calorietracker.ui.progress.TrendChart
import com.apoorvdarshan.calorietracker.ui.progress.TrendPoint
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import java.time.ZoneId
import kotlin.math.roundToInt

/** How many of the latest days TalkBack reads from the chart. */
private const val SpokenDays = 10

/** An exercise's chart and records, above its past lifts. */
internal fun LazyListScope.exerciseStatsCards(stats: GymExerciseStats, unit: WorkoutWeightUnit) {
    if (stats.points.isNotEmpty()) item(key = "chart") {
        AppCard(Modifier.padding(bottom = AppLayout.CardSpacing), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ExerciseChart(stats, unit)
        }
    }
    item(key = "records.title") { ExerciseListTitle(stringResource(R.string.gym_records)) }
    item(key = "records") {
        AppCard(
            Modifier.padding(bottom = AppLayout.CardSpacing),
            padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
        ) { ExerciseRecords(stats.records, unit) }
    }
}

@Composable
internal fun ExerciseListTitle(text: String) = AppSectionTitle(text, Modifier.padding(top = 4.dp, bottom = 10.dp))

@Composable
private fun ExerciseChart(stats: GymExerciseStats, unit: WorkoutWeightUnit) {
    val resources = LocalResources.current
    val title = stringResource(if (stats.chartsEstimatedMax) R.string.gym_estimated_max else R.string.gym_most_reps)
    val dateFormat = remember { mediumDateFormatter() }
    fun shown(value: Double) = if (stats.chartsEstimatedMax) GymStats.inUnit(value, unit) else value
    fun text(shown: Double) =
        if (stats.chartsEstimatedMax) "${GymText.number(shown)} ${unit.storageValue}"
        else resources.repsText(shown.roundToInt().toString())
    AppCardHeader(title)
    TrendChart(
        readings = remember(stats, unit) {
            val zone = ZoneId.systemDefault()
            stats.points.map { TrendPoint(it.date.atStartOfDay(zone).toInstant().toEpochMilli(), shown(it.value)) }
        },
        goal = null,
        margin = 2.0,
        valueText = ::text,
        everyReading = true,
        color = AppMeaning.EnergyBurn,
        contentDescription = "$title. " + stats.points.takeLast(SpokenDays)
            .joinToString("; ") { "${dateFormat.format(it.date)}: ${text(shown(it.value))}" }
    )
    if (stats.chartsEstimatedMax) ProgressNote(stringResource(R.string.gym_estimated_max_note))
}

@Composable
private fun ExerciseRecords(records: GymRecords, unit: WorkoutWeightUnit) {
    val resources = LocalResources.current
    fun set(record: GymRecord): String {
        val reps = record.set!!.reps
        return record.set.weightKg?.let { "${GymText.weight(it, unit)} × $reps" } ?: resources.repsText(reps.toString())
    }
    val rows = listOfNotNull(
        records.heaviest?.let { Triple(R.string.gym_heaviest_weight, set(it), it.date) },
        records.bestEstimated?.let { Triple(R.string.gym_best_estimated_max, GymText.weight(it.value, unit), it.date) },
        records.mostReps?.let { Triple(R.string.gym_most_reps, set(it), it.date) },
        records.bestVolume?.let { Triple(R.string.gym_best_volume, GymText.volume(it.value, unit), it.date) }
    )
    val dateFormat = remember { mediumDateFormatter() }
    Column {
        rows.forEachIndexed { index, (title, value, date) ->
            if (index > 0) HorizontalDivider(thickness = 0.7.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            RecordRow(stringResource(title), value, dateFormat.format(date))
        }
    }
}

@Composable
private fun RecordRow(title: String, value: String, date: String) {
    val name = @Composable { modifier: Modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(date, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val number = @Composable {
        Text(
            value,
            // "85 kg × 1" keeps its order on right-to-left screens.
            style = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
            fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = AppColors.Calorie
        )
    }
    val row = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 6.dp).semantics(mergeDescendants = true) {}
    if (stacksForLargeText) {
        Column(row) {
            name(Modifier)
            number()
        }
    } else {
        Row(row, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            name(Modifier.weight(1f))
            number()
        }
    }
}
