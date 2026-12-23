package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import kotlinx.coroutines.launch

/** Settings › App Settings: the two Progress health insight switches, both on by default. */
@Composable
internal fun HealthInsightsSettingsRows(prefs: PreferencesStore) {
    val scope = rememberCoroutineScope()
    val showHealthAge by prefs.showHealthAge.collectAsState(initial = true)
    val showDietQuality by prefs.showDietQualityScore.collectAsState(initial = true)
    ToggleRow(
        label = stringResource(R.string.health_insights_settings_age),
        checked = showHealthAge,
        icon = Icons.Outlined.Insights,
        color = AppMeaning.Body,
        subtitle = stringResource(R.string.health_insights_settings_age_desc),
        switchModifier = Modifier.testTag("settings.showHealthAge"),
        onChange = { scope.launch { prefs.setShowHealthAge(it) } }
    )
    SettingsDivider()
    ToggleRow(
        label = stringResource(R.string.health_insights_settings_diet),
        checked = showDietQuality,
        icon = Icons.Outlined.Restaurant,
        color = AppMeaning.Food,
        subtitle = stringResource(R.string.health_insights_settings_diet_desc),
        switchModifier = Modifier.testTag("settings.showDietQualityScore"),
        onChange = { scope.launch { prefs.setShowDietQualityScore(it) } }
    )
}