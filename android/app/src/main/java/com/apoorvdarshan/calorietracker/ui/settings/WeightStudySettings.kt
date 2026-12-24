package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.services.study.WeightStudy
import com.apoorvdarshan.calorietracker.services.study.WeightStudyStore
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.study.WeightStudyDialog
import com.apoorvdarshan.calorietracker.ui.study.WeightStudyPeople
import kotlinx.coroutines.launch

/** Settings → Data Management: the switch, the live count and Delete What I Shared. */
@Composable
internal fun WeightStudySettings(store: WeightStudyStore, profile: UserProfile?) {
    if (!WeightStudy.isShown || profile == null) return
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.refreshPeople() }
    if (!state.hasShared && !(state.isTakingPeople && WeightStudy.canTakePart(profile))) return
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var showsInvite by remember { mutableStateOf(false) }
    var asksToDelete by remember { mutableStateOf(false) }

    fun run(action: suspend () -> Boolean) {
        busy = true
        failed = false
        scope.launch {
            failed = !action()
            busy = false
        }
    }

    SectionCard(title = stringResource(R.string.weight_study_section), footer = stringResource(R.string.weight_study_footer)) {
        ToggleRow(
            stringResource(R.string.weight_study_toggle), state.isSharing, icon = Icons.Outlined.MonitorWeight, busy = busy,
            switchModifier = Modifier.testTag("settings.weightStudy.sharing")
        ) { on ->
            when {
                !on -> scope.launch { store.stop() }
                state.hasShared -> run { store.start(includesPast = false, profile = profile) }
                else -> showsInvite = true
            }
        }
        WeightStudyPeople(state, Modifier.padding(horizontal = AppLayout.CardPadding, vertical = 10.dp))
        if (state.hasShared) {
            SettingsDivider()
            SettingRow(
                stringResource(R.string.weight_study_delete), "", icon = Icons.Outlined.DeleteOutline,
                color = MaterialTheme.colorScheme.error, labelColor = MaterialTheme.colorScheme.error, showArrow = false
            ) { asksToDelete = true }
        }
        if (failed) {
            SettingsNotice(stringResource(R.string.weight_study_failed), Modifier.padding(horizontal = AppLayout.CardPadding, vertical = 10.dp))
        }
    }
    if (showsInvite) WeightStudyDialog(store, profile) { showsInvite = false }
    if (asksToDelete) {
        FudGlassDialog(onDismissRequest = { asksToDelete = false }) {
            Text(stringResource(R.string.weight_study_delete), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.weight_study_delete_message),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_delete),
                onPrimary = {
                    asksToDelete = false
                    run { store.deleteShared() }
                },
                dismissText = stringResource(R.string.action_cancel),
                onDismiss = { asksToDelete = false },
                destructive = true
            )
        }
    }
}
