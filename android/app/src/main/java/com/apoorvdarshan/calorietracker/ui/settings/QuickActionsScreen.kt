package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.QuickAction
import com.apoorvdarshan.calorietracker.ui.components.AppLayout

@Composable
fun QuickActionsScreen(
    vm: SettingsViewModel,
    onBack: () -> Unit
) {
    val ui by vm.ui.collectAsState()

    SettingsSubPage(stringResource(R.string.settings_quick_actions), onBack) {
        item {
            SectionCard(
                title = stringResource(R.string.settings_app_icon_shortcuts),
                footer = stringResource(R.string.settings_quick_actions_footer)
            ) {
                repeat(3) { slot ->
                    if (slot > 0) SettingsDivider(inset = AppLayout.CardPadding)
                    SettingChoiceRow(
                        stringResource(R.string.settings_quick_action_number, slot + 1),
                        ui.quickActions.getOrElse(slot) { QuickAction.Defaults[slot] },
                        QuickAction.entries,
                        optionLabel = { stringResource(it.titleRes) }
                    ) { vm.setQuickAction(slot, it) }
                }
            }
        }
    }
}
