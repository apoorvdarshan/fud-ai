package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.components.WheelPicker
import kotlin.math.abs
import kotlinx.coroutines.flow.first

/**
 * Wheel-picker sheet for a single macro / calorie target. Mirrors iOS
 * NutritionPickerSheet: title, a wheel stepped at the requested step, Save, and
 * "Reset to Auto-balance" when the macro is currently pinned.
 */
@Composable
fun NutritionPickerSheet(
    label: String,
    unit: String,
    currentValue: Int,
    range: IntRange,
    step: Int,
    onSave: (Int) -> Unit,
    onResetToAuto: (() -> Unit)? = null,
    resetLabel: String? = null,
    // Live wheel-selection reporter, for hosts that need the current value
    // before Save (e.g. to convert it when a unit switcher flips).
    onValueChange: ((Int) -> Unit)? = null,
    allowCustomValue: Boolean = false,
    guidanceUpperLimit: Int? = null,
    customValueDetail: ((Int) -> String?)? = null
) {
    val items = remember(range, step) { (range.first..range.last step step).toList() }
    val snapped = (currentValue / step) * step
    val initial = snapped.coerceIn(range.first, range.last).let { v ->
        items.minByOrNull { abs(it - v) } ?: items.first()
    }
    var selected by remember(initial) { mutableStateOf(initial) }
    val isPresetValue = currentValue in range && (currentValue - range.first) % step == 0
    var customMode by remember(currentValue, range, step, allowCustomValue) {
        mutableStateOf(allowCustomValue && !isPresetValue)
    }
    var customText by remember(currentValue) { mutableStateOf(currentValue.toString()) }
    val customValue = customText.toIntOrNull()
        ?.takeIf { it in 0..OptionalNutrientGoals.MaximumCustomGoal }
    val valueToSave = if (customMode) customValue else selected

    WheelSheet(
        title = label,
        canSave = valueToSave != null,
        onSave = { valueToSave?.let(onSave) },
        extra = {
            if (allowCustomValue) {
                SettingsTextButton(
                    stringResource(if (customMode) R.string.nutrient_use_preset_wheel else R.string.nutrient_custom_amount)
                ) {
                    customMode = !customMode
                    if (customMode) customText = selected.toString()
                }
            }
            if (onResetToAuto != null) {
                SettingsTextButton(resetLabel ?: stringResource(R.string.settings_reset_autobalance), onClick = onResetToAuto)
            }
        }
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = if (customMode) 12.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            if (customMode) {
                FudGlassTextField(
                    value = customText,
                    onValueChange = { value -> customText = value.filter(Char::isDigit).take(7) },
                    modifier = Modifier.weight(1f),
                    placeholder = "0",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            } else {
                WheelPicker(
                    items = items,
                    selected = selected,
                    onSelect = { selected = it; onValueChange?.invoke(it) },
                    modifier = Modifier.width(120.dp)
                )
            }
            Text(unit, style = MaterialTheme.typography.titleMedium, color = settingsGrey)
        }
        if (customMode) {
            customValue?.let { value -> customValueDetail?.invoke(value) }?.let { CustomValueNote(it) }
            if (customValue == null) {
                CustomValueNote(stringResource(R.string.nutrient_custom_invalid))
            } else if (guidanceUpperLimit != null && customValue > guidanceUpperLimit) {
                CustomValueNote(stringResource(R.string.nutrient_custom_upper_warning), warning = true)
            }
        }
    }
}

@Composable
private fun CustomValueNote(text: String, warning: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (warning) Icon(Icons.Outlined.Warning, null, Modifier.size(18.dp), tint = AppMeaning.Warning)
        Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = if (warning) MaterialTheme.colorScheme.onSurface else settingsGrey)
    }
}
