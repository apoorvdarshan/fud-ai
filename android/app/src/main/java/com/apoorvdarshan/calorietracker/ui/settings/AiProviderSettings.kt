package com.apoorvdarshan.calorietracker.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.outlined.AutoAwesome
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.AiModelGroup
import com.apoorvdarshan.calorietracker.data.AiModelSettings
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.AiBackupPlan
import com.apoorvdarshan.calorietracker.models.ModelChoice
import com.apoorvdarshan.calorietracker.models.OpenRouterReasoningEffort
import com.apoorvdarshan.calorietracker.services.ai.AiError
import com.apoorvdarshan.calorietracker.services.ai.AiErrorKind
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelId
import com.apoorvdarshan.calorietracker.services.signin.AiSignInProvider
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppSecondaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import com.apoorvdarshan.calorietracker.ui.components.NoteDictationBar
import com.apoorvdarshan.calorietracker.ui.components.rememberNoteDictation
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal val AiModelGroup.title get() = if (this == AiModelGroup.PHOTOS) R.string.model_photos else R.string.model_text

/** Whether an on-device model is downloaded; a remote one always runs. */
internal fun SettingsUiState.runsHere(provider: AIProvider): Boolean =
    provider.localModelId?.let { localModelStates[it]?.executable == true } != false

@Composable
internal fun AiProviderSettings(
    ui: SettingsUiState, vm: SettingsViewModel, geminiTimeout: Int,
    openAccess: () -> Unit, onSheet: (SettingsSheet) -> Unit
) {
    val mode by vm.container.prefs.aiAccessMode.collectAsState(initial = null)
    val saved by vm.container.prefs.aiModelSettings.collectAsState(initial = null)
    val models = saved ?: return
    val scope = rememberCoroutineScope()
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
    for (group in AiModelGroup.entries) {
        val isText = group == AiModelGroup.TEXT
        val same = isText && models.textUsesPhotoModels
        val notes = listOfNotNull(
            if (isText) stringResource(R.string.model_text_note) else null,
            if (!same && models.shownBackups(group).isNotEmpty()) stringResource(R.string.model_order_note) else null
        )
        SectionCard(
            title = stringResource(group.title),
            target = if (isText) SettingsTarget.TEXT else null,
            help = if (isText) R.string.settings_help_text_models else R.string.settings_help_photo_models,
            footer = notes.joinToString("\n").ifEmpty { null }
        ) {
            if (isText) ToggleRow(stringResource(R.string.model_same_as_photos), same, Icons.Outlined.Link) {
                scope.launch { vm.container.prefs.setTextUsesPhotoModels(it) }
            }
            if (!same) {
                if (isText) SettingsDivider()
                PrimaryModel(group, ui, vm, models)
                BackupRows(group, ui, vm, models)
            }
        }
    }
    SectionCard(target = target.takeIf { it in listOf(SettingsTarget.KEYS, SettingsTarget.FREE_OPTIONS, SettingsTarget.DOWNLOADS, SettingsTarget.ADVANCED, SettingsTarget.INSTRUCTIONS) }) {
        SettingRow(stringResource(R.string.model_keys), "", Icons.Outlined.Key, expanded = keys) { keys = !keys }
        if (keys) ProviderKeys(vm, ui.providerKeyRevision, models.primary(AiModelGroup.PHOTOS).provider)
        SettingsDivider()
        FreeOptionsRow(ui, vm, models)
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
            CustomInstructionsBlock(vm.container, ui.userContext, stringResource(R.string.settings_custom_instructions_placeholder), vm::setUserContext)
            Note(R.string.settings_custom_instructions_footer)
        }
    }
}

@Composable
private fun Note(message: Int) = SettingNote(stringResource(message))

@Composable
internal fun Notice(message: Int, color: Color = AppMeaning.Warning) = SettingsNotice(
    stringResource(message),
    Modifier.padding(start = SettingsTextInset, end = AppLayout.CardPadding, top = 2.dp, bottom = 12.dp),
    color
)

