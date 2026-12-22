package com.apoorvdarshan.calorietracker.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

private val MenuCorner = 24.dp
private val AlertCorner = 32.dp

/** The app's pop-up menu, in the iPhone app's glass. */
@Composable
fun GlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val backdrop = windowGlassBackdrop()
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(MenuCorner),
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        // Composed inside the menu, so the glass knows where the menu's own window is.
        modifier = Modifier.composed { liquidGlass(backdrop, MenuCorner, fillsWindow = true) }.then(modifier),
        content = content
    )
}

/** Dims the page a little behind an alert, as iOS does; Android's own dimming hides the glass. */
@Composable
internal fun GlassDialogDim() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { window?.setDimAmount(0.38f) }
}

/**
 * The app's alert, in the iPhone app's glass. Takes what Material's AlertDialog takes; every button
 * becomes a capsule, side by side when they fit and stacked when they don't.
 */
@Composable
fun GlassAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties()
) {
    val backdrop = windowGlassBackdrop()
    val scheme = MaterialTheme.colorScheme
    Dialog(onDismissRequest, properties) {
        GlassDialogDim()
        Column(
            modifier
                .widthIn(min = 280.dp, max = 400.dp)
                .fillMaxWidth()
                .liquidGlass(backdrop, AlertCorner, blur = 24.dp)
                .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 16.dp)
        ) {
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                if (title != null) {
                    Box(Modifier.padding(horizontal = 8.dp)) {
                        ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 18.sp), title)
                    }
                    if (text != null) Spacer(Modifier.height(8.dp))
                }
                if (text != null) {
                    Box(Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)) {
                        CompositionLocalProvider(LocalContentColor provides scheme.onSurface.copy(alpha = 0.78f)) {
                            ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp), text)
                        }
                    }
                }
            }
            GlassAlertButtons(Modifier.padding(top = 20.dp)) {
                // Cancel is plain; only the action carries the accent color.
                if (dismissButton != null) {
                    MaterialTheme(colorScheme = scheme.copy(primary = scheme.onSurface), content = dismissButton)
                }
                confirmButton()
            }
        }
    }
}

/** Lays its buttons out as equal capsules in a row, or stacked with the main action on top. */
@Composable
internal fun GlassAlertButtons(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var capsules by remember { mutableStateOf(emptyList<Rect>()) }
    val fill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    Layout(
        content = content,
        modifier = modifier
            .fillMaxWidth()
            .drawBehind { capsules.forEach { drawRoundRect(fill, it.topLeft, it.size, CornerRadius(it.height / 2)) } }
    ) { buttons, constraints ->
        if (buttons.isEmpty()) {
            capsules = emptyList()
            return@Layout layout(constraints.maxWidth, 0) {}
        }
        val gap: Int = AlertButtonGap.roundToPx()
        val tall: Int = AlertButtonHeight.roundToPx()
        val width = constraints.maxWidth
        val share = (width - gap * (buttons.size - 1)) / buttons.size
        val sideBySide = buttons.size <= 2 && buttons.all { it.maxIntrinsicWidth(tall) <= share }
        val each = if (sideBySide) share else width
        val placed = buttons.map { it.measure(Constraints(minWidth = each, maxWidth = each, minHeight = tall)) }
        val height = if (sideBySide) placed.maxOf { it.height } else placed.sumOf { it.height } + gap * (placed.size - 1)
        val rects = mutableListOf<Rect>()
        layout(width, height) {
            var at = 0
            (if (sideBySide) placed else placed.reversed()).forEach { button ->
                val x = if (!sideBySide) 0 else if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) width - at - button.width else at
                val y = if (sideBySide) 0 else at
                button.place(x, y)
                rects += Rect(x.toFloat(), y.toFloat(), (x + button.width).toFloat(), (y + button.height).toFloat())
                at += (if (sideBySide) button.width else button.height) + gap
            }
            if (rects != capsules) capsules = rects
        }
    }
}

private val AlertButtonGap: Dp = 8.dp
private val AlertButtonHeight: Dp = 48.dp
