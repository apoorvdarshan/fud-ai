package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelId
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

@Composable
internal fun AiProviderSettings(
    ui: SettingsUiState,
    vm: SettingsViewModel,
    geminiTimeout: Int,
    onSheet: (SettingsSheet) -> Unit
) {
    SectionCard {
        val localAI = listOf(LocalModelId.GEMMA_4_E2B, LocalModelId.GEMMA_4_E4B)
            .mapNotNull(ui.localModelStates::get)
        if (localAI.isNotEmpty()) {
            SettingsSubsectionHeader(
                title = stringResource(R.string.settings_on_device_models),
                icon = Icons.Outlined.Download,
                infoText = stringResource(R.string.settings_on_device_models_info)
            )
            for (localModel in localAI) {
                LocalModelRow(
                    state = localModel,
                    onDownload = { vm.downloadLocalModel(localModel.descriptor.id) },
                    onDelete = { vm.deleteLocalModel(localModel.descriptor.id) }
                )
                HorizontalDivider()
            }
        }
        SettingsSubsectionHeader(
            title = stringResource(R.string.settings_section_ai),
            icon = Icons.Outlined.SmartToy,
            infoText = stringResource(R.string.settings_info_primary_ai)
        )
        SettingRow(
            stringResource(R.string.settings_ai_provider),
            stringResource(ui.selectedAI.displayNameRes),
            leadingContent = { AIProviderBrandIcon(ui.selectedAI, Modifier.size(19.dp)) }
        ) { onSheet(SettingsSheet.AI_PROVIDER) }
        HorizontalDivider()
        SettingRow(stringResource(R.string.settings_ai_model), ui.selectedModel.ifEmpty { stringResource(R.string.settings_ai_model_unset) }, icon = Icons.Outlined.Tune) { onSheet(SettingsSheet.AI_MODEL) }
        if (ui.selectedAI.requiresApiKey) {
            HorizontalDivider()
            SettingRow(stringResource(R.string.settings_api_key), ui.apiKeyMasked.ifEmpty { stringResource(R.string.settings_not_set) }, icon = Icons.Outlined.Key) { onSheet(SettingsSheet.API_KEY) }
        }
        if (ui.selectedAI.requiresCustomEndpoint || ui.selectedAI == AIProvider.OLLAMA) {
            HorizontalDivider()
            SettingRow(
                if (ui.selectedAI.requiresCustomEndpoint) stringResource(R.string.settings_base_url) else stringResource(R.string.settings_server_url),
                stringResource(R.string.settings_tap_to_edit),
                icon = Icons.Outlined.Link
            ) { onSheet(SettingsSheet.CUSTOM_BASE_URL) }
            HorizontalDivider()
            SettingRow(
                stringResource(R.string.settings_request_timeout),
                stringResource(R.string.settings_seconds_format, ui.aiRequestTimeoutSeconds),
                icon = Icons.Outlined.Schedule
            ) { onSheet(SettingsSheet.REQUEST_TIMEOUT) }
        }
        if (ui.selectedAI == AIProvider.GEMINI ||
            (ui.separateTextProviderEnabled && ui.selectedTextAI == AIProvider.GEMINI) ||
            (ui.fallbackEnabled && ui.fallbackProvider == AIProvider.GEMINI) ||
            (ui.textFallbackEnabled && ui.textFallbackProvider == AIProvider.GEMINI)) {
            HorizontalDivider()
            SettingRow(
                stringResource(R.string.settings_gemini_timeout),
                if (geminiTimeout == 0) stringResource(R.string.settings_app_language_system)
                else stringResource(R.string.settings_seconds_format, geminiTimeout),
                icon = Icons.Outlined.Schedule
            ) { onSheet(SettingsSheet.GEMINI_TIMEOUT) }
        }
        if (ui.selectedAI == AIProvider.OPENROUTER ||
            (ui.separateTextProviderEnabled && ui.selectedTextAI == AIProvider.OPENROUTER) ||
            (ui.fallbackEnabled && ui.fallbackProvider == AIProvider.OPENROUTER) ||
            (ui.textFallbackEnabled && ui.textFallbackProvider == AIProvider.OPENROUTER)) {
            HorizontalDivider()
            SettingRow(
                stringResource(R.string.settings_reasoning_effort),
                stringResource(ui.openRouterReasoningEffort.labelRes),
                icon = Icons.Outlined.Tune
            ) { onSheet(SettingsSheet.REASONING_EFFORT) }
        }
        // The shared limit already applies to compatible fallback requests, too.
        if (ui.selectedAI.apiFormat != AIProvider.ApiFormat.GEMINI ||
            (ui.separateTextProviderEnabled && ui.selectedTextAI.apiFormat != AIProvider.ApiFormat.GEMINI) ||
            (ui.fallbackEnabled && ui.fallbackProvider.apiFormat != AIProvider.ApiFormat.GEMINI) ||
            (ui.textFallbackEnabled && ui.textFallbackProvider.apiFormat != AIProvider.ApiFormat.GEMINI)) {
            HorizontalDivider()
            SettingRow(
                stringResource(R.string.settings_max_tokens),
                ui.maxResponseTokens.toString(),
                icon = Icons.Outlined.Numbers
            ) { onSheet(SettingsSheet.MAX_TOKENS) }
        }
        HorizontalDivider()
        SettingsSubsectionHeader(
            title = stringResource(R.string.settings_section_text_ai),
            icon = Icons.Outlined.SmartToy,
            infoText = stringResource(R.string.settings_info_text_ai)
        )
        ToggleRow(
            stringResource(R.string.settings_use_separate_text_provider),
            ui.separateTextProviderEnabled,
            icon = Icons.Outlined.SmartToy,
            onChange = vm::setSeparateTextProviderEnabled
        )
        if (ui.separateTextProviderEnabled) {
            HorizontalDivider()
            SettingRow(
                stringResource(R.string.settings_ai_provider),
                stringResource(ui.selectedTextAI.displayNameRes),
                leadingContent = { AIProviderBrandIcon(ui.selectedTextAI, Modifier.size(19.dp)) }
            ) { onSheet(SettingsSheet.TEXT_PROVIDER) }
            HorizontalDivider()
            SettingRow(
                stringResource(R.string.settings_ai_model),
                ui.selectedTextModel.ifEmpty { stringResource(R.string.settings_ai_model_unset) },
                icon = Icons.Outlined.Tune
            ) { onSheet(SettingsSheet.TEXT_MODEL) }
            if (ui.selectedTextAI.requiresApiKey) {
                HorizontalDivider()
                SettingRow(
                    stringResource(R.string.settings_api_key),
                    ui.textApiKeyMasked.ifEmpty { stringResource(R.string.settings_not_set) },
                    icon = Icons.Outlined.Key
                ) { onSheet(SettingsSheet.TEXT_KEY) }
            }
            if (ui.selectedTextAI.requiresCustomEndpoint || ui.selectedTextAI == AIProvider.OLLAMA) {
                HorizontalDivider()
                SettingRow(
                    if (ui.selectedTextAI.requiresCustomEndpoint) stringResource(R.string.settings_base_url) else stringResource(R.string.settings_server_url),
                    stringResource(R.string.settings_tap_to_edit),
                    icon = Icons.Outlined.Link
                ) { onSheet(SettingsSheet.TEXT_BASE_URL) }
                if (!ui.selectedAI.usesConfigurableRequestTimeout) {
                    HorizontalDivider()
                    SettingRow(
                        stringResource(R.string.settings_request_timeout),
                        stringResource(R.string.settings_seconds_format, ui.aiRequestTimeoutSeconds),
                        icon = Icons.Outlined.Schedule
                    ) { onSheet(SettingsSheet.REQUEST_TIMEOUT) }
                }
            }
        }
        HorizontalDivider()
        SettingsSubsectionHeader(
            title = stringResource(R.string.settings_section_text_fallback),
            icon = Icons.Outlined.Refresh,
            infoText = stringResource(R.string.settings_info_text_fallback)
        )
        ToggleRow(
            stringResource(R.string.settings_enable_fallback),
            ui.textFallbackEnabled,
            icon = Icons.Outlined.Refresh,
            onChange = vm::setTextFallbackEnabled
        )
        if (ui.textFallbackEnabled) {
            HorizontalDivider()
            SettingRow(
                stringResource(R.string.settings_ai_provider),
                stringResource(ui.textFallbackProvider.displayNameRes),
                leadingContent = { AIProviderBrandIcon(ui.textFallbackProvider, Modifier.size(19.dp)) }
            ) { onSheet(SettingsSheet.TEXT_FALLBACK_PROVIDER) }
            HorizontalDivider()
            SettingRow(
                stringResource(R.string.settings_ai_model),
                ui.textFallbackModel.ifEmpty { stringResource(R.string.settings_ai_model_unset) },
                icon = Icons.Outlined.Tune
            ) { onSheet(SettingsSheet.TEXT_FALLBACK_MODEL) }
            if (ui.textFallbackProvider.requiresApiKey) {
                HorizontalDivider()
                SettingRow(
                    stringResource(R.string.settings_api_key),
                    ui.textFallbackApiKeyMasked.ifEmpty { stringResource(R.string.settings_not_set) },
                    icon = Icons.Outlined.Key
                ) { onSheet(SettingsSheet.TEXT_FALLBACK_KEY) }
            }
            if (ui.textFallbackProvider.requiresCustomEndpoint || ui.textFallbackProvider == AIProvider.OLLAMA) {
                HorizontalDivider()
                SettingRow(
                    if (ui.textFallbackProvider.requiresCustomEndpoint) stringResource(R.string.settings_base_url) else stringResource(R.string.settings_server_url),
                    stringResource(R.string.settings_tap_to_edit),
                    icon = Icons.Outlined.Link
                ) { onSheet(SettingsSheet.TEXT_FALLBACK_BASE_URL) }
            }
        }
        HorizontalDivider()
        SettingsSubsectionHeader(
            title = stringResource(R.string.settings_section_fallback),
            icon = Icons.Outlined.Refresh,
            infoText = stringResource(R.string.settings_info_image_fallback)
        )
        ToggleRow(
            stringResource(R.string.settings_enable_fallback),
            ui.fallbackEnabled,
            icon = Icons.Outlined.Refresh,
            onChange = { vm.setFallbackEnabled(it) }
        )
        if (ui.fallbackEnabled) {
            HorizontalDivider()
            SettingRow(
                stringResource(R.string.settings_ai_provider),
                stringResource(ui.fallbackProvider.displayNameRes),
                leadingContent = { AIProviderBrandIcon(ui.fallbackProvider, Modifier.size(19.dp)) }
            ) { onSheet(SettingsSheet.FALLBACK_PROVIDER) }
            HorizontalDivider()
            SettingRow(
                stringResource(R.string.settings_ai_model),
                ui.fallbackModel.ifEmpty { stringResource(R.string.settings_ai_model_unset) },
                icon = Icons.Outlined.Tune
            ) { onSheet(SettingsSheet.FALLBACK_MODEL) }
            if (ui.fallbackProvider.requiresApiKey) {
                HorizontalDivider()
                SettingRow(
                    stringResource(R.string.settings_api_key),
                    ui.fallbackApiKeyMasked.ifEmpty { stringResource(R.string.settings_not_set) },
                    icon = Icons.Outlined.Key
                ) { onSheet(SettingsSheet.FALLBACK_KEY) }
            }
            if (ui.fallbackProvider.requiresCustomEndpoint || ui.fallbackProvider == AIProvider.OLLAMA) {
                HorizontalDivider()
                SettingRow(
                    if (ui.fallbackProvider.requiresCustomEndpoint) stringResource(R.string.settings_base_url) else stringResource(R.string.settings_server_url),
                    stringResource(R.string.settings_tap_to_edit),
                    icon = Icons.Outlined.Link
                ) { onSheet(SettingsSheet.FALLBACK_BASE_URL) }
                if (!ui.selectedAI.usesConfigurableRequestTimeout) {
                    HorizontalDivider()
                    SettingRow(
                        stringResource(R.string.settings_request_timeout),
                        stringResource(R.string.settings_seconds_format, ui.aiRequestTimeoutSeconds),
                        icon = Icons.Outlined.Schedule
                    ) { onSheet(SettingsSheet.REQUEST_TIMEOUT) }
                }
            }
        }
    }

    // Custom instructions remain a separate writing surface below the
    // provider category so the configuration card stays easy to scan.
    SectionCard(title = stringResource(R.string.settings_section_custom_instructions)) {
        CustomInstructionsBlock(
            initial = ui.userContext,
            placeholder = stringResource(R.string.settings_custom_instructions_placeholder),
            onSave = { vm.setUserContext(it) }
        )
        Text(
            stringResource(R.string.settings_custom_instructions_footer),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
}

/**
 * Multi-line text editor with a Save row at the bottom that pulses brand pink
 * when the current text differs from the persisted value, mirrors iOS Custom
 * AI Instructions section.
 */
@Composable
private fun CustomInstructionsBlock(
    initial: String,
    placeholder: String,
    onSave: (String) -> Unit
) {
    var text by remember(initial) { mutableStateOf(initial) }
    var saved by remember(initial) { mutableStateOf(initial) }
    val hasChanges = text != saved
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        FudGlassTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = placeholder,
            modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
            singleLine = false,
            minLines = 4,
            maxLines = 6
        )
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = {
                onSave(text)
                saved = text.trim()
                text = saved
            },
            enabled = hasChanges,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = if (hasChanges) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.settings_save),
                color = if (hasChanges) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
