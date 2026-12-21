package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.ModelChoice
import com.apoorvdarshan.calorietracker.models.ModelServers
import com.apoorvdarshan.calorietracker.models.ModelSlot
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelId
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val ModelSlot.title get() = if (backup) R.string.model_backup else R.string.label_primary
private val ModelSlot.group get() = if (photo) R.string.model_photos else R.string.model_text

internal fun SettingsUiState.choice(slot: ModelSlot) = when (slot) {
    ModelSlot.PHOTO -> ModelChoice(selectedAI, selectedModel)
    ModelSlot.TEXT -> ModelChoice(selectedTextAI, selectedTextModel).takeIf { separateTextProviderEnabled }
    ModelSlot.PHOTO_BACKUP -> ModelChoice(fallbackProvider, fallbackModel).takeIf { fallbackEnabled }
    ModelSlot.TEXT_BACKUP -> ModelChoice(textFallbackProvider, textFallbackModel).takeIf { textFallbackEnabled }
}

internal fun SettingsUiState.conflicts(
    slot: ModelSlot, draft: ModelChoice?, servers: ModelServers, url: String = ""
): Boolean {
    fun selected(target: ModelSlot) = if (slot == target) draft else choice(target)
    val photo = selected(ModelSlot.PHOTO)
    val text = selected(ModelSlot.TEXT) ?: photo
    fun duplicate(primary: ModelChoice?, backup: ModelChoice?): Boolean {
        if (primary == null || primary != backup) return false
        val editingServer = draft?.provider == primary.provider
        val main = if (editingServer && !slot.backup) url else servers.endpoint(primary.provider, false)
        val other = if (editingServer && slot.backup) url else servers.endpoint(primary.provider, true)
        return main.trimEnd('/') == other.trimEnd('/')
    }
    val sharedUrl = draft?.provider?.usesConfigurableRequestTimeout == true
    return (slot.photo || sharedUrl) && duplicate(photo, selected(ModelSlot.PHOTO_BACKUP)) ||
        (!slot.photo || sharedUrl || (slot == ModelSlot.PHOTO && !separateTextProviderEnabled)) &&
        duplicate(text, selected(ModelSlot.TEXT_BACKUP))
}

@Composable
internal fun AiProviderSettings(
    ui: SettingsUiState, vm: SettingsViewModel, geminiTimeout: Int,
    openAccess: () -> Unit, onSheet: (SettingsSheet) -> Unit
) {
    val mode by vm.container.prefs.aiAccessMode.collectAsState(initial = null)
    val servers by vm.container.prefs.modelServers.collectAsState(initial = null)
    val activeServers = servers ?: return
    var keys by remember { mutableStateOf(false) }
    var downloads by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    var instructions by remember { mutableStateOf(false) }
    if (mode == AiAccessMode.HOSTED) {
        SectionCard {
            SettingRow(stringResource(R.string.model_hosted), "", Icons.Outlined.Cloud, onClick = openAccess)
        }
    }
    for (primary in listOf(ModelSlot.PHOTO, ModelSlot.TEXT)) {
        SectionCard {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (primary.photo) Icons.Outlined.Photo else Icons.Outlined.ChatBubbleOutline,
                    null, Modifier.size(19.dp), tint = AppColors.Calorie)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(primary.group).uppercase(), style = MaterialTheme.typography.labelLarge,
                    color = AppColors.Calorie, fontWeight = FontWeight.Bold)
            }
            ModelSlot.entries.filter { it.photo == primary.photo }.forEach { target ->
                HorizontalDivider()
                ModelControls(target, ui, vm, activeServers)
            }
        }
        if (!primary.photo) Note(R.string.model_text_note)
    }
    SectionCard {
        SettingRow(stringResource(R.string.model_keys), "", Icons.Outlined.Key) { keys = !keys }
        if (keys) ProviderKeys(vm, ui.providerKeyRevision, ui.selectedAI)
        HorizontalDivider()
        SettingRow(stringResource(R.string.settings_on_device_models), "", Icons.Outlined.Download) { downloads = !downloads }
        if (downloads) {
            Note(R.string.settings_on_device_models_info)
            listOf(LocalModelId.GEMMA_4_E2B, LocalModelId.GEMMA_4_E4B).mapNotNull(ui.localModelStates::get).forEach { state ->
                LocalModelRow(state, { vm.downloadLocalModel(state.descriptor.id) }, { vm.deleteLocalModel(state.descriptor.id) })
            }
        }
        HorizontalDivider()
        SettingRow(stringResource(R.string.model_advanced), "", Icons.Outlined.Tune) { advanced = !advanced }
        if (advanced) {
            SettingRow(stringResource(R.string.settings_request_timeout),
                stringResource(R.string.settings_seconds_format, ui.aiRequestTimeoutSeconds), Icons.Outlined.Schedule
            ) { onSheet(SettingsSheet.REQUEST_TIMEOUT) }
            SettingRow(stringResource(R.string.settings_gemini_timeout),
                if (geminiTimeout == 0) stringResource(R.string.settings_app_language_system)
                else stringResource(R.string.settings_seconds_format, geminiTimeout), Icons.Outlined.Schedule
            ) { onSheet(SettingsSheet.GEMINI_TIMEOUT) }
            SettingRow(stringResource(R.string.settings_reasoning_effort), stringResource(ui.openRouterReasoningEffort.labelRes),
                Icons.Outlined.Tune) { onSheet(SettingsSheet.REASONING_EFFORT) }
            SettingRow(stringResource(R.string.settings_max_tokens), ui.maxResponseTokens.toString(),
                Icons.Outlined.Numbers) { onSheet(SettingsSheet.MAX_TOKENS) }
        }
        HorizontalDivider()
        SettingRow(stringResource(R.string.settings_section_custom_instructions), "", Icons.Outlined.Edit) { instructions = !instructions }
        if (instructions) {
            CustomInstructionsBlock(ui.userContext, stringResource(R.string.settings_custom_instructions_placeholder), vm::setUserContext)
            Note(R.string.settings_custom_instructions_footer)
        }
    }
}

