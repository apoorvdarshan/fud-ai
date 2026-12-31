package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthDayFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthYearFormatter
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Room beside the first and last reading, so their dots and dates aren't cut. */
internal val TrendPlotInset = 14.dp

/** How strong the readings are drawn under their trend line. */
internal const val ReadingsAlpha = 0.38f

/** The dashed line at the goal on a chart. */
internal val ChartGoalGreen = Color(0xFF34C759)

/**
 * A plot with its value labels down the right side and [dates] underneath. Charts run left to
 * right in every language, so the labels do too.
 */
@Composable
internal fun ProgressPlot(
    ticks: List<Double>,
    axisWidth: Dp,
    tickText: (Double) -> String = ::formatTick,
    dates: @Composable () -> Unit,
    plot: @Composable BoxWithConstraintsScope.() -> Unit
) {
    // Half a label of room above and below the plot puts each label level with its line.
    // Worked out from the font size, as large text scales a line height that way too.
    val labelHeight = with(LocalDensity.current) { 11.sp.toDp() } * (14f / 11f)
    val inset = labelHeight / 2
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column {
            Row(Modifier.fillMaxWidth().height(maxOf(190.dp, labelHeight * ticks.size))) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxSize().padding(vertical = inset), content = plot)
                Column(
                    Modifier.width(axisWidth).fillMaxSize().padding(start = 6.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    ticks.reversed().forEach { tick ->
                        Text(tickText(tick), fontSize = 11.sp, lineHeight = 14.sp, color = progressGrey, maxLines = 1, softWrap = false)
                    }
                }
            }
            dates()
        }
    }
}

/** Room for the value labels, which grow with the text. */
@Composable
internal fun chartAxisWidth(base: Dp): Dp = base * LocalDensity.current.fontScale.coerceIn(1f, 1.7f)

/** Follows a sideways drag. The position stays in the gesture, so only what [onMove] picks is
 *  state: every pixel as state redrew the whole chart. Vertical drags stay with the page. */
internal suspend fun PointerInputScope.scrubHorizontally(onMove: (Float) -> Unit, onEnd: () -> Unit) {
    var gestureX = 0f
    detectHorizontalDragGestures(
        onDragStart = { offset ->
            gestureX = offset.x
            onMove(gestureX)
        },
        onDragEnd = onEnd,
        onDragCancel = onEnd,
        onHorizontalDrag = { change, dragAmount ->
            gestureX = (gestureX + dragAmount).coerceIn(0f, size.width.toFloat())
            onMove(gestureX)
            change.consume()
        }
    )
}

/** The dashed line through the day being read, and its dot on the chart's line. */
internal fun DrawScope.drawInspector(x: Float, y: Float?, surface: Color) {
    drawLine(
        color = AppColors.Calorie.copy(alpha = 0.6f),
        start = Offset(x, 0f),
        end = Offset(x, size.height),
        strokeWidth = 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
    )
    if (y != null) {
        drawCircle(surface, radius = 6.dp.toPx(), center = Offset(x, y))
        drawCircle(AppColors.Calorie, radius = 4.dp.toPx(), center = Offset(x, y))
    }
}

/**
 * The line for weight and body fat: the readings, the goal as a dashed line, and the value under
 * the finger while it is dragged sideways. [readings] are in the unit shown, oldest first;
 * [margin] is the least room above and below them. With a [trend], the smooth line over the
 * readings, the readings themselves are paler. With [everyReading], every one
 * of them has a dot and straight lines join them, however many there are.
 */
