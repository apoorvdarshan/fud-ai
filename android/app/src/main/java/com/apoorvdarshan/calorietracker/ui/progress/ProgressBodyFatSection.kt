package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.ui.components.DecimalWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextButton
import com.apoorvdarshan.calorietracker.ui.components.FudIconBubble
import com.apoorvdarshan.calorietracker.ui.scale.BluetoothScaleLogButton
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthDayFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthYearFormatter
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun BodyFatHistoryLink(count: Int, onClick: () -> Unit) {
    FudGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        cornerRadius = 18.dp,
        padding = 14.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FudIconBubble(
                icon = Icons.AutoMirrored.Filled.ListAlt,
                size = 28.dp,
                iconSize = 16.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.progress_body_fat_history), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    pluralStringResource(R.plurals.progress_history_count_format, count, count),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Icon(
                Icons.Filled.ChevronRight,
                null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AllBodyFatHistorySheet(
    entries: List<BodyFatEntry>,
    onDelete: (java.util.UUID) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fmt = remember { mediumDateFormatter().withZone(ZoneId.systemDefault()) }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val sheetSurface = if (isDark) MaterialTheme.colorScheme.surface else Color(0xFFFAF3EE)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = sheetSurface
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.progress_body_fat_history), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done), color = AppColors.Calorie) }
            }
            Spacer(Modifier.height(12.dp))
            FudGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                padding = 0.dp
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 560.dp)
                        .padding(vertical = 4.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(String.format(Locale.US, "%.1f%%", entry.bodyFatPercent), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(2.dp))
                                Text(fmt.format(entry.date), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                            }
                            IconButton(onClick = { onDelete(entry.id) }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// MARK: - Body Fat surfaces ----------------------------------------------

@Composable
internal fun BodyFatSection(
    entries: List<BodyFatEntry>,
    latest: Double?,
    goalFraction: Double?,
    onLogBodyFat: () -> Unit,
    onLogFromScale: (() -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.progress_metric_body_fat), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (onLogFromScale != null) {
                Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
                    BluetoothScaleLogButton(onClick = onLogFromScale)
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.clickable(onClick = onLogBodyFat),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.AddCircle, null, tint = AppColors.Calorie, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.progress_log_body_fat), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = AppColors.Calorie)
            }
        }
        if (entries.isEmpty() && latest == null) {
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.progress_log_first_body_fat),
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        } else {
            val currentLabel = stringResource(R.string.progress_stat_current)
            val goalLabel = stringResource(R.string.progress_stat_goal)
            val netChangeLabel = stringResource(R.string.progress_stat_net_change)
            val averageLabel = stringResource(R.string.progress_stat_average)
            StatBadgeRow(
                buildList {
                    latest?.let {
                        add(currentLabel to formatPercent(it))
                    }
                    goalFraction?.let {
                        add(goalLabel to formatPercent(it))
                    }
                    if (entries.isNotEmpty()) {
                        val sortedEntries = entries.sortedBy { it.date }
                        val netChange = sortedEntries.last().bodyFatPercent - sortedEntries.first().bodyFatPercent
                        val average = sortedEntries.map { it.bodyFatPercent }.average()
                        add(netChangeLabel to formatPercentChange(netChange))
                        add(averageLabel to formatPercentValue(average))
                    }
                }
            )
            if (entries.isNotEmpty()) {
                BodyFatChartCanvas(entries = entries, goalFraction = goalFraction)
            }
        }
    }
}

