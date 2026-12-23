package com.apoorvdarshan.calorietracker.ui.settings

import android.annotation.SuppressLint
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.VoiceAssistantPreferences
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.AppLanguage
import com.apoorvdarshan.calorietracker.services.hosted.HostedPrompt
import com.apoorvdarshan.calorietracker.services.hosted.HostedVoiceQuota
import com.apoorvdarshan.calorietracker.services.voice.LiveProvider
import com.apoorvdarshan.calorietracker.services.voice.QwenRealtimeWire
import com.apoorvdarshan.calorietracker.services.voice.VoiceAccess
import com.apoorvdarshan.calorietracker.services.voice.VoiceAssistantTileService
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascotPreferences
import com.apoorvdarshan.calorietracker.services.voice.VoicePhase
import com.apoorvdarshan.calorietracker.services.voice.VoicePreviewError
import com.apoorvdarshan.calorietracker.services.voice.VoicePreviewPhase
import com.apoorvdarshan.calorietracker.services.voice.VoicePreviewState
import com.apoorvdarshan.calorietracker.services.voice.VoiceProviderChoice
import com.apoorvdarshan.calorietracker.services.voice.VoiceProviderResolver
import com.apoorvdarshan.calorietracker.services.voice.shownAppLanguage
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppSecondaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.voice.minutesText
import com.apoorvdarshan.calorietracker.ui.voice.providerName
import com.apoorvdarshan.calorietracker.widget.VoiceAssistantWidgetReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Languages offered for replies: the app's languages. */
private val REPLY_LANGUAGES: List<String> = AppLanguage.supportedTags

/**
 * Settings → Voice Assistant: provider (Automatic, Fud AI Plus/Pro, Gemini, OpenAI, xAI),
 * model and voice, reply language, capture/confirm/Coach switches, hosted voice minutes,
 * and how to open the assistant from the system.
 */
