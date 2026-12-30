package com.apoorvdarshan.calorietracker.ui.settings

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.services.chatgptlink.ChatGptLink
import com.apoorvdarshan.calorietracker.services.chatgptlink.ChatGptLinkChange
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

private const val CHATGPT_URL = "https://chatgpt.com"

/** Settings → Connect to ChatGPT: off, on with a code to type in ChatGPT, or connected. */
@Composable
internal fun ChatGptLinkSettings(link: ChatGptLink, waterUnit: WaterUnit) {
    val state by link.state.collectAsState()
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(link, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { link.watch() }
    }
    if (!state.isLoaded) return
    when {
        !state.isOn -> OffPage(link, state)
        !state.isConnected -> CodePage(link, state)
        else -> ConnectedPage(link, state, waterUnit)
    }
}

@Composable
private fun OffPage(link: ChatGptLink, state: ChatGptLink.State) = SectionCard {
    Texts {
        Body(stringResource(R.string.chatgpt_link_intro))
        Body(stringResource(R.string.chatgpt_link_copied), color = settingsGrey)
        Body(stringResource(R.string.chatgpt_link_shared), color = settingsGrey)
        if (state.couldNotConnect) SettingsNotice(stringResource(R.string.weight_study_failed))
    }
    SettingsDivider()
    ActionRow(R.string.chatgpt_link_turn_on, Icons.Outlined.PowerSettingsNew, "turnOn", busy = state.isBusy) { link.turnOn() }
}

@Composable
private fun CodePage(link: ChatGptLink, state: ChatGptLink.State) {
    val context = LocalContext.current
    val code = state.code
    var copied by remember(code) { mutableStateOf(false) }
    SectionCard {
        Texts {
            Step(1, stringResource(R.string.chatgpt_link_step_open))
            Step(2, stringResource(R.string.chatgpt_link_step_code))
            if (code != null) {
                Text(
                    code.code.chunked(4).joinToString(" "),
                    // Read one character at a time.
                    Modifier.fillMaxWidth().testTag("settings.chatGptLink.code")
                        .semantics { contentDescription = code.code.toList().joinToString(" ") },
                    style = TextStyle(textDirection = TextDirection.Ltr),
                    fontFamily = FontFamily.Monospace, fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface
                )
                Body(
                    stringResource(R.string.chatgpt_link_valid_until, time(code.expires)),
                    Modifier.fillMaxWidth(), color = settingsGrey, textAlign = TextAlign.Center
                )
            }
            SettingsNotice(stringResource(R.string.chatgpt_link_warning))
            if (state.couldNotConnect) SettingsNotice(stringResource(R.string.weight_study_failed))
        }
        if (code != null) {
            SettingsDivider()
            ActionRow(
                R.string.chatgpt_link_copy_code, Icons.Outlined.ContentCopy, "copy",
                trailing = if (!copied) null else {
                    { AppStatusTag(stringResource(R.string.bluetooth_scale_copied), icon = Icons.Filled.Check) }
                }
            ) {
                context.copyCode(code.code)
                copied = true
            }
        }
        SettingsDivider()
        ActionRow(R.string.chatgpt_link_new_code, Icons.Outlined.Refresh, "newCode", busy = state.isBusy) { link.newCode() }
        SettingsDivider()
        OpenChatGpt()
    }
    TurnOff(link)
}

@Composable
private fun ConnectedPage(link: ChatGptLink, state: ChatGptLink.State, waterUnit: WaterUnit) {
    SectionCard {
        SettingRow(
            stringResource(R.string.chatgpt_link_connected), "", icon = Icons.Outlined.CheckCircle, color = AppMeaning.Food,
            subtitle = state.lastUsed?.let { stringResource(R.string.chatgpt_link_last_used, dateTime(it)) },
            modifier = Modifier.testTag("settings.chatGptLink.connected").semantics { liveRegion = LiveRegionMode.Polite },
            onClick = null
        )
        SettingsDivider()
        ToggleRow(
            stringResource(R.string.chatgpt_link_writes), state.writes, icon = Icons.Outlined.Edit,
            switchModifier = Modifier.testTag("settings.chatGptLink.writes"), onChange = { link.setWrites(it) }
        )
        SettingsDivider()
        OpenChatGpt()
    }
    if (state.changes.isEmpty()) {
        SettingsFootnote(stringResource(R.string.chatgpt_link_changes_footer))
    } else {
        SectionCard(title = stringResource(R.string.chatgpt_link_changes), footer = stringResource(R.string.chatgpt_link_changes_footer)) {
            state.changes.forEachIndexed { index, change ->
                if (index > 0) SettingsDivider()
                ChangeRow(change, waterUnit)
            }
        }
    }
    TurnOff(link)
}