@Composable
private fun BodyFatChartCanvas(entries: List<BodyFatEntry>, goalFraction: Double?) {
    // Mirrors WeightChartCanvas — same horizontal grid + tick marks, vertical
    // dashed columns, dashed green goal line, right-side Y-axis labels (with
    // "%" suffix), draggable inspector, and bottom date labels.
    val sortedEntries = remember(entries) { entries.sortedBy { it.date } }
    val percents = sortedEntries.map { it.bodyFatFraction * 100 } + listOfNotNull(goalFraction?.let { it * 100 })
    val minP = percents.min()
    val maxP = percents.max()
    val pad = maxOf((maxP - minP) * 0.15, 1.0)
    val yMin = (minP - pad).coerceAtLeast(0.0)
    val yMax = maxP + pad
    val tStart = sortedEntries.first().date.toEpochMilli()
    val tEnd = sortedEntries.last().date.toEpochMilli()
    val singleEntry = sortedEntries.size == 1
    val tRange = maxOf(1L, tEnd - tStart)
    val goalLineColor = Color(0xFF34C759).copy(alpha = 0.7f)
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    val secondaryColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val chartSurfaceColor = MaterialTheme.colorScheme.surface
    val ticks = niceAxisTicks(yMin, yMax, count = 5)
    val zone = ZoneId.systemDefault()
    // Same year-label + downsampling policy as WeightChartCanvas.
    val spanDays = maxOf(1L, (tEnd - tStart) / 86_400_000L)
    val showsYear = spanDays > 150 &&
        Instant.ofEpochMilli(tStart).atZone(zone).year != Instant.ofEpochMilli(tEnd).atZone(zone).year
    val xLabelFmt = remember(showsYear, zone) {
        (if (showsYear) monthYearFormatter() else monthDayFormatter()).withZone(zone)
    }
    val points = remember(sortedEntries) {
        downsampleTrend(sortedEntries.map { TrendPoint(it.date.toEpochMilli(), it.bodyFatFraction * 100) })
    }
    val showsDots = points.size <= 31
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var selectedIndex by remember(points) { mutableStateOf<Int?>(null) }
    val selectedPoint = selectedIndex?.let(points::getOrNull)
    val inspectorDateFormat = remember {
        mediumDateFormatter().withZone(ZoneId.systemDefault())
    }

    Row(Modifier.fillMaxWidth().height(190.dp)) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(AppColors.Calorie.copy(alpha = 0.025f))
        ) {
            val canvasWidthPx = with(density) { maxWidth.toPx() }
            val selectedTargetX = selectedPoint?.let { point ->
                if (singleEntry) canvasWidthPx / 2f
                else ((point.timeMs - tStart).toDouble() / tRange * canvasWidthPx).toFloat()
            } ?: 0f
            val animatedInspectorX by animateFloatAsState(
                targetValue = selectedTargetX,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "bodyFatInspectorX"
            )

            fun selectNearest(x: Float) {
                if (points.isEmpty() || canvasWidthPx <= 0f) return
                val clampedX = x.coerceIn(0f, canvasWidthPx)
                val nearest = points.indices.minByOrNull { index ->
                    val pointX = if (singleEntry) canvasWidthPx / 2f else
                        ((points[index].timeMs - tStart).toDouble() / tRange * canvasWidthPx).toFloat()
                    kotlin.math.abs(pointX - clampedX)
                } ?: return
                if (nearest != selectedIndex) {
                    selectedIndex = nearest
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }

            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(points, canvasWidthPx) {
                        var gestureX = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                gestureX = offset.x
                                selectNearest(gestureX)
                            },
                            onDragEnd = { selectedIndex = null },
                            onDragCancel = { selectedIndex = null },
                            onHorizontalDrag = { change, dragAmount ->
                                gestureX = (gestureX + dragAmount).coerceIn(0f, size.width.toFloat())
                                selectNearest(gestureX)
                                change.consume()
                            }
                        )
                    }
            ) {
                val w = size.width; val h = size.height
                // Horizontal grid + tick marks
                ticks.forEach { tick ->
                    val y = h - (((tick - yMin) / (yMax - yMin)).toFloat() * h)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y), end = Offset(w, y),
                        strokeWidth = 1f
                    )
                }
                // Vertical grid (4 columns) — faint dashed
                for (i in 0..4) {
                    val x = (i.toFloat() / 4f) * w
                    drawLine(
                        color = gridColor,
                        start = Offset(x, 0f), end = Offset(x, h),
                        strokeWidth = 1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))
                    )
                }
                goalFraction?.let { g ->
                    val gPct = g * 100
                    val y = h - (((gPct - yMin) / (yMax - yMin)).toFloat() * h)
                    drawLine(
                        color = goalLineColor,
                        start = Offset(0f, y), end = Offset(w, y),
                        strokeWidth = 3f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))
                    )
                }
                val offsets = points.map { p ->
                    Offset(
                        if (singleEntry) w / 2f
                        else ((p.timeMs - tStart).toDouble() / tRange * w).toFloat(),
                        h - (((p.value - yMin) / (yMax - yMin)).toFloat() * h)
                    )
                }
                clipRect {
                    drawPath(
                        smoothTrendAreaPath(offsets, h),
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                AppColors.Calorie.copy(alpha = 0.12f),
                                AppColors.Calorie.copy(alpha = 0.01f)
                            ),
                            startY = 0f,
                            endY = h
                        )
                    )
                    drawPath(smoothTrendPath(offsets), AppColors.Calorie, style = Stroke(width = 6f))
                    if (showsDots) {
                        offsets.forEach { drawCircle(AppColors.Calorie, radius = 6f, center = it) }
                    }

                    selectedPoint?.let { point ->
                        val pointY = h - (((point.value - yMin) / (yMax - yMin)).toFloat() * h)
                        drawLine(
                            color = AppColors.Calorie.copy(alpha = 0.62f),
                            start = Offset(animatedInspectorX, 0f),
                            end = Offset(animatedInspectorX, h),
                            strokeWidth = 2.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f))
                        )
                        drawCircle(chartSurfaceColor, radius = 11f, center = Offset(animatedInspectorX, pointY))
                        drawCircle(AppColors.Calorie, radius = 6f, center = Offset(animatedInspectorX, pointY))
                    }
                }
            }

            selectedPoint?.let { point ->
                val tooltipWidth = 116.dp
                val tooltipWidthPx = with(density) { tooltipWidth.toPx() }
                val tooltipLeft = (animatedInspectorX - tooltipWidthPx / 2f)
                    .coerceIn(0f, (canvasWidthPx - tooltipWidthPx).coerceAtLeast(0f))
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
                        inspectorDateFormat.format(Instant.ofEpochMilli(point.timeMs)),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = secondaryColor,
                        maxLines = 1
                    )
                    Text(
                        String.format(Locale.US, "%.1f%%", point.value),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
        // Y-axis labels on the right
        Column(
            Modifier.width(40.dp).fillMaxSize().padding(start = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            ticks.reversed().forEach { tick ->
                Text(
                    formatPercentTick(tick),
                    fontSize = 11.sp,
                    color = secondaryColor
                )
            }
        }
    }
    TrendXAxisLabels(tStart, tEnd, showsYear, singleEntry, xLabelFmt, secondaryColor, endPadding = 40.dp)
}

/** Format a body-fat tick value for the Y-axis label (e.g. 17.5 → "17.5%"
 *  when the tick has a fractional part, otherwise "18%" — keeps short ticks
 *  short and falls back to one decimal when the chart is zoomed in). */
private fun formatPercentTick(value: Double): String {
    val rounded = (value * 10).toInt() / 10.0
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
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            FudGlassTextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            Spacer(Modifier.width(8.dp))
            FudGlassPrimaryButton(
                text = stringResource(R.string.action_save),
                onClick = { onSubmit(pct / 100.0) },
                modifier = Modifier.width(132.dp)
            )
        }
    }
}

private fun formatPercent(fraction: Double): String =
    String.format(Locale.US, "%.1f%%", fraction * 100)

private fun formatPercentValue(percent: Double): String =
    String.format(Locale.US, "%.1f%%", percent)

private fun formatPercentChange(deltaPercent: Double): String {
    val roundedValue = if (Math.abs(deltaPercent) < 0.05) 0.0 else deltaPercent
    val sign = if (roundedValue > 0) "+" else ""
    return String.format(Locale.US, "%s%.1f%%", sign, roundedValue)
}
