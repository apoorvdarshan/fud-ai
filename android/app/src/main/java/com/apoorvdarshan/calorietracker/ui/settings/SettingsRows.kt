package com.apoorvdarshan.calorietracker.ui.settings

import com.apoorvdarshan.calorietracker.ui.components.GlassSwitch
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

// Every settings page is built from these: a card of rows, 52 high or more, with a small icon in
// the colour of its meaning, the name, and the value or switch at the right edge.

private val IconColumn = 24.dp
private val IconGap = 12.dp

/** Where a row's name starts. Dividers and notes under a row start there too. */
internal val SettingsTextInset = AppLayout.CardPadding + IconColumn + IconGap

/** Values and notes: grey, but still easy to read on the card. */
internal val settingsGrey: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)

@Composable
internal fun SectionCard(
    title: String? = null,
    target: SettingsTarget? = null,
    @StringRes help: Int? = null,
    /** Grey text under the card. */
    footer: String? = null,
    content: @Composable () -> Unit
) {
    Column(Modifier.settingsAnchor(target)) {
        if (title != null) {
            Row(
                // The page leaves the space between two cards; a title gets a little more above it.
                Modifier.padding(top = AppLayout.SectionSpacing - AppLayout.CardSpacing, bottom = if (help == null) 10.dp else 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppSectionTitle(title, Modifier.weight(1f, fill = false))
                if (help != null) SettingHelpButton(title, stringResource(help))
            }
        }
        AppCard(padding = PaddingValues(vertical = 4.dp)) { content() }
        if (footer != null) SettingsFootnote(footer, Modifier.padding(top = 8.dp))
    }
}

/** The hairline between two rows, starting where the names start. */
@Composable
internal fun SettingsDivider(inset: Dp = SettingsTextInset) = HorizontalDivider(
    Modifier.padding(start = inset),
    thickness = 0.7.dp,
    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
)

/** The grey line under a row that says what the setting means. */
@Composable
internal fun SettingNote(text: String, modifier: Modifier = Modifier) = Text(
    text,
    fontSize = 13.sp,
    lineHeight = 18.sp,
    color = settingsGrey,
    modifier = modifier.padding(start = SettingsTextInset, end = AppLayout.CardPadding, bottom = 12.dp)
)

/** The grey text under a card. */
@Composable
internal fun SettingsFootnote(text: String, modifier: Modifier = Modifier) = Text(
    text,
    fontSize = 13.sp,
    lineHeight = 18.sp,
    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
    modifier = modifier.padding(horizontal = 4.dp)
)

@Composable
private fun SettingIcon(icon: ImageVector, color: Color) {
    Box(Modifier.size(IconColumn), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
    }
    Spacer(Modifier.width(IconGap))
}

/** Text of more than one line gets extra space above and below, so it doesn't crowd the dividers. */
private fun Modifier.roomForSeveralLines() = layout { measurable, constraints ->
    val text = measurable.measure(constraints)
    val oneLine = maxOf(HelpButtonSize.roundToPx(), 26.sp.roundToPx())
    val extra = if (text.height > oneLine) 6.dp.roundToPx() else 0
    layout(text.width, text.height + 2 * extra) { text.placeRelative(0, extra) }
}

/** Icon, name with its "i", an optional grey line under it, then whatever stands on the right. */
@Composable
internal fun SettingRowFrame(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color = AppColors.Calorie,
    leadingContent: (@Composable () -> Unit)? = null,
    labelColor: Color = Color.Unspecified,
    subtitle: String? = null,
    @StringRes help: Int? = null,
    /** More lines under [subtitle]. */
    below: @Composable () -> Unit = {},
    trailing: @Composable RowScope.() -> Unit
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = AppLayout.CardPadding, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingContent != null) {
            Box(Modifier.size(IconColumn), contentAlignment = Alignment.Center) { leadingContent() }
            Spacer(Modifier.width(IconGap))
        } else if (icon != null) {
            SettingIcon(icon, color)
        }
        Column(Modifier.weight(1f).roomForSeveralLines()) {
            SettingLabel(label, help, color = labelColor)
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, fontSize = 13.sp, lineHeight = 18.sp, color = settingsGrey)
            }
            below()
        }
        trailing()
    }
}

