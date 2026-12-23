package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.components.energyUnitLabel
import kotlinx.coroutines.launch

@Composable
internal fun CalorieRangeSettings(prefs: PreferencesStore) {
    val range by prefs.calorieDisplayRange.collectAsState(initial = 0 to 0)
    val unit = LocalEnergyUnit.current
    val unitLabel = energyUnitLabel()
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var lower by remember { mutableStateOf("") }
    var upper by remember { mutableStateOf("") }
    val title = stringResource(R.string.optional_calorie_range)
    val summary = if (range == (0 to 0)) stringResource(R.string.settings_not_set) else
        (if (range.first == 0) "—" else energyText(range.first)) + " – " +
            (if (range.second == 0) "—" else energyText(range.second))
    SettingRow(title, summary, icon = Icons.Outlined.SwapVert, wrapValue = true) {
        lower = range.first.takeIf { it > 0 }?.let { unit.displayValue(it).toString() }.orEmpty()
        upper = range.second.takeIf { it > 0 }?.let { unit.displayValue(it).toString() }.orEmpty()
        editing = true
    }
    if (editing) {
        // kJ display needs six digits: 99,999 kcal reopens as 418,396 kJ.
        val digitLimit = if (unit == EnergyUnit.KJ) 6 else 5
        val floor = calorieBound(lower, digitLimit)
        val ceiling = calorieBound(upper, digitLimit)
        val floorKcal = floor?.let { calorieStoredKcal(it, unit) }
        val ceilingKcal = ceiling?.let { calorieStoredKcal(it, unit) }
        // The six-digit kJ editor can reach values the storage cap cannot accept, so
        // validate the converted kcal before enabling Save.
        val valid = floor != null && ceiling != null && floorKcal != null && ceilingKcal != null &&
            (floorKcal == 0 || ceilingKcal == 0 || floorKcal <= ceilingKcal) &&
            floorKcal <= MAX_STORED_RANGE_KCAL && ceilingKcal <= MAX_STORED_RANGE_KCAL
        GlassAlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(lower, { lower = it }, label = { Text(stringResource(R.string.calorie_floor, unitLabel)) },
                        singleLine = true, shape = RoundedCornerShape(AppLayout.FieldCorner), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(upper, { upper = it }, label = { Text(stringResource(R.string.calorie_ceiling, unitLabel)) },
                        singleLine = true, shape = RoundedCornerShape(AppLayout.FieldCorner), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Text(stringResource(R.string.calorie_range_hint), fontSize = 13.sp, lineHeight = 18.sp)
                }
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    if (floor != null && ceiling != null) scope.launch {
                        prefs.setCalorieDisplayRange(
                            calorieStoredKcal(floor, unit),
                            calorieStoredKcal(ceiling, unit)
                        )
                        editing = false
                    }
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
}

/** The range is edited in the user's display unit but stored in kcal. */
internal fun calorieStoredKcal(displayed: Int, unit: EnergyUnit): Int =
    if (displayed == 0) 0 else unit.toKcal(displayed.toDouble())

/** Mirrors the stored cap PreferencesStore.setCalorieDisplayRange requires. */
internal const val MAX_STORED_RANGE_KCAL = 99_999

internal fun calorieBound(text: String, maxDigits: Int = 5): Int? = when {
    text.isEmpty() -> 0
    text.length > maxDigits || text.any { it.digitToIntOrNull() == null } -> null
    else -> text.map { it.digitToInt() }.joinToString("").toIntOrNull()?.takeIf { it > 0 }
}
