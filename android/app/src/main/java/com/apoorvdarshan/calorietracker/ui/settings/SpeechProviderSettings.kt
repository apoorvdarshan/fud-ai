package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.SpeechLanguage
import com.apoorvdarshan.calorietracker.models.SpeechProvider
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelId
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

@Composable
internal fun SpeechProviderSettings(ui: SettingsUiState, vm: SettingsViewModel) {
    SectionCard(stringResource(R.string.settings_section_speech), help = R.string.settings_help_speech_to_text,
        footer = stringResource(ui.selectedSpeech.descriptionRes)) {
        SpeechRows(ui, vm, backup = false)
    }
    SectionCard(stringResource(R.string.model_backup), SettingsTarget.FALLBACK, R.string.settings_help_speech_backup) {
        if (ui.selectedSpeech == SpeechProvider.NATIVE) {
            SettingRow(stringResource(R.string.settings_ai_provider), stringResource(R.string.voice_provider_automatic),
                Icons.AutoMirrored.Outlined.AltRoute, wrapValue = true, onClick = null)
        } else {
            SpeechRows(ui, vm, backup = true)
        }
    }
    val local = listOf(LocalModelId.WHISPER_BASE, LocalModelId.PARAKEET_V3, LocalModelId.QWEN3_ASR)
        .mapNotNull(ui.localModelStates::get)
    if (local.isNotEmpty()) {
        SectionCard(stringResource(R.string.settings_on_device_models), SettingsTarget.DOWNLOADS,
            R.string.settings_on_device_models_info) {
            for (state in local) {
                if (state != local.first()) SettingsDivider()
                LocalModelRow(state, { vm.downloadLocalModel(state.descriptor.id) },
                    { vm.deleteLocalModel(state.descriptor.id) })
            }
        }
    }
}

@Composable
private fun SpeechRows(ui: SettingsUiState, vm: SettingsViewModel, backup: Boolean) {
    val current = if (backup) ui.speechFallbackProvider.takeIf { ui.speechFallbackEnabled } else ui.selectedSpeech
    val options = if (backup) ui.availableSpeechFallbackProviders.filter { it != ui.selectedSpeech }
        else ui.availableSpeechProviders
    InlinePicker(stringResource(if (backup) R.string.settings_ai_provider else R.string.label_primary),
        stringResource(current?.displayNameRes ?: R.string.hosted_plan_none), {
            if (current != null) SpeechProviderBrandIcon(current, Modifier.size(20.dp))
            else Icon(Icons.AutoMirrored.Outlined.AltRoute, null, tint = AppColors.Calorie)
        }) { close ->
        if (backup) {
            MenuOption(stringResource(R.string.hosted_plan_none), current == null) {
                close()
                vm.setSpeechFallbackEnabled(false)
            }
        }
        for (option in options) {
            MenuOption(stringResource(option.displayNameRes), current == option,
                leading = { SpeechProviderBrandIcon(option, Modifier.size(20.dp)) }) {
                close()
                if (backup) vm.selectSpeechFallbackProvider(option) else vm.selectSpeech(option)
            }
        }
    }
    if (current == null) return
    key(current) {
        if (current.recordedModelChoices.size > 1) {
            val model by remember { vm.container.prefs.selectedRecordedSpeechModel(current) }
                .collectAsState(initial = current.defaultModel)
            SettingsDivider()
            SettingChoiceRow(stringResource(R.string.settings_ai_model), model, current.recordedModelChoices,
                Icons.Outlined.Psychology, optionLabel = { it }) { vm.selectRecordedSpeechModel(current, it) }
        } else if (current.defaultModel.isNotBlank()) {
            SettingsDivider()
            SettingRow(stringResource(R.string.settings_ai_model), current.defaultModel, Icons.Outlined.Psychology,
                wrapValue = true, onClick = null)
        }
        SettingsDivider()
        SettingChoiceRow(stringResource(R.string.settings_speech_language),
            if (backup) ui.speechFallbackLanguage else ui.selectedSpeechLanguage,
            SpeechLanguage.optionsFor(current), Icons.Outlined.Language,
            optionLabel = { stringResource(it.displayNameRes) },
            subtitle = {
                when (it) {
                    SpeechLanguage.PROVIDER_AUTO -> stringResource(R.string.speech_language_provider_auto_subtitle)
                    SpeechLanguage.DEVICE -> stringResource(R.string.speech_language_device_subtitle)
                    else -> null
                }
            }, onSelect = if (backup) vm::selectSpeechFallbackLanguage else vm::selectSpeechLanguage)
        if (current.requiresApiKey) {
            SettingsDivider()
            val masked = if (backup) ui.speechFallbackApiKeyMasked else ui.speechApiKeyMasked
            SpeechKey(current, masked, vm.container.keyStore.hasDedicatedSpeechKey(current),
                if (backup) vm::setSpeechFallbackApiKey else vm::setSpeechApiKey)
        }
    }
}

@Composable
private fun SpeechKey(provider: SpeechProvider, masked: String, dedicated: Boolean, save: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var value by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    fun close() { expanded = false; value = ""; confirm = false }
    val state: (@Composable () -> Unit)? = when {
        masked.isEmpty() -> { { MissingKeyTag() } }
        dedicated -> { { AppStatusTag(stringResource(R.string.settings_saved), icon = Icons.Filled.CheckCircle) } }
        else -> null
    }
    val beside = state?.takeIf { !stacksForLargeText }
    SettingRow(stringResource(R.string.settings_api_key),
        if (masked.isEmpty() || dedicated) "" else stringResource(R.string.settings_category_ai_providers), Icons.Outlined.Key,
        wrapValue = true, expanded = expanded, below = { if (beside == null) state?.invoke() },
        trailing = beside?.let { tag ->
            {
                tag()
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null,
                    Modifier.padding(start = 4.dp).size(20.dp), MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f))
            }
        }) { if (expanded) close() else expanded = true }
    if (!expanded) return
    Column(Modifier.padding(horizontal = AppLayout.CardPadding).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FudGlassTextField(value, { value = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = stringResource(provider.apiKeyPlaceholderRes),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            if (dedicated) SettingsPillButton(stringResource(R.string.settings_clear_key), { confirm = true }, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = ::close) { Text(stringResource(R.string.action_cancel), color = settingsGrey) }
            SettingsPillButton(stringResource(R.string.action_save), { save(value.trim()); close() }, enabled = value.isNotBlank())
        }
    }
    if (confirm) GlassAlertDialog(onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.settings_clear_key)) },
        text = { Text(stringResource(R.string.sheet_speech_api_key_format, stringResource(provider.displayNameRes))) },
        confirmButton = { TextButton(onClick = { save(""); close() }) { Text(stringResource(R.string.action_delete)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) } })
}
