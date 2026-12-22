package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.CumulativeEnergyBalance
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthDayFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthYearFormatter
import java.time.ZoneId

/** The period's calorie deficit or surplus added up day by day, with what it amounts to
 *  in body fat and how much is left to the goal weight. Dragging across the chart reads
 *  one day's running total into the header; letting go returns it to the period's. */
@Composable
internal fun CumulativeBalanceSection(balance: CumulativeEnergyBalance, useMetric: Boolean) {
    val lineColor = AppColors.Calorie
    val context = LocalContext.current
    val selection = remember(balance.points) { mutableStateOf<Int?>(null) }
    val selected = selection.value?.let(balance.points::getOrNull)
    val shownTotal = selected?.second ?: balance.total
    val dateFormat = remember { mediumDateFormatter() }
    val secondaryColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    Column(Modifier.testTag("progress.cumulativeBalance"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (shownTotal >= 0) R.string.progress_total_deficit else R.string.progress_total_surplus),
                    fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.weight(1f).widthIn(min = 12.dp))
                Text(
                    energyText(kotlin.math.abs(shownTotal)),
                    fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = lineColor, maxLines = 1,
                    modifier = Modifier.testTag("progress.cumulativeBalance.amount")
                )
            }
            // The day being read, or the logged days the total covers. Always one line, so
            // the card keeps its height while dragging.
            Text(
                selected?.let { dateFormat.format(it.first) }
                    ?: formatProgressPeriod(context, balance.points.first().first, balance.points.last().first),
                fontSize = 13.sp, fontWeight = FontWeight.Medium, color = secondaryColor, maxLines = 1,
                modifier = Modifier.testTag("progress.cumulativeBalance.date")
            )
        }
        Text(
            stringResource(
                R.string.progress_balance_fat_format,
                formatWeight(kotlin.math.abs(CumulativeEnergyBalance.equivalentKg(shownTotal)), useMetric)
            ),
            fontSize = 14.sp, color = secondaryColor
        )
        CumulativeBalanceChart(balance, selection)
        balance.remainingToGoal?.let {
            Text(stringResource(R.string.progress_balance_to_goal_format, energyText(it)), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        Text(
            stringResource(R.string.progress_balance_footer_format, energyText(balance.maintenance)),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
        )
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
    val secondaryColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val chartSurfaceColor = MaterialTheme.colorScheme.surface
    val showsDots = values.size <= 31
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val axisWidth = 48.dp

    Row(Modifier.fillMaxWidth().height(190.dp)) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(AppColors.Calorie.copy(alpha = 0.025f))
        ) {
            val canvasWidthPx = with(density) { maxWidth.toPx() }
            val animatedInspectorX by animateFloatAsState(
                targetValue = selectedIndex?.let { balance.xOf(it, canvasWidthPx) } ?: 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "balanceInspectorX"
            )
            fun selectNearest(x: Float) {
                val nearest = balance.indexNearest(x, canvasWidthPx) ?: return
                if (nearest != selection.value) {
                    selection.value = nearest
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }

            Canvas(
                Modifier
                    .fillMaxSize()
                    .testTag("progress.cumulativeBalance.chart")
                    .pointerInput(balance.points, canvasWidthPx) {
                        // As on the weight chart: the position stays in the gesture, only
                        // the chosen day is state. Vertical drags stay with the page scroll.
                        var gestureX = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                gestureX = offset.x
                                selectNearest(gestureX)
                            },
                            onDragEnd = { selection.value = null },
                            onDragCancel = { selection.value = null },
                            onHorizontalDrag = { change, dragAmount ->
                                gestureX = (gestureX + dragAmount).coerceIn(0f, size.width.toFloat())
                                selectNearest(gestureX)
                                change.consume()
                            }
                        )
                    }
            ) {
                val w = size.width; val h = size.height
                fun y(value: Double) = h - (((value - yMin) / (yMax - yMin)).toFloat() * h)
                ticks.forEach { tick ->
                    drawLine(gridColor, Offset(0f, y(tick)), Offset(w, y(tick)), strokeWidth = 1f)
                }
                for (i in 0..4) {
                    val x = (i.toFloat() / 4f) * w
                    drawLine(
                        color = gridColor,
                        start = Offset(x, 0f), end = Offset(x, h),
                        strokeWidth = 1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))
                    )
                }
                val zeroY = y(0.0)
                drawLine(lineColor.copy(alpha = 0.35f), Offset(0f, zeroY), Offset(w, zeroY), strokeWidth = 2f)
                val offsets = values.indices.map { Offset(balance.xOf(it, w), y(values[it])) }
                clipRect {
                    // The wash runs from the line to nought, so a surplus shades below it.
                    // Straight segments: the days are spaced by date, and a smoothed curve
                    // could bend back across a long gap and show two totals for one date.
                    drawPath(straightAreaPath(offsets, zeroY), lineColor.copy(alpha = 0.08f))
                    drawPath(straightPath(offsets), lineColor, style = Stroke(width = 6f))
                    if (showsDots) offsets.forEach { drawCircle(lineColor, radius = 6f, center = it) }
                    selectedIndex?.let(offsets::getOrNull)?.let { point ->
                        drawLine(
                            color = lineColor.copy(alpha = 0.62f),
                            start = Offset(animatedInspectorX, 0f),
                            end = Offset(animatedInspectorX, h),
                            strokeWidth = 2.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f))
                        )
                        drawCircle(chartSurfaceColor, radius = 11f, center = Offset(animatedInspectorX, point.y))
                        drawCircle(lineColor, radius = 6f, center = Offset(animatedInspectorX, point.y))
                    }
                }
            }
        }
        Column(
            Modifier.width(axisWidth).fillMaxSize().padding(start = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            ticks.reversed().forEach { tick ->
                Text(formatTick(tick), fontSize = 11.sp, color = secondaryColor, maxLines = 1)
            }
        }
    }
    TrendXAxisLabels(tStart, tEnd, showsYear, singleEntry = false, xLabelFmt, secondaryColor, endPadding = axisWidth)
}