/** What stops this model from working, apart from a missing key. */
internal fun SettingsUiState.problem(group: AiModelGroup, draft: ModelChoice, server: String): Int? = when {
    !runsHere(draft.provider) -> R.string.model_download
    draft.model.isBlank() -> R.string.model_setup
    group == AiModelGroup.PHOTOS && AIProvider.isKnownTextOnlyModel(draft.provider, draft.model) -> R.string.ai_error_model_text_only
    draft.provider.usesConfigurableRequestTimeout && server.toHttpUrlOrNull()?.let {
        it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null
    } != true -> R.string.model_setup
    else -> null
}

/** The menu that picks a provider. Its row is named after what is picked: Primary, or Provider. */
@Composable
internal fun ProviderPicker(
    title: String, group: AiModelGroup, selected: AIProvider?, ui: SettingsUiState, enabled: Boolean = true,
    pick: (AIProvider) -> Unit
) = InlinePicker(title, selected?.let { stringResource(it.displayNameRes) } ?: stringResource(R.string.model_choose), {
    if (selected != null) AIProviderBrandIcon(selected, Modifier.size(19.dp))
    else Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(20.dp), tint = AppColors.Calorie)
}) { close ->
    group.providers.filter { p -> p.localModelId?.let { ui.localModelStates[it]?.eligible == true } ?: true }.forEach { p ->
        MenuOption(stringResource(p.displayNameRes), p == selected, p, enabled) {
            close()
            if (p != selected) pick(p)
        }
    }
}

/**
 * The model of a provider: from a menu, or typed for providers that take any name.
 *
 * @param typing keeps the field open while the typed name happens to be one from the menu.
 */
@Composable
internal fun ModelNameRows(
    group: AiModelGroup, choice: ModelChoice, typing: Boolean, enabled: Boolean = true,
    type: (String) -> Unit, pick: (String) -> Unit
) {
    val presets = group.models(choice.provider)
    // A photo model that text took over from the photo setup may not be in the text list.
    val isCustom = choice.provider.supportsCustomModelName && choice.model !in presets
    if (presets.isNotEmpty()) {
        InlinePicker(stringResource(R.string.settings_ai_model), choice.model.ifBlank { stringResource(R.string.export_range_custom) },
            { Icon(Icons.Outlined.Psychology, null, Modifier.size(20.dp), tint = AppColors.Calorie) }) { close ->
            presets.forEach { id ->
                MenuOption(id, choice.model == id, enabled = enabled) {
                    close()
                    pick(id)
                }
            }
            if (choice.provider.supportsCustomModelName) {
                MenuOption(stringResource(R.string.export_range_custom), isCustom, enabled = enabled) {
                    close()
                    if (!isCustom) type("")
                }
            }
        }
    }
    if (choice.copy(model = choice.model.trim()).retiring) Notice(R.string.model_ends)
    if (isCustom || (typing && choice.provider.supportsCustomModelName)) {
        FudGlassTextField(choice.model, { if (enabled) type(it) },
            Modifier.fillMaxWidth().padding(horizontal = AppLayout.CardPadding, vertical = 6.dp),
            stringResource(R.string.sheet_any_model_id))
    }
}

@Composable
internal fun ServerRow(server: String, edit: (String) -> Unit) = SettingsFieldRow(
    stringResource(R.string.settings_server_url), Icons.Outlined.Link
) {
    FudGlassTextField(server, edit, Modifier.fillMaxWidth(),
        stringResource(R.string.settings_server_url), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
}

/** Asks for the key of a provider that has none yet. */
@Composable
internal fun MissingKeyRow(provider: AIProvider, key: String, vm: SettingsViewModel, edit: (String) -> Unit) = SettingsFieldRow(
    stringResource(R.string.settings_api_key), Icons.Outlined.Key, { if (key.isEmpty()) MissingKeyTag() }
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AiSignInRows(provider, vm.container)
        SecretField(key, provider, edit)
    }
}

