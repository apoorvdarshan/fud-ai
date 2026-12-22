package com.apoorvdarshan.calorietracker.ui.settings

import com.apoorvdarshan.calorietracker.ui.components.GlassSwitch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Pool
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.AutoBalanceMacro
import com.apoorvdarshan.calorietracker.models.MaintenanceBreakdown
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightDisplayFormatter
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.services.EmpiricalMaintenance
import com.apoorvdarshan.calorietracker.ui.components.FudIconBubble
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.WaitingFactCard
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.util.Locale
import kotlin.math.abs

@Composable
internal fun GoalSettings(
    ui: SettingsUiState,
    vm: SettingsViewModel,
    nav: NavHostController,
    learnedMaintenance: EmpiricalMaintenance?,
    onHealthEnergyGoalsToggle: (Boolean) -> Unit,
    onAdaptiveLockHint: () -> Unit,
    onSheet: (SettingsSheet) -> Unit
) {
    SectionCard {
        ui.profile?.let { p ->
            SettingChoiceRow(stringResource(R.string.settings_weight_goal), p.goal, WeightGoal.entries,
                Icons.Outlined.Equalizer, optionLabel = { stringResource(it.displayNameRes) }, optionIcon = ::goalIcon) { goal ->
                vm.updateProfile { profile ->
                    if (goal == WeightGoal.MAINTAIN) {
                        profile.copy(goal = goal, weeklyChangeKg = null, goalWeightKg = null)
                    } else {
                        val target = profile.goalWeightKg?.takeIf {
                            if (goal == WeightGoal.LOSE) it < profile.weightKg else it > profile.weightKg
                        }
                        profile.copy(goal = goal, weeklyChangeKg = profile.weeklyChangeKg ?: 0.5, goalWeightKg = target)
                    }
                }
            }
            HorizontalDivider()
            SettingChoiceRow(stringResource(R.string.settings_activity_level), p.activityLevel, ActivityLevel.entries,
                Icons.AutoMirrored.Outlined.DirectionsRun, optionLabel = { stringResource(it.displayNameRes) },
                subtitle = { stringResource(it.subtitleRes) }, optionIcon = ::activityIcon,
                help = R.string.settings_help_activity_level) { level ->
                vm.updateProfile { it.copy(activityLevel = level) }
            }
            Text(
                stringResource(R.string.settings_activity_count_all),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                modifier = Modifier.padding(start = 52.dp, end = 16.dp, bottom = 10.dp)
            )
            HorizontalDivider()
            TrainsOutsideAppRow(p.trainsOutsideApp) { on -> vm.updateProfile { it.copy(trainsOutsideApp = on) } }
            if (p.goal != WeightGoal.MAINTAIN) {
                HorizontalDivider()
                WeeklyChangeRow(p.weeklyChangeKg ?: 0.5, p.goal, ui.weightMetric) { kg ->
                    vm.updateProfile { it.copy(weeklyChangeKg = kg) }
                }
                HorizontalDivider()
                SettingRow(
                    stringResource(R.string.settings_goal_weight),
                    p.goalWeightKg?.let {
                        if (ui.weightMetric) String.format(Locale.US, "%.1f kg", it)
                        else String.format(Locale.US, "%.1f lbs", it * 2.20462)
                    } ?: stringResource(R.string.settings_not_set),
                    icon = Icons.AutoMirrored.Outlined.TrendingUp,
                    help = R.string.settings_help_goal_weight
                ) { onSheet(SettingsSheet.GOAL_WEIGHT) }
            }
            HorizontalDivider()
            AdaptiveGoalsRow(
                checked = ui.adaptiveGoalsEnabled,
                applying = ui.applyingAdaptiveGoals,
                onChange = vm::setAdaptiveGoalsEnabled
            )
            HorizontalDivider()
            EnergyBurnGoalsRow(
                checked = ui.healthEnergyGoalsEnabled,
                applying = ui.recalculatingGoals,
                needsHealthConnect = !ui.healthConnectEnabled,
                onChange = onHealthEnergyGoalsToggle
            )
        }
    }

    SectionCard(
        title = stringResource(R.string.settings_section_daily_targets),
        target = SettingsTarget.TARGETS,
        help = R.string.settings_help_daily_targets
    ) {
        ui.profile?.let { p ->
            // The lock glyph is read-only. Saving a value locks it; the picker's Reset
            // releases it. While Adaptive Goals is on, tapping a row explains that it owns
            // the targets (so editing would be overwritten weekly) instead of opening.
            val lockEnabled = !ui.adaptiveGoalsEnabled
            val openGoal = { target: SettingsSheet ->
                if (ui.adaptiveGoalsEnabled) onAdaptiveLockHint() else onSheet(target)
            }
            LockableGoalRow(
                label = stringResource(R.string.settings_calories),
                value = energyText(p.effectiveCalories),
                icon = Icons.Outlined.LocalFireDepartment,
                locked = p.caloriesLocked,
                lockEnabled = lockEnabled,
                onClick = { openGoal(SettingsSheet.CALORIES) }
            )
            HorizontalDivider()
            MaintenanceEstimateRow(
                MaintenanceBreakdown(p.planMaintenance ?: learnedMaintenance?.calories ?: p.maintenanceBreakdown.maintenanceCalories, p.effectiveCalories),
                learnedMargin = learnedMaintenance?.margin?.takeIf { p.planMaintenance == null },
                fromLogs = if (p.planMaintenance == null) learnedMaintenance != null else p.planMaintenanceFromLogs,
                help = maintenanceHelp(p, learnedMaintenance)
            )
            HorizontalDivider()
            CalorieRangeSettings(vm.container.prefs)
            HorizontalDivider()
            LockableGoalRow(
                label = stringResource(R.string.macro_protein),
                value = stringResource(R.string.grams_value_format, p.effectiveProtein),
                icon = Icons.Outlined.DataUsage,
                locked = p.isMacroLocked(AutoBalanceMacro.PROTEIN),
                lockEnabled = lockEnabled,
                onClick = { openGoal(SettingsSheet.PROTEIN) }
            )
            HorizontalDivider()
            LockableGoalRow(
                label = stringResource(R.string.macro_carbs),
                value = stringResource(R.string.grams_value_format, p.effectiveCarbs),
                icon = Icons.Outlined.DataUsage,
                locked = p.isMacroLocked(AutoBalanceMacro.CARBS),
                lockEnabled = lockEnabled,
                onClick = { openGoal(SettingsSheet.CARBS) }
            )
            HorizontalDivider()
            LockableGoalRow(
                label = stringResource(R.string.macro_fat),
                value = stringResource(R.string.grams_value_format, p.effectiveFat),
                icon = Icons.Outlined.DataUsage,
                locked = p.isMacroLocked(AutoBalanceMacro.FAT),
                lockEnabled = lockEnabled,
                onClick = { openGoal(SettingsSheet.FAT) }
            )
            HorizontalDivider()
            SettingRow(
                stringResource(R.string.settings_other_nutrient_goals),
                optionalNutrientSummary(ui.optionalNutrientGoals),
                icon = Icons.Outlined.DataUsage
            ) { nav.navigate(FudAIRoutes.OPTIONAL_NUTRIENT_GOALS) }
            HorizontalDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !ui.recalculatingGoals) { vm.recalculateGoals() }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FudIconBubble(icon = Icons.Outlined.Refresh, size = 22.dp, iconSize = 14.dp)
                Spacer(Modifier.width(14.dp))
                Text(
                    stringResource(R.string.settings_recalculate_goals),
                    color = if (ui.recalculatingGoals) {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
                    } else {
                        AppColors.Calorie
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.weight(1f))
                if (ui.recalculatingGoals) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else if (ui.goalsNeedRecalc) {
                    // Soft nudge: a goal input changed since the last recalc. A CTA on the
                    // row's right edge, not a wrapped line below it.
                    Text(
                        stringResource(R.string.settings_tap_to_update),
                        color = AppColors.Calorie,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            if (ui.recalculatingGoals) {
                WaitingFactCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            HorizontalDivider()
            SettingRow(
                stringResource(R.string.settings_calc_methods),
                "",
                icon = Icons.Outlined.Calculate
            ) { nav.navigate(FudAIRoutes.CALCULATION_METHODS) }
        }
    }
}

@Composable
private fun WeeklyChangeRow(current: Double, goal: WeightGoal, useMetric: Boolean, save: (Double) -> Unit) {
    val unit = stringResource(if (useMetric) R.string.unit_kg else R.string.unit_lbs)
    val pace = if (goal == WeightGoal.LOSE) R.string.settings_pace_loss_format else R.string.settings_pace_gain_format
    InlinePicker(stringResource(R.string.settings_weekly_change),
        WeightDisplayFormatter.weeklyChange(kilograms = current, useMetric = useMetric),
        { FudIconBubble(Icons.Outlined.Speed, size = 22.dp, iconSize = 14.dp) },
        help = R.string.settings_help_weekly_change) { close ->
        for ((kg, title) in listOf(0.25 to R.string.onboarding_pace_slow,
            0.5 to R.string.onboarding_pace_recommended, 1.0 to R.string.onboarding_pace_fast)) {
            MenuOption(stringResource(title), abs(kg - current) < 0.01,
                subtitle = stringResource(pace, "${WeightDisplayFormatter.weeklyChangeValue(kg, useMetric)} $unit")) {
                close()
                save(kg)
            }
        }
    }
}

/**
 * A goal row (calories or a macro). Tapping the row opens the value picker. The lock glyph is a
 * READ-ONLY indicator (Filled.Lock pink when locked, Outlined.LockOpen gray when not) — saving a
 * value locks it; the picker's "Reset to Auto-balance" releases it. Dimmed while Adaptive is on.
 */
@Composable
private fun LockableGoalRow(
    label: String,
    value: String,
    icon: ImageVector,
    locked: Boolean,
    lockEnabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FudIconBubble(icon = icon, size = 22.dp, iconSize = 14.dp)
        Spacer(Modifier.width(14.dp))
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        Spacer(Modifier.width(10.dp))
        Icon(
            if (locked) Icons.Filled.Lock else Icons.Outlined.LockOpen,
            contentDescription = stringResource(
                if (locked) R.string.settings_macro_locked else R.string.settings_macro_unlocked
            ),
            tint = when {
                !lockEnabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                locked -> AppColors.Calorie
                else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            },
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Read-only Daily Targets row: the formula maintenance estimate (BMR × activity) and the daily
 * deficit or surplus of the calorie target against it. Tapping explains how it's estimated.
 */
@Composable
private fun MaintenanceEstimateRow(
    breakdown: MaintenanceBreakdown,
    /** How far off the figure may be when it was worked out from the user's own logs; null for the formula. */
    learnedMargin: Int? = null,
    /** Whether the figure comes from the user's logs yet; null for a plan saved before that was recorded. */
    fromLogs: Boolean?,
    help: String
) {
    val title = stringResource(R.string.settings_estimated_maintenance)
    var open by remember { mutableStateOf(false) }
    if (open) SettingHelpDialog(title, help) { open = false }
    val energyUnit = LocalEnergyUnit.current
    val amount = energyUnit.displayValue(abs(breakdown.dailyDifference))
    val balanceText = when (breakdown.balance) {
        MaintenanceBreakdown.Balance.DEFICIT -> stringResource(
            energyUnit.pick(R.string.settings_maintenance_deficit_format, R.string.settings_maintenance_deficit_format_kj),
            amount
        )
        MaintenanceBreakdown.Balance.SURPLUS -> stringResource(
            energyUnit.pick(R.string.settings_maintenance_surplus_format, R.string.settings_maintenance_surplus_format_kj),
            amount
        )
        MaintenanceBreakdown.Balance.MAINTENANCE -> stringResource(R.string.settings_maintenance_close)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { open = true }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FudIconBubble(icon = Icons.Outlined.Speed, size = 22.dp, iconSize = 14.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge)
                // The whole row opens the text, so this is only the sign that it does.
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = stringResource(R.string.settings_help_about, title),
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 9.dp).size(18.dp)
                )
            }
            Text(
                balanceText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
            )
            if (learnedMargin != null) {
                Text(
                    stringResource(R.string.settings_maintenance_learned_format, energyText(learnedMargin)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                    modifier = Modifier.testTag("settings.maintenance.learned")
                )
            } else if (fromLogs != null) {
                Text(
                    stringResource(if (fromLogs) R.string.settings_maintenance_from_logs else R.string.settings_maintenance_starting),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                    modifier = Modifier.testTag(if (fromLogs) "settings.maintenance.fromLogs" else "settings.maintenance.starting")
                )
            }
        }
        Text(
            energyText(breakdown.maintenanceCalories),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}

/** Where the maintenance figure comes from right now, and how often it moves. */
@Composable
private fun maintenanceHelp(profile: UserProfile, learned: EmpiricalMaintenance?): String {
    val source = when {
        profile.planMaintenance != null && profile.planMaintenanceFromLogs == false ->
            stringResource(R.string.settings_help_maintenance_starting)
        profile.planMaintenance != null -> stringResource(R.string.plan_maintenance_info)
        learned != null -> stringResource(
            R.string.settings_estimated_maintenance_learned_info, learned.windowDays, energyText(profile.tdee.toInt())
        )
        else -> return stringResource(R.string.settings_estimated_maintenance_info)
    }
    return source + "\n\n" + stringResource(R.string.settings_help_maintenance_timing)
}

@Composable
private fun TrainsOutsideAppRow(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FudIconBubble(icon = Icons.Outlined.Pool, size = 22.dp, iconSize = 14.dp)
        Spacer(Modifier.width(14.dp))
        SettingLabel(
            stringResource(R.string.settings_trains_outside_app),
            R.string.settings_help_trains_outside_app,
            Modifier.weight(1f)
        )
        GlassSwitch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag("settings.trainsOutsideApp"))
    }
}

@Composable
private fun EnergyBurnGoalsRow(
    checked: Boolean,
    applying: Boolean,
    needsHealthConnect: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FudIconBubble(icon = Icons.Outlined.LocalFireDepartment, size = 22.dp, iconSize = 14.dp)
        Spacer(Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SettingLabel(stringResource(R.string.settings_energy_goals), R.string.settings_help_energy_burn)
            if (needsHealthConnect) {
                Text(
                    stringResource(R.string.settings_needs_health_connect),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        }
        if (applying) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
                color = AppColors.Calorie
            )
            Spacer(Modifier.width(14.dp))
        }
        GlassSwitch(checked = checked, onCheckedChange = onChange, enabled = !applying)
    }
}

@Composable
private fun AdaptiveGoalsRow(
    checked: Boolean,
    applying: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FudIconBubble(icon = Icons.Outlined.TrackChanges, size = 22.dp, iconSize = 14.dp)
        Spacer(Modifier.width(14.dp))
        SettingLabel(stringResource(R.string.settings_adaptive_goals), R.string.settings_help_adaptive_goals, Modifier.weight(1f))
        if (applying) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
                color = AppColors.Calorie
            )
            Spacer(Modifier.width(14.dp))
        }
        GlassSwitch(checked = checked, onCheckedChange = onChange, enabled = !applying)
    }
}