@Composable
private fun Note(message: Int) {
    Text(stringResource(message), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
}

@Composable
private fun InlinePicker(
    label: String, value: String, icon: @Composable () -> Unit,
    options: @Composable ColumnScope.(close: () -> Unit) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        SettingRow(label, value, leadingContent = icon, inlineMenu = true, wrapValue = true) { open = true }
        Box(Modifier.align(Alignment.BottomEnd)) {
            DropdownMenu(open, { open = false }, Modifier.heightIn(max = 420.dp),
                containerColor = MaterialTheme.colorScheme.surface) {
                options { open = false }
            }
        }
    }
}

@Composable
private fun MenuOption(
    title: String, selected: Boolean, provider: AIProvider? = null, enabled: Boolean = true, choose: () -> Unit
) {
    DropdownMenuItem(
        text = { Text(title) }, enabled = enabled, onClick = choose,
        leadingIcon = provider?.let { { AIProviderBrandIcon(it, Modifier.size(20.dp)) } },
        trailingIcon = if (selected) {
            { Icon(Icons.Filled.Check, stringResource(R.string.sheet_selected_a11y), tint = AppColors.Calorie) }
        } else null
    )
}

private fun SettingsUiState.initialChoice(slot: ModelSlot, provider: AIProvider, servers: ModelServers): ModelChoice {
    val previous = when (slot) {
        ModelSlot.PHOTO -> servers.lastCustomModel.takeIf { provider == AIProvider.CUSTOM_OPENAI }
        ModelSlot.PHOTO_BACKUP -> fallbackModel.takeIf { fallbackProvider == provider }
        ModelSlot.TEXT -> selectedTextModel.takeIf { selectedTextAI == provider }
        ModelSlot.TEXT_BACKUP -> textFallbackModel.takeIf { textFallbackProvider == provider }
    }
    val presets = if (slot.photo) provider.models else provider.textModels
    val first = ModelChoice(provider, previous ?: presets.firstOrNull().orEmpty())
    val url = servers.endpoint(provider, slot.backup)
    if (provider.supportsCustomModelName || !conflicts(slot, first, servers, url)) return first
    return presets.asSequence().map { ModelChoice(provider, it) }.firstOrNull {
        !conflicts(slot, it, servers, url)
    } ?: first
}

private fun SettingsUiState.problem(slot: ModelSlot, draft: ModelChoice, servers: ModelServers, url: String): Int? {
    val provider = draft.provider
    if (provider.localModelId?.let { localModelStates[it]?.executable != true } == true) return R.string.model_download
    if (draft.model.isBlank()) return R.string.model_setup
    if (slot.photo && AIProvider.isKnownTextOnlyModel(provider, draft.model)) return R.string.ai_error_model_text_only
    if (provider.usesConfigurableRequestTimeout && url.toHttpUrlOrNull()?.let {
            it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null
        } != true) return R.string.model_setup
    return R.string.model_duplicate.takeIf { conflicts(slot, draft, servers, url) }
}