/**
 * A row that opens something, or only shows a value when [onClick] is null.
 * [labelColor] is for actions such as deleting; those pass `showArrow = false`.
 */
@Composable
internal fun SettingRow(
    label: String,
    value: String,
    icon: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    inlineMenu: Boolean = false,
    wrapValue: Boolean = false,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
    @StringRes help: Int? = null,
    color: Color = AppColors.Calorie,
    labelColor: Color = Color.Unspecified,
    subtitle: String? = null,
    enabled: Boolean = true,
    /** Shows a spinner in place of the arrow. */
    busy: Boolean = false,
    showArrow: Boolean = true,
    /** Stands in place of the arrow, such as a price or a status. */
    trailing: (@Composable () -> Unit)? = null,
    /** More lines under [subtitle]. */
    below: @Composable () -> Unit = {},
    onClick: (() -> Unit)?
) {
    // With large text the value goes under the name instead of squeezing it.
    val stacked = stacksForLargeText && value.isNotEmpty()
    SettingRowFrame(
        label = label,
        modifier = modifier
            .then(if (onClick != null) Modifier.clickable(enabled = enabled && !busy, onClick = onClick) else Modifier)
            .alpha(if (enabled) 1f else 0.45f),
        icon = icon,
        color = color,
        leadingContent = leadingContent,
        labelColor = labelColor,
        subtitle = if (stacked) listOfNotNull(value, subtitle).joinToString("\n") else subtitle,
        help = help,
        below = below
    ) {
        if (value.isNotEmpty() && !stacked) {
            // The name keeps its one line where it can; a long value is cut instead.
            val measurer = rememberTextMeasurer()
            val nameStyle = MaterialTheme.typography.bodyLarge
            val nameWidth = remember(measurer, label, nameStyle) { measurer.measure(label, nameStyle, maxLines = 1).size.width }
            Text(
                value,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Normal,
                color = settingsGrey,
                maxLines = if (wrapValue) 3 else 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.layout { measurable, constraints ->
                    val room = constraints.maxWidth
                    val taken = nameWidth + (if (help != null) HelpButtonSize else 0.dp).roundToPx() + 26.dp.roundToPx()
                    val valueWidth = (room - taken).coerceIn((room * 0.38f).toInt(), (room * 0.75f).toInt())
                    val result = measurable.measure(constraints.copy(maxWidth = valueWidth))
                    layout(result.width, result.height) { result.placeRelative(0, 0) }
                }.padding(start = 12.dp)
            )
        }
        if (busy) {
            SettingSpinner()
        } else if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        } else if (onClick != null && showArrow) {
            Icon(
                when {
                    inlineMenu -> Icons.Filled.UnfoldMore
                    expanded == true -> Icons.Filled.ExpandLess
                    expanded == false -> Icons.Filled.ExpandMore
                    else -> Icons.AutoMirrored.Filled.KeyboardArrowRight
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                modifier = Modifier.padding(start = 4.dp).size(if (inlineMenu) 18.dp else 20.dp)
            )
        }
    }
}

@Composable
internal fun ToggleRow(
    label: String,
    checked: Boolean,
    icon: ImageVector? = null,
    subtitle: String? = null,
    switchModifier: Modifier = Modifier,
    @StringRes help: Int? = null,
    color: Color = AppColors.Calorie,
    /** Shows a spinner beside the switch, which can't be changed meanwhile. */
    busy: Boolean = false,
    onChange: (Boolean) -> Unit
) {
    SettingRowFrame(label = label, icon = icon, color = color, subtitle = subtitle, help = help) {
        if (busy) SettingSpinner()
        Spacer(Modifier.width(12.dp))
        GlassSwitch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = switchModifier.semantics { contentDescription = label },
            enabled = !busy
        )
    }
}

@Composable
private fun SettingSpinner() = CircularProgressIndicator(
    Modifier.padding(start = 12.dp).size(20.dp),
    strokeWidth = 2.dp,
    color = AppColors.Calorie
)
