package com.apoorvdarshan.calorietracker.ui.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.AppPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

/** Sizes every onboarding page shares. */
internal object OnboardingLayout {
    val SideMargin = 24.dp
    val ContentWidth = 560.dp
    val CardCorner = 18.dp
    val CardPadding = 16.dp
    val Spacing = 12.dp
    val TopBarHeight = 52.dp

    /** Kept free under the main button on every page, so it never moves when a page has a
     *  quiet button there. */
    val QuietSlot = 48.dp
}

/** Text that supports what is next to it. */
@Composable
internal fun secondaryColor(): Color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)

/** The one content column: 24 at the sides and never wider than 560. */
internal fun Modifier.onboardingColumn(): Modifier = this
    .fillMaxWidth()
    .wrapContentWidth()
    .widthIn(max = OnboardingLayout.ContentWidth + OnboardingLayout.SideMargin * 2)
    .fillMaxWidth()
    .padding(horizontal = OnboardingLayout.SideMargin)

// -- Buttons ----------------------------------------------------------------------------

/** The main button of every onboarding page and of the paywall. */
@Composable
internal fun OnboardingPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Shows a spinner instead of the text and ignores taps. */
    busy: Boolean = false
) = AppPrimaryButton(text, onClick, modifier, enabled, busy)

/** The text button under the main one. */
@Composable
internal fun OnboardingQuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = secondaryColor()
) {
    TextButton(onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = OnboardingLayout.QuietSlot)) {
        Text(text, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/** A second action inside a card, in the accent color on its own tint. */
@Composable
internal fun OnboardingTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AppColors.Calorie.copy(alpha = 0.12f),
            contentColor = AppColors.Calorie,
            disabledContainerColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f),
            disabledContentColor = secondaryColor()
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/**
 * The bottom of a page: something above the button when the page needs it, the main button, and
 * a slot under it that keeps its height even when it's empty.
 */
@Composable
internal fun OnboardingFooter(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    accessory: (@Composable () -> Unit)? = null,
    quiet: (@Composable () -> Unit)? = null
) {
    Column(Modifier.onboardingColumn().padding(top = 12.dp)) {
        if (accessory != null) {
            accessory()
            Spacer(Modifier.height(12.dp))
        }
        OnboardingPrimaryButton(text = text, onClick = onClick, enabled = enabled)
        Box(
            Modifier.fillMaxWidth().padding(top = 2.dp).heightIn(min = OnboardingLayout.QuietSlot),
            contentAlignment = Alignment.Center
        ) { quiet?.invoke() }
    }
}

// -- Page -------------------------------------------------------------------------------

/** Header, scrolling content and a pinned bottom. Everything scrolls once it doesn't fit, so
 *  large text is never cut. */
@Composable
internal fun OnboardingPage(
    title: String,
    subtitle: String,
    footer: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().semantics { paneTitle = title.onOneLine() }) {
        Column(
            Modifier
                .weight(1f)
                .fadingEdges()
                .verticalScroll(rememberScrollState())
                .onboardingColumn()
                .padding(vertical = EDGE_FADE)
        ) {
            OnboardingHeader(title, subtitle)
            Spacer(Modifier.height(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(OnboardingLayout.Spacing), content = content)
        }
        footer()
    }
}

private val EDGE_FADE = 16.dp

/** Fades scrolled content out under the progress bar and above the button, instead of cutting it. */
internal fun Modifier.fadingEdges(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val edge = (EDGE_FADE.toPx() / size.height).coerceAtMost(0.5f)
        drawRect(
            Brush.verticalGradient(0f to Color.Transparent, edge to Color.Black, 1f - edge to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn
        )
    }

@Composable
internal fun OnboardingHeader(title: String, subtitle: String) {
    // The titles carry a hand-made line break. Once a line doesn't fit, it would leave a stub,
    // so the text then flows by itself.
    val lines = title.count { it == '\n' } + 1
    var flows by remember(title) { mutableStateOf(false) }
    Text(
        if (flows) title.onOneLine() else title,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold,
        onTextLayout = { if (it.lineCount > lines) flows = true },
        modifier = Modifier.fillMaxWidth().semantics { heading() }
    )
    Spacer(Modifier.height(8.dp))
    Text(
        subtitle.onOneLine(),
        style = MaterialTheme.typography.bodyLarge,
        color = secondaryColor(),
        modifier = Modifier.fillMaxWidth()
    )
}

/** Without the hand-made line breaks. Chinese and Japanese put no space between words. */
internal fun String.onOneLine(): String = replace(Regex("\\s*\n\\s*")) { match ->
    val before = getOrNull(match.range.first - 1)
    if (before != null && before.code in 0x3000..0x9FFF) "" else " "
}

/** Back and the progress bar. Without a way back the space stays, so nothing jumps. */
@Composable
internal fun OnboardingTopBar(progress: Float, onBack: (() -> Unit)?, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(progress, tween(300), label = "onboarding_progress")
    Row(
        modifier
            .fillMaxWidth()
            .wrapContentWidth()
            .widthIn(max = OnboardingLayout.ContentWidth + OnboardingLayout.SideMargin * 2)
            .fillMaxWidth()
            .height(OnboardingLayout.TopBarHeight)
            .padding(start = 8.dp, end = OnboardingLayout.SideMargin),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.onboarding_back),
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(32.dp)
                )
            }
        } else {
            Spacer(Modifier.size(48.dp))
        }
        Spacer(Modifier.width(4.dp))
        val bar = RoundedCornerShape(2.dp)
        Box(
            Modifier
                .weight(1f)
                .height(4.dp)
                .clip(bar)
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f))
                .clearAndSetSemantics { }
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(shown).clip(bar).background(AppColors.Calorie))
        }
    }
}

