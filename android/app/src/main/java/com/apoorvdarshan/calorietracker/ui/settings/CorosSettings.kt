package com.apoorvdarshan.calorietracker.ui.settings

import android.content.res.Resources
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.coros.Coros
import com.apoorvdarshan.calorietracker.services.coros.CorosProblem
import com.apoorvdarshan.calorietracker.services.coros.CorosRegion
import com.apoorvdarshan.calorietracker.services.coros.CorosSyncTimes
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The card in Settings → Health & Data that opens [CorosSettingsScreen]. */
@Composable
internal fun CorosSettingsCard(coros: Coros, onOpen: () -> Unit) {
    val state by coros.state.collectAsState()
    LaunchedEffect(coros) { coros.load() }
    SectionCard(footer = stringResource(R.string.coros_intro)) {
        SettingRow(
            stringResource(R.string.coros_title),
            when (state.connection) {
                Coros.Connection.ON -> stringResource(R.string.coros_connected)
                Coros.Connection.ENDED -> stringResource(R.string.coros_sign_in_again)
                Coros.Connection.OFF, Coros.Connection.UNKNOWN -> ""
            },
            icon = Icons.Outlined.Watch, color = AppMeaning.EnergyBurn,
            modifier = Modifier.testTag("settings.coros"), onClick = onOpen
        )
    }
}

/** Settings → COROS: connect a watch account, or see how the connection is doing (#878). */
@Composable
internal fun CorosSettingsScreen(coros: Coros, onBack: () -> Unit) {
    val state by coros.state.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(coros) { coros.load() }

    fun open(page: suspend () -> String?) {
        scope.launch { page()?.let { if (!context.openTab(it)) coros.browserMissing() } }
    }

    SettingsSubPage(stringResource(R.string.coros_title), onBack) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)) {
                when (state.connection) {
                    Coros.Connection.UNKNOWN -> Unit
                    Coros.Connection.OFF -> NotConnected(state) { region -> open { coros.begin(region) } }
                    Coros.Connection.ON -> Connected(coros, state)
                    Coros.Connection.ENDED -> Ended(coros, state) { open(coros::beginAgain) }
                }
            }
        }
    }
}

