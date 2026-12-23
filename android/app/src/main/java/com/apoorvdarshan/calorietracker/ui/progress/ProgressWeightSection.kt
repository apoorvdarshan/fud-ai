package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.services.WeightJump
import com.apoorvdarshan.calorietracker.services.WeightTrendLine
import com.apoorvdarshan.calorietracker.ui.components.AppEmptyState
import com.apoorvdarshan.calorietracker.ui.components.AppIconTile
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.SplitDecimalWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.UnitToggle
import com.apoorvdarshan.calorietracker.ui.components.WEIGHT_WHEEL_LBS_PER_KG
import com.apoorvdarshan.calorietracker.ui.components.weightWheelsKg
import com.apoorvdarshan.calorietracker.ui.home.SheetDatePickerDialog
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

@Composable
internal fun WeightSection(
    /** The weigh-ins in the range shown. */
    entries: List<WeightEntry>,
    /** All weigh-ins: the trend at the edge of the range counts those just outside it. */
    allEntries: List<WeightEntry>,
    latest: WeightEntry?,
    goalKg: Double?,
    useMetric: Boolean,
    onLogWeight: () -> Unit,
    /** Today's weigh-in went the wrong way, and it is probably water. */
    jump: WeightJump? = null,
    /** Opens the weigh-in from the Bluetooth scale; null while that feature is off. */
    onLogFromScale: (() -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TrendCardHeader(
            stringResource(R.string.progress_weight_section), stringResource(R.string.progress_log_weight),
            onLogWeight, onLogFromScale
        )
        if (entries.isEmpty()) {
            // Weigh-ins outside this range still exist: say so instead of asking for a first one.
            AppEmptyState(
                Icons.Filled.MonitorWeight,
                stringResource(if (latest == null) R.string.progress_log_first_weight else R.string.weight_forecast_no_weigh_ins_in_range),
                color = AppMeaning.Body
            )
        } else {
            val sortedEntries = remember(entries) { entries.sortedBy { it.date } }
            val netChangeKg = sortedEntries.last().weightKg - sortedEntries.first().weightKg
            val averageKg = sortedEntries.map { it.weightKg }.average()
            StatColumns(
                listOfNotNull(
                    latest?.let { stringResource(R.string.progress_stat_current) to formatWeight(it.weightKg, useMetric) },
                    goalKg?.let { stringResource(R.string.progress_stat_goal) to formatWeight(it, useMetric) },
                    stringResource(R.string.progress_stat_net_change) to formatWeightChange(netChangeKg, useMetric),
                    stringResource(R.string.progress_stat_average) to formatWeight(averageKg, useMetric)
                )
            )
            jump?.let { JumpNote(it, useMetric) }
            fun shown(kg: Double) = if (useMetric) kg else kg * 2.20462
            // The trend line on the days shown; none for a single one.
            val trend = remember(allEntries, sortedEntries, useMetric) {
                WeightTrendLine.line(allEntries)
                    .filter { it.date in sortedEntries.first().date..sortedEntries.last().date }
                    .map { TrendPoint(it.date.toEpochMilli(), shown(it.kg)) }
                    .takeIf { it.size > 1 }.orEmpty()
            }
            TrendChart(
                readings = remember(sortedEntries, useMetric) {
                    sortedEntries.map { TrendPoint(it.date.toEpochMilli(), shown(it.weightKg)) }
                },
                goal = goalKg?.let(::shown),
                margin = 2.0,
                valueText = { String.format(Locale.US, "%.1f %s", it, if (useMetric) "kg" else "lbs") },
                trend = trend
            )
            if (trend.isNotEmpty()) {
                FlowRow(
                    Modifier.testTag("progress.weight.legend"),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ChartLegendItem(3.dp, 1f, stringResource(R.string.weight_chart_trend))
                    ChartLegendItem(1.5.dp, ReadingsAlpha, stringResource(R.string.weight_chart_weigh_ins))
                }
            }
        }
    }
}

@Composable
private fun ChartLegendItem(thickness: Dp, alpha: Float, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(14.dp).height(thickness).clip(CircleShape).background(AppColors.Calorie.copy(alpha = alpha)))
        Text(text, fontSize = 12.sp, color = progressGrey)
    }
}