@Composable
private fun ModelControls(slot: ModelSlot, ui: SettingsUiState, vm: SettingsViewModel, servers: ModelServers) {
    val current = ui.choice(slot)
    var pending by remember { mutableStateOf<ModelChoice?>(null) }
    var editingCustom by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf<String?>(null) }
    var newKey by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val choice = pending ?: current
    val empty = stringResource(if (slot.backup) R.string.hosted_plan_none else R.string.model_same)
    fun reset() {
        pending = null
        editingCustom = false
        server = null
        newKey = ""
        failed = false
    }
    fun save(draft: ModelChoice?, endpoint: String) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                val key = if (draft != null && vm.container.keyStore.apiKey(draft.provider).isNullOrBlank()) newKey.trim() else ""
                vm.saveModel(slot, draft, endpoint, key)
                reset()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { saving = false }
        }
    }
    fun select(draft: ModelChoice) {
        val provider = draft.provider
        val endpoint = servers.endpoint(provider, slot.backup)
        if (server != null || newKey.isNotEmpty() || ui.problem(slot, draft, servers, endpoint) != null ||
            (provider != current?.provider && provider.requiresApiKey && vm.container.keyStore.apiKey(provider).isNullOrBlank())
        ) pending = draft else save(draft, endpoint)
    }
    InlinePicker(stringResource(slot.title), choice?.let { stringResource(it.provider.displayNameRes) } ?: empty, {
        if (choice != null) AIProviderBrandIcon(choice.provider, Modifier.size(19.dp))
        else Icon(if (slot.backup) Icons.AutoMirrored.Outlined.AltRoute else Icons.Outlined.Link,
            null, Modifier.size(20.dp), tint = AppColors.Calorie)
    }) { close ->
        if (slot != ModelSlot.PHOTO) {
            MenuOption(empty, choice == null, enabled = !saving && !ui.conflicts(slot, null, servers)) {
                close()
                reset()
                save(null, "")
            }
        }
        val providers = if (slot.photo) AIProvider.visionProviders else AIProvider.textProviders
        providers.filter { p -> p.localModelId?.let { ui.localModelStates[it]?.eligible == true } ?: true }.forEach { p ->
            MenuOption(stringResource(p.displayNameRes), p == choice?.provider, p, !saving) {
                close()
                if (p != choice?.provider) {
                    reset()
                    if (p != current?.provider) select(ui.initialChoice(slot, p, servers))
                }
            }
        }
    }
    if (failed) Note(R.string.coach_proposal_save_failed)
    if (choice == null) return
    val provider = choice.provider
    val presets = if (slot.photo) provider.models else provider.textModels
    val url = server ?: servers.endpoint(provider, slot.backup)
    val endpoint = url.trim().trimEnd('/')
    val draft = choice.copy(model = choice.model.trim())
    val problem = ui.problem(slot, draft, servers, endpoint)
    val missing = provider.requiresApiKey && vm.container.keyStore.apiKey(provider).isNullOrBlank()
    val edits = pending != null || server != null || (missing && newKey.isNotEmpty())
    HorizontalDivider()
    if (presets.isNotEmpty()) {
        InlinePicker(stringResource(R.string.settings_ai_model), choice.model.ifBlank { stringResource(R.string.export_range_custom) },
            { Icon(Icons.Outlined.Tune, null, Modifier.size(20.dp), tint = AppColors.Calorie) }) { close ->
            presets.forEach { id ->
                MenuOption(id, choice.model == id, enabled = !saving) {
                    close()
                    editingCustom = false
                    select(ModelChoice(provider, id))
                }
            }
            if (provider.supportsCustomModelName) {
                MenuOption(stringResource(R.string.export_range_custom), choice.model !in presets, enabled = !saving) {
                    close()
                    editingCustom = true
                    if (choice.model in presets) pending = ModelChoice(provider, "")
                }
            }
        }
    }
    if (draft.retiring) Note(R.string.model_ends)
    Column(Modifier.padding(horizontal = 16.dp)) {
        if (provider.supportsCustomModelName && (editingCustom || choice.model !in presets)) {
            FudGlassTextField(choice.model, {
                if (!saving) {
                    editingCustom = true
                    pending = choice.copy(model = it)
                }
            }, Modifier.fillMaxWidth().padding(vertical = 6.dp),
                stringResource(R.string.sheet_any_model_id))
        }
        if (provider.usesConfigurableRequestTimeout) {
            FudGlassTextField(url, { if (!saving) server = it }, Modifier.fillMaxWidth().padding(vertical = 6.dp),
                stringResource(R.string.settings_server_url), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        }
        if (missing) {
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Key, null, Modifier.size(20.dp), tint = AppColors.Calorie)
                Text(stringResource(R.string.settings_api_key), Modifier.padding(horizontal = 14.dp))
                SecretField(newKey, provider) { if (!saving) newKey = it }
            }
        }
        if (problem == null && !missing && !edits) {
            key(draft, endpoint, ui.providerKeyRevision) {
                ConnectionTest(slot, draft, endpoint, vm)
            }
        }
        if (edits) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = ::reset, enabled = !saving) { Text(stringResource(R.string.action_cancel)) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { save(draft, endpoint) }, enabled = !saving && problem == null && (!missing || newKey.isNotBlank())) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
    if (problem != null) Note(problem)
    if (problem == R.string.model_download) provider.localModelId?.let(ui.localModelStates::get)?.let { local ->
        LocalModelRow(local, { vm.downloadLocalModel(local.descriptor.id) }, { vm.deleteLocalModel(local.descriptor.id) })
    }
}

