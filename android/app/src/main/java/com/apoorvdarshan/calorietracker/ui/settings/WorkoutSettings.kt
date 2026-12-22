package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WorkoutRestTimerSetting
import com.apoorvdarshan.calorietracker.models.WorkoutRpeScale
import com.apoorvdarshan.calorietracker.models.WorkoutSplit

@Composable
internal fun WorkoutSettings(
    ui: SettingsUiState,
    vm: SettingsViewModel
) {
    SectionCard {
        SettingChoiceRow(stringResource(R.string.settings_training_split), ui.workoutSplit, WorkoutSplit.SelectableValues,
            Icons.Outlined.FitnessCenter, optionLabel = { stringResource(it.titleRes) },
            help = R.string.settings_help_training_split, onSelect = vm::selectWorkoutSplit)
        HorizontalDivider()
        SettingChoiceRow(stringResource(R.string.settings_rpe_scale), ui.workoutRpeScale, WorkoutRpeScale.entries,
            Icons.Outlined.Speed, optionLabel = { if (it == WorkoutRpeScale.STRENGTH) stringResource(R.string.workout_rpe_scale_strength) else it.title },
            subtitle = { it.inputPlaceholder }, onSelect = vm::selectWorkoutRpeScale)
        Text(
            stringResource(R.string.settings_rpe_guide),
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
    SectionCard {
        SettingChoiceRow(
            label = stringResource(R.string.settings_rest_timer),
            selection = ui.workoutRestTimerSeconds,
            options = WorkoutRestTimerSetting.Options,
            icon = Icons.Outlined.HourglassEmpty,
            modifier = Modifier.testTag("settings.workout.restTimer"),
            optionLabel = { restTimerLabel(it) },
            onSelect = vm::selectWorkoutRestTimer
        )
        Text(
            stringResource(R.string.settings_rest_timer_footer),
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
        HorizontalDivider()
        ToggleRow(
            stringResource(R.string.settings_walk_run_quick_log),
            ui.walkRunQuickLogEnabled,
            icon = Icons.AutoMirrored.Outlined.DirectionsWalk,
            onChange = vm::setWalkRunQuickLogEnabled
        )
        Text(
            stringResource(R.string.settings_walk_run_quick_log_footer),
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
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
