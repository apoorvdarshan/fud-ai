package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WorkoutRestTimerSetting
import com.apoorvdarshan.calorietracker.models.WorkoutRpeScale
import com.apoorvdarshan.calorietracker.models.WorkoutSplit
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning

@Composable
internal fun WorkoutSettings(
    ui: SettingsUiState,
    vm: SettingsViewModel
) {
    SectionCard {
        SettingChoiceRow(stringResource(R.string.settings_training_split), ui.workoutSplit, WorkoutSplit.SelectableValues,
            Icons.Outlined.FitnessCenter, optionLabel = { stringResource(it.titleRes) },
            help = R.string.settings_help_training_split, color = AppMeaning.EnergyBurn, onSelect = vm::selectWorkoutSplit)
        SettingsDivider()
        SettingChoiceRow(stringResource(R.string.settings_rpe_scale), ui.workoutRpeScale, WorkoutRpeScale.entries,
            Icons.Outlined.Speed, optionLabel = { if (it == WorkoutRpeScale.STRENGTH) stringResource(R.string.workout_rpe_scale_strength) else it.title },
            subtitle = { it.inputPlaceholder }, color = AppMeaning.EnergyBurn, onSelect = vm::selectWorkoutRpeScale)
        SettingNote(stringResource(R.string.settings_rpe_guide))
    }
    SectionCard {
        SettingChoiceRow(
            label = stringResource(R.string.settings_rest_timer),
            selection = ui.workoutRestTimerSeconds,
            options = WorkoutRestTimerSetting.Options,
            icon = Icons.Outlined.HourglassEmpty,
            modifier = Modifier.testTag("settings.workout.restTimer"),
            optionLabel = { restTimerLabel(it) },
            color = AppMeaning.EnergyBurn,
            onSelect = vm::selectWorkoutRestTimer
        )
        SettingNote(stringResource(R.string.settings_rest_timer_footer))
        SettingsDivider()
        ToggleRow(
            stringResource(R.string.settings_walk_run_quick_log),
            ui.walkRunQuickLogEnabled,
            icon = Icons.AutoMirrored.Outlined.DirectionsWalk,
            color = AppMeaning.EnergyBurn,
            onChange = vm::setWalkRunQuickLogEnabled
        )
        SettingNote(stringResource(R.string.settings_walk_run_quick_log_footer))
    }
}

/** "Off", or the rest length in the app language's own units, such as "1 min, 30 sec". */
@Composable
internal fun restTimerLabel(seconds: Int): String {
    if (seconds <= 0) return stringResource(R.string.workout_rest_off)
    val locale = LocalConfiguration.current.locales[0]
    val measures = buildList {
        if (seconds / 60 > 0) add(android.icu.util.Measure(seconds / 60, android.icu.util.MeasureUnit.MINUTE))
        if (seconds % 60 > 0) add(android.icu.util.Measure(seconds % 60, android.icu.util.MeasureUnit.SECOND))
    }
    return android.icu.text.MeasureFormat
        .getInstance(locale, android.icu.text.MeasureFormat.FormatWidth.SHORT)
        .formatMeasures(*measures.toTypedArray())
}
