package com.apoorvdarshan.calorietracker.ui.settings

import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.SpeechLanguage
import com.apoorvdarshan.calorietracker.models.SpeechProvider
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelId
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

@Composable
internal fun SpeechProviderSettings(ui: SettingsUiState, vm: SettingsViewModel) {
    SectionCard {
        SettingsSubsectionHeader(stringResource(R.string.settings_section_speech), Icons.Outlined.Mic,
            stringResource(R.string.settings_info_speech_to_text))
        SpeechRows(ui, vm, backup = false)
    }
    Text(stringResource(ui.selectedSpeech.descriptionRes), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp))
    SectionCard(target = SettingsTarget.FALLBACK) {
        SettingsSubsectionHeader(stringResource(R.string.model_backup), Icons.Outlined.Refresh,
            stringResource(R.string.settings_info_speech_fallback))
        if (ui.selectedSpeech == SpeechProvider.NATIVE) {
            SettingRow(stringResource(R.string.settings_ai_provider), stringResource(R.string.voice_provider_automatic),
                Icons.Outlined.Refresh, wrapValue = true, onClick = null)
        } else {
            SpeechRows(ui, vm, backup = true)
        }
    }
    val local = listOf(LocalModelId.WHISPER_BASE, LocalModelId.PARAKEET_V3, LocalModelId.QWEN3_ASR)
        .mapNotNull(ui.localModelStates::get)
    if (local.isNotEmpty()) {
        SectionCard(target = SettingsTarget.DOWNLOADS) {
            SettingsSubsectionHeader(stringResource(R.string.settings_on_device_models), Icons.Outlined.Download,
                stringResource(R.string.settings_on_device_models_info))
            for (state in local) {
                HorizontalDivider()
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
            else Icon(Icons.Outlined.Refresh, null, tint = AppColors.Calorie)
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
            HorizontalDivider()
            SettingChoiceRow(stringResource(R.string.settings_ai_model), model, current.recordedModelChoices,
                Icons.Outlined.Tune, optionLabel = { it }) { vm.selectRecordedSpeechModel(current, it) }
        } else if (current.defaultModel.isNotBlank()) {
            HorizontalDivider()
            SettingRow(stringResource(R.string.settings_ai_model), current.defaultModel, Icons.Outlined.Tune,
                wrapValue = true, onClick = null)
        }
        HorizontalDivider()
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
            HorizontalDivider()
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
    val summary = when {
        masked.isEmpty() -> stringResource(R.string.model_missing)
        dedicated -> stringResource(R.string.settings_saved)
        else -> stringResource(R.string.settings_category_ai_providers)
    }
    SettingRow(stringResource(R.string.settings_api_key), summary, Icons.Outlined.Key,
        wrapValue = true, expanded = expanded) { if (expanded) close() else expanded = true }
    if (!expanded) return
    FudGlassTextField(value, { value = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), singleLine = true,
        placeholder = stringResource(provider.apiKeyPlaceholderRes),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    Row(Modifier.padding(horizontal = 8.dp)) {
        if (dedicated) TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.settings_clear_key)) }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = ::close) { Text(stringResource(R.string.action_cancel)) }
        TextButton(enabled = value.isNotBlank(), onClick = { save(value.trim()); close() }) {
            Text(stringResource(R.string.action_save))
        }
    }
    if (confirm) GlassAlertDialog(onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.settings_clear_key)) },
        text = { Text(stringResource(R.string.sheet_speech_api_key_format, stringResource(provider.displayNameRes))) },
        confirmButton = { TextButton(onClick = { save(""); close() }) { Text(stringResource(R.string.action_delete)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) } })
}
