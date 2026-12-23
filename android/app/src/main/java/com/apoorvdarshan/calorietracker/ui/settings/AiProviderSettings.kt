package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.ModelChoice
import com.apoorvdarshan.calorietracker.models.ModelServers
import com.apoorvdarshan.calorietracker.models.ModelSlot
import com.apoorvdarshan.calorietracker.models.OpenRouterReasoningEffort
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelId
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppSecondaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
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
    val target = LocalSettingsTarget.current
    var keys by remember { mutableStateOf(target == SettingsTarget.KEYS) }
    var downloads by remember { mutableStateOf(target == SettingsTarget.DOWNLOADS) }
    var advanced by remember { mutableStateOf(target == SettingsTarget.ADVANCED) }
    var instructions by remember { mutableStateOf(target == SettingsTarget.INSTRUCTIONS) }
    if (mode == AiAccessMode.HOSTED) {
        SectionCard {
            SettingRow(stringResource(R.string.model_hosted), "", Icons.Outlined.Cloud, onClick = openAccess)
        }
    }
    for (primary in listOf(ModelSlot.PHOTO, ModelSlot.TEXT)) {
        SectionCard(
            title = stringResource(primary.group),
            target = if (primary.photo) null else SettingsTarget.TEXT,
            help = if (primary.photo) R.string.settings_help_photo_models else R.string.settings_help_text_models,
            footer = if (primary.photo) null else stringResource(R.string.model_text_note)
        ) {
            ModelSlot.entries.filter { it.photo == primary.photo }.forEach { target ->
                if (target.backup) SettingsDivider()
                ModelControls(target, ui, vm, activeServers)
            }
        }
    }
    SectionCard(target = target.takeIf { it in listOf(SettingsTarget.KEYS, SettingsTarget.DOWNLOADS, SettingsTarget.ADVANCED, SettingsTarget.INSTRUCTIONS) }) {
        SettingRow(stringResource(R.string.model_keys), "", Icons.Outlined.Key, expanded = keys) { keys = !keys }
        if (keys) ProviderKeys(vm, ui.providerKeyRevision, ui.selectedAI)
        SettingsDivider()
        SettingRow(stringResource(R.string.settings_on_device_models), "", Icons.Outlined.Download, expanded = downloads) { downloads = !downloads }
        if (downloads) {
            Note(R.string.settings_on_device_models_info)
            listOf(LocalModelId.GEMMA_4_E2B, LocalModelId.GEMMA_4_E4B).mapNotNull(ui.localModelStates::get).forEachIndexed { index, state ->
                if (index > 0) SettingsDivider()
                LocalModelRow(state, { vm.downloadLocalModel(state.descriptor.id) }, { vm.deleteLocalModel(state.descriptor.id) })
            }
        }
        SettingsDivider()
        SettingRow(stringResource(R.string.model_advanced), "", Icons.Outlined.Tune, expanded = advanced) { advanced = !advanced }
        if (advanced) {
            SettingRow(stringResource(R.string.settings_request_timeout),
                stringResource(R.string.settings_seconds_format, ui.aiRequestTimeoutSeconds), Icons.Outlined.Schedule,
                help = R.string.settings_help_request_timeout
            ) { onSheet(SettingsSheet.REQUEST_TIMEOUT) }
            SettingsDivider()
            SettingChoiceRow(stringResource(R.string.settings_gemini_timeout), geminiTimeout, listOf(0, 120, 180, 300, 600),
                Icons.Outlined.Schedule, optionLabel = {
                    if (it == 0) stringResource(R.string.settings_app_language_system)
                    else stringResource(R.string.settings_seconds_format, it)
                }, help = R.string.settings_help_gemini_timeout, onSelect = vm::setGeminiTimeoutSeconds)
            SettingsDivider()
            SettingChoiceRow(stringResource(R.string.settings_reasoning_effort), ui.openRouterReasoningEffort,
                OpenRouterReasoningEffort.entries, Icons.Outlined.Psychology, optionLabel = { stringResource(it.labelRes) },
                onSelect = vm::setOpenRouterReasoningEffort)
            Note(R.string.settings_reasoning_effort_help)
            SettingsDivider()
            SettingRow(stringResource(R.string.settings_max_tokens), ui.maxResponseTokens.toString(),
                Icons.Outlined.Numbers, help = R.string.settings_help_max_tokens) { onSheet(SettingsSheet.MAX_TOKENS) }
        }
        SettingsDivider()
        SettingRow(stringResource(R.string.settings_section_custom_instructions), "", Icons.Outlined.Edit, expanded = instructions) { instructions = !instructions }
        if (instructions) {
            CustomInstructionsBlock(ui.userContext, stringResource(R.string.settings_custom_instructions_placeholder), vm::setUserContext)
            Note(R.string.settings_custom_instructions_footer)
        }
    }
}

@Composable
private fun Note(message: Int) = SettingNote(stringResource(message))