/** The primary model of one group, changed in place. */
@Composable
private fun PrimaryModel(group: AiModelGroup, ui: SettingsUiState, vm: SettingsViewModel, models: AiModelSettings) {
    val current = models.primary(group)
    var pending by remember { mutableStateOf<ModelChoice?>(null) }
    var typing by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf<String?>(null) }
    var newKey by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val choice = pending ?: current
    val provider = choice.provider
    fun isMissingKey(provider: AIProvider) =
        provider.requiresApiKey && vm.container.keyStore.apiKey(provider).isNullOrBlank()
    fun reset() {
        pending = null
        typing = false
        server = null
        newKey = ""
        failed = false
    }
    fun save(draft: ModelChoice, endpoint: String) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                vm.savePrimaryModel(group, draft, endpoint, if (isMissingKey(draft.provider)) newKey.trim() else "")
                reset()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { saving = false }
        }
    }
    // Presets apply immediately. An incomplete setup stays inline until it can be saved.
    fun select(draft: ModelChoice) {
        val endpoint = models.server(draft.provider)
        if (server != null || newKey.isNotEmpty() || ui.problem(group, draft, endpoint) != null ||
            (draft.provider != current.provider && isMissingKey(draft.provider))
        ) pending = draft else save(draft, endpoint)
    }
    ProviderPicker(stringResource(R.string.label_primary), group, provider, ui, !saving) { picked ->
        reset()
        if (picked != current.provider) {
            val previous = models.lastCustomModel.takeIf {
                group == AiModelGroup.PHOTOS && picked == AIProvider.CUSTOM_OPENAI && it.isNotEmpty()
            }
            select(ModelChoice(picked, previous ?: group.models(picked).firstOrNull().orEmpty()))
        }
    }
    if (failed) Notice(R.string.coach_proposal_save_failed, MaterialTheme.colorScheme.error)
    SettingsDivider()
    ModelNameRows(group, choice, typing, !saving, type = {
        typing = true
        pending = choice.copy(model = it)
    }, pick = {
        typing = false
        select(choice.copy(model = it))
    })
    val url = server ?: models.server(provider)
    if (provider.usesConfigurableRequestTimeout) ServerRow(url) { if (!saving) server = it }
    CustomHeadersRow(provider, vm, ui.providerKeyRevision)
    val missing = isMissingKey(provider)
    if (missing) MissingKeyRow(provider, newKey, vm) { if (!saving) newKey = it }
    // After a sign-in the key was the last thing missing, so the model is used right away like any other preset.
    LaunchedEffect(provider, missing) {
        if (!missing && !saving && AiSignInProvider.of(provider) != null) {
            newKey = ""
            pending?.let(::select)
        }
    }
    val endpoint = AiBackupPlan.plainServer(url)
    val draft = choice.copy(model = choice.model.trim())
    val problem = ui.problem(group, draft, endpoint)
    val edits = pending != null || server != null || (missing && newKey.isNotEmpty())
    if (problem == null && !missing && !edits) {
        key(draft, endpoint, ui.providerKeyRevision) { ConnectionTest(group, draft, endpoint, vm = vm) }
    }
    if (edits) {
        EditButtons(::reset, { save(draft, endpoint) }, !saving, !saving && problem == null && (!missing || newKey.isNotBlank()))
    }
    if (problem != null) ProblemNotice(problem, provider, ui, vm)
}

/** Says what is wrong, with the download when that is what's missing. */
@Composable
internal fun ProblemNotice(problem: Int, provider: AIProvider, ui: SettingsUiState, vm: SettingsViewModel) {
    Notice(problem)
    if (problem == R.string.model_download) provider.localModelId?.let(ui.localModelStates::get)?.let { local ->
        LocalModelRow(local, { vm.downloadLocalModel(local.descriptor.id) }, { vm.deleteLocalModel(local.descriptor.id) })
    }
}

/** What the connection test shows. "Ready" means not tested yet, so it has no check mark. */
internal sealed class ConnectionStatus(@StringRes val label: Int, val icon: ImageVector? = null) {
    data object Ready : ConnectionStatus(R.string.model_ready)
    data object Connected : ConnectionStatus(R.string.model_connected, Icons.Filled.CheckCircle)

    /** [error] has the same words as any other failed AI request, never more of the provider's reply. */
    class Failed(cause: Throwable) : ConnectionStatus(R.string.model_failed, Icons.Filled.Error) {
        val error = cause as? AiError ?: AiError.Failure(AiErrorKind.GENERIC)
    }
}

/**
 * Wrap it in a `key` of the model, server and key, so it starts at "Ready" again when one changes.
 * @param newKey a key that was typed but not saved yet.
 */
