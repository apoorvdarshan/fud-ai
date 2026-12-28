package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LocalDining
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WaterQuickAddPresets
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning

@Composable
internal fun TrackingSettings(
    ui: SettingsUiState,
    vm: SettingsViewModel,
    container: AppContainer,
    onNotificationsToggle: (Boolean) -> Unit,
    onDailySummaryToggle: (Boolean) -> Unit,
    openBatteryOptimizationSettings: () -> Unit,
    onSheet: (SettingsSheet) -> Unit
) {
    SectionCard(footer = stringResource(R.string.settings_day_start_footer)) {
        SettingRow(
            stringResource(R.string.settings_meal_times),
            stringResource(R.string.settings_meal_times_customize),
            icon = Icons.Outlined.Schedule,
            color = AppMeaning.Food
        ) { onSheet(SettingsSheet.MEAL_TIMES) }
        SettingsDivider()
        DayStartRow(container, onSelect = vm::setDayStartMinutes)
    }
    SectionCard(target = SettingsTarget.WATER) {
        ToggleRow(
            stringResource(R.string.settings_water_tracking),
            ui.waterTrackingEnabled,
            icon = Icons.Filled.WaterDrop,
            color = AppMeaning.Water,
            switchModifier = Modifier.testTag("settings.water.enabled"),
            help = R.string.settings_help_water_tracking,
            onChange = vm::setWaterTrackingEnabled
        )
        if (ui.waterTrackingEnabled) {
            SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_water_goal),
                ui.waterUnit.format(ui.waterDailyGoalMl),
                icon = Icons.Outlined.TrackChanges,
                color = AppMeaning.Water
            ) { onSheet(SettingsSheet.WATER_GOAL) }
            SettingsDivider()
            SettingChoiceRow(stringResource(R.string.settings_water_unit), ui.waterUnit, WaterUnit.entries,
                Icons.Outlined.Straighten, optionLabel = {
                    stringResource(if (it == WaterUnit.MILLILITERS) R.string.settings_water_unit_ml else R.string.settings_water_unit_fl_oz)
                }, color = AppMeaning.Water, onSelect = vm::setWaterUnit)
            SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_water_quick_add),
                WaterQuickAddPresets.summary(ui.waterQuickAddPresetsMl, ui.waterUnit),
                icon = Icons.Outlined.AddCircleOutline,
                color = AppMeaning.Water
            ) { onSheet(SettingsSheet.WATER_QUICK_ADD) }
        }
    }
    SectionCard(target = SettingsTarget.FASTING) {
        ToggleRow(
            stringResource(R.string.settings_fasting_tracking),
            ui.fastingTrackingEnabled,
            icon = Icons.Outlined.Timer,
            color = AppMeaning.Fasting,
            help = R.string.settings_help_fasting_tracking,
            onChange = vm::setFastingTrackingEnabled
        )
        if (ui.fastingTrackingEnabled) {
            SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_fasting_goal),
                stringResource(R.string.settings_fasting_goal_value, ui.fastingDefaultGoalMinutes / 60),
                icon = Icons.Outlined.TrackChanges,
                color = AppMeaning.Fasting
            ) { onSheet(SettingsSheet.FASTING_GOAL) }
        }
    }
    com.apoorvdarshan.calorietracker.ui.wrapped.WrappedSettingsRow(container)
    SectionCard(target = SettingsTarget.NOTIFICATIONS) {
        ToggleRow(
            stringResource(R.string.settings_notifications),
            ui.notificationsEnabled,
            icon = Icons.Outlined.Notifications,
            switchModifier = Modifier.testTag("settings.notifications.enabled"),
            help = R.string.settings_help_notifications,
            onChange = onNotificationsToggle
        )
        if (ui.notificationsEnabled) {
            SettingsDivider()
            NotificationTypeRows(
                ui = ui,
                vm = vm,
                onDailySummaryChange = onDailySummaryToggle
            )
            SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_battery_opt),
                stringResource(R.string.settings_battery_opt_value),
                icon = Icons.Outlined.BatteryAlert,
                color = AppMeaning.Warning,
                help = R.string.settings_help_battery
            ) { openBatteryOptimizationSettings() }
        }
    }
}

