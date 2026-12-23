package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Forum
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WorkoutTabMode
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import com.apoorvdarshan.calorietracker.ui.navigation.workoutsTabIcon

/** Settings > App Settings > Tab Bar: show or hide Progress, Coach and Workouts. */
@Composable
fun TabBarSettingsScreen(
    vm: SettingsViewModel,
    workoutMode: WorkoutTabMode,
    onBack: () -> Unit
) {
    val ui by vm.ui.collectAsState()
    // The same icons the bottom bar shows, including the Workouts icon for the current mode.
    val tabs = listOf(
        Triple(FudAIRoutes.PROGRESS, R.string.nav_progress, Icons.Filled.BarChart),
        Triple(FudAIRoutes.COACH, R.string.nav_coach, Icons.Filled.Forum),
        Triple(FudAIRoutes.WORKOUTS, R.string.nav_workouts, workoutsTabIcon(workoutMode))
    )

    SettingsSubPage(stringResource(R.string.settings_tab_bar), onBack) {
        item {
            SectionCard(
                title = stringResource(R.string.settings_tab_bar_section),
                footer = stringResource(R.string.settings_tab_bar_footer)
            ) {
                tabs.forEachIndexed { index, (route, labelRes, icon) ->
                    ToggleRow(
                        label = stringResource(labelRes),
                        checked = route !in ui.hiddenTabs,
                        icon = icon,
                        switchModifier = Modifier.testTag("settings.tabBar.$route"),
                        onChange = { shown -> vm.setTabHidden(route, hidden = !shown) }
                    )
                    if (index < tabs.lastIndex) SettingsDivider()
                }
            }
        }
    }
}
