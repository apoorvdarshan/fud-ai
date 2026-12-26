package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.AiModelGroup
import com.apoorvdarshan.calorietracker.data.AiModelSettings
import com.apoorvdarshan.calorietracker.data.cleanKey
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.AiBackup
import com.apoorvdarshan.calorietracker.models.AiBackupPlan
import com.apoorvdarshan.calorietracker.models.AiBackupPlan.Skip
import com.apoorvdarshan.calorietracker.models.FreeAiOptions
import com.apoorvdarshan.calorietracker.models.ModelChoice
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.ui.components.GlassDropdownMenu
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Whether a provider has a key, asking the key store once until a key changes. */
@Composable
private fun rememberKeys(ui: SettingsUiState, vm: SettingsViewModel): (AIProvider) -> Boolean =
    remember(ui.providerKeyRevision) {
        val known = mutableMapOf<AIProvider, Boolean>()
        return@remember { provider: AIProvider ->
            known.getOrPut(provider) { !vm.container.keyStore.apiKey(provider).isNullOrBlank() }
        }
    }

/** The backups of one group in the order they are tried, and the row that adds one. */
@Composable
internal fun BackupRows(group: AiModelGroup, ui: SettingsUiState, vm: SettingsViewModel, models: AiModelSettings) {
    val backups = models.shownBackups(group)
    val skips = models.skips(group, backups, hasKey = rememberKeys(ui, vm), runsHere = ui::runsHere)
    var editing by remember { mutableStateOf<ModelEdit?>(null) }
    val scope = rememberCoroutineScope()
    fun save(list: List<AiBackup>) {
        scope.launch { vm.container.prefs.saveAiBackups(group, list) }
    }
    fun move(from: Int, to: Int) = save(backups.toMutableList().apply { add(to, removeAt(from)) })
    backups.forEachIndexed { index, backup ->
        val choice = AiModelSettings.choice(group, backup) ?: return@forEachIndexed
        val up = stringResource(R.string.cd_move_up)
        val down = stringResource(R.string.cd_move_down)
        val remove = stringResource(R.string.action_remove)
        SettingsDivider()
        SettingRowFrame(
            stringResource(R.string.model_backup_number, index + 1),
            Modifier
                .testTag("settings.ai.${group.tag}.backup.${index + 1}")
                .clickable { editing = ModelEdit(group, backup = index) }
                .semantics {
                    customActions = listOfNotNull(
                        CustomAccessibilityAction(up) { move(index, index - 1); true }.takeIf { index > 0 },
                        CustomAccessibilityAction(down) { move(index, index + 1); true }.takeIf { index < backups.lastIndex },
                        CustomAccessibilityAction(remove) { save(backups - backup); true }
                    )
                },
            leadingContent = { AIProviderBrandIcon(choice.provider, Modifier.size(19.dp)) },
            subtitle = stringResource(choice.provider.displayNameRes) + "\n" + choice.model,
            below = {
                skips[index]?.noticeRes?.let { SettingsNotice(stringResource(it), Modifier.padding(top = 4.dp)) }
            }
        ) {
            if (index > 0) MoveUp { move(index, index - 1) }
            if (index < backups.lastIndex) MoveDown { move(index, index + 1) }
            if (backups.size == 1) Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
            )
        }
    }
    SettingsDivider()
    SettingRow(
        stringResource(R.string.model_add_backup), "", Icons.Filled.Add, labelColor = AppColors.Calorie, showArrow = false,
        modifier = Modifier
            .testTag("settings.ai.${group.tag}.backup.add")
            // Half a screen below it puts the row near the middle, with Free Options in view.
            .settingsAnchor(group.backupsTarget, below = (LocalConfiguration.current.screenHeightDp / 2).dp)
    ) { editing = ModelEdit(group) }
    editing?.let { edit -> ModelEditorSheet(edit, ui, vm, models) { editing = null } }
}

/** The row that adds a backup to this list. */
internal val AiModelGroup.backupsTarget
    get() = if (this == AiModelGroup.TEXT) SettingsTarget.TEXT_BACKUPS else SettingsTarget.PHOTO_BACKUPS

private val AiModelGroup.tag get() = if (this == AiModelGroup.PHOTOS) "photo" else "text"

/** Says why a saved backup isn't used, for its row in Settings. */
private val Skip.noticeRes: Int?
    get() = when (this) {
        Skip.NO_KEY -> R.string.model_missing
        Skip.NO_SERVER -> R.string.model_setup
        Skip.NOT_ON_THIS_PHONE -> R.string.model_download
        Skip.SAME_AS_PRIMARY, Skip.REPEATED -> R.string.model_repeated
        Skip.UNKNOWN_PROVIDER, Skip.TOO_MANY_PHOTOS -> null
    }

