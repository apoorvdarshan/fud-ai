package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.DateWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.DecimalWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.FeetInchesWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.NumericWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.SplitDecimalWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.UnitToggle
import com.apoorvdarshan.calorietracker.ui.components.WEIGHT_WHEEL_LBS_PER_KG
import com.apoorvdarshan.calorietracker.ui.components.weightWheelsKg
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first

@Composable
internal fun HeightSheet(current: Int, useMetric: Boolean, onUnitChange: (Boolean) -> Unit, onSave: (Int) -> Unit) {
    var cm by remember(current) { mutableStateOf(current) }
    var metric by remember { mutableStateOf(useMetric) }
    WheelSheet(
        title = stringResource(R.string.sheet_height),
        onSave = { onSave(cm) },
        header = {
            UnitToggle(stringResource(R.string.unit_cm), stringResource(R.string.unit_ft_in), metric, { metric = it; onUnitChange(it) }, Modifier.fillMaxWidth())
        }
    ) {
        if (metric) NumericWheelPicker(cm, { cm = it }, 100, 250, stringResource(R.string.unit_cm))
        else FeetInchesWheelPicker(cm, { cm = it })
    }
}

/** The whole-number rows of the weight sheet's wheels. Each has tenths .0 to .9 beside it. */
private val WEIGHT_SHEET_KG_ROWS = 30..250
private val WEIGHT_SHEET_LB_ROWS = 66..551

@Composable
internal fun WeightSheet(titleText: String, current: Double, useMetric: Boolean, onUnitChange: (Boolean) -> Unit, onSave: (Double) -> Unit) {
    var kg by remember(current) { mutableStateOf(current) }
    var metric by remember { mutableStateOf(useMetric) }
    WheelSheet(
        title = titleText,
        // The number on the wheels, not the weight they opened on: a target shown as 80.2 kg must
        // not be checked and saved as the 80.16 kg behind it.
        onSave = { onSave(weightWheelsKg(kg, metric, WEIGHT_SHEET_KG_ROWS, WEIGHT_SHEET_LB_ROWS)) },
        header = {
            UnitToggle(stringResource(R.string.unit_kg), stringResource(R.string.unit_lbs), metric, { metric = it; onUnitChange(it) }, Modifier.fillMaxWidth())
        }
    ) {
        if (metric) {
            SplitDecimalWheelPicker(kg, { kg = it }, WEIGHT_SHEET_KG_ROWS.first, WEIGHT_SHEET_KG_ROWS.last, stringResource(R.string.unit_kg))
        } else {
            SplitDecimalWheelPicker(
                kg * WEIGHT_WHEEL_LBS_PER_KG,
                { lbs -> kg = lbs / WEIGHT_WHEEL_LBS_PER_KG },
                WEIGHT_SHEET_LB_ROWS.first,
                WEIGHT_SHEET_LB_ROWS.last,
                stringResource(R.string.unit_lbs)
            )
        }
    }
}

@Composable
internal fun bodyFatPercentLabel(fraction: Double): String =
    java.text.NumberFormat.getPercentInstance(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]).apply {
        maximumFractionDigits = 1
    }.format(fraction)

@Composable
internal fun BodyFatSheet(current: Double?, onSave: (Double?) -> Unit) {
    var pct by remember(current) { mutableStateOf(((current ?: 0.20) * 100).coerceIn(3.0, 60.0)) }
    WheelSheet(
        title = stringResource(R.string.sheet_body_fat_percent),
        onSave = { onSave(pct / 100.0) },
        extra = { SettingsTextButton(stringResource(R.string.action_clear)) { onSave(null) } }
    ) {
        DecimalWheelPicker(pct, { pct = it }, 3.0, 60.0, 0.1, stringResource(R.string.unit_percent))
    }
}

/** Same wheel UX as BodyFatSheet, but framed as a goal — separate, optional,
 *  display-only. Seeds from the existing goal, falling back to the user's
 *  current body fat % so the wheel lands somewhere sensible on first open. */
@Composable
internal fun GoalBodyFatSheet(currentGoal: Double?, currentBodyFat: Double?, onSave: (Double?) -> Unit) {
    val seed = currentGoal ?: currentBodyFat ?: 0.15
    var pct by remember(currentGoal) { mutableStateOf((seed * 100).coerceIn(3.0, 60.0)) }
    WheelSheet(
        title = stringResource(R.string.sheet_goal_body_fat),
        onSave = { onSave(pct / 100.0) },
        header = {
            if (currentBodyFat != null) {
                Text(
                    stringResource(R.string.sheet_goal_body_fat_currently, (currentBodyFat * 100).toInt()),
                    fontSize = 15.sp,
                    color = settingsGrey
                )
            }
        },
        extra = { SettingsTextButton(stringResource(R.string.action_remove_goal)) { onSave(null) } }
    ) {
        DecimalWheelPicker(pct, { pct = it }, 3.0, 60.0, 0.1, stringResource(R.string.unit_percent))
    }
}

@Composable
internal fun BirthdaySheet(current: Instant, onSave: (Instant) -> Unit) {
    // Material3 DatePicker stores selection as UTC-midnight millis. We store
    // birthdays as a local-zone Instant. Round-trip both sides through the
    // user's local date to avoid an off-by-one when the user is east of UTC.
    val localDate = current.atZone(ZoneId.systemDefault()).toLocalDate()
    var pickedDate by remember(current) { mutableStateOf(localDate) }
    WheelSheet(
        title = stringResource(R.string.sheet_birthday),
        onSave = { onSave(pickedDate.atStartOfDay(ZoneId.systemDefault()).toInstant()) }
    ) {
        DateWheelPicker(
            selected = pickedDate,
            onSelect = { pickedDate = it },
            maxYear = LocalDate.now().year,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
