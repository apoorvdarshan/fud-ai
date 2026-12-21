package com.apoorvdarshan.calorietracker.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.filled.ChevronRight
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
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
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.ModelChoice
import com.apoorvdarshan.calorietracker.models.ModelServers
import com.apoorvdarshan.calorietracker.models.ModelSlot
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelId
import com.apoorvdarshan.calorietracker.ui.components.FudGlassPrimaryButton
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AiProviderSettings(
    ui: SettingsUiState, vm: SettingsViewModel, geminiTimeout: Int,
    openAccess: () -> Unit, onSheet: (SettingsSheet) -> Unit
) {
    val mode by vm.container.prefs.aiAccessMode.collectAsState(initial = null)
    val servers by vm.container.prefs.modelServers.collectAsState(initial = null)
    val activeServers = servers ?: return
    var slot by remember { mutableStateOf<ModelSlot?>(null) }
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
                Text(stringResource(primary.group), color = AppColors.Calorie, fontWeight = FontWeight.Bold)
            }
            ModelSlot.entries.filter { it.photo == primary.photo }.forEach { target ->
                HorizontalDivider()
                RouteRow(target, ui, activeServers) { slot = target }
            }
        }
        if (!primary.photo) Note(R.string.model_text_note)
    }
    SectionCard {
        SettingRow(stringResource(R.string.model_keys), "", Icons.Outlined.Key) { keys = true }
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
    slot?.let { target ->
        ModalBottomSheet(onDismissRequest = { slot = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            ModelPicker(target, ui, vm, activeServers) { slot = null }
        }
    }
    if (keys) {
        ModalBottomSheet(onDismissRequest = { keys = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            ProviderKeys(vm)
        }
    }
}

@Composable
private fun Note(message: Int) {
    Text(stringResource(message), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
}

@Composable
private fun RouteRow(slot: ModelSlot, ui: SettingsUiState, servers: ModelServers, onClick: () -> Unit) {
    val selected = ui.choice(slot)
    val inherited = selected == null && slot == ModelSlot.TEXT
    val effective = if (inherited) ui.choice(ModelSlot.PHOTO) else selected
    val keyMissing = when (slot) {
        ModelSlot.PHOTO -> ui.apiKeyMasked.isEmpty()
        ModelSlot.PHOTO_BACKUP -> ui.fallbackApiKeyMasked.isEmpty()
        ModelSlot.TEXT -> if (inherited) ui.apiKeyMasked.isEmpty() else ui.textApiKeyMasked.isEmpty()
        ModelSlot.TEXT_BACKUP -> ui.textFallbackApiKeyMasked.isEmpty()
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (effective != null) AIProviderBrandIcon(effective.provider, Modifier.size(24.dp))
        else Icon(Icons.Outlined.AddCircleOutline, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(slot.title), style = MaterialTheme.typography.titleSmall)
                if (effective != null) {
                    val provider = effective.provider
                    val url = servers.endpoint(provider, slot.backup)
                    val status = when {
                        provider.requiresApiKey && keyMissing -> R.string.model_missing
                        provider.localModelId?.let { ui.localModelStates[it]?.executable == false } == true -> R.string.model_download
                        effective.model.isBlank() || (provider.requiresCustomEndpoint && url.isBlank()) -> R.string.model_setup
                        slot.backup && ui.conflicts(slot, effective, servers, url) -> R.string.model_duplicate
                        effective.retiring -> R.string.model_ends
                        else -> R.string.model_ready
                    }
                    Text(stringResource(status), Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelSmall,
                        color = if (status == R.string.model_ready) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                }
            }
            if (inherited) Text(stringResource(R.string.model_same), style = MaterialTheme.typography.labelSmall)
            Text(if (effective == null) stringResource(R.string.hosted_plan_none)
                else "${stringResource(effective.provider.displayNameRes)} · ${effective.model}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (effective != null && effective.provider.usesConfigurableRequestTimeout) {
                servers.endpoint(effective.provider, slot.backup).toHttpUrlOrNull()?.let {
                    Text("${it.host}:${it.port}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ModelPicker(slot: ModelSlot, ui: SettingsUiState, vm: SettingsViewModel, servers: ModelServers, finish: () -> Unit) {
    var editing by remember { mutableStateOf<ModelChoice?>(null) }
    var query by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val current = ui.choice(slot)
    val providers = (if (slot.photo) AIProvider.visionProviders else AIProvider.textProviders).filter { p ->
        p.localModelId?.let { ui.localModelStates[it]?.eligible == true } ?: true
    }
    Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 18.dp)) {
        Text("${stringResource(slot.group)} · ${stringResource(slot.title)}", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        val choice = editing
        if (choice != null) {
            BackHandler { editing = null }
            ModelEditor(slot, choice, ui, vm, servers, finish) { editing = null }
        } else {
            FudGlassTextField(query, { query = it }, Modifier.fillMaxWidth(), stringResource(R.string.search))
            val grouped = providers.mapNotNull { provider ->
                val name = stringResource(provider.displayNameRes)
                val presets = if (slot.photo) provider.models else provider.textModels
                val models = if (provider.supportsCustomModelName) presets + "" else presets
                val matches = models.filter { "$name $it".contains(query.trim(), ignoreCase = true) }
                if (matches.isEmpty()) null else provider to matches
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                if (grouped.isEmpty()) item { Note(R.string.model_no_matches) }
                if (query.isBlank()) {
                    if (slot != ModelSlot.PHOTO) item {
                        if (ui.conflicts(slot, null, servers)) Note(R.string.model_duplicate)
                        else SettingRow(stringResource(if (slot.backup) R.string.hosted_plan_none else R.string.model_same),
                            "", if (current == null) Icons.Filled.Check else null) {
                            scope.launch {
                                try {
                                    vm.saveModel(slot, null, "", "")
                                    finish()
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { failed = true }
                            }
                        }
                        if (failed) Note(R.string.coach_proposal_save_failed)
                    }
                    if (current != null) item {
                        SettingRow("${stringResource(current.provider.displayNameRes)} · ${current.model}", "",
                            leadingContent = { AIProviderBrandIcon(current.provider) }) { editing = current }
                    }
                }
                grouped.forEach { (provider, models) ->
                    item {
                        HorizontalDivider()
                        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AIProviderBrandIcon(provider, Modifier.size(20.dp))
                            Text(stringResource(provider.displayNameRes), Modifier.padding(start = 10.dp).weight(1f),
                                style = MaterialTheme.typography.titleSmall)
                            if (provider.requiresApiKey && vm.container.keyStore.apiKey(provider).isNullOrBlank()) {
                                Text(stringResource(R.string.model_missing), style = MaterialTheme.typography.labelSmall)
                            } else if (provider.localModelId?.let { ui.localModelStates[it]?.executable } == false) {
                                Text(stringResource(R.string.model_download), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    items(models) { id ->
                        val model = ModelChoice(provider, id)
                        SettingRow(id.ifBlank { stringResource(R.string.export_range_custom) },
                            if (model.retiring) stringResource(R.string.model_ends) else "",
                            if (model == current) Icons.Filled.Check else null) { editing = model }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelEditor(
    slot: ModelSlot, choice: ModelChoice, ui: SettingsUiState, vm: SettingsViewModel, servers: ModelServers,
    finish: () -> Unit, back: () -> Unit
) {
    val provider = choice.provider
    var model by remember { mutableStateOf(if (choice.model.isEmpty() && slot == ModelSlot.PHOTO &&
        provider == AIProvider.CUSTOM_OPENAI) servers.lastCustomModel else choice.model) }
    var server by remember { mutableStateOf(servers.endpoint(provider, slot.backup)) }
    var newKey by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    val stored = vm.container.keyStore.apiKey(provider)
    val scope = rememberCoroutineScope()
    val endpoint = server.trim().trimEnd('/').ifEmpty { provider.baseUrl }
    val validServer = !provider.usesConfigurableRequestTimeout || endpoint.toHttpUrlOrNull()?.let {
        it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null
    } == true
    val draft = ModelChoice(provider, model.trim())
    val conflict = ui.conflicts(slot, draft, servers, endpoint)
    val textOnly = slot.photo && AIProvider.isKnownTextOnlyModel(provider, draft.model)
    val local = provider.localModelId?.let(ui.localModelStates::get)
    val valid = (provider.localModelId == null || local?.executable == true) &&
        !conflict && !textOnly && validServer && draft.model.isNotBlank() &&
        (!provider.requiresApiKey || !stored.isNullOrBlank() || newKey.isNotBlank())
    fun submit(test: Boolean) {
        if (!valid || busy) return
        busy = true
        message = null
        scope.launch {
            try {
                if (test) {
                    vm.container.foodAnalysis.testConnection(provider, draft.model, endpoint,
                        newKey.trim().takeIf { it.isNotEmpty() } ?: stored, slot.photo)
                    message = R.string.model_connected
                } else {
                    vm.saveModel(slot, draft, endpoint, newKey.trim())
                    finish()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                message = if (test) R.string.model_failed else R.string.coach_proposal_save_failed
            } finally { busy = false }
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AIProviderBrandIcon(provider, Modifier.size(22.dp))
            Text(stringResource(provider.displayNameRes), Modifier.padding(12.dp), fontWeight = FontWeight.Bold)
        }
        if (provider.supportsCustomModelName) {
            FudGlassTextField(model, { if (!busy) { model = it; message = null } }, Modifier.fillMaxWidth(),
                stringResource(R.string.sheet_any_model_id))
        } else Text(model)
        if (provider.usesConfigurableRequestTimeout) {
            Spacer(Modifier.height(12.dp))
            FudGlassTextField(server, { if (!busy) { server = it; message = null } }, Modifier.fillMaxWidth(),
                stringResource(R.string.settings_server_url), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        }
        if (provider.requiresApiKey && stored.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            SecretField(newKey, provider) { if (!busy) { newKey = it; message = null } }
        }
        if (conflict) Note(R.string.model_duplicate)
        if (textOnly) Note(R.string.ai_error_model_text_only)
        if (local != null && !local.executable) {
            LocalModelRow(local, { vm.downloadLocalModel(local.descriptor.id) }, { vm.deleteLocalModel(local.descriptor.id) })
        }
        TextButton(onClick = { submit(true) }, enabled = valid && !busy) { Text(stringResource(R.string.model_test)) }
        Note(R.string.model_test_note)
        if (busy) CircularProgressIndicator(Modifier.size(22.dp))
        message?.let { Note(it) }
        FudGlassPrimaryButton(stringResource(R.string.action_save), { submit(false) }, Modifier.fillMaxWidth(), enabled = valid && !busy)
        TextButton(onClick = back) { Text(stringResource(R.string.action_cancel)) }
    }
}

@Composable
private fun SecretField(value: String, provider: AIProvider, update: (String) -> Unit) {
    FudGlassTextField(value, update, Modifier.fillMaxWidth(), stringResource(provider.apiKeyPlaceholderRes),
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
}

@Composable
private fun ProviderKeys(vm: SettingsViewModel) {
    var editing by remember { mutableStateOf<AIProvider?>(null) }
    Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 18.dp)) {
        Text(stringResource(R.string.model_keys), style = MaterialTheme.typography.titleLarge)
        Note(R.string.model_shared_key)
        val provider = editing
        if (provider == null) {
            LazyColumn {
                items(AIProvider.entries.filter { it.requiresApiKey }) { p ->
                    SettingRow(stringResource(p.displayNameRes),
                        stringResource(if (vm.container.keyStore.apiKey(p).isNullOrEmpty()) R.string.model_missing else R.string.model_ready),
                        leadingContent = { AIProviderBrandIcon(p) }) { editing = p }
                }
            }
        } else key(provider) {
            BackHandler { editing = null }
            var value by remember { mutableStateOf("") }
            var confirm by remember { mutableStateOf(false) }
            var failed by remember { mutableStateOf(false) }
            fun save(key: String?) {
                try {
                    vm.saveProviderKey(provider, key)
                    editing = null
                } catch (_: Exception) { failed = true }
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(provider.displayNameRes), fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                SecretField(value, provider) { value = it }
                if (failed) Note(R.string.coach_proposal_save_failed)
                FudGlassPrimaryButton(stringResource(R.string.action_save), { save(value.trim()) },
                    Modifier.fillMaxWidth(), enabled = value.isNotBlank())
                Row {
                    TextButton(onClick = { editing = null }) { Text(stringResource(R.string.action_cancel)) }
                    if (vm.container.keyStore.apiKey(provider) != null) {
                        TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.settings_clear_key)) }
                    }
                }
                if (confirm) AlertDialog(
                    onDismissRequest = { confirm = false },
                    title = { Text(stringResource(R.string.settings_clear_key)) },
                    text = { Text(stringResource(R.string.model_shared_key)) },
                    confirmButton = { TextButton(onClick = { confirm = false; save(null) }) { Text(stringResource(R.string.action_delete)) } },
                    dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) } }
                )
            }
        }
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
