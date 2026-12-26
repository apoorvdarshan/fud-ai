package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Exposure
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.HomeDeficitSource
import com.apoorvdarshan.calorietracker.ui.components.HomeDeficitDialog
import kotlinx.coroutines.launch

/** "Deficit on Home". A choice is saved as soon as it is tapped. */
@Composable
internal fun HomeDeficitSettings(prefs: PreferencesStore, healthConnected: Boolean) {
    val source by prefs.homeDeficitSource.collectAsState(initial = HomeDeficitSource.Default)
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    SettingRow(
        stringResource(R.string.home_deficit_title),
        stringResource(source.titleRes),
        icon = Icons.Outlined.Exposure,
        modifier = Modifier.settingsAnchor(SettingsTarget.HOME_DEFICIT).testTag("settings.homeDeficit"),
        wrapValue = true
    ) { choosing = true }
    if (choosing) {
        val close = { choosing = false }
        HomeDeficitDialog(
            selected = source,
            healthConnected = healthConnected,
            onSelect = { scope.launch { prefs.setHomeDeficitSource(it) } },
            showsSettingsHint = false,
            onDone = close,
            onDismissRequest = close
        )
    }
}