@Composable
internal fun VoiceAssistantSettings(container: AppContainer, onOpenAiProviders: () -> Unit) {
    val prefs by container.prefs.voiceAssistantPreferences.collectAsState(initial = VoiceAssistantPreferences())
    val mascot by container.prefs.voiceMascotPreferences.collectAsState(initial = VoiceMascotPreferences())
    val selectedAi by container.prefs.selectedAIProvider.collectAsState(initial = AIProvider.GEMINI)
    val entitlement by container.billing.entitlement.collectAsState()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val preview = container.voicePreview
    val previewState by preview.state.collectAsState()
    val assistantState by container.voiceAssistant.ui.collectAsState()
    val assistantActive = assistantState.phase != VoicePhase.IDLE
    val previewSample = stringResource(R.string.voice_preview_sample)
    // Recomputed when the configuration (and so the app or device language) changes.
    val configuration = LocalConfiguration.current
    val appLanguage = remember(configuration) { shownAppLanguage() }
    val talkLabel = stringResource(R.string.voice_talk_to_fud_ai)
    val scope = rememberCoroutineScope()
    val target = LocalSettingsTarget.current
    var customize by remember { mutableStateOf(target == SettingsTarget.MASCOT) }

    // Which own keys are saved, re-read whenever Settings comes back to the foreground.
    var keyEpoch by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, preview) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) preview.stop()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            preview.stop()
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) keyEpoch++ }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var keys by remember { mutableStateOf<Set<LiveProvider>>(emptySet()) }
    LaunchedEffect(keyEpoch, selectedAi) {
        keys = withContext(Dispatchers.IO) {
            LiveProvider.ownKeyProviders.filter { provider ->
                container.keyStore.liveApiKey(provider)?.isNotBlank() == true
            }.toSet()
        }
    }
    var voiceQuota by remember { mutableStateOf<HostedVoiceQuota?>(null) }
    LaunchedEffect(entitlement.isEntitled, previewState.active) {
        if (!entitlement.isEntitled) voiceQuota = null
        else if (!previewState.active) voiceQuota =
            runCatching { withContext(Dispatchers.IO) { container.hostedAiClient.fetchVoiceQuota() } }.getOrNull()
    }

    val access = VoiceProviderResolver.resolve(
        prefs.choice, selectedAi, { it in keys }, entitlement.isEntitled,
        qwenWorkspaceConfigured = QwenRealtimeWire.isValidWorkspace(prefs.qwenWorkspace)
    )
    val provider = (access as? VoiceAccess.Ready)?.provider ?: prefs.choice.provider ?: LiveProvider.GEMINI
    // What a session would use: a stored model or voice the provider no longer offers falls back.
    val model = provider.supportedModelOrDefault(prefs.model(provider))
    val voice = provider.supportedVoiceOrDefault(prefs.voice(provider))
    LaunchedEffect(prefs, selectedAi, keys, entitlement.isEntitled, appLanguage) { preview.stop() }
    LaunchedEffect(assistantActive) { if (assistantActive) preview.stop() }

    Column(verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)) {
        SectionCard(title = stringResource(R.string.voice_mascot)) {
            VoiceMascotGallery(mascot) { selection ->
                if (selection != mascot.selected) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    scope.launch { container.prefs.selectVoiceMascot(selection) }
                }
            }
            SettingsDivider()
            SettingRow(stringResource(R.string.settings_meal_times_customize), mascot.profile.name,
                icon = Icons.Outlined.Face, expanded = customize, wrapValue = true) { customize = !customize }
            if (customize) VoiceMascotSettingsContent(
                preferences = mascot,
                onEdit = { selection, change -> scope.launch { container.prefs.editVoiceMascot(selection, change) } }
            )
        }
        SectionCard(target = SettingsTarget.PROVIDER, footer = stringResource(R.string.voice_settings_automatic_footer)) {
            InlinePicker(stringResource(R.string.voice_settings_provider), choiceLabel(prefs.choice), {
                val brand = prefs.choice.provider?.aiProvider
                if (brand != null) AIProviderBrandIcon(brand, Modifier.size(20.dp))
                else Icon(Icons.Outlined.RecordVoiceOver, null, tint = AppColors.Calorie)
            }) { close ->
                for (choice in VoiceProviderChoice.entries) {
                    MenuOption(choiceLabel(choice), choice == prefs.choice, choice.provider?.aiProvider,
                        subtitle = choiceSubtitle(choice, keys, entitlement.isEntitled)) {
                        close()
                        if (choice != prefs.choice) container.voiceAssistant.close()
                        scope.launch { container.prefs.setVoiceAssistantProvider(choice) }
                    }
                }
            }
            SettingsDivider()
            AccessRow(
                access = access,
                onAddKey = onOpenAiProviders,
                onSeePlans = { container.hostedUi.show(HostedPrompt.Paywall) }
            )
            if (prefs.choice == VoiceProviderChoice.QWEN ||
                (prefs.choice == VoiceProviderChoice.AUTOMATIC && selectedAi == AIProvider.QWEN)
            ) {
                SettingsDivider()
                QwenWorkspaceFields(prefs.qwenWorkspace, LiveProvider.QWEN in keys, onSave = { workspace, key ->
                    preview.stop()
                    scope.launch {
                        if (key.isNotBlank()) withContext(Dispatchers.IO) { container.keyStore.setQwenLiveApiKey(key) }
                        container.prefs.setQwenLiveWorkspace(workspace)
                        keyEpoch++
                    }
                }, onClear = {
                    preview.stop()
                    scope.launch {
                        withContext(Dispatchers.IO) { container.keyStore.setQwenLiveApiKey(null) }
                        container.prefs.setQwenLiveWorkspace("")
                        keyEpoch++
                    }
                })
            }
        }
        SectionCard(target = SettingsTarget.VOICE) {
            if (provider.usesOwnKey) {
                SettingChoiceRow(stringResource(R.string.voice_settings_model), model, provider.models,
                    Icons.Outlined.Psychology, optionLabel = { it }) { selected ->
                    if (selected != model) container.voiceAssistant.close()
                    scope.launch { container.prefs.setVoiceAssistantModel(provider, selected) }
                }
                SettingsDivider()
            }
            SettingChoiceRow(stringResource(R.string.voice_settings_voice), voice, provider.voices,
                Icons.Outlined.GraphicEq, optionLabel = { LiveProvider.voiceDisplayName(it) }) { selected ->
                if (selected != voice) container.voiceAssistant.close()
                scope.launch { container.prefs.setVoiceAssistantVoice(provider, selected) }
            }
            SettingsDivider()
            SettingChoiceRow(stringResource(R.string.voice_settings_language), prefs.language,
                listOf(VoiceAssistantPreferences.LANGUAGE_APP, VoiceAssistantPreferences.LANGUAGE_AUTOMATIC) + REPLY_LANGUAGES,
                Icons.Outlined.Translate, optionLabel = { languageLabel(it) }) { language ->
                scope.launch { container.prefs.setVoiceAssistantLanguage(language) }
            }
            VoicePreviewControls(previewState, access is VoiceAccess.Ready, assistantActive) {
                if (previewState.active) preview.stop() else preview.start(previewSample, appLanguage)
            }
        }
        SectionCard(target = SettingsTarget.BEHAVIOR) {
            if (provider == LiveProvider.GEMINI || provider == LiveProvider.HOSTED) {
                ToggleRow(
                    label = stringResource(R.string.voice_settings_gemini_barge_in),
                    subtitle = stringResource(R.string.voice_settings_gemini_barge_in_detail),
                    checked = prefs.geminiBargeIn,
                    icon = Icons.Outlined.GraphicEq,
                    switchModifier = Modifier.testTag("voiceSettings.geminiBargeIn")
                ) { enabled ->
                    container.voiceAssistant.close()
                    scope.launch { container.prefs.setGeminiBargeIn(enabled) }
                }
                SettingsDivider()
            }
            ToggleRow(
                label = stringResource(R.string.voice_settings_auto_capture),
                subtitle = stringResource(R.string.voice_settings_auto_capture_footer),
                checked = prefs.autoCapture,
                icon = Icons.Outlined.CameraAlt,
                switchModifier = Modifier.testTag("voiceSettings.autoCapture")
            ) { on -> scope.launch { container.prefs.setVoiceAssistantAutoCapture(on) } }
            SettingsDivider()
            ToggleRow(
                label = stringResource(R.string.voice_settings_confirm_saves),
                subtitle = stringResource(R.string.voice_settings_confirm_saves_footer),
                checked = prefs.confirmSaves,
                icon = Icons.Outlined.VerifiedUser,
                switchModifier = Modifier.testTag("voiceSettings.confirmSaves")
            ) { on -> scope.launch { container.prefs.setVoiceAssistantConfirmSaves(on) } }
            SettingsDivider()
            ToggleRow(
                label = stringResource(R.string.voice_settings_save_to_coach),
                subtitle = stringResource(R.string.voice_settings_save_to_coach_footer),
                checked = prefs.saveToCoach,
                icon = Icons.Outlined.Forum,
                switchModifier = Modifier.testTag("voiceSettings.saveToCoach")
            ) { on -> scope.launch { container.prefs.setVoiceAssistantSaveToCoach(on) } }
        }

        if (entitlement.isEntitled || prefs.choice == VoiceProviderChoice.HOSTED) {
            val footer = if (entitlement.trialEndsAt != null) {
                stringResource(R.string.hosted_trial_limits,
                    if (entitlement.plan == com.apoorvdarshan.calorietracker.services.hosted.HostedPlan.PLUS) 2 else 5)
            } else {
                stringResource(R.string.voice_settings_minutes_footer)
            }
            SectionCard(target = SettingsTarget.MINUTES, footer = footer) {
                SettingRow(
                    stringResource(R.string.voice_settings_minutes_left),
                    voiceQuota?.let { minutesLeftLabel(it) } ?: stringResource(R.string.voice_settings_minutes_unknown),
                    icon = Icons.Outlined.Timer
                ) { container.hostedUi.show(if (entitlement.isEntitled) HostedPrompt.Credits else HostedPrompt.Paywall) }
            }
        }

        SectionCard(
            title = stringResource(R.string.voice_settings_open_title), target = SettingsTarget.LAUNCH,
            footer = stringResource(R.string.voice_settings_privacy_footer)
        ) {
            Text(
                stringResource(R.string.voice_settings_open_body),
                fontSize = 15.sp,
                lineHeight = 20.sp,
                color = settingsGrey,
                modifier = Modifier.padding(horizontal = AppLayout.CardPadding, vertical = 10.dp)
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                SettingsDivider()
                SettingRow(stringResource(R.string.voice_settings_add_tile), "", icon = Icons.Outlined.GraphicEq) {
                    runCatching {
                        context.getSystemService(StatusBarManager::class.java)?.requestAddTileService(
                            ComponentName(context, VoiceAssistantTileService::class.java),
                            talkLabel,
                            Icon.createWithResource(context, mascot.selected.glyph),
                            context.mainExecutor
                        ) { }
                    }
                }
            }
            val widgets = remember(context) { AppWidgetManager.getInstance(context) }
            if (widgets?.isRequestPinAppWidgetSupported == true) {
                SettingsDivider()
                SettingRow(stringResource(R.string.voice_settings_add_widget), "", icon = Icons.AutoMirrored.Outlined.AddToHomeScreen) {
                    runCatching {
                        widgets.requestPinAppWidget(ComponentName(context, VoiceAssistantWidgetReceiver::class.java), null, null)
                    }
                }
            }
        }
    }
}

