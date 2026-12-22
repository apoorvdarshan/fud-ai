package com.apoorvdarshan.calorietracker.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Two units side by side, in the app's segmented control. */
@Composable
fun UnitToggle(
    leftLabel: String,
    rightLabel: String,
    isLeft: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    GlassSegmentedControl(
        options = listOf(true, false),
        selected = isLeft,
        label = { left -> if (left) leftLabel else rightLabel },
        onSelect = { left -> if (left != isLeft) onSelect(left) },
        modifier = modifier
    )
}
