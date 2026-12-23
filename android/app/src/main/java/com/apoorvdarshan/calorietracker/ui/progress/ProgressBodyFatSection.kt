package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.ui.components.AppEmptyState
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.DecimalWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import java.time.ZoneId
import java.util.Locale

/** The weight card's twin for body fat. The goal is only drawn: it never enters BMR, TDEE or macros. */
@Composable
internal fun BodyFatSection(
    entries: List<BodyFatEntry>,
    latest: Double?,
    goalFraction: Double?,
    onLogBodyFat: () -> Unit,
    onLogFromScale: (() -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TrendCardHeader(
            stringResource(R.string.progress_metric_body_fat), stringResource(R.string.progress_log_body_fat),
            onLogBodyFat, onLogFromScale
        )
        if (entries.isEmpty() && latest == null) {
            AppEmptyState(Icons.Filled.Percent, stringResource(R.string.progress_log_first_body_fat), color = AppMeaning.Body)
        } else {
            val readings = remember(entries) {
                entries.sortedBy { it.date }.map { TrendPoint(it.date.toEpochMilli(), it.bodyFatFraction * 100) }
            }
            StatColumns(
                buildList {
                    latest?.let { add(stringResource(R.string.progress_stat_current) to formatPercent(it * 100)) }
                    goalFraction?.let { add(stringResource(R.string.progress_stat_goal) to formatPercent(it * 100)) }
                    if (readings.isNotEmpty()) {
                        add(
                            stringResource(R.string.progress_stat_net_change) to
                                formatPercentChange(readings.last().value - readings.first().value)
                        )
                        add(stringResource(R.string.progress_stat_average) to formatPercent(readings.map { it.value }.average()))
                    }
                }
            )
            if (readings.isNotEmpty()) {
                TrendChart(
                    readings, goal = goalFraction?.let { it * 100 }, margin = 1.0,
                    valueText = ::formatPercent, tickText = ::formatPercentTick
                )
            }
        }
    }
}

@Composable
internal fun AllBodyFatHistorySheet(
    entries: List<BodyFatEntry>,
    onDelete: (java.util.UUID) -> Unit,
    onDismiss: () -> Unit
) {
    val fmt = remember { mediumDateFormatter().withZone(ZoneId.systemDefault()) }
    ProgressHistorySheet(stringResource(R.string.progress_body_fat_history), entries, { it.id }, onDismiss) { entry ->
        ProgressHistoryRow(formatPercent(entry.bodyFatPercent), fmt.format(entry.date)) { onDelete(entry.id) }
    }
}

/** Format a body-fat tick value for the Y-axis label (e.g. 17.5 → "17.5%"
 *  when the tick has a fractional part, otherwise "18%" — keeps short ticks
 *  short and falls back to one decimal when the chart is zoomed in). */
private fun formatPercentTick(value: Double): String {
    val rounded = Math.round(value * 10) / 10.0
    return if (rounded == rounded.toInt().toDouble()) "${rounded.toInt()}%"
    else String.format(Locale.US, "%.1f%%", rounded)
}

@Composable
internal fun AddBodyFatDialog(
    initialFraction: Double,
    onDismiss: () -> Unit,
    onSubmit: (Double) -> Unit
) {
    var pct by remember { mutableStateOf((initialFraction * 100).coerceIn(3.0, 60.0)) }
    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.progress_log_body_fat_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
        DecimalWheelPicker(
            value = pct.coerceIn(3.0, 60.0),
            onValueChange = { pct = it },
            min = 3.0,
            max = 60.0,
            step = 0.1,
            unit = stringResource(R.string.unit_percent)
        )
        LogDialogButtons(onDismiss) { onSubmit(pct / 100.0) }
    }
}

private fun formatPercent(percent: Double): String =
    String.format(Locale.US, "%.1f%%", percent)

private fun formatPercentChange(deltaPercent: Double): String {
    val roundedValue = if (Math.abs(deltaPercent) < 0.05) 0.0 else deltaPercent
    val sign = if (roundedValue > 0) "+" else ""
    return String.format(Locale.US, "%s%.1f%%", sign, roundedValue)
}
