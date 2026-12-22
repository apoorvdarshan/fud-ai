package com.apoorvdarshan.calorietracker.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt

private val ITEM_HEIGHT = 44.dp
private const val VISIBLE_ITEMS = 5
private val ROW_HEIGHT = ITEM_HEIGHT * VISIBLE_ITEMS

/**
 * iOS-style scrolling wheel picker. Items snap to the center row. The highlighted
 * row is styled with full opacity + semibold; rows away from center fade.
 */
@Composable
fun <T> WheelPicker(
    items: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: (T) -> String = { it.toString() },
    /**
     * When false, the wheel does NOT paint its own selected-row capsule. Useful
     * when several WheelPickers sit in a Row and the parent overlays a single
     * shared capsule spanning every column (matches iOS UIDatePicker).
     */
    showSelectionHighlight: Boolean = true
) {
    if (items.isEmpty()) return
    val initialIndex = items.indexOf(selected).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val fling = rememberSnapFlingBehavior(lazyListState = listState)

    val centerIndex by remember {
        derivedStateOf { listState.firstVisibleItemIndex }
    }

    // rememberUpdatedState forwards the latest onSelect / selected into the
    // LaunchedEffect without restarting it. Without this, the effect captures
    // the first-composition closure and fires stale state when sibling wheels
    // (e.g. year + day in a date picker) move independently.
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentSelected by rememberUpdatedState(selected)

    LaunchedEffect(listState, items) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { idx ->
                val snapped = items.getOrNull(idx) ?: return@collect
                if (snapped != currentSelected) currentOnSelect(snapped)
            }
    }

    Box(
        modifier = modifier.height(ROW_HEIGHT),
        contentAlignment = Alignment.Center
    ) {
        // iOS UIPickerView paints a single rounded "capsule" tint behind the
        // selected row instead of two divider lines. Match that look.
        if (showSelectionHighlight) {
            WheelSelectionHighlight(Modifier.align(Alignment.Center))
        }

        LazyColumn(
            state = listState,
            flingBehavior = fling,
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = ITEM_HEIGHT * (VISIBLE_ITEMS / 2)),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(items) { item ->
                val isSelected = item == items.getOrNull(centerIndex)
                val alpha by animateFloatAsState(
                    targetValue = if (isSelected) 1f else 0.35f,
                    label = "wheelAlpha"
                )
                Box(
                    modifier = Modifier
                        .height(ITEM_HEIGHT)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label(item),
                        style = MaterialTheme.typography.titleLarge,
                        fontSize = if (isSelected) 24.sp else 20.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = alpha),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * Triple-column iOS-style date picker (Month / Day / Year). Updates the caller
 * any time any wheel lands on a new value.
 */
@Composable
fun DateWheelPicker(
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    minYear: Int = 1920,
    maxYear: Int = LocalDate.now().year,
    modifier: Modifier = Modifier,
    /** The last day the wheels reach. In its year and month they stop there. */
    maxDate: LocalDate = LocalDate.of(maxYear, 12, 31)
) {
    val lastMonth = if (selected.year == maxDate.year) maxDate.monthValue else 12
    val months = remember(lastMonth) { (1..lastMonth).toList() }
    val years = remember(minYear, maxDate.year) { (minYear..maxDate.year).toList().reversed() }
    val daysInMonth = remember(selected.year, selected.monthValue, maxDate) {
        val month = YearMonth.from(selected)
        if (month == YearMonth.from(maxDate)) maxDate.dayOfMonth else month.lengthOfMonth()
    }
    val days = remember(daysInMonth) { (1..daysInMonth).toList() }

    // iOS DatePicker shows full month names (April, not Apr) — localized.
    val monthNames = remember {
        java.time.Month.values().map { m ->
            m.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, java.util.Locale.getDefault())
                .replaceFirstChar { it.uppercase() }
        }
    }

    // iOS column order is Day | Month | Year (matches iOS UIDatePicker default).
    // The capsule highlight spans all three wheels — paint it on the parent Box
    // and tell each wheel to skip its own per-column highlight.
    Box(
        modifier = modifier.fillMaxWidth().height(ROW_HEIGHT),
        contentAlignment = Alignment.Center
    ) {
        WheelSelectionHighlight(Modifier.align(Alignment.Center))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WheelPicker(
                items = days,
                selected = selected.dayOfMonth.coerceAtMost(daysInMonth),
                onSelect = { d -> onSelect(LocalDate.of(selected.year, selected.monthValue, d)) },
                modifier = Modifier.weight(0.5f),
                showSelectionHighlight = false
            )
            WheelPicker(
                items = months,
                selected = selected.monthValue,
                onSelect = { m ->
                    val clampedDay = selected.dayOfMonth.coerceAtMost(YearMonth.of(selected.year, m).lengthOfMonth())
                    onSelect(minOf(LocalDate.of(selected.year, m, clampedDay), maxDate))
                },
                label = { monthNames[it - 1] },
                modifier = Modifier.weight(1.2f),
                showSelectionHighlight = false
            )
            WheelPicker(
                items = years,
                selected = selected.year,
                onSelect = { y ->
                    val clampedDay = selected.dayOfMonth.coerceAtMost(YearMonth.of(y, selected.monthValue).lengthOfMonth())
                    onSelect(minOf(LocalDate.of(y, selected.monthValue, clampedDay), maxDate))
                },
                modifier = Modifier.weight(0.7f),
                showSelectionHighlight = false
            )
        }
    }
}