@Composable
private fun NotConnected(state: Coros.State, onConnect: (CorosRegion) -> Unit) {
    // The phone's own region: the app's language can be set apart from it.
    var region by rememberSaveable {
        mutableStateOf(CorosRegion.forCountry(Resources.getSystem().configuration.locales[0].country))
    }
    var asksToConnect by rememberSaveable { mutableStateOf(false) }
    SectionCard(footer = stringResource(R.string.coros_intro)) {
        SettingChoiceRow(
            stringResource(R.string.coros_region), region, listOf(CorosRegion.US, CorosRegion.EU, CorosRegion.CN),
            icon = Icons.Outlined.Public, modifier = Modifier.testTag("settings.coros.region"),
            optionLabel = { stringResource(it.nameRes) }
        ) { region = it }
        SettingsDivider()
        SettingRow(
            stringResource(R.string.coros_connect), "", icon = Icons.Outlined.Watch, labelColor = AppColors.Calorie,
            busy = state.isSigningIn, showArrow = false, modifier = Modifier.testTag("settings.coros.connect")
        ) { asksToConnect = true }
        Problem(state)
    }
    if (asksToConnect) GlassAlertDialog(
        onDismissRequest = { asksToConnect = false },
        title = { Text(stringResource(R.string.coros_consent_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.coros_consent_saved))
                Text(stringResource(R.string.coros_consent_read_only))
            }
        },
        confirmButton = {
            TextButton(onClick = { asksToConnect = false; onConnect(region) }, Modifier.testTag("settings.coros.continue")) {
                Text(stringResource(R.string.coros_continue))
            }
        },
        dismissButton = { TextButton(onClick = { asksToConnect = false }) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun Connected(coros: Coros, state: Coros.State) {
    val times by coros.syncTimes.collectAsState(initial = CorosSyncTimes())
    val hasWorkouts by remember(coros) { coros.workouts }.collectAsState(initial = null)
    var canSync by remember { mutableStateOf(true) }
    LaunchedEffect(times.lastTry) {
        val wait = times.lastTry?.let { it + Coros.BY_HAND_EVERY_MS - System.currentTimeMillis() } ?: 0
        canSync = wait !in 1..Coros.BY_HAND_EVERY_MS
        if (!canSync) delay(wait)
        canSync = true
    }
    SectionCard(footer = stringResource(R.string.coros_sync_note, stringResource(R.string.settings_health_connect))) {
        SettingRow(
            stringResource(R.string.coros_connected), "", icon = Icons.Outlined.CheckCircle, color = AppMeaning.Food,
            subtitle = times.lastSuccess?.let { stringResource(R.string.coros_last_synced, dateTime(it)) },
            modifier = Modifier.testTag("settings.coros.connected").semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            onClick = null
        )
        if (times.lastSuccess != null && hasWorkouts?.isEmpty() == true) SettingNote(stringResource(R.string.coros_none_yet))
        SettingsDivider()
        SettingRow(
            stringResource(R.string.coros_sync_now), "", icon = Icons.Outlined.Sync, labelColor = AppColors.Calorie,
            enabled = canSync || state.isSyncing, busy = state.isSyncing, showArrow = false,
            modifier = Modifier.testTag("settings.coros.sync")
        ) { coros.syncNow() }
        Problem(state)
    }
    Disconnect(coros)
}

@Composable
private fun Ended(coros: Coros, state: Coros.State, onSignIn: () -> Unit) {
    SectionCard {
        SettingsNotice(
            stringResource(R.string.coros_error_expired),
            Modifier.padding(horizontal = AppLayout.CardPadding, vertical = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }
        )
        SettingsDivider()
        SettingRow(
            stringResource(R.string.coros_sign_in_again), "", icon = Icons.AutoMirrored.Outlined.Login, labelColor = AppColors.Calorie,
            busy = state.isSigningIn, showArrow = false, modifier = Modifier.testTag("settings.coros.signIn"), onClick = onSignIn
        )
        // The notice above says it already.
        if (state.problem != CorosProblem.ENDED) Problem(state)
    }
    Disconnect(coros)
}

@Composable
private fun Disconnect(coros: Coros) {
    var asks by rememberSaveable { mutableStateOf(false) }
    fun disconnect(removeWorkouts: Boolean) {
        asks = false
        coros.disconnect(removeWorkouts)
    }
    SectionCard {
        SettingRow(
            stringResource(R.string.coros_disconnect), "", icon = Icons.Outlined.LinkOff, color = MaterialTheme.colorScheme.error,
            labelColor = MaterialTheme.colorScheme.error, showArrow = false, modifier = Modifier.testTag("settings.coros.disconnect")
        ) { asks = true }
    }
    if (asks) {
        val red = MaterialTheme.colorScheme.error
        GlassAlertDialog(
            onDismissRequest = { asks = false },
            title = { Text(stringResource(R.string.coros_disconnect_title)) },
            text = { Text(stringResource(R.string.coros_disconnect_body)) },
            confirmButton = {
                TextButton(onClick = { disconnect(removeWorkouts = false) }, Modifier.testTag("settings.coros.keep")) {
                    Text(stringResource(R.string.coros_keep_workouts))
                }
            },
            dismissButton = {
                TextButton(onClick = { asks = false }) { Text(stringResource(R.string.action_cancel)) }
                TextButton(onClick = { disconnect(removeWorkouts = true) }, Modifier.testTag("settings.coros.remove")) {
                    Text(stringResource(R.string.coros_remove_workouts), color = red)
                }
            }
        )
    }
}

/** Why the last try didn't work out, as the last thing in a card. */
@Composable
private fun Problem(state: Coros.State) {
    val text = when (state.problem ?: return) {
        CorosProblem.OFFLINE -> R.string.coros_error_offline
        CorosProblem.SIGN_IN -> R.string.coros_error_sign_in
        CorosProblem.ENDED -> R.string.coros_error_expired
        CorosProblem.REFUSED, CorosProblem.LIMITED, CorosProblem.UNEXPECTED -> R.string.coros_error_unexpected
    }
    SettingsDivider()
    SettingsNotice(
        stringResource(text),
        Modifier.padding(horizontal = AppLayout.CardPadding, vertical = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }
    )
}

private val CorosRegion.nameRes: Int
    get() = when (this) {
        CorosRegion.US -> R.string.coros_region_us
        CorosRegion.EU -> R.string.coros_region_eu
        CorosRegion.CN -> R.string.coros_region_cn
    }

/** In the phone's own clock, and kept apart from the text around it in right-to-left languages. */
@Composable
private fun dateTime(atMillis: Long): String = "\u2068" + DateUtils.formatDateTime(
    LocalContext.current, atMillis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME
) + "\u2069"
