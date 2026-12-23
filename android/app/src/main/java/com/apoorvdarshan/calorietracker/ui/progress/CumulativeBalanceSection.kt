package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.CumulativeEnergyBalance
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthDayFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthYearFormatter
import java.time.LocalDate
import java.time.ZoneId

/** The period's calorie deficit or surplus added up day by day, with what it amounts to
 *  in body fat and how much is left to the goal weight. Dragging across the chart reads
 *  one day's running total into the header; letting go returns it to the period's. */
@Composable
internal fun CumulativeBalanceSection(balance: CumulativeEnergyBalance, useMetric: Boolean) {
    val selection = remember(balance.points) { mutableStateOf<Int?>(null) }
    val selected = selection.value?.let(balance.points::getOrNull)
    val totals = balance.points.map { it.second }
    Column(Modifier.testTag("progress.cumulativeBalance"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box {
            // Laid out for the period and its highest and lowest day too, with a date and room
            // for a wider one, so no day under the finger can change the height and move the chart.
            val room = with(LocalDensity.current) { 28.sp.toDp() }
            setOf(balance.total, totals.min(), totals.max()).forEach {
                BalanceHeader(it, balance.points.last().first, useMetric, Modifier.alpha(0f).clearAndSetSemantics {}, room)
            }
            BalanceHeader(selected?.second ?: balance.total, selected?.first, useMetric)
        }
        CumulativeBalanceChart(balance, selection)
        balance.remainingToGoal?.let {
            Text(
                stringResource(R.string.progress_balance_to_goal_format, energyText(it)),
                fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold
            )
        }
        ProgressNote(stringResource(R.string.progress_balance_footer_format, energyText(balance.maintenance)))
    }
}

/** A running total and what it amounts to in body fat, with the [day] it is read for beside that
 *  or, without [gap] to spare, under it. */
@Composable
private fun BalanceHeader(total: Int, day: LocalDate?, useMetric: Boolean, modifier: Modifier = Modifier, gap: Dp = 8.dp) {
    val dateFormat = remember { mediumDateFormatter() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        AppCardHeader(
            stringResource(if (total >= 0) R.string.progress_total_deficit else R.string.progress_total_surplus),
            Modifier.testTag("progress.cumulativeBalance.amount"),
            value = energyText(kotlin.math.abs(total))
        )
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                stringResource(
                    R.string.progress_balance_fat_format,
                    formatWeight(kotlin.math.abs(CumulativeEnergyBalance.equivalentKg(total)), useMetric)
                ),
                Modifier.padding(end = if (day == null) 0.dp else gap),
                fontSize = 15.sp, lineHeight = 20.sp, color = progressGrey
            )
            day?.let {
                Text(
                    dateFormat.format(it),
                    Modifier.testTag("progress.cumulativeBalance.date"),
                    fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1
                )
            }
        }
    }
}

/**
 * The running total drawn like the weight chart: grid, value labels on the right in the
 * selected energy unit, dates underneath, and a dashed line that follows a horizontal drag
 * to the nearest logged day. The solid line across is nought: above it a deficit, below a
 * surplus. [selection] holds the inspected day's index, which the card's header reads.
 */
@Composable
private fun CumulativeBalanceChart(balance: CumulativeEnergyBalance, selection: MutableState<Int?>) {
    val selectedIndex = selection.value
    val energyUnit = LocalEnergyUnit.current
    val values = remember(balance.points, energyUnit) {
        balance.points.map { energyUnit.displayAmount(it.second.toDouble()) }
    }
    // Nought is always on the scale, so the line shows which side of it the total is on.
    val low = minOf(0.0, values.min())
    val high = maxOf(0.0, values.max())
    val pad = maxOf((high - low) * 0.1, 1.0)
    val ticks = remember(low, high) {
        if (low == 0.0 && high == 0.0) {
            // Every day exactly at maintenance: a range around nought, so nought sits in
            // the middle with labels above and below it.
            niceAxisTicks(-100.0, 100.0, count = 5, coverBounds = true)
        } else {
            niceAxisTicks(if (low < 0.0) low - pad else 0.0, if (high > 0.0) high + pad else 0.0, count = 5, coverBounds = true)
        }
    }
    val yMin = ticks.first()
    val yMax = ticks.last().takeIf { it > yMin } ?: (yMin + 1.0)
    val zone = ZoneId.systemDefault()
    val firstDay = balance.points.first().first
    val lastDay = balance.points.last().first
    val tStart = firstDay.atStartOfDay(zone).toInstant().toEpochMilli()
    val tEnd = lastDay.atStartOfDay(zone).toInstant().toEpochMilli()
    // Same year-label rule as the weight chart.
    val showsYear = lastDay.toEpochDay() - firstDay.toEpochDay() > 150 && firstDay.year != lastDay.year
    val xLabelFmt = remember(showsYear, zone) {
        (if (showsYear) monthYearFormatter() else monthDayFormatter()).withZone(zone)
    }
    val lineColor = AppColors.Calorie
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    val surface = MaterialTheme.colorScheme.surface
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val axisWidth = chartAxisWidth(48.dp)

    ProgressPlot(
        ticks, axisWidth,
        dates = { TrendXAxisLabels(tStart, tEnd, showsYear, xLabelFmt, endPadding = axisWidth) }
    ) {
        val plotWidth = with(density) { maxWidth.toPx() }
        val inset = with(density) { TrendPlotInset.toPx() }
        fun xOf(index: Int) = inset + balance.xOf(index, plotWidth - 2 * inset)
        val inspectorX by animateFloatAsState(
            targetValue = selectedIndex?.let(::xOf) ?: 0f,
            animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium),
            label = "balanceInspectorX"
        )
        Canvas(
            Modifier
                .fillMaxSize()
                .testTag("progress.cumulativeBalance.chart")
                .pointerInput(balance.points, plotWidth) {
                    scrubHorizontally(
                        onMove = { x ->
                            val nearest = balance.indexNearest(x - inset, plotWidth - 2 * inset)
                            if (nearest != null && nearest != selection.value) {
                                selection.value = nearest
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onEnd = { selection.value = null }
                    )
                }
        ) {
            val w = size.width; val h = size.height
            fun y(value: Double) = h - (((value - yMin) / (yMax - yMin)).toFloat() * h)
            ticks.forEach { tick ->
                drawLine(gridColor, Offset(0f, y(tick)), Offset(w, y(tick)), strokeWidth = 1f)
            }
            val zeroY = y(0.0)
            drawLine(lineColor.copy(alpha = 0.35f), Offset(0f, zeroY), Offset(w, zeroY), strokeWidth = 1.dp.toPx())
            val offsets = values.indices.map { Offset(xOf(it), y(values[it])) }
            clipRect {
                // The wash runs from the line to nought, so a surplus shades below it.
                // Straight segments: the days are spaced by date, and a smoothed curve
                // could bend back across a long gap and show two totals for one date.
                drawPath(straightAreaPath(offsets, zeroY), lineColor.copy(alpha = 0.1f))
                drawPath(
                    straightPath(offsets), lineColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                if (values.size <= 14) offsets.forEach { drawCircle(lineColor, radius = 3.2.dp.toPx(), center = it) }
                selectedIndex?.let(offsets::getOrNull)?.let { drawInspector(inspectorX, it.y, surface) }
            }
        }
    }
}
