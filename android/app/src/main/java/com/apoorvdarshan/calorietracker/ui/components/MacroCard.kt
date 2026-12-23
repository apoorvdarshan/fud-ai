package com.apoorvdarshan.calorietracker.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.models.NutrientAmount
import com.apoorvdarshan.calorietracker.ui.navigation.LocalLaunchFillEpoch
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.formattedWholeNumber
import com.apoorvdarshan.calorietracker.ui.util.valueWithUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt

enum class MacroBarStyle { VERTICAL, COMPACT, HORIZONTAL }

/** A fill that sweeps up from zero when the app is opened and otherwise moves straight from the
 *  old value to the new one (another day, a new meal, back from another tab). */
@Composable
internal fun rememberLaunchFill(progress: Float): Animatable<Float, AnimationVector1D> {
    val epoch = LocalLaunchFillEpoch.current
    // Saveable, so it survives tab switches: only a real app open replays the sweep.
    var lastEpoch by rememberSaveable { mutableIntStateOf(0) }
    val fill = remember { Animatable(if (lastEpoch == epoch) progress else 0f) }
    LaunchedEffect(epoch, progress) {
        if (lastEpoch != epoch) {
            fill.snapTo(0f)
            // Before the sweep: changing the day during it must not start over from zero.
            lastEpoch = epoch
        }
        fill.animateTo(progress, spring(dampingRatio = 0.85f, stiffness = 55f))
    }
    return fill
}

/** Slanted segments in a row, like a loading bar, filled to [progress] (0–1). With
 *  [wholeSegments] only complete segments fill (`progress × count`, rounded down). The track is
 *  a faint tint of the fill unless [track] is given. Mirrors iOS `SlantedProgressBar`. */
@Composable
fun SlantedSegmentBar(
    progress: Float,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    height: Dp = 9.dp,
    count: Int = 10,
    gap: Dp = 2.5.dp,
    wholeSegments: Boolean = false,
    track: Color? = null,
) = SlantedSegmentBar({ progress }, colors, modifier, height, count, gap, wholeSegments, track)

/** For a [progress] that is animating: it is read only while drawing, so a frame of the fill
 *  doesn't rebuild the texts around the bar. */
@Composable
fun SlantedSegmentBar(
    progress: () -> Float,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    height: Dp = 9.dp,
    count: Int = 10,
    gap: Dp = 2.5.dp,
    wholeSegments: Boolean = false,
    track: Color? = null,
) {
    val tint = colors.firstOrNull() ?: AppColors.Calorie
    Canvas(modifier.fillMaxWidth().height(height)) {
        val fraction = progress().coerceIn(0f, 1f)
        val gapPx = gap.toPx()
        val skew = size.height * 0.45f
        val width = (size.width - skew - gapPx * (count - 1)) / count
        fun segments(upTo: Int) = Path().apply {
            for (index in 0 until upTo.coerceAtMost(count)) {
                val x = index * (width + gapPx)
                moveTo(x + skew, 0f)
                lineTo(x + skew + width, 0f)
                lineTo(x + width, size.height)
                lineTo(x, size.height)
                close()
            }
        }
        val all = segments(count)
        drawPath(all, track ?: tint.copy(alpha = 0.14f))
        val brush = if (colors.size > 1) Brush.horizontalGradient(colors, startX = 0f, endX = size.width)
        else SolidColor(tint)
        if (wholeSegments) {
            drawPath(segments((fraction * count).toInt()), brush)
        } else {
            clipRect(right = size.width * fraction) { drawPath(all, brush) }
        }
    }
}

/** One nutrient on Home: name and amount, what's left or over, and a slanted-segment bar
 *  filling toward the goal. Mirrors iOS `MacroLoadingBar`. */
@Composable
fun MacroLoadingBar(
    label: String,
    current: Double,
    goal: Double,
    unit: String = "g",
    modifier: Modifier = Modifier,
    color: Color = AppColors.Calorie,
    /** Across both columns, with twice the segments. */
    wide: Boolean = false,
    amountText: (Double) -> String = ::homeNumber,
) {
    val progress = if (goal > 0) (current / goal).toFloat().coerceIn(0f, 1f) else 0f
    val fill = rememberLaunchFill(progress)
    val over = goal > 0 && current > goal
    val statusText = when {
        goal <= 0 -> stringResource(R.string.home_macro_no_goal)
        current == goal -> stringResource(R.string.home_macro_goal_reached)
        current < goal -> stringResource(
            R.string.home_macro_left_format, valueWithUnit(amountText(goal - current), unit),
        )
        else -> stringResource(
            R.string.home_macro_over_format, valueWithUnit(amountText(current - goal), unit),
        )
    }
    Column(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // A long name takes the line and moves what's left below it, so neither is cut.
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.alignByBaseline().padding(end = 4.dp)) {
                Text(
                    label, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium,
                    // In dp, so that at the largest text "Kohlenhydrate" gets smaller instead of losing its end.
                    autoSize = TextAutoSize.StepBased(with(LocalDensity.current) { 8.dp.toSp() }, 12.sp, 0.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false).alignByBaseline()
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    amountText(current), fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 1, modifier = Modifier.alignByBaseline()
                )
            }
            Text(
                statusText,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontWeight = if (over) FontWeight.Bold else FontWeight.Medium,
                color = if (over) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.alignByBaseline()
            )
        }
        SlantedSegmentBar(
            { fill.value }, listOf(color), Modifier.clearAndSetSemantics { contentDescription = "" },
            height = 6.dp, count = if (wide) 21 else 10,
            track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
        )
    }
}

/** An amount of this nutrient the way lists and cards show it: small ones need two decimals. */
internal fun FoodNutrient.amountText(value: Double): String =
    if (isTrace) NutrientAmount.text(value) else homeNumber(value)

/** "1,750", "12.5" or "3,427.2". */
internal fun homeNumber(value: Double): String =
    if (abs(value - round(value)) < 0.0001) value.roundToInt().formattedWholeNumber()
    else String.format(Locale.getDefault(), "%,.1f", value)