/** Why the scale jumped although the food doesn't explain it. */
@Composable
private fun JumpNote(jump: WeightJump, useMetric: Boolean) {
    val isUp = jump.changeKg > 0
    val sinceYesterday = jump.days == 1
    val title = when {
        isUp && sinceYesterday -> R.string.weight_jump_up_yesterday
        isUp -> R.string.weight_jump_up
        sinceYesterday -> R.string.weight_jump_down_yesterday
        else -> R.string.weight_jump_down
    }
    val text = when {
        !jump.foodOpposes -> R.string.weight_jump_mostly_water
        isUp -> R.string.weight_jump_ate_less
        else -> R.string.weight_jump_ate_more
    }
    Row(
        Modifier.fillMaxWidth().testTag("progress.weight.jump").semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppIconTile(Icons.Filled.WaterDrop, color = AppMeaning.Water)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                stringResource(title, formatWeight(abs(jump.changeKg), useMetric)),
                fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface
            )
            Text(stringResource(text), fontSize = 13.sp, lineHeight = 18.sp, color = progressGrey)
        }
    }
}

@Composable
internal fun AllWeightHistorySheet(
    entries: List<WeightEntry>,
    useMetric: Boolean,
    onDelete: (java.util.UUID) -> Unit,
    onDismiss: () -> Unit
) {
    val fmt = remember { mediumDateFormatter().withZone(ZoneId.systemDefault()) }
    ProgressHistorySheet(stringResource(R.string.progress_weight_history), entries, { it.id }, onDismiss) { entry ->
        ProgressHistoryRow(formatWeight(entry.weightKg, useMetric), fmt.format(entry.date)) { onDelete(entry.id) }
    }
}

@Composable
internal fun AddWeightDialog(
    useMetric: Boolean,
    initialKg: Double,
    onUnitChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (kg: Double, day: LocalDate) -> Unit
) {
    // Wheel picker matches Settings → Goal Weight + the onboarding height/weight
    // step — split-decimal so users land on e.g. 72.4 without typing.
    var pickerKg by remember { mutableStateOf(initialKg) }
    var metric by remember { mutableStateOf(useMetric) }
    // Older weigh-ins (another app, a notebook, progress photos) are logged on the day
    // they happened instead of piling up on today.
    var day by remember { mutableStateOf(LocalDate.now()) }
    var showDatePicker by remember { mutableStateOf(false) }
    val dayFormatter = remember { mediumDateFormatter() }
    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.progress_log_weight_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
        UnitToggle(stringResource(R.string.unit_kg), stringResource(R.string.unit_lbs), metric, { metric = it; onUnitChange(it) }, Modifier.fillMaxWidth())
        if (metric) {
            SplitDecimalWheelPicker(
                value = pickerKg,
                onValueChange = { pickerKg = it },
                min = LOG_WEIGHT_KG_ROWS.first,
                max = LOG_WEIGHT_KG_ROWS.last,
                unit = stringResource(R.string.unit_kg)
            )
        } else {
            SplitDecimalWheelPicker(
                value = pickerKg * WEIGHT_WHEEL_LBS_PER_KG,
                onValueChange = { newLbs -> pickerKg = newLbs / WEIGHT_WHEEL_LBS_PER_KG },
                min = LOG_WEIGHT_LB_ROWS.first,
                max = LOG_WEIGHT_LB_ROWS.last,
                unit = stringResource(R.string.unit_lbs)
            )
        }
        ProgressDateRow(stringResource(R.string.label_date), day.format(dayFormatter)) { showDatePicker = true }
        LogDialogButtons(onDismiss) {
            // The number on the wheels, not the last weigh-in they opened on.
            onSubmit(weightWheelsKg(pickerKg, metric, LOG_WEIGHT_KG_ROWS, LOG_WEIGHT_LB_ROWS), day)
        }
    }
    if (showDatePicker) {
        SheetDatePickerDialog(
            initialDate = day,
            onConfirm = { picked ->
                day = minOf(picked, LocalDate.now())
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
            // Only food can be planned on a later day.
            lastDate = LocalDate.now()
        )
    }
}

/** The whole-number rows of the Log Weight wheels. Each has tenths .0 to .9 beside it. */
private val LOG_WEIGHT_KG_ROWS = 30..250
private val LOG_WEIGHT_LB_ROWS = 60..500

internal fun formatWeight(kg: Double, useMetric: Boolean): String =
    if (useMetric) String.format(Locale.US, "%.1f kg", kg)
    else String.format(Locale.US, "%.1f lbs", kg * 2.20462)

internal fun formatWeightChange(deltaKg: Double, useMetric: Boolean): String {
    val displayValue = if (useMetric) deltaKg else deltaKg * 2.20462
    val roundedValue = if (Math.abs(displayValue) < 0.05) 0.0 else displayValue
    val sign = if (roundedValue > 0) "+" else ""
    val unit = if (useMetric) "kg" else "lbs"
    return String.format(Locale.US, "%s%.1f %s", sign, roundedValue, unit)
}