@Composable
internal fun TrendChart(
    readings: List<TrendPoint>,
    goal: Double?,
    margin: Double,
    valueText: (Double) -> String,
    tickText: (Double) -> String = ::formatTick,
    trend: List<TrendPoint> = emptyList(),
    everyReading: Boolean = false,
    color: Color = AppColors.Calorie,
    contentDescription: String? = null
) {
    val ticks = remember(readings, goal) {
        val values = readings.map { it.value } + listOfNotNull(goal)
        val low = values.min()
        val high = values.max()
        val pad = maxOf((high - low) * 0.15, margin)
        weightAxisTicks((low - pad).coerceAtLeast(0.0), high + pad)
    }
    val yMin = ticks.first()
    val yMax = ticks.last()
    val tStart = readings.first().timeMs
    val tEnd = readings.last().timeMs
    val singleEntry = readings.size == 1
    val tRange = maxOf(1L, tEnd - tStart)
    val zone = ZoneId.systemDefault()
    // Labels pick up the year once a longer range crosses a calendar-year
    // boundary — "Jul 2024" instead of an ambiguous "Jul 3" (same iOS rule).
    val showsYear = (tEnd - tStart) / 86_400_000L > 150 &&
        Instant.ofEpochMilli(tStart).atZone(zone).year != Instant.ofEpochMilli(tEnd).atZone(zone).year
    val xLabelFmt = remember(showsYear, zone) {
        (if (showsYear) monthYearFormatter() else monthDayFormatter()).withZone(zone)
    }
    val inspectorDateFormat = remember(zone) { mediumDateFormatter().withZone(zone) }
    // Dense ranges plot bucket averages so the line stays a readable curve;
    // dots only render while there is air between them.
    val points = remember(readings, everyReading) { if (everyReading) readings else downsampleTrend(readings) }
    val trendPoints = remember(trend) { downsampleTrend(trend) }
    val readingColor = if (trend.isEmpty()) color else color.copy(alpha = ReadingsAlpha)
    var selectedIndex by remember(points) { mutableStateOf<Int?>(null) }
    val selectedPoint = selectedIndex?.let(points::getOrNull)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    val surface = MaterialTheme.colorScheme.surface
    val axisWidth = chartAxisWidth(40.dp)

    ProgressPlot(
        ticks, axisWidth, tickText,
        dates = { TrendXAxisLabels(tStart, tEnd, showsYear, xLabelFmt, endPadding = axisWidth) }
    ) {
        val plotWidth = with(density) { maxWidth.toPx() }
        val inset = with(density) { TrendPlotInset.toPx() }
        fun xOf(point: TrendPoint, width: Float) =
            if (singleEntry) width / 2f
            else inset + ((point.timeMs - tStart).toDouble() / tRange * (width - 2 * inset)).toFloat()
        val inspectorX by animateFloatAsState(
            targetValue = selectedPoint?.let { xOf(it, plotWidth) } ?: 0f,
            animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium),
            label = "trendInspectorX"
        )

        Canvas(
            Modifier.fillMaxSize().semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
            }.pointerInput(points, plotWidth) {
                scrubHorizontally(
                    onMove = { x ->
                        val nearest = points.indices.minByOrNull { abs(xOf(points[it], plotWidth) - x) }
                        if (nearest != null && nearest != selectedIndex) {
                            selectedIndex = nearest
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                    onEnd = { selectedIndex = null }
                )
            }
        ) {
            fun y(value: Double) = size.height - ((value - yMin) / (yMax - yMin)).toFloat() * size.height
            ticks.forEach { drawLine(gridColor, Offset(0f, y(it)), Offset(size.width, y(it)), strokeWidth = 1f) }
            goal?.let {
                drawLine(
                    color = ChartGoalGreen.copy(alpha = 0.7f),
                    start = Offset(0f, y(it)), end = Offset(size.width, y(it)),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                )
            }
            val offsets = points.map { Offset(xOf(it, size.width), y(it.value)) }
            // The smoothed curve can pass the value range a touch between points: it stays in the plot.
            clipRect {
                if (!everyReading) drawPath(
                    smoothTrendAreaPath(offsets, size.height),
                    brush = Brush.verticalGradient(
                        listOf(AppColors.Calorie.copy(alpha = 0.14f), AppColors.Calorie.copy(alpha = 0f))
                    )
                )
                drawPath(
                    if (everyReading) straightPath(offsets) else smoothTrendPath(offsets), readingColor,
                    style = Stroke(width = (if (trend.isEmpty()) 2.5 else 1.5).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                if (everyReading || points.size <= 14) {
                    val radius = (if (points.size > 26) 1.8 else if (trend.isEmpty()) 3.2 else 2.6).dp.toPx()
                    offsets.forEach { drawCircle(readingColor, radius = radius, center = it) }
                }
                if (trendPoints.isNotEmpty()) drawPath(
                    smoothTrendPath(trendPoints.map { Offset(xOf(it, size.width), y(it.value)) }), AppColors.Calorie,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                selectedPoint?.let { drawInspector(inspectorX, y(it.value), surface) }
            }
        }
        selectedPoint?.let {
            ProgressChartBubble(
                inspectorDateFormat.format(Instant.ofEpochMilli(it.timeMs)), valueText(it.value), inspectorX,
                pointY = with(density) { maxHeight.toPx() } * ((yMax - it.value) / (yMax - yMin)).toFloat()
            )
        }
    }
}

/** Dates under a line chart, each centred under its own day: up to seven, or the first, middle and
 *  last with the year on spans over a year's end. */
@Composable
internal fun TrendXAxisLabels(
    tStart: Long,
    tEnd: Long,
    showsYear: Boolean,
    fmt: DateTimeFormatter,
    endPadding: Dp
) {
    val dayMs = 86_400_000L
    val days = ((tEnd - tStart).toDouble() / dayMs).roundToLong()
    val times = (if (showsYear) listOf(tStart, (tStart + tEnd) / 2, tEnd)
    else (0..days step maxOf(1L, (days + 5) / 6)).map { (tStart + it * dayMs).coerceAtMost(tEnd) })
        .distinctBy { fmt.format(Instant.ofEpochMilli(it)) }
    ChartDateLabels(times.map { fmt.format(Instant.ofEpochMilli(it)) }, Modifier.padding(end = endPadding)) { index, width ->
        val inset = TrendPlotInset.toPx()
        if (times.size == 1) width / 2f
        else inset + (times[index] - tStart).toFloat() / (tEnd - tStart) * (width - 2 * inset)
    }
}

/** Dates under a chart, each at its [centre] for the width given and never past the chart's sides.
 *  Where they would touch, only every second or third one shows, the last always among them. */
@Composable
internal fun ChartDateLabels(dates: List<String>, modifier: Modifier, centre: Density.(index: Int, width: Float) -> Float) {
    Layout(
        content = { dates.forEach { Text(it, fontSize = 11.sp, lineHeight = 14.sp, color = progressGrey, softWrap = false) } },
        modifier = modifier.fillMaxWidth()
    ) { measurables, constraints ->
        val labels = measurables.map { it.measure(Constraints()) }
        val width = constraints.maxWidth
        val starts = labels.mapIndexed { index, label ->
            (centre(index, width.toFloat()) - label.width / 2f).roundToInt().coerceIn(0, maxOf(0, width - label.width))
        }
        val air = 6.dp.roundToPx()
        val shown = labels.indices.asSequence()
            .map { every -> (labels.lastIndex downTo 0 step every + 1).toList() }
            .firstOrNull { kept -> kept.zipWithNext().all { (next, index) -> starts[index] + labels[index].width + air <= starts[next] } }
            .orEmpty()
        layout(width, labels.maxOfOrNull { it.height } ?: 0) { shown.forEach { labels[it].place(starts[it], 0) } }
    }
}

/** One plotted point on a trend chart — either a raw entry or the average of
 *  a date bucket when the range is too dense to draw every reading. Mirrors
 *  the iOS TrendPoint/downsampled helpers in WeightAndBodyFatCharts.swift. */
internal data class TrendPoint(val timeMs: Long, val value: Double)

/** Averages a date-sorted series into equal date buckets once it outgrows
 *  [maxPoints]. Hundreds of raw readings drew every dot on top of its
 *  neighbours and turned the line into a solid band — ~60 bucket averages
 *  keep the trend shape readable. Sparse series pass through untouched. */
internal fun downsampleTrend(points: List<TrendPoint>, maxPoints: Int = 60): List<TrendPoint> {
    if (points.size < 2) return points
    val dayMs = 86_400_000L
    val first = points.first().timeMs
    val spanDays = maxOf(1L, (points.last().timeMs - first) / dayMs)
    // Long ranges need fewer interaction targets than short ranges. This keeps
    // the visual trend intact while avoiding dozens of redraws + haptics during
    // a single scrub across a two-year series.
    val adaptiveLimit = minOf(maxPoints, when {
        spanDays <= 45 -> 60
        spanDays <= 100 -> 48
        spanDays <= 200 -> 36
        spanDays <= 400 -> 30
        else -> 24
    })
    if (points.size <= adaptiveLimit) return points
    val bucketMs = Math.ceil(spanDays.toDouble() / adaptiveLimit).toLong().coerceAtLeast(1L) * dayMs
    return points
        .groupBy { (it.timeMs - first) / bucketMs }
        .toSortedMap()
        .values
        .map { bucket ->
            TrendPoint(
                timeMs = bucket.map { it.timeMs }.average().toLong(),
                value = bucket.map { it.value }.average()
            )
        }
}

/** The points joined by straight lines, in order. */
internal fun straightPath(points: List<Offset>): Path = Path().apply {
    points.forEachIndexed { index, point -> if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y) }
}

/** [straightPath] closed down (or up) to [baseY], for the shading under the line. */
internal fun straightAreaPath(points: List<Offset>, baseY: Float): Path = straightPath(points).apply {
    if (points.isNotEmpty()) {
        lineTo(points.last().x, baseY)
        lineTo(points.first().x, baseY)
        close()
    }
}

/** Catmull-Rom smoothed path through [points] — same curve the iOS charts
 *  get from interpolationMethod(.catmullRom). */
internal fun smoothTrendPath(points: List<Offset>): Path {
    val path = Path()
    if (points.isEmpty()) return path
    path.moveTo(points.first().x, points.first().y)
    for (i in 1 until points.size) {
        val p0 = points[maxOf(i - 2, 0)]
        val p1 = points[i - 1]
        val p2 = points[i]
        val p3 = points[minOf(i + 1, points.size - 1)]
        path.cubicTo(
            p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f,
            p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f,
            p2.x, p2.y
        )
    }
    return path
}

/** The same smoothed trend closed against the plot floor, used for the quiet
 *  accent wash beneath weight and body-fat lines. */
internal fun smoothTrendAreaPath(points: List<Offset>, bottomY: Float): Path {
    val path = Path()
    if (points.isEmpty()) return path
    path.moveTo(points.first().x, bottomY)
    path.lineTo(points.first().x, points.first().y)
    for (i in 1 until points.size) {
        val p0 = points[maxOf(i - 2, 0)]
        val p1 = points[i - 1]
        val p2 = points[i]
        val p3 = points[minOf(i + 1, points.size - 1)]
        path.cubicTo(
            p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f,
            p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f,
            p2.x, p2.y
        )
    }
    path.lineTo(points.last().x, bottomY)
    path.close()
    return path
}

/** Use the enclosing labeled ticks as the plotting domain, not just decoration. */
internal fun weightAxisTicks(min: Double, max: Double): List<Double> =
    niceAxisTicks(min, max, count = 5, coverBounds = true)

/** Compute evenly spaced ticks across the domain with approximately [count] marks. */
internal fun niceAxisTicks(min: Double, max: Double, count: Int, coverBounds: Boolean = false): List<Double> {
    val range = max - min
    if (range <= 0) return listOf(min)
    val rawStep = range / (count - 1)
    val mag = Math.pow(10.0, Math.floor(Math.log10(rawStep)))
    val normalized = rawStep / mag
    val niceStep = when {
        normalized < 1.5 -> 1.0
        normalized < 3.0 -> 2.0
        normalized < 7.0 -> 5.0
        else -> 10.0
    } * mag
    val firstTick = (if (coverBounds) Math.floor(min / niceStep) else Math.ceil(min / niceStep)) * niceStep
    val lastTick = if (coverBounds) Math.ceil(max / niceStep) * niceStep else max
    val out = mutableListOf<Double>()
    var v = firstTick
    while (v <= lastTick + 1e-9) {
        out.add(v)
        v += niceStep
    }
    return out
}

internal fun formatTick(value: Double): String =
    NumberFormat.getNumberInstance().apply { maximumFractionDigits = if (abs(value) >= 1000) 0 else 1 }.format(value)
