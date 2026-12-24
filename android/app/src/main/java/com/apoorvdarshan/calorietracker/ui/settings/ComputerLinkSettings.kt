package com.apoorvdarshan.calorietracker.ui.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoveToInbox
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.PhonelinkRing
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.computerlink.ComputerLink
import com.apoorvdarshan.calorietracker.services.computerlink.LinkedComputer
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val GUIDE_URL = "https://www.fud-ai.app/guides/connect-computer"

/** Settings → Connect to Computer. A new computer can ask to connect only while this is open. */
@Composable
internal fun ComputerLinkSettings(link: ComputerLink) {
    val state by link.state.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    DisposableEffect(link) {
        link.isPageOpen = true
        onDispose { link.isPageOpen = false }
    }
    // The computer can only reach the phone while the app is on screen.
    DisposableEffect(state.enabled) {
        view.keepScreenOn = state.enabled
        onDispose { view.keepScreenOn = false }
    }

    SectionCard(footer = stringResource(R.string.computer_link_footer)) {
        ToggleRow(
            stringResource(R.string.computer_link_title), state.enabled, icon = Icons.Outlined.Computer,
            switchModifier = Modifier.testTag("settings.computerLink.enabled"), onChange = link::setEnabled
        )
        if (state.enabled) {
            SettingsDivider()
            Status(link, state)
        }
    }
    if (state.enabled) {
        SectionCard(footer = stringResource(R.string.computer_link_tailscale_footer)) {
            ToggleRow(
                stringResource(R.string.computer_link_tailscale), state.usesTailscale, icon = Icons.Outlined.Hub,
                switchModifier = Modifier.testTag("settings.computerLink.tailscale"), onChange = link::setUsesTailscale
            )
            if (state.usesTailscale) {
                SettingsDivider()
                TailscaleStatus(link, state)
            }
        }
        // The notification can be missing, but questions reach a phone in a pocket only with it.
        val askForNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            if (allowed) link.onNotificationsAllowed()
        }
        SectionCard(footer = stringResource(R.string.computer_link_background_footer)) {
            ToggleRow(
                stringResource(R.string.computer_link_background), state.runsInBackground, icon = Icons.Outlined.PhonelinkRing,
                switchModifier = Modifier.testTag("settings.computerLink.background"),
                onChange = { runs ->
                    link.setRunsInBackground(runs)
                    if (runs && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            )
        }
        SectionCard(footer = stringResource(R.string.computer_link_later_footer)) {
            ToggleRow(
                stringResource(R.string.computer_link_later), state.savesForLater, icon = Icons.Outlined.MoveToInbox,
                switchModifier = Modifier.testTag("settings.computerLink.later"), onChange = link::setSavesForLater
            )
        }
    }
    SectionCard {
        SettingRow(stringResource(R.string.computer_link_set_up), "", icon = Icons.Outlined.MenuBook) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, GUIDE_URL.toUri())) }
        }
    }
    if (state.computers.isEmpty()) return
    SectionCard(title = stringResource(R.string.computer_link_computers)) {
        state.computers.forEachIndexed { index, computer ->
            if (index > 0) SettingsDivider()
            ComputerRow(computer, isConnected = computer.id in state.connectedIds) { link.remove(computer) }
        }
    }
    SectionCard(footer = stringResource(R.string.computer_link_asks_first_footer)) {
        ToggleRow(
            stringResource(R.string.computer_link_asks_first), state.asksFirst, icon = Icons.Outlined.PanTool,
            switchModifier = Modifier.testTag("settings.computerLink.asksFirst"), onChange = link::setAsksFirst
        )
    }
}

/** The address as a person types it: the port only when it isn't the usual one. */
private fun ComputerLink.State.typed(address: String) = if (port == ComputerLink.PREFERRED_PORT) address else "$address:$port"

@Composable
private fun TailscaleStatus(link: ComputerLink, state: ComputerLink.State) = Column(
    Modifier.padding(horizontal = AppLayout.CardPadding, vertical = 12.dp)
) {
    val address = remember(state.status) { link.tailscaleAddress() }
    if (address == null) SettingsNotice(stringResource(R.string.computer_link_tailscale_off))
    else SelectionContainer {
        Text(
            stringResource(R.string.computer_link_tailscale_address, state.typed(address)),
            fontSize = 15.sp, lineHeight = 20.sp, color = settingsGrey
        )
    }
}

@Composable
private fun Status(link: ComputerLink, state: ComputerLink.State) = Column(
    Modifier.padding(horizontal = AppLayout.CardPadding, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
) {
    val address = remember(state.status, state.usesTailscale) {
        link.wifiAddress() ?: if (state.usesTailscale) link.tailscaleAddress() else null
    }
    when {
        state.status == ComputerLink.Status.FAILED -> SettingsNotice(stringResource(R.string.computer_link_failed))
        state.status != ComputerLink.Status.READY -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = AppColors.Calorie)
        address == null -> SettingsNotice(stringResource(R.string.computer_link_no_wifi))
        else -> {
            Text(stringResource(R.string.computer_link_ready), fontSize = 15.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurface)
            SelectionContainer {
                Text(
                    stringResource(R.string.computer_link_address, state.typed(address)),
                    fontSize = 15.sp, lineHeight = 20.sp, color = settingsGrey
                )
            }
        }
    }
}

@Composable
private fun ComputerRow(computer: LinkedComputer, isConnected: Boolean, onRemove: () -> Unit) {
    val lastUsed = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(LocalConfiguration.current.locales[0])
        .format(Instant.ofEpochMilli(computer.lastUsedMillis).atZone(ZoneId.systemDefault()))
    val remove = stringResource(R.string.computer_link_remove, computer.name)
    SettingRow(
        computer.name, "", icon = Icons.Outlined.Computer,
        subtitle = if (isConnected) stringResource(R.string.computer_link_connected) else stringResource(R.string.computer_link_last_used, lastUsed),
        trailing = {
            SettingsPillButton(
                stringResource(R.string.action_remove), onRemove,
                Modifier.semantics { contentDescription = remove }, color = MaterialTheme.colorScheme.error
            )
        },
        onClick = null
    )
}
