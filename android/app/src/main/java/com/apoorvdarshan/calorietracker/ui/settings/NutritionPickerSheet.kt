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
import com.apoorvdarshan.calorietracker.models.NutrientAmount
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.components.WheelPicker
import kotlin.math.abs
import kotlin.math.roundToInt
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
    /** All values are times this: with 10, 12 is shown and typed as 1.2. */
    scale: Int = 1,
    guidanceUpperLimit: Int? = null,
    customValueDetail: ((Int) -> String?)? = null
) {
    fun text(value: Int): String =
        if (scale == 1) value.toString() else NutrientAmount.editText(value / scale.toDouble())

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
    var customText by remember(currentValue) { mutableStateOf(text(currentValue)) }
    val customValue = (if (scale == 1) customText.toIntOrNull() else scaledGoal(customText, scale))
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
                    if (customMode) customText = text(selected)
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
                    onValueChange = { value ->
                        customText = value.filter { it.isDigit() || (scale > 1 && it in DECIMAL_SEPARATORS) }.take(7)
                    },
                    modifier = Modifier.weight(1f),
                    placeholder = "0",
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (scale == 1) KeyboardType.Number else KeyboardType.Decimal
                    )
                )
            } else {
                WheelPicker(
                    items = items,
                    selected = selected,
                    onSelect = { selected = it; onValueChange?.invoke(it) },
                    modifier = Modifier.width(120.dp),
                    label = ::text
                )
            }
            Text(unit, style = MaterialTheme.typography.titleMedium, color = settingsGrey)
        }
        if (customMode) {
            customValue?.let { value -> customValueDetail?.invoke(value) }?.let { CustomValueNote(it) }
            if (customValue == null) {
                CustomValueNote(
                    stringResource(
                        if (scale == 1) R.string.nutrient_custom_invalid else R.string.nutrient_custom_invalid_tenths
                    )
                )
            } else if (guidanceUpperLimit != null && customValue > guidanceUpperLimit) {
                CustomValueNote(stringResource(R.string.nutrient_custom_upper_warning), warning = true)
            }
        }
    }
}

private const val DECIMAL_SEPARATORS = ".,٫"

/** A typed goal such as "1.2" or "1,2" the way it is saved, times [scale]; null when it is no number. */
internal fun scaledGoal(text: String, scale: Int): Int? = NutrientAmount.parse(text)?.let { (it * scale).roundToInt() }

@Composable
private fun CustomValueNote(text: String, warning: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (warning) Icon(Icons.Outlined.Warning, null, Modifier.size(18.dp), tint = AppMeaning.Warning)
        Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = if (warning) MaterialTheme.colorScheme.onSurface else settingsGrey)
    }
}
