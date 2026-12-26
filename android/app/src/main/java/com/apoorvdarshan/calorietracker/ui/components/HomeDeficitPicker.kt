package com.apoorvdarshan.calorietracker.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.HomeDeficitSource
import com.apoorvdarshan.calorietracker.ui.onboarding.OnboardingChoiceCard
import com.apoorvdarshan.calorietracker.ui.onboarding.OnboardingLayout

/** The three ways to show the deficit, ours first. Onboarding, the update pop-up and Settings use it. */
@Composable
internal fun HomeDeficitPicker(
    selected: HomeDeficitSource,
    healthConnected: Boolean,
    onSelect: (HomeDeficitSource) -> Unit
) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(OnboardingLayout.Spacing)) {
        for (source in HomeDeficitSource.entries) {
            val needsHealth = source == HomeDeficitSource.BURNED && !healthConnected
            OnboardingChoiceCard(
                icon = when (source) {
                    HomeDeficitSource.ESTIMATED -> Icons.Outlined.MonitorWeight
                    HomeDeficitSource.BURNED -> Icons.Outlined.Watch
                    HomeDeficitSource.HIDDEN -> Icons.Outlined.VisibilityOff
                },
                title = stringResource(source.titleRes),
                selected = source == selected,
                onClick = { onSelect(source) },
                detail = stringResource(
                    if (needsHealth) R.string.home_deficit_needs else source.textRes,
                    stringResource(R.string.settings_health_connect)
                ),
                badge = if (source == HomeDeficitSource.ESTIMATED) stringResource(R.string.home_deficit_recommended) else null,
                enabled = !needsHealth || source == selected
            )
        }
    }
}

/**
 * Shown once to people who already use the app, and from its row in Settings.
 *
 * @param showsSettingsHint the pop-up says where to find it again; Settings doesn't need to.
 */
@Composable
internal fun HomeDeficitDialog(
    selected: HomeDeficitSource,
    healthConnected: Boolean,
    onSelect: (HomeDeficitSource) -> Unit,
    showsSettingsHint: Boolean,
    onDone: () -> Unit,
    onDismissRequest: () -> Unit
) {
    FudGlassDialog(onDismissRequest = onDismissRequest) {
        // Long translations and large text scroll; the button below stays in view.
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.home_deficit_question),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.home_deficit_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
            )
            HomeDeficitPicker(selected, healthConnected, onSelect)
            if (showsSettingsHint) {
                Text(
                    text = stringResource(R.string.home_deficit_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        FudGlassDialogActions(primaryText = stringResource(R.string.action_done), onPrimary = onDone)
    }
}