@Composable
private fun ConnectionTest(slot: ModelSlot, choice: ModelChoice, endpoint: String, vm: SettingsViewModel) {
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(R.string.model_ready) }
    val scope = rememberCoroutineScope()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (status == R.string.model_failed) Icons.Outlined.Link else Icons.Filled.Check,
            null, Modifier.size(20.dp), tint = AppColors.Calorie)
        Text(stringResource(status), Modifier.weight(1f).padding(start = 14.dp), style = MaterialTheme.typography.bodyMedium)
        if (busy) CircularProgressIndicator(Modifier.size(22.dp))
        else TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.model_test), color = AppColors.Calorie) }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.model_test)) },
        text = { Text(stringResource(R.string.model_test_note)) },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) } },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                busy = true
                scope.launch {
                    try {
                        vm.container.foodAnalysis.testConnection(choice.provider, choice.model, endpoint,
                            vm.container.keyStore.apiKey(choice.provider), slot.photo)
                        status = R.string.model_connected
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { status = R.string.model_failed }
                    finally { busy = false }
                }
            }) { Text(stringResource(R.string.model_test)) }
        }
    )
}

@Composable
private fun SecretField(value: String, provider: AIProvider, update: (String) -> Unit) {
    FudGlassTextField(value, update, Modifier.fillMaxWidth(), stringResource(provider.apiKeyPlaceholderRes),
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
}

@Composable
private fun ProviderKeys(vm: SettingsViewModel, revision: Int, primary: AIProvider) {
    var provider by remember { mutableStateOf(primary.takeIf { it.requiresApiKey } ?: AIProvider.GEMINI) }
    var value by remember(provider) { mutableStateOf("") }
    var confirm by remember(provider) { mutableStateOf(false) }
    var failed by remember(provider) { mutableStateOf(false) }
    val saved = remember(provider, revision) { vm.container.keyStore.apiKey(provider) != null }
    fun save(key: String?) {
        try {
            vm.saveProviderKey(provider, key)
            value = ""
            failed = false
        } catch (_: Exception) { failed = true }
    }
    InlinePicker(stringResource(R.string.settings_ai_provider), stringResource(provider.displayNameRes),
        { AIProviderBrandIcon(provider, Modifier.size(19.dp)) }) { close ->
        AIProvider.entries.filter { it.requiresApiKey }.forEach { p ->
            MenuOption(stringResource(p.displayNameRes), provider == p, p) { close(); provider = p }
        }
    }
    Column(Modifier.padding(horizontal = 16.dp)) {
        SecretField(value, provider) { value = it }
        if (failed) Note(R.string.coach_proposal_save_failed)
        Row {
            if (saved) TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.settings_clear_key)) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { save(value.trim()) }, enabled = value.isNotBlank()) { Text(stringResource(R.string.action_save)) }
        }
    }
    Note(R.string.model_shared_key)
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.settings_clear_key)) },
        text = { Text(stringResource(R.string.model_shared_key)) },
        confirmButton = { TextButton(onClick = { confirm = false; save(null) }) { Text(stringResource(R.string.action_delete)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) } }
    )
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