@Composable
private fun QwenWorkspaceFields(
    savedWorkspace: String,
    hasSavedKey: Boolean,
    onSave: (String, String) -> Unit,
    onClear: () -> Unit
) {
    var workspace by remember(savedWorkspace) { mutableStateOf(savedWorkspace) }
    var key by remember { mutableStateOf("") }
    Text(
        stringResource(R.string.voice_qwen_workspace_help),
        Modifier.padding(horizontal = AppLayout.CardPadding).padding(top = 12.dp),
        fontSize = 13.sp, lineHeight = 18.sp, color = settingsGrey
    )
    QwenField(stringResource(R.string.voice_qwen_workspace), Icons.Outlined.Badge, workspace,
        invalid = workspace.isNotBlank() && !QwenRealtimeWire.isValidWorkspace(workspace)) { workspace = it }
    QwenField(stringResource(R.string.voice_qwen_workspace_key), Icons.Outlined.Key, key, secret = true) { key = it }
    Column(
        Modifier.padding(horizontal = AppLayout.CardPadding).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (hasSavedKey) AppStatusTag(stringResource(R.string.voice_qwen_workspace_key_saved), icon = Icons.Filled.CheckCircle)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsPillButton(
                stringResource(R.string.voice_qwen_workspace_save),
                onClick = { onSave(workspace, key); key = "" },
                enabled = QwenRealtimeWire.isValidWorkspace(workspace) &&
                    (key.isNotBlank() || (hasSavedKey && workspace.trim() == savedWorkspace))
            )
            if (hasSavedKey || savedWorkspace.isNotBlank()) {
                SettingsPillButton(
                    stringResource(R.string.voice_qwen_workspace_clear),
                    onClick = { key = ""; onClear() },
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

/** An [invalid] value gets a red outline, and TalkBack the same words as on Material's own fields. */
@SuppressLint("PrivateResource")
@Composable
private fun QwenField(
    label: String,
    icon: ImageVector,
    value: String,
    invalid: Boolean = false,
    secret: Boolean = false,
    onChange: (String) -> Unit
) = SettingsFieldRow(label, icon) {
    val invalidInput = stringResource(androidx.compose.ui.R.string.default_error_message)
    FudGlassTextField(
        value, onChange,
        Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = label
                if (invalid) error(invalidInput)
            }
            .then(
                if (invalid) Modifier.border(1.5.dp, MaterialTheme.colorScheme.error, RoundedCornerShape(AppLayout.FieldCorner))
                else Modifier
            ),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None
    )
}

@Composable
private fun AccessRow(access: VoiceAccess, onAddKey: () -> Unit, onSeePlans: () -> Unit) {
    val (text, action, icon) = when (access) {
        is VoiceAccess.Ready -> Triple(stringResource(R.string.voice_settings_using, providerName(access.provider)), null, Icons.Filled.CheckCircle)
        is VoiceAccess.MissingKey -> Triple(
            stringResource(R.string.voice_settings_add_key, providerName(access.provider)),
            onAddKey,
            Icons.Outlined.Key
        )
        VoiceAccess.NeedsQwenSetup -> Triple(
            stringResource(R.string.voice_qwen_workspace_required), null, Icons.Outlined.Key
        )
        VoiceAccess.NeedsSubscription -> Triple(stringResource(R.string.voice_settings_needs_plan), onSeePlans, Icons.Outlined.WorkspacePremium)
        VoiceAccess.NeedsSetup -> Triple(stringResource(R.string.voice_settings_needs_setup), onAddKey, Icons.Outlined.Key)
    }
    SettingRow(
        text, "", icon,
        color = if (access is VoiceAccess.Ready) AppMeaning.Food else AppMeaning.Warning,
        modifier = Modifier.testTag("voiceSettings.access"),
        onClick = action
    )
}

/** A physical button with a stop action during both setup and playback. */
@Composable
internal fun VoicePreviewControls(
    state: VoicePreviewState,
    available: Boolean,
    assistantActive: Boolean,
    onToggle: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = AppLayout.CardPadding).padding(top = 6.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AppSecondaryButton(
            stringResource(if (state.active) R.string.voice_preview_stop else R.string.voice_preview_start),
            onClick = onToggle,
            enabled = state.active || (available && !assistantActive),
            icon = if (state.active) Icons.Filled.Stop else Icons.Filled.PlayArrow,
            modifier = Modifier.testTag("voiceSettings.preview")
        )
        if (state.phase == VoicePreviewPhase.PREPARING) {
            Text(
                stringResource(R.string.voice_preview_preparing),
                fontSize = 15.sp,
                lineHeight = 20.sp,
                modifier = Modifier.testTag("voiceSettings.previewPreparing").semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        val error = when {
            assistantActive || state.error == VoicePreviewError.BUSY -> R.string.voice_preview_busy
            state.error == VoicePreviewError.FAILED -> R.string.voice_preview_failed
            else -> null
        }
        if (error != null) {
            SettingsNotice(
                stringResource(error),
                Modifier.testTag("voiceSettings.previewError").semantics { liveRegion = LiveRegionMode.Polite },
                MaterialTheme.colorScheme.error
            )
        }
        Text(stringResource(R.string.voice_preview_usage), fontSize = 13.sp, lineHeight = 18.sp, color = settingsGrey)
    }
}

@Composable
private fun choiceLabel(choice: VoiceProviderChoice): String = when (choice) {
    VoiceProviderChoice.AUTOMATIC -> stringResource(R.string.voice_provider_automatic)
    else -> providerName(choice.provider!!)
}

@Composable
private fun choiceSubtitle(choice: VoiceProviderChoice, keys: Set<LiveProvider>, entitled: Boolean): String? = when (choice) {
    VoiceProviderChoice.AUTOMATIC -> null
    VoiceProviderChoice.HOSTED -> if (entitled) null else stringResource(R.string.voice_settings_needs_plan)
    else -> if (choice.provider in keys) null else stringResource(R.string.voice_settings_key_missing, providerName(choice.provider!!))
}

@Composable
private fun languageLabel(language: String): String = when (language) {
    VoiceAssistantPreferences.LANGUAGE_AUTOMATIC -> stringResource(R.string.voice_settings_language_auto)
    VoiceAssistantPreferences.LANGUAGE_APP -> stringResource(R.string.voice_settings_language_app)
    else -> AppLanguage.displayName(language)
}

/** This month's allowance left, plus the talk time the credit bank covers (1 credit per 15 s). */
@Composable
private fun minutesLeftLabel(quota: HostedVoiceQuota): String =
    if (quota.creditSeconds > 0) {
        stringResource(
            R.string.voice_settings_minutes_with_credits,
            minutesText(quota.allowanceSecondsLeft),
            minutesText(quota.creditSeconds)
        )
    } else {
        minutesText(quota.allowanceSecondsLeft)
    }