@Composable
private fun WheelSelectionHighlight(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val fill = if (isDark) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
    } else {
        Color(0xFFE2D6CF).copy(alpha = 0.96f)
    }
    val sheen = Brush.verticalGradient(
        colors = if (isDark) {
            listOf(
                Color.White.copy(alpha = 0.10f),
                Color.White.copy(alpha = 0.025f),
                AppColors.Calorie.copy(alpha = 0.045f)
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.06f),
                AppColors.Calorie.copy(alpha = 0.070f)
            )
        }
    )
    val stroke = Brush.linearGradient(
        colors = if (isDark) {
            listOf(
                Color.White.copy(alpha = 0.18f),
                AppColors.Calorie.copy(alpha = 0.14f)
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.50f),
                AppColors.Calorie.copy(alpha = 0.22f)
            )
        }
    )
    Box(
        modifier
            .fillMaxWidth()
            .height(ITEM_HEIGHT)
            .clip(shape)
            .background(fill)
            .background(sheen)
            .border(0.7.dp, stroke, shape)
    )
}

/** Single-column wheel picker specialized for a numeric range with optional unit suffix. */
@Composable
fun NumericWheelPicker(
    value: Int,
    onValueChange: (Int) -> Unit,
    min: Int,
    max: Int,
    unit: String? = null,
    modifier: Modifier = Modifier,
    step: Int = 1
) {
    val items = remember(min, max, step) { (min..max step step).toList() }
    // Snap incoming value onto the stepped grid so the wheel always has a
    // matching item to highlight.
    val snapped = run {
        val coerced = value.coerceIn(min, max)
        val offset = coerced - min
        min + (offset / step) * step
    }
    val clamped = snapped
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        WheelPicker(
            items = items,
            selected = clamped,
            onSelect = onValueChange,
            modifier = Modifier.weight(1f)
        )
        if (unit != null) {
            val compactUnit = unit.length <= 2
            Spacer(Modifier.width(if (compactUnit) 4.dp else 8.dp))
            Text(
                unit,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                modifier = Modifier.width(if (compactUnit) 30.dp else 48.dp).padding(start = 4.dp),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Imperial height picker — feet + inches dual wheel. Converts to/from total cm
 * externally so the ViewModel only ever stores one source of truth (cm).
 */
@Composable
fun FeetInchesWheelPicker(
    cm: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // Use round-trip-safe math: round() for both directions so 5'7" -> 170cm -> 5'7" instead
    // of truncating to 5'6".
    val totalInches = (cm / 2.54).roundToInt().coerceIn(36, 95) // 3'0" to 7'11"
    val feet = totalInches / 12
    val inches = totalInches % 12

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        WheelPicker(
            items = (3..7).toList(),
            selected = feet,
            onSelect = { f ->
                val newTotal = f * 12 + inches
                onValueChange((newTotal * 2.54).roundToInt())
            },
            label = { "$it ft" },
            modifier = Modifier.weight(1f)
        )
        WheelPicker(
            items = (0..11).toList(),
            selected = inches,
            onSelect = { i ->
                val newTotal = feet * 12 + i
                onValueChange((newTotal * 2.54).roundToInt())
            },
            label = { "$it in" },
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * What the split wheels show for [value], in tenths: the nearest tenth, kept on the wheels'
 * rows ([min].0 to [max].9). It has to round. 80.1 is stored a hair under 80.1, so cutting
 * the tenths off showed 80.0 for it, and the wheel could then not tell 80.0 from 80.1.
 */
internal fun splitDecimalTenths(value: Double, min: Int, max: Int): Int {
    if (value.isNaN()) return min * 10
    return (value.coerceIn(min.toDouble(), max + 0.9) * 10).roundToInt().coerceIn(min * 10, max * 10 + 9)
}

/** Pounds per kilogram on the weight wheels. The wheels and the weight saved from them share it. */
internal const val WEIGHT_WHEEL_LBS_PER_KG = 2.20462

/**
 * The weight to save from the kg or lb wheels, in kilograms: the number they show for [kg] in
 * the chosen unit.
 *
 * The wheels open on a weight they may not show exactly. A weigh-in from a scale or Health
 * Connect can carry more decimals than the wheels have (80.14 behind a wheel reading 80.1):
 * it is saved as the wheels show it. A weight outside the wheels' rows (240 kg on pound
 * wheels that end at 500.9 lb) only gets their nearest row: it is kept as it is until a wheel
 * is moved, rather than swapped for a row nobody picked.
 */
internal fun weightWheelsKg(kg: Double, metric: Boolean, kgRows: IntRange, lbRows: IntRange): Double {
    val rows = if (metric) kgRows else lbRows
    val value = if (metric) kg else kg * WEIGHT_WHEEL_LBS_PER_KG
    if (value.isNaN()) return kg
    val tenths = (value * 10).roundToInt()
    if (tenths !in rows.first * 10..rows.last * 10 + 9) return kg
    return if (metric) tenths / 10.0 else tenths / 10.0 / WEIGHT_WHEEL_LBS_PER_KG
}

/**
 * iOS-style split decimal picker — integer wheel + tenths wheel + unit label.
 * e.g. 72 . 4 kg. Much nicer than a single 2000-row DecimalWheelPicker for weight.
 */
@Composable
fun SplitDecimalWheelPicker(
    value: Double,
    onValueChange: (Double) -> Unit,
    min: Int,
    max: Int,
    unit: String? = null,
    modifier: Modifier = Modifier
) {
    val shownTenths = splitDecimalTenths(value, min, max)
    val intPart = shownTenths / 10
    val tenthsPart = shownTenths % 10
    val ints = remember(min, max) { (min..max).toList() }
    val tenths = remember { (0..9).toList() }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        WheelPicker(
            items = ints,
            selected = intPart,
            onSelect = { newInt -> onValueChange(newInt + tenthsPart / 10.0) },
            modifier = Modifier.weight(1f)
        )
        Text(
            ".",
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        WheelPicker(
            items = tenths,
            selected = tenthsPart,
            onSelect = { newTenth -> onValueChange(intPart + newTenth / 10.0) },
            modifier = Modifier.weight(0.6f)
        )
        if (unit != null) {
            Spacer(Modifier.size(8.dp))
            Text(
                unit,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                modifier = Modifier.width(48.dp).padding(start = 4.dp)
            )
        }
    }
}

/** Decimal (one-digit-precision) wheel picker. Stores as Int*10 under the hood. */
@Composable
fun DecimalWheelPicker(
    value: Double,
    onValueChange: (Double) -> Unit,
    min: Double,
    max: Double,
    step: Double = 0.1,
    unit: String? = null,
    modifier: Modifier = Modifier
) {
    val scaled = remember(step) { (1.0 / step).toInt() }
    val items = remember(min, max, scaled) {
        val start = (min * scaled).toInt()
        val end = (max * scaled).toInt()
        (start..end).toList()
    }
    val currentScaled = (value * scaled).roundToInt().coerceIn(items.first(), items.last())
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        WheelPicker(
            items = items,
            selected = currentScaled,
            onSelect = { onValueChange(it.toDouble() / scaled) },
            label = { String.format("%.1f", it.toDouble() / scaled) },
            modifier = Modifier.weight(1f)
        )
        if (unit != null) {
            Spacer(Modifier.size(8.dp))
            Text(
                unit,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                modifier = Modifier.width(48.dp).padding(start = 4.dp)
            )
        }
    }
}
