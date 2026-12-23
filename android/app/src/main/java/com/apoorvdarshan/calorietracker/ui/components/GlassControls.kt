package com.apoorvdarshan.calorietracker.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.launch

/**
 * The iPhone app's switch: a wide white knob that swells into clear glass under the finger, and can
 * be slid as well as tapped.
 */
@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val travel = with(LocalDensity.current) { (SwitchWidth - KnobWidth - KnobInset * 2).toPx() }
    val knob = remember { Animatable(if (checked) 1f else 0f) }
    var dragging by remember { mutableStateOf(false) }
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val lift = animateFloatAsState(if (pressed || dragging) 1f else 0f, spring(0.75f, 500f), label = "knob")
    LaunchedEffect(checked, dragging) {
        if (!dragging) knob.animateTo(if (checked) 1f else 0f, spring(0.8f, 450f))
    }
    fun change(to: Boolean) {
        haptic.performHapticFeedback(if (to) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        onCheckedChange?.invoke(to)
    }
    val on = AppColors.Calorie
    val off = if (isDark) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.12f)
    Box(
        modifier
            .then(
                if (onCheckedChange == null) Modifier
                else Modifier
                    .minimumInteractiveComponentSize()
                    .toggleable(checked, touches, null, enabled, Role.Switch, ::change)
                    .draggable(
                        rememberDraggableState { by ->
                            scope.launch { knob.snapTo((knob.value + (if (rtl) -by else by) / travel).coerceIn(0f, 1f)) }
                        },
                        Orientation.Horizontal,
                        enabled = enabled,
                        onDragStarted = { dragging = true },
                        onDragStopped = {
                            val to = knob.value > 0.5f
                            if (to != checked) change(to)
                            // Settle before letting go, so a slow save can't pull the knob back.
                            knob.animateTo(if (to) 1f else 0f, spring(0.8f, 450f))
                            dragging = false
                        }
                    )
            )
            .size(SwitchWidth, SwitchHeight)
            .alpha(if (enabled) 1f else 0.4f)
            .drawBehind {
                val at = knob.value
                drawRoundRect(off, cornerRadius = CornerRadius(size.height / 2), alpha = 1f - at)
                drawRoundRect(on, cornerRadius = CornerRadius(size.height / 2), alpha = at)
                val inset = KnobInset.toPx()
                val left = inset + travel * (if (rtl) 1f - at else at)
                drawKnob(Offset(left + KnobWidth.toPx() / 2, size.height / 2), Size(KnobWidth.toPx(), size.height - inset * 2), lift.value)
            }
    )
}

/** Solid white at rest; under the finger, larger and clear enough to see the track through. */
private fun DrawScope.drawKnob(center: Offset, rest: Size, lift: Float) {
    val size = Size(rest.width * (1f + 0.28f * lift), rest.height * (1f + 0.42f * lift))
    val at = center - Offset(size.width / 2, size.height / 2)
    val round = CornerRadius(size.height / 2)
    val pressed = lift.coerceIn(0f, 1f)
    // A soft shadow, a ring at a time: a real one would need a layer for each switch.
    for (ring in 3 downTo 1) {
        val grow = ring * 0.9.dp.toPx()
        drawRoundRect(
            Color.Black.copy(alpha = 0.05f), at - Offset(grow, grow - 0.8.dp.toPx()),
            Size(size.width + grow * 2, size.height + grow * 2), CornerRadius(size.height / 2 + grow)
        )
    }
    drawRoundRect(Color.White, at, size, round, alpha = 1f - 0.62f * pressed)
    if (pressed > 0f) drawRoundRect(Color.White, at, size, round, style = Stroke(1.dp.toPx()), alpha = 0.85f * pressed)
}

private val SwitchWidth = 60.dp
private val SwitchHeight = 28.dp
private val KnobWidth = 36.dp
private val KnobInset = 2.dp

/** The iPhone app's segmented control: a capsule whose thumb slides, and follows a finger. */
@Composable
fun <T> GlassSegmentedControl(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Drawn in place of the label, which is then what a screen reader says. */
    icon: (T) -> ImageVector? = { null }
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val track = if (isDark) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f) else Color(0xFFE5DAD3).copy(alpha = 0.88f)
    val thumbColor = if (isDark) Color.White.copy(alpha = 0.27f) else Color.White
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val index = options.indexOf(selected)
    // Read only while drawing, so the slide doesn't recompose the control.
    val thumb = remember { Animatable(index.coerceAtLeast(0).toFloat()) }
    var held by remember { mutableStateOf(false) }
    val lift = animateFloatAsState(if (held) 1f else 0f, spring(0.75f, 500f), label = "thumb")
    LaunchedEffect(index, held) { if (index >= 0 && !held) thumb.animateTo(index.toFloat(), spring(0.85f, 500f)) }
    val current by rememberUpdatedState(index)
    val pick by rememberUpdatedState(onSelect)
    Row(
        modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(track)
            .alpha(if (enabled) 1f else 0.4f)
            .then(
                if (!enabled) Modifier
                else Modifier.pointerInput(options, rtl) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                            ?: return@awaitEachGesture
                        // Only the thumb can be dragged, as on iPhone.
                        val width = size.width.toFloat() / options.size
                        fun slot(x: Float) = (x / width - 0.5f).let { if (rtl) options.size - 1 - it else it }.coerceIn(0f, options.size - 1f)
                        if (current < 0 || kotlin.math.abs(slot(down.position.x) - current) > 0.5f) return@awaitEachGesture
                        var over = current
                        held = true
                        try {
                            horizontalDrag(drag.id) { change ->
                                val at = slot(change.position.x)
                                scope.launch { thumb.snapTo(at) }
                                if (kotlin.math.round(at).toInt() != over) {
                                    over = kotlin.math.round(at).toInt()
                                    haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                }
                                change.consume()
                            }
                            if (over != current) pick(options[over])
                        } finally {
                            held = false
                        }
                    }
                }
            )
            .padding(2.dp)
            .drawBehind {
                if (index < 0) return@drawBehind
                val width = size.width / options.size
                val slot = if (rtl) options.size - 1 - thumb.value else thumb.value
                val grow = 1.5.dp.toPx() * lift.value
                val at = Offset(slot * width - grow, -grow)
                val area = Size(width + grow * 2, size.height + grow * 2)
                drawRoundRect(thumbColor, at, area, CornerRadius(area.height / 2))
                if (lift.value > 0f) {
                    drawRoundRect(
                        Color.White, at, area, CornerRadius(area.height / 2),
                        style = Stroke(1.dp.toPx()), alpha = 0.4f * lift.value.coerceIn(0f, 1f)
                    )
                }
            }
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val color by animateColorAsState(
                MaterialTheme.colorScheme.onSurface.copy(alpha = if (isSelected) 1f else 0.72f), label = "segment"
            )
            Box(
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .selectable(isSelected, enabled = enabled, role = Role.Tab, onClick = { onSelect(option) })
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                val image = icon(option)
                if (image != null) {
                    // No taller than a line of the labels beside it.
                    Icon(image, contentDescription = label(option), modifier = Modifier.size(18.dp), tint = color)
                } else {
                    Text(
                        label(option),
                        // A long word gets smaller before it is cut.
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = minOf(with(LocalDensity.current) { 10.dp.toSp() }.value, 13f).sp, maxFontSize = 13.sp, stepSize = 0.5.sp
                        ),
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = color
                    )
                }
            }
        }
    }
}
