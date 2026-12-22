package com.apoorvdarshan.calorietracker.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.util.valueWithUnit
import com.apoorvdarshan.calorietracker.models.MacroValueFormatter
import com.apoorvdarshan.calorietracker.ui.navigation.LocalLaunchFillEpoch
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

enum class MacroBarStyle { VERTICAL, COMPACT, HORIZONTAL }

/** Show the nutrient value above its progress bar and the remaining amount below. */
@Composable
fun MacroCard(
    label: String,
    current: Double,
    goal: Double,
    unit: String = "g",
    modifier: Modifier = Modifier,
    gradientColors: List<Color> = listOf(AppColors.CalorieStart, AppColors.CalorieEnd),
    barStyle: MacroBarStyle = MacroBarStyle.VERTICAL
) {
    val progress = if (goal > 0) (current / goal).toFloat().coerceIn(0f, 1f) else 0f
    // Fill-from-zero on app open (see CalorieHero). Saveable lastEpoch survives tab
    // switches so only a real app-open replays the fill; tab returns snap.
    val epoch = LocalLaunchFillEpoch.current
    var lastEpoch by rememberSaveable { mutableIntStateOf(0) }
    val animatable = remember { Animatable(if (lastEpoch == epoch) progress else 0f) }
    LaunchedEffect(epoch, progress) {
        val spec = spring<Float>(dampingRatio = 0.85f, stiffness = 55f)
        if (lastEpoch != epoch) {
            animatable.snapTo(0f)
            animatable.animateTo(progress, spec)
            lastEpoch = epoch
        } else {
            animatable.animateTo(progress, spec)
        }
    }
    val animated = animatable.value.coerceIn(0f, 1f)
    val firstColor = gradientColors.firstOrNull() ?: AppColors.Calorie
    val goalValue = goal
    val statusText = when {
        goal <= 0 -> stringResource(R.string.home_macro_no_goal)
        current == goalValue -> stringResource(R.string.home_macro_goal_reached)
        current < goalValue -> stringResource(
            R.string.home_macro_left_format,
            valueWithUnit(MacroValueFormatter.display(goalValue - current), unit),
        )
        else -> stringResource(
            R.string.home_macro_over_format,
            valueWithUnit(MacroValueFormatter.display(current - goalValue), unit),
        )
    }

    val gap = when (barStyle) {
        MacroBarStyle.VERTICAL -> 8.dp
        MacroBarStyle.COMPACT -> 6.dp
        MacroBarStyle.HORIZONTAL -> 4.dp
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        // Value (gradient), above the bar
        Text(
            MacroValueFormatter.display(current),
            autoSize = TextAutoSize.StepBased(11.sp, 18.sp, 0.5.sp),
            style = TextStyle(
                brush = Brush.verticalGradient(gradientColors),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )

        val horizontal = barStyle == MacroBarStyle.HORIZONTAL
        val barWidth = if (barStyle == MacroBarStyle.COMPACT) 14.dp else 16.dp
        val barHeight = barWidth * 4
        Box(
            modifier = if (horizontal) Modifier.fillMaxWidth(0.8f).height(6.dp) else Modifier.size(barWidth, barHeight),
            contentAlignment = if (horizontal) Alignment.CenterStart else Alignment.BottomCenter
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(firstColor.copy(alpha = 0.12f))
            )
            val fill = if (horizontal) {
                Modifier.fillMaxWidth(animated).height(6.dp)
            } else {
                Modifier.width(barWidth).height((barHeight * animated).coerceAtLeast(barWidth))
            }
            Box(
                fill
                    .shadow(
                        elevation = 5.dp,
                        shape = CircleShape,
                        ambientColor = firstColor.copy(alpha = 0.4f),
                        spotColor = firstColor.copy(alpha = 0.4f)
                    )
                    .clip(CircleShape)
                    .background(
                        if (horizontal) Brush.horizontalGradient(gradientColors)
                        else Brush.verticalGradient(gradientColors.reversed())
                    )
            )
        }

        // Group the name and status tightly, as on iOS.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                label,
                autoSize = TextAutoSize.StepBased(8.sp, 11.sp, 0.5.sp),
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                statusText,
                autoSize = TextAutoSize.StepBased(7.sp, 10.sp, 0.5.sp),
                fontSize = 10.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (goal > 0 && current > goal) {
                    AppColors.Calorie
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                },
                maxLines = 1
            )
        }
    }
}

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
    gradientColors: List<Color> = listOf(AppColors.CalorieStart, AppColors.CalorieEnd),
) {
    val progress = if (goal > 0) (current / goal).toFloat().coerceIn(0f, 1f) else 0f
    val fill = rememberLaunchFill(progress)
    val over = goal > 0 && current > goal
    val statusText = when {
        goal <= 0 -> stringResource(R.string.home_macro_no_goal)
        current == goal -> stringResource(R.string.home_macro_goal_reached)
        current < goal -> stringResource(
            R.string.home_macro_left_format, valueWithUnit(MacroValueFormatter.display(goal - current), unit),
        )
        else -> stringResource(
            R.string.home_macro_over_format, valueWithUnit(MacroValueFormatter.display(current - goal), unit),
        )
    }
    val value = MacroValueFormatter.display(current)
    Column(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row {
            Row(Modifier.weight(1f).alignByBaseline()) {
                Text(
                    label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).alignByBaseline()
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    value, maxLines = 1, modifier = Modifier.alignByBaseline(),
                    style = TextStyle(brush = Brush.horizontalGradient(gradientColors), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                statusText,
                autoSize = TextAutoSize.StepBased(8.sp, 11.sp, 0.5.sp),
                fontSize = 11.sp,
                fontWeight = if (over) FontWeight.Bold else FontWeight.Medium,
                color = if (over) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                maxLines = 1,
                modifier = Modifier.alignByBaseline()
            )
        }
        SlantedSegmentBar({ fill.value }, gradientColors, Modifier.clearAndSetSemantics { contentDescription = "" })
    }
}