// -- Cards ------------------------------------------------------------------------------

/** The app's card. A selected one gets the accent outline and a light tint of it. */
@Composable
internal fun OnboardingCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    padding: Dp = OnboardingLayout.CardPadding,
    /** Clicks and semantics, clipped to the card's corners. */
    interaction: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(OnboardingLayout.CardCorner)
    val tint by animateColorAsState(AppColors.Calorie.copy(alpha = if (selected) 0.08f else 0f), label = "card_tint")
    val outline by animateColorAsState(AppColors.Calorie.copy(alpha = if (selected) 1f else 0.09f), label = "card_outline")
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .background(tint)
            .border(if (selected) 1.5.dp else 0.75.dp, outline, shape)
            .then(interaction)
            .padding(padding),
        content = content
    )
}

@Composable
internal fun OnboardingCardLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, color = secondaryColor(), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, modifier = modifier)
}

/** Small label over something that is chosen in place, such as a wheel. */
@Composable
internal fun OnboardingLabeledCard(label: String, content: @Composable ColumnScope.() -> Unit) {
    OnboardingCard {
        OnboardingCardLabel(label)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

// -- Choices ----------------------------------------------------------------------------

/** Makes something one of several choices, with the app's light tick when it changes. */
@Composable
private fun Modifier.choice(selected: Boolean, enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    return selectable(selected = selected, enabled = enabled, role = Role.RadioButton) {
        if (!selected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onClick()
    }
}

@Composable
internal fun OnboardingCheckmark(checked: Boolean, modifier: Modifier = Modifier) {
    Icon(
        if (checked) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
        contentDescription = null,
        tint = if (checked) AppColors.Calorie else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.2f),
        modifier = modifier.size(24.dp)
    )
}

/** A full-width choice: icon, title, optional text, check mark. */
@Composable
internal fun OnboardingChoiceCard(
    icon: ImageVector,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    detail: String? = null,
    /** A second line that only the selected card shows. */
    selectedDetail: String? = null,
    /** Less height, for a long list. */
    compact: Boolean = false,
    /** A word in the accent color after the title. */
    badge: String? = null,
    /** Without it the card can't be picked; its text stays readable, to say why. */
    enabled: Boolean = true
) {
    val strength = if (enabled) 1f else 0.45f
    OnboardingCard(selected = selected, padding = 0.dp, interaction = Modifier.choice(selected, enabled, onClick)) {
        Row(
            Modifier.padding(horizontal = OnboardingLayout.CardPadding, vertical = if (compact) 11.dp else OnboardingLayout.CardPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) AppColors.Calorie else secondaryColor(),
                modifier = Modifier.size(26.dp).alpha(strength)
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        title,
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.alpha(strength)
                    )
                    if (badge != null) OnboardingBadge(badge)
                }
                if (detail != null) {
                    Text(detail, fontSize = 13.sp, lineHeight = 18.sp, color = secondaryColor())
                }
                if (selected && selectedDetail != null) {
                    Text(selectedDetail, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, color = AppColors.Calorie)
                }
            }
            Spacer(Modifier.width(12.dp))
            OnboardingCheckmark(selected, Modifier.alpha(strength))
        }
    }
}

@Composable
private fun OnboardingBadge(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = AppColors.OnCalorie,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(AppColors.Calorie)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

/** One of two or three choices side by side, icon above the name. */
@Composable
internal fun OnboardingTile(
    icon: ImageVector,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    iconSize: Dp = 26.dp,
    minHeight: Dp = 104.dp
) {
    OnboardingCard(
        modifier = modifier.fillMaxHeight(),
        selected = selected,
        padding = 10.dp,
        interaction = Modifier.choice(selected, onClick = onClick)
    ) {
        Column(
            Modifier.fillMaxWidth().weight(1f).heightIn(min = minHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) AppColors.Calorie else secondaryColor(),
                modifier = Modifier.size(iconSize)
            )
            Spacer(Modifier.height(8.dp))
            if (detail == null) {
                Text(title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            } else {
                OnboardingFittedLabel(title, maxSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(detail, fontSize = 13.sp, lineHeight = 18.sp, color = secondaryColor(), textAlign = TextAlign.Center)
            }
        }
    }
}

/** The name in a narrow column. It gets smaller before a long one, such as "Kohlenhydrate",
 *  would break inside the word. */
@Composable
internal fun OnboardingFittedLabel(
    text: String,
    maxSize: TextUnit,
    fontWeight: FontWeight = FontWeight.Normal,
    color: Color = Color.Unspecified
) {
    Text(
        text,
        autoSize = TextAutoSize.StepBased(8.sp, maxSize, 0.5.sp),
        lineHeight = 18.sp,
        fontWeight = fontWeight,
        color = color,
        textAlign = TextAlign.Center,
        maxLines = 1
    )
}

// -- Rows and notes ---------------------------------------------------------------------

/** An icon and a line of text; several of them sit inside one card. */
@Composable
internal fun OnboardingFeatureRow(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** A calm note with an icon: a rule that isn't met, or a caution. */
@Composable
internal fun OnboardingNotice(text: String, title: String? = null) {
    val orange = Color(0xFFFF9500)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OnboardingLayout.CardCorner))
            .background(orange.copy(alpha = 0.12f))
            .padding(14.dp)
            .semantics(mergeDescendants = true) { }
    ) {
        Icon(Icons.Filled.Warning, contentDescription = null, tint = orange, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (title == null) MaterialTheme.colorScheme.onBackground else secondaryColor()
            )
        }
    }
}

/** Label on one side, value on the other. The value moves below when both don't fit. */
@Composable
internal fun OnboardingValueRow(label: String, value: String) {
    FlowRow(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = secondaryColor(), modifier = Modifier.padding(end = 12.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
