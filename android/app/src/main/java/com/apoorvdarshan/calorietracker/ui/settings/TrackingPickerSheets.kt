package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.MealSchedule
import com.apoorvdarshan.calorietracker.models.WaterQuickAddPresets
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextButton
import com.apoorvdarshan.calorietracker.ui.components.NumericWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.WheelPicker
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.clockTimePattern
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

private enum class MealBoundary {
    BREAKFAST, LUNCH, DINNER, SNACK
}

@Composable
internal fun MealTimesSheet(current: MealSchedule, onSave: (MealSchedule) -> Unit) {
    var schedule by remember(current) { mutableStateOf(current.validatedOrDefault()) }
    var editing by remember { mutableStateOf<MealBoundary?>(null) }
    val context = LocalContext.current
    val formatter = remember(context) { DateTimeFormatter.ofPattern(clockTimePattern(context)) }
    fun formattedTime(minutes: Int): String =
        LocalTime.of(minutes / 60, minutes % 60).format(formatter)

    val selectedBoundary = editing
    if (selectedBoundary == null) {
        Text(
            stringResource(R.string.settings_meal_times),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.settings_meal_times_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
        )
        Spacer(Modifier.height(16.dp))
        FudGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 18.dp,
            padding = 0.dp
        ) {
            Column {
                MealBoundary.values().forEachIndexed { index, boundary ->
                    SettingRow(
                        label = stringResource(boundary.labelRes()),
                        value = formattedTime(boundary.valueIn(schedule))
                    ) { editing = boundary }
                    if (index != MealBoundary.values().lastIndex) HorizontalDivider()
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.settings_meal_times_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
        )
        Spacer(Modifier.height(16.dp))
        GradientSaveButton { onSave(schedule) }
        FudGlassTextButton(
            text = stringResource(R.string.settings_restore_default_times),
            onClick = { schedule = MealSchedule.Default },
            modifier = Modifier.fillMaxWidth(),
            color = AppColors.Calorie
        )
        Spacer(Modifier.height(8.dp))
    } else {
        val allowed = selectedBoundary.allowedRange(schedule)
        var selectedMinutes by remember(selectedBoundary, schedule) {
            mutableIntStateOf(selectedBoundary.valueIn(schedule))
        }
        val options = remember(allowed, selectedMinutes) {
            ((allowed.first..allowed.last step 15).toList() + selectedMinutes)
                .filter { it in allowed }
                .distinct()
                .sorted()
        }
        val label = stringResource(selectedBoundary.labelRes())
        Text(
            stringResource(R.string.settings_meal_time_edit_format, label),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(16.dp))
        WheelPicker(
            items = options,
            selected = selectedMinutes,
            onSelect = { selectedMinutes = it },
            label = { formattedTime(it) }
        )
        Spacer(Modifier.height(16.dp))
        GradientSaveButton {
            schedule = selectedBoundary.updatedSchedule(schedule, selectedMinutes)
            editing = null
        }
        FudGlassTextButton(
            text = stringResource(R.string.action_cancel),
            onClick = { editing = null },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
        )
        Spacer(Modifier.height(8.dp))
    }
}

private fun MealBoundary.labelRes(): Int = when (this) {
    MealBoundary.BREAKFAST -> R.string.settings_breakfast_starts
    MealBoundary.LUNCH -> R.string.settings_lunch_starts
    MealBoundary.DINNER -> R.string.settings_dinner_starts
    MealBoundary.SNACK -> R.string.settings_late_snack_starts
}

private fun MealBoundary.valueIn(schedule: MealSchedule): Int = when (this) {
    MealBoundary.BREAKFAST -> schedule.breakfastStartMinutes
    MealBoundary.LUNCH -> schedule.lunchStartMinutes
    MealBoundary.DINNER -> schedule.dinnerStartMinutes
    MealBoundary.SNACK -> schedule.snackStartMinutes
}

private fun MealBoundary.allowedRange(schedule: MealSchedule): IntRange = when (this) {
    MealBoundary.BREAKFAST -> 0..(schedule.lunchStartMinutes - 15)
    MealBoundary.LUNCH -> (schedule.breakfastStartMinutes + 15)..(schedule.dinnerStartMinutes - 15)
    MealBoundary.DINNER -> (schedule.lunchStartMinutes + 15)..(schedule.snackStartMinutes - 15)
    MealBoundary.SNACK -> (schedule.dinnerStartMinutes + 15)..1439
}

private fun MealBoundary.updatedSchedule(schedule: MealSchedule, minutes: Int): MealSchedule = when (this) {
    MealBoundary.BREAKFAST -> schedule.copy(breakfastStartMinutes = minutes)
    MealBoundary.LUNCH -> schedule.copy(lunchStartMinutes = minutes)
    MealBoundary.DINNER -> schedule.copy(dinnerStartMinutes = minutes)
    MealBoundary.SNACK -> schedule.copy(snackStartMinutes = minutes)
}

@Composable
internal fun WaterGoalSheet(current: Int, unit: WaterUnit, onSave: (Int) -> Unit) {
    val initialGoal = if (unit == WaterUnit.MILLILITERS) {
        (((current.coerceIn(50, 10_000) + 25) / 50) * 50).coerceIn(50, 10_000)
    } else {
        (current / WaterUnit.MILLILITERS_PER_FLUID_OUNCE).roundToInt().coerceIn(2, 338)
    }
    var goal by remember(current) { mutableIntStateOf(initialGoal) }
    Text(stringResource(R.string.settings_water_goal), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(20.dp))
    NumericWheelPicker(
        value = goal,
        onValueChange = { goal = it },
        min = if (unit == WaterUnit.MILLILITERS) 50 else 2,
        max = if (unit == WaterUnit.MILLILITERS) 10_000 else 338,
        unit = unit.symbol,
        step = if (unit == WaterUnit.MILLILITERS) 50 else 1
    )
    Spacer(Modifier.height(8.dp))
    Text(
        if (unit == WaterUnit.MILLILITERS) stringResource(R.string.settings_water_goal_wheel_help)
        else stringResource(R.string.settings_water_goal_wheel_help_fl_oz),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    )
    Spacer(Modifier.height(16.dp))
    GradientSaveButton { onSave(unit.toMilliliters(goal.toDouble())) }
    Spacer(Modifier.height(8.dp))
}

@Composable
internal fun WaterQuickAddSheet(current: List<Int>, unit: WaterUnit, onSave: (List<Int>) -> Unit) {
    // Untouched fields keep their exact milliliters instead of round-tripping through fl oz.
    val originalTexts = remember(current, unit) { current.map { WaterQuickAddPresets.editingText(it, unit) } }
    var original by remember(current, unit) { mutableStateOf(current) }
    var baseline by remember(current, unit) { mutableStateOf(originalTexts) }
    var texts by remember(current, unit) { mutableStateOf(originalTexts) }
    val resolved = texts.mapIndexed { index, text ->
        if (text == baseline.getOrNull(index)) original.getOrNull(index)
        else WaterQuickAddPresets.millilitersFromEditingText(text, unit)
    }
    val maxAmount = unit.format(WaterQuickAddPresets.ValidRange.last)

    Text(stringResource(R.string.settings_water_quick_add), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(12.dp))
    texts.forEachIndexed { index, text ->
        val invalid = resolved[index] == null
        OutlinedTextField(
            value = text,
            onValueChange = { value ->
                texts = texts.toMutableList().also { it[index] = WaterQuickAddPresets.filteredInput(value, unit) }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .testTag("settings.water.quickAdd.$index"),
            label = { Text(stringResource(R.string.settings_water_quick_add_amount, index + 1)) },
            suffix = { Text(unit.symbol) },
            isError = invalid,
            supportingText = if (invalid) {
                { Text(stringResource(R.string.settings_water_quick_add_invalid, maxAmount)) }
            } else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (unit == WaterUnit.MILLILITERS) KeyboardType.Number else KeyboardType.Decimal
            )
        )
    }
    Spacer(Modifier.height(4.dp))
    Text(
        stringResource(R.string.settings_water_quick_add_footer),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    )
    Spacer(Modifier.height(16.dp))
    GradientSaveButton(enabled = resolved.all { it != null }) {
        onSave(resolved.filterNotNull())
    }
    TextButton(
        onClick = {
            val defaults = WaterQuickAddPresets.Defaults
            val defaultTexts = defaults.map { WaterQuickAddPresets.editingText(it, unit) }
            original = defaults
            baseline = defaultTexts
            texts = defaultTexts
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(stringResource(R.string.action_reset), color = MaterialTheme.colorScheme.error)
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
internal fun FastingGoalSheet(currentMinutes: Int, onSave: (Int) -> Unit) {
    var hours by remember(currentMinutes) { mutableIntStateOf((currentMinutes / 60).coerceIn(1, 168)) }
    Text(
        stringResource(R.string.settings_fasting_goal),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold
    )
    Spacer(Modifier.height(20.dp))
    NumericWheelPicker(
        value = hours,
        onValueChange = { hours = it },
        min = 1,
        max = 168,
        unit = stringResource(R.string.fasting_hours),
        step = 1
    )
    Spacer(Modifier.height(16.dp))
    GradientSaveButton { onSave(hours * 60) }
    Spacer(Modifier.height(8.dp))
}