@Composable
private fun ChangeRow(change: ChatGptLinkChange, waterUnit: WaterUnit) {
    val isWater = change.kind == ChatGptLinkChange.Kind.WATER
    val done = stringResource(
        when (change.kind) {
            ChatGptLinkChange.Kind.LOGGED, ChatGptLinkChange.Kind.WATER -> R.string.chatgpt_link_added
            ChatGptLinkChange.Kind.UPDATED -> R.string.chatgpt_link_changed
            ChatGptLinkChange.Kind.DELETED -> R.string.chatgpt_link_deleted
        }
    )
    SettingRow(
        if (isWater) stringResource(R.string.computer_link_water) else change.name,
        if (isWater) waterUnit.format(change.amount) else energyText(change.amount),
        icon = if (isWater) Icons.Outlined.WaterDrop else Icons.Outlined.Restaurant,
        color = if (isWater) AppMeaning.Water else AppMeaning.Food,
        subtitle = "$done · ${dateTime(Instant.ofEpochMilli(change.atMillis))}",
        modifier = Modifier.semantics(mergeDescendants = true) {},
        onClick = null
    )
}

@Composable
private fun OpenChatGpt() {
    val context = LocalContext.current
    ActionRow(R.string.chatgpt_link_open, Icons.AutoMirrored.Outlined.OpenInNew, "open") {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, CHATGPT_URL.toUri())) }
    }
}

@Composable
private fun TurnOff(link: ChatGptLink) = SectionCard(footer = stringResource(R.string.chatgpt_link_shared)) {
    val label = stringResource(R.string.chatgpt_link_turn_off)
    SettingRow(
        label, "", icon = Icons.Outlined.DeleteOutline, color = MaterialTheme.colorScheme.error,
        labelColor = MaterialTheme.colorScheme.error, showArrow = false,
        modifier = Modifier.testTag("settings.chatGptLink.turnOff")
    ) { link.turnOff() }
}

@Composable
private fun ActionRow(
    label: Int,
    icon: ImageVector,
    tag: String,
    busy: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) = SettingRow(
    stringResource(label), "", icon = icon, labelColor = AppColors.Calorie, busy = busy, showArrow = false, trailing = trailing,
    modifier = Modifier.testTag("settings.chatGptLink.$tag"), onClick = onClick
)

@Composable
private fun Texts(content: @Composable () -> Unit) = Column(
    Modifier.padding(horizontal = AppLayout.CardPadding, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
) { content() }

@Composable
private fun Step(number: Int, text: String) = Row(Modifier.semantics(mergeDescendants = true) {}) {
    Body("$number.", Modifier.widthIn(min = 24.dp), color = AppColors.Calorie)
    Body(text)
}

@Composable
private fun Body(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    textAlign: TextAlign? = null
) = Text(text, modifier, fontSize = 15.sp, lineHeight = 21.sp, color = color, textAlign = textAlign)

/** The phone's own 12- or 24-hour clock. */
@Composable
private fun time(at: Instant): String =
    DateFormat.getTimeFormat(LocalContext.current).format(Date.from(at))

@Composable
private fun dateTime(at: Instant): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(LocalConfiguration.current.locales[0]).format(at.atZone(ZoneId.systemDefault()))

/** Whoever has the code can read the diary, so the phone doesn't show it in the clipboard preview. */
private fun Context.copyCode(code: String) {
    val clip = ClipData.newPlainText("Fud AI", code)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(clip)
}