@Composable
private fun NotificationTypeRows(
    ui: SettingsUiState,
    vm: SettingsViewModel,
    onDailySummaryChange: (Boolean) -> Unit
) {
    Text(
        stringResource(R.string.settings_notification_types),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = settingsGrey,
        modifier = Modifier.padding(start = AppLayout.CardPadding, end = AppLayout.CardPadding, top = 10.dp)
    )
    ToggleRow(
        stringResource(R.string.settings_notif_food_reminders),
        ui.streakReminderEnabled,
        icon = Icons.Outlined.LocalDining,
        color = AppMeaning.Food,
        help = R.string.settings_help_food_reminders,
        onChange = vm::setStreakReminderEnabled
    )
    SettingsDivider()
    ToggleRow(
        stringResource(R.string.settings_notif_daily_summary),
        ui.dailySummaryEnabled,
        icon = Icons.Outlined.GraphicEq,
        help = R.string.settings_help_daily_summary,
        onChange = onDailySummaryChange
    )
    SettingsDivider()
    ToggleRow(
        stringResource(R.string.settings_notif_weight_reminder),
        ui.weightReminderEnabled,
        icon = Icons.Outlined.MonitorWeight,
        color = AppMeaning.Body,
        help = R.string.settings_help_weight_reminder,
        onChange = vm::setWeightReminderEnabled
    )
    SettingsDivider()
    ToggleRow(
        stringResource(R.string.settings_notif_body_fat_reminder),
        ui.bodyFatReminderEnabled,
        icon = Icons.Outlined.Percent,
        color = AppMeaning.Body,
        help = R.string.settings_help_body_fat_reminder,
        onChange = vm::setBodyFatReminderEnabled
    )
    if (ui.waterTrackingEnabled) {
        SettingsDivider()
        ToggleRow(
            stringResource(R.string.settings_notif_water_reminder),
            ui.waterReminderEnabled,
            icon = Icons.Filled.WaterDrop,
            color = AppMeaning.Water,
            help = R.string.settings_help_water_reminder,
            onChange = vm::setWaterReminderEnabled
        )
        if (ui.waterReminderEnabled) WaterReminderRepeatRows(vm)
    }
    if (ui.fastingTrackingEnabled) {
        SettingsDivider()
        ToggleRow(
            stringResource(R.string.settings_notif_fasting_goal),
            ui.fastingGoalNotificationEnabled,
            icon = Icons.Outlined.Timer,
            color = AppMeaning.Fasting,
            help = R.string.settings_help_fasting_goal,
            onChange = vm::setFastingGoalNotificationEnabled
        )
    }
    SettingsDivider()
    ToggleRow(
        stringResource(R.string.settings_notif_goal_alerts),
        ui.goalReachedNotificationsEnabled,
        icon = Icons.Outlined.TrackChanges,
        help = R.string.settings_help_goal_alerts,
        onChange = vm::setGoalReachedNotificationsEnabled
    )
    SettingsDivider()
    ToggleRow(
        stringResource(R.string.settings_notif_app_updates),
        ui.appUpdateNotificationsEnabled,
        icon = Icons.Outlined.SystemUpdate,
        help = R.string.settings_help_app_updates,
        onChange = vm::setAppUpdateNotificationsEnabled
    )
    val noneSelected = !ui.streakReminderEnabled &&
        !ui.dailySummaryEnabled &&
        !ui.weightReminderEnabled &&
        !ui.bodyFatReminderEnabled &&
        (!ui.waterTrackingEnabled || !ui.waterReminderEnabled) &&
        (!ui.fastingTrackingEnabled || !ui.fastingGoalNotificationEnabled) &&
        !ui.goalReachedNotificationsEnabled &&
        !ui.appUpdateNotificationsEnabled
    if (noneSelected) {
        SettingNote(stringResource(R.string.settings_notif_none_selected), Modifier.padding(top = 8.dp))
    }
}