@Composable
internal fun ConnectionTest(
    group: AiModelGroup, choice: ModelChoice, endpoint: String, newKey: String = "", vm: SettingsViewModel
) {
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<ConnectionStatus>(ConnectionStatus.Ready) }
    val scope = rememberCoroutineScope()
    val shown = status
    val place = Modifier.fillMaxWidth().padding(start = SettingsTextInset, end = AppLayout.CardPadding, bottom = 4.dp)
    if (shown is ConnectionStatus.Failed) Column(place.padding(top = 8.dp)) {
        AppStatusTag(stringResource(shown.label), icon = shown.icon, color = MaterialTheme.colorScheme.error)
        Text(
            shown.error.userMessage(LocalContext.current), Modifier.padding(top = 8.dp),
            color = settingsGrey, fontSize = 15.sp, lineHeight = 20.sp
        )
        TestButton { confirm = true }
    } else FlowRow(place, horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        AppStatusTag(
            stringResource(shown.label), icon = shown.icon,
            color = if (shown == ConnectionStatus.Connected) AppMeaning.Food else settingsGrey
        )
        if (busy) CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), color = AppColors.Calorie, strokeWidth = 2.dp)
        else TestButton { confirm = true }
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
                status = ConnectionStatus.Ready
                scope.launch {
                    status = try {
                        vm.container.foodAnalysis.testConnection(choice.provider, choice.model, endpoint,
                            newKey.ifEmpty { vm.container.keyStore.apiKey(choice.provider) }, group == AiModelGroup.PHOTOS)
                        ConnectionStatus.Connected
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { ConnectionStatus.Failed(e) }
                    finally { busy = false }
                }
            }) { Text(stringResource(R.string.model_test)) }
        }
    )
}

@Composable
private fun TestButton(onClick: () -> Unit) = TextButton(onClick, contentPadding = PaddingValues(0.dp)) {
    Text(stringResource(R.string.model_test), color = AppColors.Calorie, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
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
    var asksToReplace by remember(provider) { mutableStateOf(false) }
    val signedIn = remember(provider, revision) { vm.container.keyStore.isSignedIn(provider) }
    val pasted = remember(provider, revision) { vm.container.keyStore.apiKey(provider) != null } && !signedIn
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
        AiSignInRows(provider, vm.container)
        SecretField(value, provider) { value = it }
        if (failed) SettingsNotice(stringResource(R.string.coach_proposal_save_failed), color = MaterialTheme.colorScheme.error)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            if (pasted) {
                AppStatusTag(stringResource(R.string.settings_saved), icon = Icons.Filled.CheckCircle)
                SettingsPillButton(stringResource(R.string.settings_clear_key), { confirm = true }, color = MaterialTheme.colorScheme.error)
            }
            SettingsPillButton(
                stringResource(R.string.action_save), { if (signedIn) asksToReplace = true else save(value.trim()) },
                enabled = value.isNotBlank()
            )
        }
    }
    Note(R.string.model_shared_key)
    if (asksToReplace) ReplaceSignInDialog(provider, onDismiss = { asksToReplace = false }) { save(value.trim()) }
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
    container: AppContainer,
    initial: String,
    placeholder: String,
    onSave: (String) -> Unit
) {
    var text by remember(initial) { mutableStateOf(initial) }
    var saved by remember(initial) { mutableStateOf(initial) }
    val hasChanges = text != saved
    val dictation = rememberNoteDictation(container, text) { text = it }
    Column(
        Modifier.padding(horizontal = AppLayout.CardPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FudGlassTextField(
            value = text,
            onValueChange = {
                dictation.error = null
                text = it
            },
            placeholder = placeholder,
            modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
            singleLine = false,
            minLines = 4,
            maxLines = 6,
            enabled = !dictation.busy,
            // Closer to the corner than the text's own margin.
            footer = { NoteDictationBar(dictation, Modifier.offset(x = 8.dp, y = 8.dp)) }
        )
        AppSecondaryButton(
            stringResource(R.string.settings_save),
            onClick = {
                onSave(text)
                saved = text.trim()
                text = saved
            },
            enabled = hasChanges && !dictation.busy,
            icon = Icons.Filled.Check
        )
    }
}
