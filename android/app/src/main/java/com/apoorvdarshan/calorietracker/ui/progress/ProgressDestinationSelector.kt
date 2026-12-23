package com.apoorvdarshan.calorietracker.ui.progress

import com.apoorvdarshan.calorietracker.ui.components.GlassBackdrop
import com.apoorvdarshan.calorietracker.ui.components.GlassTint
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.liquidGlass
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

internal enum class ProgressDestination(
    @StringRes val labelRes: Int,
    val icon: ImageVector
) {
    MY_PROGRESS(R.string.challenge_destination_progress, Icons.AutoMirrored.Filled.ShowChart),
    WEEKLY_CHALLENGE(R.string.challenge_destination_weekly, Icons.Filled.EmojiEvents),
    /** Health age and the diet quality score, apart from the charts in My Progress. */
    HEALTH(R.string.challenge_destination_health, Icons.Filled.MonitorHeart)
}

/**
 * Capsule track with equal-width segments so the selected chip fills its half
 * (avoids empty trailing track when labels are content-sized — #356).
 */
@Composable
internal fun ProgressDestinationSelector(
    selected: ProgressDestination,
    onSelect: (ProgressDestination) -> Unit,
    modifier: Modifier = Modifier,
    /** The views offered: Health goes when both of its cards are switched off in Settings. */
    destinations: List<ProgressDestination> = ProgressDestination.entries,
    /** The page scrolling behind it. */
    backdrop: GlassBackdrop? = null
) {
    // Three words in a row stop growing at 1.3, or the largest text would cut them off.
    val density = LocalDensity.current
    val cap = density.fontScale.let { minOf(it, 1.3f) / it }
    val style = LocalTextStyle.current.copy(
        fontSize = 15.sp * cap, lineHeight = 20.sp * cap, fontWeight = FontWeight.SemiBold
    )
    val labels = destinations.map { stringResource(it.labelRes) }
    val measurer = rememberTextMeasurer()
    val widest = remember(labels, style, density) { labels.maxOf { measurer.measure(it, style, maxLines = 1).size.width } }
    BoxWithConstraints(modifier) {
        // One size for all of them: small enough for the longest word to fit its share of the bar.
        val share = (maxWidth - TrackPadding * 2 - TabGap * (destinations.size - 1)) / destinations.size
        val fontSize = with(density) {
            val room = (share - TabPadding * 2 - IconSize - IconGap).toPx()
            (style.fontSize.toPx() * (room / (widest + 1)).coerceIn(0.5f, 1f)).toSp()
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(backdrop, 40.dp, GlassTint.control(), blur = 8.dp)
                .padding(TrackPadding)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(TabGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEachIndexed { index, destination ->
                val isSelected = selected == destination
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .testTag("progress.destination.${destination.name}")
                        .clip(RoundedCornerShape(50))
                        .background(if (isSelected) AppColors.Calorie else Color.Transparent)
                        .selectable(
                            selected = isSelected,
                            onClick = { onSelect(destination) },
                            role = Role.Tab
                        )
                        .padding(horizontal = TabPadding, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = destination.icon,
                        contentDescription = null,
                        modifier = Modifier.size(IconSize),
                        tint = if (isSelected) AppColors.OnCalorie
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    Text(
                        text = labels[index],
                        modifier = Modifier.padding(start = IconGap),
                        style = style,
                        fontSize = fontSize,
                        maxLines = 1,
                        softWrap = false,
                        color = if (isSelected) AppColors.OnCalorie
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

private val TrackPadding = 4.dp
private val TabGap = 6.dp
private val TabPadding = 6.dp
private val IconSize = 16.dp
private val IconGap = 5.dp
