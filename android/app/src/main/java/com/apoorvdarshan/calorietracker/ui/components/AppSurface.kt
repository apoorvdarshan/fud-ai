package com.apoorvdarshan.calorietracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.theme.AppThemeColor

// The building blocks every screen shares, so a card, a title or a button looks the same
// everywhere. iPhone has the same set in Views/AppSurface.swift.

object AppLayout {
    val SideMargin = 16.dp
    val CardCorner = 18.dp
    val CardPadding = 16.dp
    val CardSpacing = 14.dp
    val SectionSpacing = 24.dp
    val FieldCorner = 12.dp
    val ButtonCorner = 16.dp
}

/**
 * What a colour stands for, the same on every screen. Calories, protein and the other nutrients
 * keep the theme colour. For icons, bars and tints: most are too light for text.
 */
object AppMeaning {
    val Food: Color @Composable get() = pick(0xFF34C759, 0xFF30D158)
    val EnergyBurn: Color @Composable get() = pick(0xFFFF9500, 0xFFFF9F0A)
    val Water: Color @Composable get() = pick(0xFF007AFF, 0xFF0A84FF)
    val Fasting: Color @Composable get() = pick(0xFF5856D6, 0xFF7D7AFF)
    val Body: Color @Composable get() = pick(0xFF30B0C7, 0xFF40C8E0)
    val Warning: Color @Composable get() = pick(0xFFFF9500, 0xFFFF9F0A)

    @Composable
    private fun pick(light: Long, dark: Long): Color =
        Color(if (MaterialTheme.colorScheme.background.luminance() < 0.5f) dark else light)
}

/** Text on the theme colour: dark on the pale themes. */
val AppColors.OnCalorie: Color
    get() = when (ThemeColor) {
        AppThemeColor.YELLOW, AppThemeColor.LIME, AppThemeColor.SKY_CYAN,
        AppThemeColor.BABY_PINK, AppThemeColor.LAVENDER, AppThemeColor.MINT -> Color.Black.copy(alpha = 0.88f)
        else -> Color.White
    }

/** At these text sizes a line of two or three things is laid out below each other. */
internal val stacksForLargeText: Boolean @Composable get() = LocalDensity.current.fontScale > 1.3f

// -- Cards ------------------------------------------------------------------------------

/**
 * The app's card: card colour, 18 corners, no border and no shadow. Only something the person
 * picked gets a border and a tint.
 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(AppLayout.CardPadding),
    selected: Boolean = false,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(AppLayout.CardCorner)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .then(
                if (selected) {
                    Modifier.background(AppColors.Calorie.copy(alpha = 0.1f)).border(1.5.dp, AppColors.Calorie, shape)
                } else {
                    Modifier
                }
            )
            .padding(padding),
        verticalArrangement = verticalArrangement,
        content = content
    )
}

/** The title above a group of cards. */
@Composable
fun AppSectionTitle(text: String, modifier: Modifier = Modifier) = Text(
    text = text,
    modifier = modifier.semantics { heading() },
    fontSize = 20.sp,
    lineHeight = 26.sp,
    fontWeight = FontWeight.Bold,
    color = MaterialTheme.colorScheme.onBackground
)

/** A card's title with its main number on the right. They stack when the text is large. */
@Composable
fun AppCardHeader(
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    tint: Color = AppColors.Calorie
) {
    val name = @Composable { nameModifier: Modifier ->
        Text(
            title,
            modifier = nameModifier.semantics { heading() },
            fontSize = 17.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
    val number = @Composable {
        if (value != null) {
            Text(
                value,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                color = tint
            )
        }
    }
    if (stacksForLargeText) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            name(Modifier)
            number()
        }
    } else {
        Row(
            modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            name(Modifier.weight(1f))
            number()
        }
    }
}

// -- Rows -------------------------------------------------------------------------------

/** A small icon on a tint of its own colour. */
@Composable
fun AppIconTile(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    color: Color = AppColors.Calorie,
    size: Dp = 36.dp
) {
    // Grows with the text, but not so far that it pushes the text away.
    val side = size * LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    Box(
        modifier
            .size(side)
            .clip(RoundedCornerShape(side * 0.3f))
            .background(color.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(side * 0.54f), tint = color)
    }
}

/** Icon, title, an optional grey line, and whatever stands on the right. */
@Composable
fun AppRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color = AppColors.Calorie,
    subtitle: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) AppIconTile(icon, color = color)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) {
                Text(
                    subtitle,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing?.invoke(this)
    }
}

/** A filter or a choice among a few. */
@Composable
fun AppChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color = AppColors.Calorie
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier
                .heightIn(min = 40.dp)
                .clip(CircleShape)
                .background(if (selected) AppColors.Calorie else MaterialTheme.colorScheme.surface)
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (selected) AppColors.OnCalorie else color
                )
            }
            Text(
                text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                color = if (selected) AppColors.OnCalorie else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/** A short state such as "Ready" or "Saved": a coloured mark and plain text on a tint of that colour. */
@Composable
fun AppStatusTag(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color = AppMeaning.Food
) {
    Row(
        modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp), tint = color)
        Text(
            text,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

// -- Buttons ----------------------------------------------------------------------------

/** The one main button of a screen. */
@Composable
fun AppPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Shows a spinner instead of the text and ignores taps. */
    busy: Boolean = false,
    icon: ImageVector? = null
) {
    val active = enabled || busy
    AppButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled && !busy,
        busy = busy,
        icon = icon,
        fill = AppColors.Calorie,
        content = AppColors.OnCalorie,
        // Faded white on faded pink can't be read, so a disabled button turns grey instead.
        disabledFill = if (active) AppColors.Calorie else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f),
        disabledContent = if (active) AppColors.OnCalorie else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** A second button next to or under the main one. */
@Composable
fun AppSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    tint: Color = AppColors.Calorie
) = AppButton(
    text = text,
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    busy = false,
    icon = icon,
    fill = tint.copy(alpha = 0.12f),
    content = tint,
    disabledFill = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f),
    disabledContent = MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
private fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    busy: Boolean,
    icon: ImageVector?,
    fill: Color,
    content: Color,
    disabledFill: Color,
    disabledContent: Color
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(AppLayout.ButtonCorner),
        colors = ButtonDefaults.buttonColors(
            containerColor = fill,
            contentColor = content,
            disabledContainerColor = disabledFill,
            disabledContentColor = disabledContent
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        modifier = modifier.fillMaxWidth().heightIn(min = 54.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Row(
                Modifier.alpha(if (busy) 0f else 1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    text,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
            }
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = content, strokeWidth = 2.5.dp)
        }
    }
}

// -- Nothing here yet -------------------------------------------------------------------

/** What a screen or a card shows before there is anything in it. */
@Composable
fun AppEmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    color: Color = AppColors.Calorie,
    message: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppIconTile(icon, color = color, size = 56.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                title,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (message != null) {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (actionText != null && onAction != null) {
            AppSecondaryButton(actionText, onAction, Modifier.widthIn(max = 260.dp))
        }
    }
}
