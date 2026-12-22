package com.apoorvdarshan.calorietracker.ui.onboarding

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.ui.components.WEIGHT_WHEEL_LBS_PER_KG
import com.apoorvdarshan.calorietracker.ui.components.WheelPicker
import com.apoorvdarshan.calorietracker.ui.components.splitDecimalTenths
import com.apoorvdarshan.calorietracker.ui.util.formattedWholeNumber
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** A number in the user's own digits, without grouping: "1998", "70.5". */
internal fun plainNumber(value: Number, minDecimals: Int = 0, maxDecimals: Int = minDecimals): String =
    NumberFormat.getNumberInstance(Locale.getDefault()).apply {
        isGroupingUsed = false
        minimumFractionDigits = minDecimals
        maximumFractionDigits = maxDecimals
    }.format(value)

/** A wheel at the end of its rows keeps the drag, so the page behind it doesn't move. */
private val KeepScroll = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = available
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
}

/**
 * The app's wheels side by side, three rows high, with one mark across all of them.
 * A number and its unit read left to right in every language; a date does not.
 */
@Composable
private fun OnboardingWheels(leftToRight: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val direction = if (leftToRight) LayoutDirection.Ltr else LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Box(
            Modifier.fillMaxWidth().height(132.dp).clipToBounds().nestedScroll(KeepScroll),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f), RoundedCornerShape(12.dp))
            )
            Row(
                // The wheels are five rows high; the outer two stay outside the clip.
                Modifier.fillMaxWidth().requiredHeight(220.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

/** Goes round, so there is no hole after the last value. A few values alone would repeat on
 *  screen, so those just end. */
@Composable
private fun LoopingWheel(
    values: IntRange,
    selected: Int,
    onSelect: (Int) -> Unit,
    label: (Int) -> String,
    modifier: Modifier = Modifier
) {
    val count = values.last - values.first + 1
    // A wheel only reads its value once, so another number of rows gets a new one.
    key(count) {
        if (count < 5) {
            WheelPicker(
                items = remember { values.toList() }, selected = selected, onSelect = onSelect,
                modifier = modifier, label = label, showSelectionHighlight = false
            )
        } else {
            val rows = remember { (0 until count * WHEEL_TURNS).toList() }
            val start = remember { count * (WHEEL_TURNS / 2) + (selected - values.first).coerceIn(0, count - 1) }
            WheelPicker(
                items = rows, selected = start, onSelect = { onSelect(values.first + it % count) },
                modifier = modifier, label = { label(values.first + it % count) }, showSelectionHighlight = false
            )
        }
    }
}

private const val WHEEL_TURNS = 100

/** Day, month and year in the phone's own order. Later dates than [latest] aren't on the
 *  wheels: its year ends with its month, and that month with its day. */
@Composable
internal fun OnboardingDateWheel(selected: LocalDate, latest: LocalDate, onSelect: (LocalDate) -> Unit) {
    val shown = OnboardingRules.birthdayOnWheels(selected)
    val order = DateFormat.getDateFormatOrder(LocalContext.current)
    val years = remember(latest) { (OnboardingRules.EARLIEST_BIRTH_YEAR..latest.year).toList() }
    val lastMonth = if (shown.year == latest.year) latest.monthValue else 12
    val month = YearMonth.from(shown)
    val lastDay = if (month == YearMonth.from(latest)) latest.dayOfMonth else month.lengthOfMonth()
    val monthNames = remember {
        Month.entries.map { name ->
            name.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()).replaceFirstChar { it.uppercase() }
        }
    }

    // What the wheels were set to. A shorter month on the way, such as February between
    // January 31 and March, then doesn't change the day for good.
    val wanted = remember { intArrayOf(shown.year, shown.monthValue, shown.dayOfMonth) }
    fun pick(field: Int, value: Int) {
        wanted[field] = value
        val picked = YearMonth.of(wanted[0], if (wanted[0] == latest.year) minOf(wanted[1], latest.monthValue) else wanted[1])
        onSelect(minOf(picked.atDay(minOf(wanted[2], picked.lengthOfMonth())), latest))
    }

    OnboardingWheels(leftToRight = false) {
        for (field in order) key(field) {
            when (field) {
                'd' -> LoopingWheel(
                    values = 1..lastDay, selected = shown.dayOfMonth, onSelect = { pick(2, it) },
                    label = { plainNumber(it) }, modifier = Modifier.weight(0.7f)
                )
                'M' -> LoopingWheel(
                    values = 1..lastMonth, selected = shown.monthValue, onSelect = { pick(1, it) },
                    label = { monthNames[it - 1] }, modifier = Modifier.weight(1.4f)
                )
                'y' -> WheelPicker(
                    items = years, selected = shown.year, onSelect = { pick(0, it) },
                    modifier = Modifier.weight(0.9f), label = { plainNumber(it) }, showSelectionHighlight = false
                )
            }
        }
    }
}

@Composable
internal fun OnboardingHeightWheel(cm: Int, metric: Boolean, cmUnit: String, feetUnit: String, inchUnit: String, onChange: (Int) -> Unit) {
    if (metric) {
        val rows = remember { (100..250).toList() }
        OnboardingWheels {
            WheelPicker(
                items = rows, selected = cm.coerceIn(100, 250), onSelect = onChange,
                modifier = Modifier.weight(1f), label = { "${plainNumber(it)} $cmUnit" }, showSelectionHighlight = false
            )
        }
    } else {
        // Rounded both ways, or 5'7" (170 cm) would come back as 5'6".
        val total = (cm / 2.54).roundToInt().coerceIn(36, 107)
        val feet = total / 12
        val inches = total % 12
        val feetRows = remember { (3..8).toList() }
        val inchRows = remember { (0..11).toList() }
        OnboardingWheels {
            WheelPicker(
                items = feetRows, selected = feet, onSelect = { onChange(((it * 12 + inches) * 2.54).roundToInt()) },
                modifier = Modifier.weight(1f), label = { "${plainNumber(it)} $feetUnit" }, showSelectionHighlight = false
            )
            WheelPicker(
                items = inchRows, selected = inches, onSelect = { onChange(((feet * 12 + it) * 2.54).roundToInt()) },
                modifier = Modifier.weight(1f), label = { "${plainNumber(it)} $inchUnit" }, showSelectionHighlight = false
            )
        }
    }
}

/** Whole number and tenth of a weight in two wheels. */
@Composable
internal fun OnboardingWeightWheel(kg: Double, metric: Boolean, unit: String, onChange: (Double) -> Unit) {
    val range = if (metric) WEIGHT_ROWS_KG else WEIGHT_ROWS_LB
    val factor = if (metric) 1.0 else WEIGHT_WHEEL_LBS_PER_KG
    val shown = splitDecimalTenths(kg * factor, range.first, range.last)
    val rows = remember(range) { range.toList() }
    val tenths = remember { (0..9).toList() }
    val separator = remember { DecimalFormatSymbols.getInstance(Locale.getDefault()).decimalSeparator.toString() }
    // Just wide enough for the numbers, so they stay close to the separator between them.
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    // A wheel only reads its value once, so the other unit gets new ones.
    key(metric) {
        OnboardingWheels {
            WheelPicker(
                items = rows, selected = shown / 10, onSelect = { onChange((it * 10 + shown % 10) / 10.0 / factor) },
                modifier = Modifier.width(60.dp * scale), label = { plainNumber(it) }, showSelectionHighlight = false
            )
            Text(separator, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = secondaryColor())
            WheelPicker(
                items = tenths, selected = shown % 10, onSelect = { onChange((shown / 10 * 10 + it) / 10.0 / factor) },
                modifier = Modifier.width(44.dp * scale), label = { plainNumber(it) }, showSelectionHighlight = false
            )
            WheelUnit(unit)
        }
    }
}

@Composable
private fun WheelUnit(unit: String) {
    Text(
        unit,
        fontSize = 17.sp,
        fontWeight = FontWeight.Medium,
        color = secondaryColor(),
        maxLines = 1,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

/** Body fat from 3 % to 60 % in tenths, as a fraction. */
@Composable
internal fun OnboardingBodyFatWheel(fraction: Double, onChange: (Double) -> Unit) {
    val rows = remember { (30..600).toList() }
    val percent = remember {
        NumberFormat.getPercentInstance(Locale.getDefault()).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
    }
    OnboardingWheels {
        WheelPicker(
            items = rows, selected = (fraction * 1000).roundToInt().coerceIn(30, 600), onSelect = { onChange(it / 1000.0) },
            modifier = Modifier.weight(1f), label = { percent.format(it / 1000.0) }, showSelectionHighlight = false
        )
    }
}

/** One value of the plan with its unit. */
@Composable
internal fun OnboardingValueWheel(rows: List<Int>, selected: Int, unit: String, onChange: (Int) -> Unit) {
    OnboardingWheels {
        WheelPicker(
            items = rows, selected = selected, onSelect = onChange,
            modifier = Modifier.weight(1f), label = { "${it.formattedWholeNumber()} $unit" }, showSelectionHighlight = false
        )
    }
}
