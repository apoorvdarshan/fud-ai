package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.SpeechProvider
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelId

@Composable
internal fun SpeechProviderSettings(
    ui: SettingsUiState,
    vm: SettingsViewModel,
    container: AppContainer,
    onSheet: (SettingsSheet) -> Unit
) {
    SectionCard {
        val localSpeech = listOf(LocalModelId.WHISPER_BASE, LocalModelId.PARAKEET_V3, LocalModelId.QWEN3_ASR)
            .mapNotNull(ui.localModelStates::get)
        if (localSpeech.isNotEmpty()) {
            SettingsSubsectionHeader(
                title = stringResource(R.string.settings_on_device_models),
                icon = Icons.Outlined.Download,
                infoText = stringResource(R.string.settings_on_device_models_info)
            )
            for (localModel in localSpeech) {
                LocalModelRow(
                    state = localModel,
                    onDownload = { vm.downloadLocalModel(localModel.descriptor.id) },
                    onDelete = { vm.deleteLocalModel(localModel.descriptor.id) }
                )
                HorizontalDivider()
            }
        }
        SettingsSubsectionHeader(
            title = stringResource(R.string.settings_section_speech),
            icon = Icons.Outlined.Mic,
            infoText = stringResource(R.string.settings_info_speech_to_text)
        )
        SettingRow(
            stringResource(R.string.settings_ai_provider),
            stringResource(ui.selectedSpeech.displayNameRes),
            leadingContent = { SpeechProviderBrandIcon(ui.selectedSpeech, Modifier.size(19.dp)) }
        ) { onSheet(SettingsSheet.SPEECH_PROVIDER) }
        HorizontalDivider()
        SettingRow(
            stringResource(R.string.settings_speech_language),
            stringResource(ui.selectedSpeechLanguage.displayNameRes),
            icon = Icons.Outlined.Language
        ) { onSheet(SettingsSheet.SPEECH_LANGUAGE) }
        if (ui.selectedSpeech.recordedModelChoices.size > 1) {
            val model by remember(ui.selectedSpeech) { container.prefs.selectedRecordedSpeechModel(ui.selectedSpeech) }
                .collectAsState(initial = ui.selectedSpeech.defaultModel)
            HorizontalDivider()
            SettingRow(stringResource(R.string.settings_speech_model), model, icon = Icons.Outlined.Tune) {
                onSheet(SettingsSheet.SPEECH_MODEL)
            }
        }
        if (ui.selectedSpeech.requiresApiKey) {
            HorizontalDivider()
            SettingRow(
                stringResource(R.string.settings_api_key),
                ui.speechApiKeyMasked.ifEmpty { stringResource(R.string.settings_not_set) },
                icon = Icons.Outlined.Key
            ) { onSheet(SettingsSheet.SPEECH_KEY) }
        }
        HorizontalDivider()
        SettingsSubsectionHeader(
            title = stringResource(R.string.settings_section_speech_fallback),
            icon = Icons.Outlined.Refresh,
            infoText = stringResource(R.string.settings_info_speech_fallback)
        )
        if (ui.selectedSpeech != SpeechProvider.NATIVE) {
            ToggleRow(
                stringResource(R.string.settings_enable_fallback),
                ui.speechFallbackEnabled,
                icon = Icons.Outlined.Refresh,
                onChange = vm::setSpeechFallbackEnabled
            )
            if (ui.speechFallbackEnabled) {
                HorizontalDivider()
                SettingRow(
                    stringResource(R.string.settings_ai_provider),
                    stringResource(ui.speechFallbackProvider.displayNameRes),
                    leadingContent = { SpeechProviderBrandIcon(ui.speechFallbackProvider, Modifier.size(19.dp)) }
                ) { onSheet(SettingsSheet.SPEECH_FALLBACK_PROVIDER) }
                HorizontalDivider()
                SettingRow(
                    stringResource(R.string.settings_speech_language),
                    stringResource(ui.speechFallbackLanguage.displayNameRes),
                    icon = Icons.Outlined.Language
                ) { onSheet(SettingsSheet.SPEECH_FALLBACK_LANGUAGE) }
                if (ui.speechFallbackProvider.recordedModelChoices.size > 1) {
                    val model by remember(ui.speechFallbackProvider) {
                        container.prefs.selectedRecordedSpeechModel(ui.speechFallbackProvider)
                    }.collectAsState(initial = ui.speechFallbackProvider.defaultModel)
                    HorizontalDivider()
                    SettingRow(stringResource(R.string.settings_speech_model), model, icon = Icons.Outlined.Tune) {
                        onSheet(SettingsSheet.SPEECH_FALLBACK_MODEL)
                    }
                }
                if (ui.speechFallbackProvider.requiresApiKey) {
                    HorizontalDivider()
                    SettingRow(
                        stringResource(R.string.settings_api_key),
                        ui.speechFallbackApiKeyMasked.ifEmpty { stringResource(R.string.settings_not_set) },
                        icon = Icons.Outlined.Key
                    ) { onSheet(SettingsSheet.SPEECH_FALLBACK_KEY) }
                }
            }
        }
    }
}