/**
 * What [ModelEditorSheet] adds or changes: a backup, or the primary when it comes from Free Options.
 *
 * @param backup the place in the shown list, or null for a new one.
 * @param option fills the form in at first.
 */
internal data class ModelEdit(
    val group: AiModelGroup,
    val backup: Int? = null,
    val isPrimary: Boolean = false,
    val option: FreeAiOptions.Option? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSheetFrame(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    containerColor = MaterialTheme.colorScheme.background
) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = AppLayout.SideMargin).padding(bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing),
        content = content
    )
}

@Composable
internal fun ModelEditorSheet(
    edit: ModelEdit, ui: SettingsUiState, vm: SettingsViewModel, models: AiModelSettings, onDismiss: () -> Unit
) {
    val group = edit.group
    val saved = remember(edit) { models.shownBackups(group) }
    val current = edit.backup?.let(saved::getOrNull)
    var choice by remember(edit) {
        mutableStateOf(edit.option?.let { ModelChoice(it.provider, it.model) } ?: current?.let { AiModelSettings.choice(group, it) })
    }
    var server by remember(edit) {
        mutableStateOf(current?.server?.ifEmpty { null } ?: choice?.let { models.server(it.provider) }.orEmpty())
    }
    var typing by remember(edit) { mutableStateOf(false) }
    var newKey by remember(edit) { mutableStateOf("") }
    var saving by remember(edit) { mutableStateOf(false) }
    var failed by remember(edit) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val hasKey = rememberKeys(ui, vm)
    val others = if (current == null) saved else saved - current
    // The entry to save. Only a server the person can change is kept with it.
    fun entry(draft: ModelChoice, server: String) = AiBackup(
        draft.provider.name, draft.model, if (draft.provider.usesConfigurableRequestTimeout) AiBackupPlan.plainServer(server) else ""
    )
    fun isRepeated(draft: ModelChoice, server: String) = !edit.isPrimary &&
        models.skips(group, others + entry(draft, server), hasKey = hasKey, runsHere = ui::runsHere).last() in
        listOf(Skip.SAME_AS_PRIMARY, Skip.REPEATED)
    fun save(list: List<AiBackup>, primary: ModelChoice? = null, keyFor: AIProvider? = null) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                if (primary != null) vm.savePrimaryModel(group, primary, AiBackupPlan.plainServer(server), if (keyFor != null) newKey.trim() else "")
                else {
                    if (keyFor != null && newKey.isNotBlank()) vm.saveProviderKey(keyFor, newKey.trim())
                    vm.container.prefs.saveAiBackups(group, list)
                }
                onDismiss()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { saving = false }
        }
    }

    val draft = choice?.let { it.copy(model = it.model.trim()) }
    val endpoint = AiBackupPlan.plainServer(server)
    val missing = draft != null && draft.provider.requiresApiKey && !hasKey(draft.provider)
    val problem = draft?.let { ui.problem(group, it, endpoint) ?: R.string.model_duplicate.takeIf { _ -> isRepeated(it, endpoint) } }
    val ready = draft != null && problem == null && (!missing || newKey.isNotBlank())
    SettingsSheetFrame(onDismiss) {
        AppSectionTitle(
            when {
                edit.isPrimary -> stringResource(R.string.label_primary)
                edit.backup != null -> stringResource(R.string.model_backup_number, edit.backup + 1)
                else -> stringResource(R.string.model_add_backup)
            }
        )
        SectionCard {
            ProviderPicker(stringResource(R.string.settings_ai_provider), group, choice?.provider, ui, !saving) { picked ->
                newKey = ""
                typing = false
                failed = false
                server = models.server(picked)
                // The next model of a provider that is already in use, instead of the same one again.
                val presets = group.models(picked).map { ModelChoice(picked, it) }
                choice = presets.firstOrNull { !isRepeated(it, server) } ?: presets.firstOrNull() ?: ModelChoice(picked, "")
            }
            choice?.let { shown ->
                SettingsDivider()
                ModelNameRows(group, shown, typing, !saving, type = {
                    typing = true
                    choice = shown.copy(model = it)
                }, pick = {
                    typing = false
                    choice = shown.copy(model = it)
                })
                if (shown.provider.usesConfigurableRequestTimeout) ServerRow(server) { if (!saving) server = it }
                CustomHeadersRow(shown.provider, vm, ui.providerKeyRevision)
                if (missing) {
                    MissingKeyRow(shown.provider, newKey, vm) { if (!saving) newKey = it }
                    edit.option?.let { FreeKeyLink(it, Modifier.padding(start = 8.dp, bottom = 4.dp)) }
                }
                if (problem != null) ProblemNotice(problem, shown.provider, ui, vm)
                else if (ready && draft != null) key(draft, endpoint, newKey, ui.providerKeyRevision) {
                    ConnectionTest(group, draft, endpoint, cleanKey(newKey), vm)
                }
                if (failed) Notice(R.string.coach_proposal_save_failed, MaterialTheme.colorScheme.error)
            }
        }
        AppPrimaryButton(
            stringResource(if (edit.isPrimary || current != null) R.string.action_save else R.string.coach_proposal_add),
            enabled = ready && !saving,
            onClick = {
                if (draft != null) save(
                    others.toMutableList().apply { add(edit.backup?.coerceAtMost(size) ?: size, entry(draft, endpoint)) },
                    primary = draft.takeIf { edit.isPrimary }, keyFor = draft.provider.takeIf { missing }
                )
            }
        )
        if (current != null) SettingsTextButton(stringResource(R.string.model_remove_backup), MaterialTheme.colorScheme.error) {
            save(others)
        }
    }
}

