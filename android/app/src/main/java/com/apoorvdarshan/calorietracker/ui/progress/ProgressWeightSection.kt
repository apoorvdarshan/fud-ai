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
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextButton
import com.apoorvdarshan.calorietracker.ui.components.FudIconBubble
import com.apoorvdarshan.calorietracker.ui.components.SplitDecimalWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.UnitToggle
import com.apoorvdarshan.calorietracker.ui.components.WEIGHT_WHEEL_LBS_PER_KG
import com.apoorvdarshan.calorietracker.ui.components.weightWheelsKg
import com.apoorvdarshan.calorietracker.ui.home.SheetDatePickerDialog
import com.apoorvdarshan.calorietracker.ui.scale.BluetoothScaleLogButton
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthDayFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthYearFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun WeightSection(
    entries: List<WeightEntry>,
    latest: WeightEntry?,
    goalKg: Double?,
    useMetric: Boolean,
    onLogWeight: () -> Unit,
    /** Opens the weigh-in from the Bluetooth scale; null while that feature is off. */
    onLogFromScale: (() -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // iOS .font(.headline) = 17sp semibold rounded.
            Text(stringResource(R.string.progress_weight_section), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (onLogFromScale != null) {
                // It takes the room the title and Log Weight leave, and shrinks to its icon
                // where that is not enough for its words.
                Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
                    BluetoothScaleLogButton(onClick = onLogFromScale)
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.clickable(onClick = onLogWeight),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.AddCircle, null, tint = AppColors.Calorie, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.progress_log_weight), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = AppColors.Calorie)
            }
        }
        if (entries.isEmpty()) {
            // iOS emptyState: centered secondary text inside the card.
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                // Weigh-ins outside this range still exist: say so instead of asking for a first one.
                Text(
                    stringResource(if (latest == null) R.string.progress_log_first_weight else R.string.weight_forecast_no_weigh_ins_in_range),
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        } else {
            val sortedEntries = entries.sortedBy { it.date }
            val netChangeKg = sortedEntries.last().weightKg - sortedEntries.first().weightKg
            val averageKg = sortedEntries.map { it.weightKg }.average()
            val currentLabel = stringResource(R.string.progress_stat_current)
            val goalLabel = stringResource(R.string.progress_stat_goal)
            val netChangeLabel = stringResource(R.string.progress_stat_net_change)
            val averageLabel = stringResource(R.string.progress_stat_average)
            StatBadgeRow(
                buildList {
                    latest?.let {
                        add(currentLabel to formatWeight(it.weightKg, useMetric))
                    }
                    goalKg?.let {
                        add(goalLabel to formatWeight(it, useMetric))
                    }
                    add(netChangeLabel to formatWeightChange(netChangeKg, useMetric))
                    add(averageLabel to formatWeight(averageKg, useMetric))
                }
            )
            WeightChartCanvas(entries = entries, goalKg = goalKg, useMetric = useMetric)
        }
    }
}

@Composable
private fun WeightChartCanvas(entries: List<WeightEntry>, goalKg: Double?, useMetric: Boolean) {
    val displayKg = { kg: Double -> if (useMetric) kg else kg * 2.20462 }
    val sortedEntries = remember(entries) { entries.sortedBy { it.date } }
    val displayWeights = remember(sortedEntries, goalKg, useMetric) {
        sortedEntries.map { if (useMetric) it.weightKg else it.weightKg * 2.20462 } +
            listOfNotNull(goalKg?.let { if (useMetric) it else it * 2.20462 })
    }
    val minW = displayWeights.min()
    val maxW = displayWeights.max()
    val pad = maxOf((maxW - minW) * 0.15, 2.0)
    val ticks = remember(minW, maxW) { weightAxisTicks(minW - pad, maxW + pad) }
    val yMin = ticks.first()
    val yMax = ticks.last()
    val tStart = sortedEntries.first().date.toEpochMilli()
    val tEnd = sortedEntries.last().date.toEpochMilli()
    val singleEntry = sortedEntries.size == 1
    val tRange = maxOf(1L, tEnd - tStart)
    val goalLineColor = Color(0xFF34C759).copy(alpha = 0.7f)
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    val secondaryColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val chartSurfaceColor = MaterialTheme.colorScheme.surface
    val zone = ZoneId.systemDefault()
    // Labels pick up the year once a longer range crosses a calendar-year
    // boundary — "Jul 2024" instead of an ambiguous "Jul 3" (same iOS rule).
    val spanDays = maxOf(1L, (tEnd - tStart) / 86_400_000L)
    val showsYear = spanDays > 150 &&
        Instant.ofEpochMilli(tStart).atZone(zone).year != Instant.ofEpochMilli(tEnd).atZone(zone).year
    val xLabelFmt = remember(showsYear, zone) {
        (if (showsYear) monthYearFormatter() else monthDayFormatter()).withZone(zone)
    }
    // Dense ranges plot bucket averages so the line stays a readable curve;
    // dots only render while each reading is still distinguishable.
    val points = remember(sortedEntries, useMetric) {
        downsampleTrend(
            sortedEntries.map {
                TrendPoint(it.date.toEpochMilli(), if (useMetric) it.weightKg else it.weightKg * 2.20462)
            }
        )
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
                label = "weightInspectorX"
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
                        // Gesture position stays local to the pointer coroutine.
                        // Making every pixel of movement Compose state caused a
                        // full chart recomposition and severe input latency on
                        // 6M / 1Y / All ranges.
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
                goalKg?.let { gk ->
                    val gv = displayKg(gk)
                    val y = h - (((gv - yMin) / (yMax - yMin)).toFloat() * h)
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
                // clipRect: the smoothed curve can overshoot the value range a
                // touch between points — keep it inside the plot like iOS .clipped()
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
                    drawPath(
                        smoothTrendPath(offsets),
                        AppColors.Calorie,
                        style = Stroke(width = 6f)
                    )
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
                        String.format(Locale.US, "%.1f %s", point.value, if (useMetric) "kg" else "lbs"),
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
            Modifier.width(36.dp).fillMaxSize().padding(start = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            ticks.reversed().forEach { tick ->
                Text(
                    formatTick(tick),
                    fontSize = 11.sp,
                    color = secondaryColor
                )
            }
        }
    }
    TrendXAxisLabels(tStart, tEnd, showsYear, singleEntry, xLabelFmt, secondaryColor, endPadding = 36.dp)
}

@Composable
internal fun WeightHistoryLink(count: Int, onClick: () -> Unit) {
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
                Text(stringResource(R.string.progress_weight_history), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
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
internal fun AllWeightHistorySheet(
    entries: List<WeightEntry>,
    useMetric: Boolean,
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
                Text(stringResource(R.string.progress_weight_history), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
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
                                Text(formatWeight(entry.weightKg, useMetric), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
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
        Spacer(Modifier.height(10.dp))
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
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { showDatePicker = true }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.label_date), fontSize = 17.sp, modifier = Modifier.weight(1f))
            Text(
                day.format(dayFormatter),
                fontSize = 17.sp,
                color = AppColors.Calorie,
                fontWeight = FontWeight.Medium
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            FudGlassTextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            Spacer(Modifier.width(8.dp))
            FudGlassPrimaryButton(
                text = stringResource(R.string.action_save),
                // The number on the wheels, not the last weigh-in they opened on.
                onClick = { onSubmit(weightWheelsKg(pickerKg, metric, LOG_WEIGHT_KG_ROWS, LOG_WEIGHT_LB_ROWS), day) },
                modifier = Modifier.width(132.dp)
            )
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
