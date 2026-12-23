package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.AppEmptyState
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthDayFormatter
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
internal fun CalorieSection(dailyCalories: List<Pair<LocalDate, Int>>, calorieGoal: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val unit = LocalEnergyUnit.current
        AppCardHeader(
            stringResource(R.string.progress_calories_section),
            value = if (dailyCalories.isEmpty()) null else stringResource(
                unit.pick(R.string.progress_avg_format, R.string.progress_avg_format_kj),
                unit.displayValue(dailyCalories.sumOf { it.second } / dailyCalories.size)
            )
        )
        if (dailyCalories.isEmpty()) {
            AppEmptyState(Icons.Filled.Restaurant, stringResource(R.string.progress_no_food), color = AppMeaning.Food)
        } else {
            // The chart plots, labels and inspects display units; storage stays kcal.
            val shownDays = remember(dailyCalories, unit) {
                dailyCalories.map { (day, kcal) -> day to unit.displayValue(kcal) }
            }
            CalorieBarChart(dailyCalories = shownDays, goal = unit.displayValue(calorieGoal))
        }
    }
}

@Composable
internal fun CalorieBarChart(dailyCalories: List<Pair<LocalDate, Int>>, goal: Int) {
    val maxValue = dailyCalories.maxOf { it.second }.coerceAtLeast(goal).toDouble()
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    val density = LocalDensity.current
    val ticks = remember(maxValue) { niceAxisTicks(0.0, maxValue, count = 5, coverBounds = true) }
    val yTop = ticks.last()
    val haptic = LocalHapticFeedback.current
    var selectedIndex by remember(dailyCalories) { mutableStateOf<Int?>(null) }
    val inspectorDateFormat = remember { mediumDateFormatter() }
    val axisWidth = chartAxisWidth(44.dp)
    val maxBarPx = with(density) { MaxBarWidth.toPx() }

    ProgressPlot(
        ticks, axisWidth,
        dates = { BarDateLabels(dailyCalories.map { it.first }, Modifier.padding(end = axisWidth)) }
    ) {
        val plotWidth = with(density) { maxWidth.toPx() }
        val n = dailyCalories.size
        val (startX, barWidth, gap) = calorieBarGeometry(plotWidth, n, maxBarPx)
        val selectedBarIndex = selectedIndex?.takeIf { it in 0 until n }
        fun centre(index: Int) = startX + index * (barWidth + gap) + barWidth / 2f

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
                .pointerInput(dailyCalories, plotWidth) {
                    detectTapGestures { offset ->
                        val index = calorieBarIndexAt(offset.x, startX, barWidth, gap, n)
                        if (index == null || index == selectedIndex) selectedIndex = null else select(offset.x)
                    }
                }
                .pointerInput(dailyCalories, plotWidth) {
                    scrubHorizontally(onMove = ::select, onEnd = { selectedIndex = null })
                }
        ) {
            fun y(value: Double) = size.height - (value / yTop).toFloat() * size.height
            ticks.forEach { drawLine(gridColor, Offset(0f, y(it)), Offset(size.width, y(it)), strokeWidth = 1f) }
            drawBars(dailyCalories.map { it.second / yTop }, ::centre, barWidth + gap, AppColors.Calorie, selectedBarIndex)
            drawLine(
                color = ChartGoalGreen,
                start = Offset(0f, y(goal.toDouble())), end = Offset(size.width, y(goal.toDouble())),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
            )
            selectedBarIndex?.let { drawInspector(centre(it), y = null, surface = Color.Unspecified) }
        }

        selectedBarIndex?.let { i ->
            val (day, cals) = dailyCalories[i]
            ProgressChartBubble(
                inspectorDateFormat.format(day), stringResource(LocalEnergyUnit.current.valueFormatRes, cals), centre(i)
            )
        }
    }
}

/** Solid bars with round tops and air between them. [heights] are shares of the plot, each bar
 *  centred in a slot [slot] wide; with one [selected] the others fade. */
internal fun DrawScope.drawBars(heights: List<Double>, centre: (Int) -> Float, slot: Float, color: Color, selected: Int? = null) {
    // Slots too narrow for air stay nearly full, so a year still shows its days.
    val width = if (slot > 4.dp.toPx()) slot * 0.62f else slot * 0.75f
    val corner = CornerRadius(minOf(4.dp.toPx(), width / 2f))
    heights.forEachIndexed { index, share ->
        val height = (share * size.height).toFloat()
        drawRoundRect(
            color = color,
            topLeft = Offset(centre(index) - width / 2f, size.height - height),
            size = Size(width, height),
            cornerRadius = corner,
            alpha = if (selected == null || selected == index) 1f else 0.4f
        )
    }
}

/** Caps the bars so a day or two don't fill the chart as giant blocks. A week still fills the card,
 *  each slot wide enough for its "Apr 18". */
internal val MaxBarWidth = 60.dp

/** Dates under the bars, each centred on its bar with the same geometry: at most seven, the last
 *  day's always among them. */
@Composable
internal fun BarDateLabels(days: List<LocalDate>, modifier: Modifier) {
    val format = remember { monthDayFormatter() }
    val shown = remember(days) { (days.lastIndex downTo 0 step (days.size + 6) / 7).reversed().toList() }
    ChartDateLabels(shown.map { format.format(days[it]) }, modifier) { index, width ->
        val (startX, barWidth, gap) = calorieBarGeometry(width, days.size, MaxBarWidth.toPx())
        startX + shown[index] * (barWidth + gap) + barWidth / 2f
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