@Composable
private fun Notice(message: Int, color: Color = AppMeaning.Warning) = SettingsNotice(
    stringResource(message),
    Modifier.padding(start = SettingsTextInset, end = AppLayout.CardPadding, top = 2.dp, bottom = 12.dp),
    color
)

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
    if (failed) Notice(R.string.coach_proposal_save_failed, MaterialTheme.colorScheme.error)
    if (choice == null) return
    val provider = choice.provider
    val presets = if (slot.photo) provider.models else provider.textModels
    val url = server ?: servers.endpoint(provider, slot.backup)
    val endpoint = url.trim().trimEnd('/')
    val draft = choice.copy(model = choice.model.trim())
    val problem = ui.problem(slot, draft, servers, endpoint)
    val missing = provider.requiresApiKey && vm.container.keyStore.apiKey(provider).isNullOrBlank()
    val edits = pending != null || server != null || (missing && newKey.isNotEmpty())
    SettingsDivider()
    if (presets.isNotEmpty()) {
        InlinePicker(stringResource(R.string.settings_ai_model), choice.model.ifBlank { stringResource(R.string.export_range_custom) },
            { Icon(Icons.Outlined.Psychology, null, Modifier.size(20.dp), tint = AppColors.Calorie) }) { close ->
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
    if (draft.retiring) Notice(R.string.model_ends)
    Column {
        if (provider.supportsCustomModelName && (editingCustom || choice.model !in presets)) {
            FudGlassTextField(choice.model, {
                if (!saving) {
                    editingCustom = true
                    pending = choice.copy(model = it)
                }
            }, Modifier.fillMaxWidth().padding(horizontal = AppLayout.CardPadding, vertical = 6.dp),
                stringResource(R.string.sheet_any_model_id))
        }
        if (provider.usesConfigurableRequestTimeout) {
            SettingsFieldRow(stringResource(R.string.settings_server_url), Icons.Outlined.Link) {
                FudGlassTextField(url, { if (!saving) server = it }, Modifier.fillMaxWidth(),
                    stringResource(R.string.settings_server_url), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            }
        }
        if (missing) {
            SettingsFieldRow(stringResource(R.string.settings_api_key), Icons.Outlined.Key, { MissingKeyTag() }) {
                SecretField(newKey, provider) { if (!saving) newKey = it }
            }
        }
        if (problem == null && !missing && !edits) {
            key(draft, endpoint, ui.providerKeyRevision) {
                ConnectionTest(slot, draft, endpoint, vm)
            }
        }
        if (edits) {
            EditButtons(::reset, { save(draft, endpoint) }, !saving, !saving && problem == null && (!missing || newKey.isNotBlank()))
        }
    }
    if (problem != null) Notice(problem)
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
    val failed = status == R.string.model_failed
    FlowRow(
        Modifier.fillMaxWidth().padding(start = SettingsTextInset, end = AppLayout.CardPadding, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        AppStatusTag(
            stringResource(status),
            icon = if (failed) Icons.Filled.Error else Icons.Filled.CheckCircle,
            color = if (failed) MaterialTheme.colorScheme.error else AppMeaning.Food
        )
        if (busy) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), color = AppColors.Calorie, strokeWidth = 2.dp)
        else TextButton(onClick = { confirm = true }, contentPadding = PaddingValues(0.dp)) {
            Text(stringResource(R.string.model_test), color = AppColors.Calorie, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    if (confirm) GlassAlertDialog(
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
private fun EditButtons(onCancel: () -> Unit, onSave: () -> Unit, canCancel: Boolean, canSave: Boolean) = Row(
    Modifier.fillMaxWidth().padding(horizontal = AppLayout.CardPadding).padding(bottom = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    verticalAlignment = Alignment.CenterVertically
) {
    TextButton(onClick = onCancel, enabled = canCancel) { Text(stringResource(R.string.action_cancel), color = settingsGrey) }
    SettingsPillButton(stringResource(R.string.action_save), onSave, enabled = canSave)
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
    Column(
        Modifier.padding(horizontal = AppLayout.CardPadding).padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SecretField(value, provider) { value = it }
        if (failed) SettingsNotice(stringResource(R.string.coach_proposal_save_failed), color = MaterialTheme.colorScheme.error)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            if (saved) {
                AppStatusTag(stringResource(R.string.settings_saved), icon = Icons.Filled.CheckCircle)
                SettingsPillButton(stringResource(R.string.settings_clear_key), { confirm = true }, color = MaterialTheme.colorScheme.error)
            }
            SettingsPillButton(stringResource(R.string.action_save), { save(value.trim()) }, enabled = value.isNotBlank())
        }
    }
    Note(R.string.model_shared_key)
    if (confirm) GlassAlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.settings_clear_key)) },
        text = { Text(stringResource(R.string.model_shared_key)) },
        confirmButton = { TextButton(onClick = { confirm = false; save(null) }) { Text(stringResource(R.string.action_delete)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) } }
    )
}

/**
 * Multi-line text editor with a Save button that lights up when the text differs from the
 * saved one, mirrors iOS Custom AI Instructions section.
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
    Column(
        Modifier.padding(horizontal = AppLayout.CardPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FudGlassTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = placeholder,
            modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
            singleLine = false,
            minLines = 4,
            maxLines = 6
        )
        AppSecondaryButton(
            stringResource(R.string.settings_save),
            onClick = {
                onSave(text)
                saved = text.trim()
                text = saved
            },
            enabled = hasChanges,
            icon = Icons.Filled.Check
        )
    }
}