// -- Free Options --------------------------------------------------------

@Composable
internal fun FreeOptionsRow(ui: SettingsUiState, vm: SettingsViewModel, models: AiModelSettings) {
    var isShown by remember { mutableStateOf(false) }
    SettingRow(
        stringResource(R.string.free_options_title), "", Icons.Outlined.CardGiftcard,
        modifier = Modifier.testTag("settings.ai.free")
    ) { isShown = true }
    if (isShown) FreeOptionsSheet(ui, vm, models) { isShown = false }
}

@Composable
private fun FreeOptionsSheet(ui: SettingsUiState, vm: SettingsViewModel, models: AiModelSettings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val options = remember { FreeAiOptions.load(context) }
    var editing by remember { mutableStateOf<ModelEdit?>(null) }
    SettingsSheetFrame(onDismiss) {
        AppSectionTitle(stringResource(R.string.free_options_title))
        SectionCard {
            options.forEachIndexed { index, option ->
                if (index > 0) SettingsDivider()
                FreeOptionRow(option, isUsed = models.uses(option), ui, vm) { isPrimary ->
                    editing = ModelEdit(AiModelGroup.PHOTOS, isPrimary = isPrimary, option = option)
                }
            }
        }
        listOf(R.string.free_options_order, R.string.free_options_limits, R.string.free_options_google).forEach {
            SettingsFootnote(stringResource(it))
        }
    }
    editing?.let { edit -> ModelEditorSheet(edit, ui, vm, models) { editing = null } }
}

/** Whether the photo models already have this one. */
private fun AiModelSettings.uses(option: FreeAiOptions.Option): Boolean {
    val group = AiModelGroup.PHOTOS
    return ModelChoice(option.provider, option.model) in
        shownBackups(group).map { AiModelSettings.choice(group, it) } + primary(group)
}

@Composable
private fun FreeOptionRow(
    option: FreeAiOptions.Option, isUsed: Boolean, ui: SettingsUiState, vm: SettingsViewModel, use: (isPrimary: Boolean) -> Unit
) = Column {
    SettingRowFrame(
        stringResource(option.provider.displayNameRes), subtitle = option.model,
        leadingContent = { AIProviderBrandIcon(option.provider, Modifier.size(19.dp)) }
    ) {
        if (isUsed) AppStatusTag(stringResource(R.string.coach_proposal_added), icon = Icons.Filled.CheckCircle)
    }
    Column(Modifier.padding(start = SettingsTextInset, end = AppLayout.CardPadding, bottom = 6.dp)) {
        option.provider.freeNoteRes?.let { Text(stringResource(it), fontSize = 15.sp, lineHeight = 20.sp) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            if (!isUsed) Box {
                var open by remember { mutableStateOf(false) }
                SettingsPillButton(stringResource(R.string.free_options_use), { open = true })
                GlassDropdownMenu(open, { open = false }) {
                    MenuOption(stringResource(R.string.free_options_use_primary), false) { open = false; use(true) }
                    MenuOption(stringResource(R.string.free_options_use_backup), false) { open = false; use(false) }
                }
            }
            FreeKeyLink(option)
        }
        val offersSignIn = remember(option, ui.providerKeyRevision) {
            val keys = vm.container.keyStore
            keys.apiKey(option.provider).isNullOrBlank() || keys.isSignedIn(option.provider)
        }
        if (offersSignIn) AiSignInRows(option.provider, vm.container, isAboveKeyField = false)
    }
}

private val AIProvider.freeNoteRes: Int?
    get() = when (this) {
        AIProvider.GEMINI -> R.string.free_options_gemini
        AIProvider.GROQ -> R.string.free_options_groq
        AIProvider.OPENROUTER -> R.string.free_options_openrouter
        else -> null
    }

@Composable
private fun FreeKeyLink(option: FreeAiOptions.Option, modifier: Modifier = Modifier) {
    val links = LocalUriHandler.current
    TextButton(onClick = { runCatching { links.openUri(option.keyUrl) } }, modifier) {
        Text(stringResource(R.string.usda_fdc_get_key), color = AppColors.Calorie, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}
