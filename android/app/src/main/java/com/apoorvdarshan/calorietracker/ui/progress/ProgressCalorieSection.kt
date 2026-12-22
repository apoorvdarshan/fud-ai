package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.monthDayFormatter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun CalorieSection(dailyCalories: List<Pair<LocalDate, Int>>, calorieGoal: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.progress_calories_section), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            if (dailyCalories.isNotEmpty()) {
                val avg = dailyCalories.sumOf { it.second } / dailyCalories.size
                val energyUnit = LocalEnergyUnit.current
                Text(
                    stringResource(
                        energyUnit.pick(R.string.progress_avg_format, R.string.progress_avg_format_kj),
                        energyUnit.displayValue(avg)
                    ),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        }
        if (dailyCalories.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.progress_no_food),
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        } else {
            // The chart plots, labels and inspects display units; storage stays kcal.
            val energyUnit = LocalEnergyUnit.current
            val shownDays = remember(dailyCalories, energyUnit) {
                dailyCalories.map { (day, kcal) -> day to energyUnit.displayValue(kcal) }
            }
            CalorieBarChart(dailyCalories = shownDays, goal = energyUnit.displayValue(calorieGoal))
        }
    }
}

@Composable
internal fun CalorieBarChart(dailyCalories: List<Pair<LocalDate, Int>>, goal: Int) {
    val maxValue = dailyCalories.maxOf { it.second }.coerceAtLeast(goal).toDouble()
    val gradientStart = AppColors.CalorieStart
    val gradientEnd = AppColors.CalorieEnd
    val goalColor = AppColors.Calorie.copy(alpha = 0.4f)
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    val secondaryColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val ticks = niceAxisTicks(0.0, maxValue, count = 5)
    val yTop = ticks.last().coerceAtLeast(maxValue)
    val xLabelFmt = remember { monthDayFormatter() }
    val haptic = LocalHapticFeedback.current
    var selectedIndex by remember(dailyCalories) { mutableStateOf<Int?>(null) }
    val inspectorDateFormat = remember {
        DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(Locale.getDefault())
    }

    Column {
        Row(Modifier.fillMaxWidth().height(190.dp)) {
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppColors.Calorie.copy(alpha = 0.025f))
            ) {
                val barAreaWidthPx = with(density) { maxWidth.toPx() }
                val n = dailyCalories.size
                // Cap bar width so single-day / very-sparse charts don't render as
                // one giant block, but keep the cap generous enough that a 1W view
                // fills the card width and leaves each bar a slot wide enough to
                // hold its "Apr 18" label underneath.
                val maxBarPx = with(density) { 60.dp.toPx() }
                val (startX, barWidth, gap) = calorieBarGeometry(barAreaWidthPx, n, maxBarPx)
                val selectedBarIndex = selectedIndex?.takeIf { it in 0 until n }

                fun select(x: Float) {
                    val index = calorieBarIndexAt(x, startX, barWidth, gap, n) ?: return
                    if (index != selectedIndex) {
                        selectedIndex = index
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }

                Canvas(
                    Modifier
                        .fillMaxSize()
                        .testTag("progress.calorieChart")
                        // Tap pins a day's value (tap it again to clear); a horizontal
                        // drag scrubs across bars. Vertical drags stay with the page scroll.
                        // Keyed on the data, like selectedIndex: another period with the
                        // same bar count must restart these handlers, or they keep
                        // writing the previous period's discarded selection state.
                        .pointerInput(dailyCalories, barAreaWidthPx) {
                            detectTapGestures { offset ->
                                val index = calorieBarIndexAt(offset.x, startX, barWidth, gap, n)
                                if (index == null || index == selectedIndex) {
                                    selectedIndex = null
                                } else {
                                    select(offset.x)
                                }
                            }
                        }
                        .pointerInput(dailyCalories, barAreaWidthPx) {
                            var gestureX = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    gestureX = offset.x
                                    select(gestureX)
                                },
                                onDragEnd = { selectedIndex = null },
                                onDragCancel = { selectedIndex = null },
                                onHorizontalDrag = { change, dragAmount ->
                                    gestureX = (gestureX + dragAmount).coerceIn(0f, size.width.toFloat())
                                    select(gestureX)
                                    change.consume()
                                }
                            )
                        }
                ) {
                    val pxW = size.width; val pxH = size.height
                    ticks.forEach { tick ->
                        val y = pxH - ((tick / yTop).toFloat() * pxH)
                        drawLine(gridColor, Offset(0f, y), Offset(pxW, y), strokeWidth = 1f)
                    }
                    // Per-bar guides only while slots are at least as wide as the old
                    // fixed 2px bar + 4px gap; denser periods would turn them into a wash.
                    if (barWidth + gap >= 6f) for (i in 0 until n) {
                        val cx = startX + i * (barWidth + gap) + barWidth / 2f
                        drawLine(
                            color = gridColor,
                            start = Offset(cx, 0f), end = Offset(cx, pxH),
                            strokeWidth = 1f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))
                        )
                    }
                    val goalY = pxH - ((goal / yTop).toFloat() * pxH)
                    drawLine(
                        color = goalColor,
                        start = Offset(0f, goalY), end = Offset(pxW, goalY),
                        strokeWidth = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
                    )
                    dailyCalories.forEachIndexed { i, (_, cals) ->
                        val barH = ((cals / yTop).toFloat() * pxH)
                        val x = startX + i * (barWidth + gap)
                        val y = pxH - barH
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(gradientEnd, gradientStart),
                                startY = y, endY = pxH
                            ),
                            topLeft = Offset(x, y),
                            size = Size(barWidth, barH),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(7f, 7f),
                            alpha = if (selectedBarIndex == null || selectedBarIndex == i) 1f else 0.4f
                        )
                    }
                    selectedBarIndex?.let { i ->
                        val cx = startX + i * (barWidth + gap) + barWidth / 2f
                        drawLine(
                            color = AppColors.Calorie.copy(alpha = 0.62f),
                            start = Offset(cx, 0f), end = Offset(cx, pxH),
                            strokeWidth = 2.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f))
                        )
                    }
                }

                selectedBarIndex?.let { i ->
                    val (day, cals) = dailyCalories[i]
                    val tooltipWidth = 116.dp
                    val tooltipWidthPx = with(density) { tooltipWidth.toPx() }
                    val cx = startX + i * (barWidth + gap) + barWidth / 2f
                    val tooltipLeft = (cx - tooltipWidthPx / 2f)
                        .coerceIn(0f, (barAreaWidthPx - tooltipWidthPx).coerceAtLeast(0f))
                    Column(
                        modifier = Modifier
                            .offset { IntOffset(tooltipLeft.roundToInt(), with(density) { 6.dp.roundToPx() }) }
                            .width(tooltipWidth)
                            .shadow(8.dp, RoundedCornerShape(10.dp))
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
                            .border(0.75.dp, AppColors.Calorie.copy(alpha = 0.24f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            inspectorDateFormat.format(day),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondaryColor,
                            maxLines = 1
                        )
                        Text(
                            stringResource(LocalEnergyUnit.current.valueFormatRes, cals),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
            Column(
                Modifier.width(44.dp).fillMaxSize().padding(start = 4.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                ticks.reversed().forEach { tick ->
                    Text(formatTick(tick), fontSize = 11.sp, color = secondaryColor)
                }
            }
        }
        // X-axis date labels — anchored to each bar's center using the same geometry.
        // Label box = slot width (barWidth + gap) capped at 52dp so dense 1W charts
        // don't overlap labels. For ranges with many bars, pickXLabelIndices has
        // already downsampled to ~7 labels.
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            BoxWithConstraints(Modifier.weight(1f)) {
                val areaWidthDp = maxWidth
                val areaWidthPx = with(density) { areaWidthDp.toPx() }
                val n = dailyCalories.size
                val maxBarPx = with(density) { 60.dp.toPx() }
                val (startX, barWidth, gap) = calorieBarGeometry(areaWidthPx, n, maxBarPx)
                val slotPx = barWidth + gap
                val slotDp = with(density) { slotPx.toDp() }
                // "Apr 18" at 11sp is ~38dp wide; add tiny breathing room.
                val minLabelDp = 40.dp
                val slotStep = if (slotDp >= minLabelDp) 1
                    else Math.ceil((minLabelDp.value / slotDp.value).toDouble()).toInt().coerceAtLeast(1)
                val pickedIndices = buildList {
                    var i = 0
                    while (i < n) { add(i); i += slotStep }
                    if (last() != n - 1) add(n - 1)
                }.distinct()
                val labelBoxWidth = if (slotStep == 1) slotDp else minLabelDp.coerceAtLeast(slotDp)
                pickedIndices.forEach { i ->
                    val cxPx = startX + i * (barWidth + gap) + barWidth / 2f
                    val cxDp = with(density) { cxPx.toDp() }
                    Box(
                        Modifier
                            .width(labelBoxWidth)
                            .offset(x = cxDp - labelBoxWidth / 2),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            xLabelFmt.format(dailyCalories[i].first),
                            fontSize = 11.sp,
                            color = secondaryColor,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.width(44.dp))
        }
    }
}

/** Centred bar layout shared by the calorie chart, its date labels and its inspector. */
internal data class CalorieBarGeometry(val startX: Float, val barWidth: Float, val gap: Float)

/**
 * Lays out [count] bars across [areaWidth]: a 4px gap with bars up to [maxBarWidth],
 * until a long, densely logged period no longer fits 2px bars. Then the gap shrinks
 * (down to 1px) and finally bar and gap scale together, so the whole group always
 * fits — the latest days stay visible and within reach of the inspector instead of
 * running off the plot's right edge.
 */
internal fun calorieBarGeometry(areaWidth: Float, count: Int, maxBarWidth: Float): CalorieBarGeometry {
    val n = count.coerceAtLeast(1)
    val fixedGapWidth = (areaWidth - 4f * (n - 1)) / n
    val (barWidth, gap) = when {
        fixedGapWidth >= 2f -> fixedGapWidth.coerceAtMost(maxBarWidth) to 4f
        n > 1 && (areaWidth - 2f * n) / (n - 1) >= 1f -> 2f to (areaWidth - 2f * n) / (n - 1)
        else -> (areaWidth / n).let { slot -> slot * 2f / 3f to slot / 3f }
    }
    val totalWidth = barWidth * n + gap * (n - 1)
    return CalorieBarGeometry(((areaWidth - totalWidth) / 2f).coerceAtLeast(0f), barWidth, gap)
}

/** Index of the calorie bar nearest [x], using the same centred-group geometry
 *  CalorieBarChart draws with. Null only when there are no bars. */
internal fun calorieBarIndexAt(x: Float, startX: Float, barWidth: Float, gap: Float, count: Int): Int? {
    if (count <= 0) return null
    val slot = barWidth + gap
    if (slot <= 0f) return 0
    return ((x - startX - barWidth / 2f) / slot).roundToInt().coerceIn(0, count - 1)
}

/** Pick at most [maxLabels] evenly-spaced bar indices for x-axis labelling. */
private fun pickXLabelIndices(n: Int, maxLabels: Int = 7): List<Int> {
    if (n <= 0) return emptyList()
    if (n <= maxLabels) return (0 until n).toList()
    val step = (n - 1).toFloat() / (maxLabels - 1)
    return (0 until maxLabels).map { i -> (i * step).toInt().coerceIn(0, n - 1) }.distinct()
}
