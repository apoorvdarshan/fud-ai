package com.apoorvdarshan.calorietracker.ui.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Female
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.LocalDining
import androidx.compose.material.icons.outlined.Male
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material.icons.outlined.SportsMartialArts
import androidx.compose.material.icons.outlined.Wc
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.AppLanguage
import com.apoorvdarshan.calorietracker.models.AutoBalanceMacro
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.models.MealShareLinkStyle
import com.apoorvdarshan.calorietracker.models.OpenRouterReasoningEffort
import com.apoorvdarshan.calorietracker.models.SpeechLanguage
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.models.WorkoutRestTimerSetting
import com.apoorvdarshan.calorietracker.models.WorkoutRpeScale
import com.apoorvdarshan.calorietracker.models.WorkoutSplit
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.energyUnitLabel
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

internal enum class SettingsSheet {
    SPEECH_MODEL, SPEECH_FALLBACK_MODEL,
    AI_PROVIDER, AI_MODEL, REASONING_EFFORT, MAX_TOKENS, REQUEST_TIMEOUT, GEMINI_TIMEOUT, API_KEY, CUSTOM_BASE_URL, SPEECH_PROVIDER, SPEECH_LANGUAGE, SPEECH_KEY,
    TEXT_PROVIDER, TEXT_MODEL, TEXT_KEY, TEXT_BASE_URL,
    TEXT_FALLBACK_PROVIDER, TEXT_FALLBACK_MODEL, TEXT_FALLBACK_KEY, TEXT_FALLBACK_BASE_URL,
    FALLBACK_PROVIDER, FALLBACK_MODEL, FALLBACK_KEY, FALLBACK_BASE_URL,
    SPEECH_FALLBACK_PROVIDER, SPEECH_FALLBACK_LANGUAGE, SPEECH_FALLBACK_KEY,
    GENDER, BIRTHDAY, HEIGHT, WEIGHT, BODY_FAT, GOAL_BODY_FAT, ACTIVITY, GOAL, GOAL_WEIGHT, GOAL_SPEED,
    CALORIES, PROTEIN, CARBS, FAT, OPTIONAL_NUTRIENTS,
    APPEARANCE, APP_LANGUAGE, WEEK_START, ENERGY_UNIT, SHARE_LINKS, MEAL_TIMES, WATER_GOAL, WATER_UNIT, WATER_QUICK_ADD, FASTING_GOAL, WORKOUT_SPLIT, WORKOUT_RPE, WORKOUT_REST
}

internal fun energyUnitTitleRes(unit: EnergyUnit): Int =
    if (unit == EnergyUnit.KJ) R.string.settings_energy_unit_kj else R.string.settings_energy_unit_kcal

/** First tag from the AndroidX per-app locale list, or null to follow the system. */
internal fun currentAppLanguageTag(): String? =
    AppLanguage.matchSupported(
        AppCompatDelegate.getApplicationLocales()
            .toLanguageTags()
            .substringBefore(',')
            .ifBlank { null }
    )

private fun applyAppLanguage(tag: String?) {
    AppCompatDelegate.setApplicationLocales(
        if (tag.isNullOrBlank()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(tag)
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSheets(
    sheet: SettingsSheet,
    ui: SettingsUiState,
    vm: SettingsViewModel,
    onDismiss: () -> Unit,
    onInvalidGoalWeight: (String) -> Unit,
    onRebalanceBlocked: () -> Unit
) {
    val geminiTimeout by vm.container.prefs.geminiTimeoutSeconds.collectAsState(initial = 0)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val invalidLoseMsg = stringResource(R.string.settings_invalid_goal_lose)
    val invalidGainMsg = stringResource(R.string.settings_invalid_goal_gain)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = if (isDark) Color(0xF2141416) else Color(0xFFFAF3EE)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            when (sheet) {
                SettingsSheet.AI_PROVIDER -> ListSheet(
                    title = stringResource(R.string.sheet_ai_provider),
                    items = ui.availableVisionProviders,
                    label = { stringResource(it.displayNameRes) },
                    selected = { it == ui.selectedAI },
                    onSelect = { vm.selectProvider(it); onDismiss() },
                    leadingContent = { AIProviderBrandIcon(it, Modifier.size(20.dp)) }
                )
                SettingsSheet.AI_MODEL -> ListSheet(
                    title = stringResource(R.string.sheet_model),
                    items = ui.selectedAI.models,
                    label = { it },
                    selected = { it == ui.selectedModel },
                    onSelect = { vm.selectModel(it); onDismiss() },
                    footer = if (ui.selectedAI.supportsCustomModelName) stringResource(R.string.sheet_model_footer) else null,
                    customField = if (ui.selectedAI.supportsCustomModelName) {
                        { m -> vm.selectModel(m); onDismiss() }
                    } else null
                )
                SettingsSheet.API_KEY -> ApiKeySheet(
                    title = stringResource(R.string.sheet_api_key_format, stringResource(ui.selectedAI.displayNameRes)),
                    placeholder = stringResource(ui.selectedAI.apiKeyPlaceholderRes),
                    onSave = { vm.setApiKey(it); onDismiss() }
                )
                SettingsSheet.CUSTOM_BASE_URL -> {
                    val existing = remember { runBlocking { vm.container.prefs.customBaseUrl(ui.selectedAI).first().orEmpty() } }
                    TextFieldSheet(
                        title = stringResource(R.string.settings_custom_url_title),
                        initial = existing,
                        placeholder = stringResource(R.string.settings_custom_url_placeholder),
                        onSave = { vm.setCustomBaseUrl(ui.selectedAI, it); onDismiss() }
                    )
                }
                SettingsSheet.TEXT_PROVIDER -> ListSheet(
                    title = stringResource(R.string.settings_section_text_ai),
                    items = ui.availableTextProviders,
                    label = { stringResource(it.displayNameRes) },
                    selected = { it == ui.selectedTextAI },
                    onSelect = { vm.selectTextProvider(it); onDismiss() },
                    leadingContent = { AIProviderBrandIcon(it, Modifier.size(20.dp)) }
                )
                SettingsSheet.TEXT_MODEL -> ListSheet(
                    title = stringResource(R.string.sheet_model),
                    items = ui.selectedTextAI.textModels,
                    label = { it },
                    selected = { it == ui.selectedTextModel },
                    onSelect = { vm.selectTextModel(it); onDismiss() },
                    footer = if (ui.selectedTextAI.supportsCustomModelName) stringResource(R.string.sheet_model_footer) else null,
                    customField = if (ui.selectedTextAI.supportsCustomModelName) {
                        { model -> vm.selectTextModel(model); onDismiss() }
                    } else null
                )
                SettingsSheet.TEXT_KEY -> ApiKeySheet(
                    title = stringResource(R.string.sheet_api_key_format, stringResource(ui.selectedTextAI.displayNameRes)),
                    placeholder = stringResource(ui.selectedTextAI.apiKeyPlaceholderRes),
                    onSave = { vm.setTextApiKey(it); onDismiss() }
                )
                SettingsSheet.TEXT_BASE_URL -> {
                    val existing = remember { runBlocking { vm.container.prefs.customBaseUrl(ui.selectedTextAI).first().orEmpty() } }
                    TextFieldSheet(
                        title = stringResource(R.string.settings_custom_url_title),
                        initial = existing,
                        placeholder = stringResource(R.string.settings_custom_url_placeholder),
                        onSave = { vm.setCustomBaseUrl(ui.selectedTextAI, it); onDismiss() }
                    )
                }
                SettingsSheet.TEXT_FALLBACK_PROVIDER -> ListSheet(
                    title = stringResource(R.string.settings_section_text_fallback),
                    items = ui.availableTextProviders,
                    label = { stringResource(it.displayNameRes) },
                    selected = { it == ui.textFallbackProvider },
                    onSelect = { vm.selectTextFallbackProvider(it); onDismiss() },
                    leadingContent = { AIProviderBrandIcon(it, Modifier.size(20.dp)) }
                )
                SettingsSheet.TEXT_FALLBACK_MODEL -> {
                    val primaryTextProvider = if (ui.separateTextProviderEnabled) ui.selectedTextAI else ui.selectedAI
                    val primaryTextModel = if (ui.separateTextProviderEnabled) ui.selectedTextModel else ui.selectedModel
                    val primaryBaseUrl = remember(primaryTextProvider) {
                        runBlocking {
                            vm.container.prefs.migrateFallbackBaseUrls()
                            vm.container.prefs.customBaseUrl(primaryTextProvider).first()
                                ?.takeIf { it.isNotEmpty() } ?: primaryTextProvider.baseUrl
                        }
                    }
                    val fallbackBaseUrl = remember(ui.textFallbackProvider) {
                        runBlocking {
                            vm.container.prefs.migrateFallbackBaseUrls()
                            vm.container.prefs.fallbackCustomBaseUrl(ui.textFallbackProvider).first()
                                ?.takeIf { it.isNotEmpty() } ?: ui.textFallbackProvider.baseUrl
                        }
                    }
                    val sameServer = ui.textFallbackProvider == primaryTextProvider && primaryBaseUrl == fallbackBaseUrl
                    val options = if (sameServer) {
                        ui.textFallbackProvider.textModels.filter { it != primaryTextModel }
                    } else {
                        ui.textFallbackProvider.textModels
                    }
                    ListSheet(
                        title = stringResource(R.string.sheet_model),
                        items = options,
                        label = { it },
                        selected = { it == ui.textFallbackModel },
                        onSelect = { vm.selectTextFallbackModel(it); onDismiss() },
                        footer = if (ui.textFallbackProvider.supportsCustomModelName) stringResource(R.string.sheet_model_footer) else null,
                        customField = if (ui.textFallbackProvider.supportsCustomModelName) {
                            { model -> vm.selectTextFallbackModel(model); onDismiss() }
                        } else null
                    )
                }
                SettingsSheet.TEXT_FALLBACK_KEY -> ApiKeySheet(
                    title = stringResource(R.string.sheet_api_key_format, stringResource(ui.textFallbackProvider.displayNameRes)),
                    placeholder = stringResource(ui.textFallbackProvider.apiKeyPlaceholderRes),
                    onSave = { vm.setTextFallbackApiKey(it); onDismiss() }
                )
                SettingsSheet.TEXT_FALLBACK_BASE_URL -> {
                    val existing = remember(ui.textFallbackProvider) {
                        runBlocking {
                            vm.container.prefs.migrateFallbackBaseUrls()
                            vm.container.prefs.fallbackCustomBaseUrl(ui.textFallbackProvider).first().orEmpty()
                        }
                    }
                    TextFieldSheet(
                        title = stringResource(R.string.settings_custom_url_title),
                        initial = existing,
                        placeholder = stringResource(R.string.settings_custom_url_placeholder),
                        onSave = { vm.setFallbackCustomBaseUrl(ui.textFallbackProvider, it); onDismiss() }
                    )
                }
                SettingsSheet.REASONING_EFFORT -> ListSheet(
                    title = stringResource(R.string.settings_reasoning_effort),
                    items = OpenRouterReasoningEffort.entries,
                    label = { stringResource(it.labelRes) },
                    selected = { it == ui.openRouterReasoningEffort },
                    onSelect = { vm.setOpenRouterReasoningEffort(it); onDismiss() },
                    footer = stringResource(R.string.settings_reasoning_effort_help)
                )
                SettingsSheet.MAX_TOKENS -> {
                    TextFieldSheet(
                        title = stringResource(R.string.settings_max_tokens),
                        initial = ui.maxResponseTokens.toString(),
                        placeholder = "1024",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        onSave = { it.trim().toIntOrNull()?.let(vm::setMaxResponseTokens); onDismiss() }
                    )
                }
                SettingsSheet.GEMINI_TIMEOUT -> ListSheet(
                    title = stringResource(R.string.settings_gemini_timeout),
                    items = listOf(0, 120, 180, 300, 600),
                    label = {
                        if (it == 0) stringResource(R.string.settings_app_language_system)
                        else stringResource(R.string.settings_seconds_format, it)
                    },
                    selected = { it == geminiTimeout },
                    onSelect = { seconds ->
                        vm.setGeminiTimeoutSeconds(seconds)
                        onDismiss()
                    }
                )
                SettingsSheet.REQUEST_TIMEOUT -> {
                    TextFieldSheet(
                        title = stringResource(R.string.settings_request_timeout),
                        initial = ui.aiRequestTimeoutSeconds.toString(),
                        placeholder = AIProvider.DEFAULT_REQUEST_TIMEOUT_SECONDS.toString(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        onSave = {
                            it.trim().toIntOrNull()?.let(vm::setAiRequestTimeoutSeconds)
                            onDismiss()
                        }
                    )
                }
                SettingsSheet.SPEECH_PROVIDER -> ListSheet(
                    title = stringResource(R.string.sheet_speech_engine),
                    items = ui.availableSpeechProviders,
                    label = { stringResource(it.displayNameRes) },
                    selected = { it == ui.selectedSpeech },
                    onSelect = { vm.selectSpeech(it); onDismiss() },
                    leadingContent = { SpeechProviderBrandIcon(it, Modifier.size(20.dp)) }
                )
                SettingsSheet.SPEECH_LANGUAGE -> ListSheet(
                    title = stringResource(R.string.sheet_speech_language),
                    items = SpeechLanguage.optionsFor(ui.selectedSpeech),
                    label = { stringResource(it.displayNameRes) },
                    selected = { it == ui.selectedSpeechLanguage },
                    onSelect = { vm.selectSpeechLanguage(it); onDismiss() },
                    subtitle = {
                        when (it) {
                            SpeechLanguage.PROVIDER_AUTO -> stringResource(R.string.speech_language_provider_auto_subtitle)
                            SpeechLanguage.DEVICE -> stringResource(R.string.speech_language_device_subtitle)
                            else -> null
                        }
                    }
                )
                SettingsSheet.SPEECH_MODEL, SettingsSheet.SPEECH_FALLBACK_MODEL -> {
                    val provider = if (sheet == SettingsSheet.SPEECH_MODEL) ui.selectedSpeech else ui.speechFallbackProvider
                    val model by remember(provider) { vm.container.prefs.selectedRecordedSpeechModel(provider) }
                        .collectAsState(initial = provider.defaultModel)
                    ListSheet(
                        title = stringResource(R.string.settings_speech_model),
                        items = provider.recordedModelChoices,
                        label = { it },
                        selected = { it == model },
                        onSelect = { vm.selectRecordedSpeechModel(provider, it); onDismiss() }
                    )
                }
                SettingsSheet.SPEECH_KEY -> ApiKeySheet(
                    title = stringResource(R.string.sheet_speech_api_key_format, stringResource(ui.selectedSpeech.displayNameRes)),
                    placeholder = stringResource(ui.selectedSpeech.apiKeyPlaceholderRes),
                    onSave = {
                        // Route through the VM so SettingsUiState.speechApiKeyMasked
                        // updates and the API Key row reflects the new value
                        // (was bypassing the VM and writing straight to KeyStore,
                        // which left the UI showing "Tap to edit" forever).
                        vm.setSpeechApiKey(it)
                        onDismiss()
                    }
                )
                SettingsSheet.SPEECH_FALLBACK_PROVIDER -> ListSheet(
                    title = stringResource(R.string.settings_section_speech_fallback),
                    items = ui.availableSpeechFallbackProviders.filter { it != ui.selectedSpeech },
                    label = { stringResource(it.displayNameRes) },
                    selected = { it == ui.speechFallbackProvider },
                    onSelect = { vm.selectSpeechFallbackProvider(it); onDismiss() },
                    leadingContent = { SpeechProviderBrandIcon(it, Modifier.size(20.dp)) }
                )
                SettingsSheet.SPEECH_FALLBACK_LANGUAGE -> ListSheet(
                    title = stringResource(R.string.sheet_speech_language),
                    items = SpeechLanguage.optionsFor(ui.speechFallbackProvider),
                    label = { stringResource(it.displayNameRes) },
                    selected = { it == ui.speechFallbackLanguage },
                    onSelect = { vm.selectSpeechFallbackLanguage(it); onDismiss() },
                    subtitle = {
                        when (it) {
                            SpeechLanguage.PROVIDER_AUTO -> stringResource(R.string.speech_language_provider_auto_subtitle)
                            SpeechLanguage.DEVICE -> stringResource(R.string.speech_language_device_subtitle)
                            else -> null
                        }
                    }
                )
                SettingsSheet.SPEECH_FALLBACK_KEY -> ApiKeySheet(
                    title = stringResource(R.string.sheet_speech_api_key_format, stringResource(ui.speechFallbackProvider.displayNameRes)),
                    placeholder = stringResource(ui.speechFallbackProvider.apiKeyPlaceholderRes),
                    onSave = { vm.setSpeechFallbackApiKey(it); onDismiss() }
                )
                SettingsSheet.WORKOUT_SPLIT -> ListSheet(
                    title = stringResource(R.string.settings_training_split),
                    items = WorkoutSplit.SelectableValues,
                    label = { it.title },
                    selected = { it == ui.workoutSplit },
                    onSelect = { vm.selectWorkoutSplit(it); onDismiss() }
                )
                SettingsSheet.WORKOUT_REST -> ListSheet(
                    title = stringResource(R.string.settings_rest_timer),
                    items = WorkoutRestTimerSetting.Options,
                    label = { restTimerLabel(it) },
                    selected = { it == ui.workoutRestTimerSeconds },
                    onSelect = { vm.selectWorkoutRestTimer(it); onDismiss() }
                )
                SettingsSheet.WORKOUT_RPE -> ListSheet(
                    title = stringResource(R.string.settings_rpe_scale),
                    items = WorkoutRpeScale.entries,
                    label = { it.title },
                    selected = { it == ui.workoutRpeScale },
                    onSelect = { vm.selectWorkoutRpeScale(it); onDismiss() },
                    subtitle = { it.inputPlaceholder }
                )
                SettingsSheet.FALLBACK_PROVIDER -> ListSheet(
                    title = stringResource(R.string.sheet_ai_provider),
                    items = ui.availableVisionProviders,
                    label = { stringResource(it.displayNameRes) },
                    selected = { it == ui.fallbackProvider },
                    onSelect = { vm.selectFallbackProvider(it); onDismiss() },
                    leadingContent = { AIProviderBrandIcon(it, Modifier.size(20.dp)) }
                )
                SettingsSheet.FALLBACK_MODEL -> {
                    // Same provider + same server → exclude primary's model so fallback
                    // can't be a literal duplicate config. Different servers may share a model.
                    val primaryBaseUrl = remember(ui.selectedAI) {
                        runBlocking {
                            vm.container.prefs.migrateFallbackBaseUrls()
                            vm.container.prefs.customBaseUrl(ui.selectedAI).first()
                                ?.takeIf { it.isNotEmpty() } ?: ui.selectedAI.baseUrl
                        }
                    }
                    val fallbackBaseUrl = remember(ui.fallbackProvider) {
                        runBlocking {
                            vm.container.prefs.migrateFallbackBaseUrls()
                            vm.container.prefs.fallbackCustomBaseUrl(ui.fallbackProvider).first()
                                ?.takeIf { it.isNotEmpty() } ?: ui.fallbackProvider.baseUrl
                        }
                    }
                    val sameServer = ui.fallbackProvider == ui.selectedAI && primaryBaseUrl == fallbackBaseUrl
                    val opts = if (sameServer)
                        ui.fallbackProvider.models.filter { it != ui.selectedModel }
                    else ui.fallbackProvider.models
                    ListSheet(
                        title = stringResource(R.string.sheet_model),
                        items = opts,
                        label = { it },
                        selected = { it == ui.fallbackModel },
                        onSelect = { vm.selectFallbackModel(it); onDismiss() },
                        footer = if (ui.fallbackProvider.supportsCustomModelName) stringResource(R.string.sheet_model_footer) else null,
                        customField = if (ui.fallbackProvider.supportsCustomModelName) {
                            { m -> vm.selectFallbackModel(m); onDismiss() }
                        } else null
                    )
                }
                SettingsSheet.FALLBACK_KEY -> ApiKeySheet(
                    title = stringResource(R.string.sheet_api_key_format, stringResource(ui.fallbackProvider.displayNameRes)),
                    placeholder = stringResource(ui.fallbackProvider.apiKeyPlaceholderRes),
                    onSave = { vm.setFallbackApiKey(it); onDismiss() }
                )
                SettingsSheet.FALLBACK_BASE_URL -> {
                    val existing = remember(ui.fallbackProvider) {
                        runBlocking {
                            vm.container.prefs.migrateFallbackBaseUrls()
                            vm.container.prefs.fallbackCustomBaseUrl(ui.fallbackProvider).first().orEmpty()
                        }
                    }
                    TextFieldSheet(
                        title = stringResource(R.string.settings_custom_url_title),
                        initial = existing,
                        placeholder = stringResource(R.string.settings_custom_url_placeholder),
                        onSave = { vm.setFallbackCustomBaseUrl(ui.fallbackProvider, it); onDismiss() }
                    )
                }
                SettingsSheet.GENDER -> ListSheet(
                    title = stringResource(R.string.sheet_gender),
                    items = Gender.values().toList(),
                    label = { stringResource(it.displayNameRes) },
                    selected = { it == ui.profile?.gender },
                    onSelect = { g -> vm.updateProfile { it.copy(gender = g) }; onDismiss() },
                    icon = { genderIcon(it) }
                )
                SettingsSheet.HEIGHT -> {
                    val cm = ui.profile?.heightCm?.toInt() ?: 175
                    HeightSheet(
                        current = cm,
                        useMetric = ui.heightMetric,
                        onUnitChange = { metric -> vm.setHeightUnit(if (metric) "cm" else "ftin") },
                        onSave = { newCm -> vm.updateProfile { it.copy(heightCm = newCm.toDouble()) }; onDismiss() }
                    )
                }
                SettingsSheet.WEIGHT -> {
                    val kg = ui.profile?.weightKg ?: 70.0
                    WeightSheet(
                        titleText = stringResource(R.string.sheet_weight),
                        current = kg,
                        useMetric = ui.weightMetric,
                        onUnitChange = { metric -> vm.setWeightUnit(if (metric) "kg" else "lbs") },
                        onSave = { newKg -> vm.saveCurrentWeight(newKg); onDismiss() }
                    )
                }
                SettingsSheet.BODY_FAT -> BodyFatSheet(
                    current = ui.profile?.bodyFatPercentage,
                    // Clearing the current value also clears the goal so a stale
                    // goal doesn't linger on someone who opted out of the
                    // body-fat track entirely.
                    onSave = { bf ->
                        vm.updateProfile {
                            it.copy(
                                bodyFatPercentage = bf,
                                goalBodyFatPercentage = if (bf == null) null else it.goalBodyFatPercentage
                            )
                        }
                        onDismiss()
                    }
                )
                SettingsSheet.GOAL_BODY_FAT -> GoalBodyFatSheet(
                    currentGoal = ui.profile?.goalBodyFatPercentage,
                    currentBodyFat = ui.profile?.bodyFatPercentage,
                    // Goal body fat doesn't feed BMR/TDEE/macro math, so use
                    // updateProfile (no recompute) — editing the goal must
                    // never silently wipe the user's pinned macros.
                    onSave = { goal -> vm.updateProfile { it.copy(goalBodyFatPercentage = goal) }; onDismiss() }
                )
                SettingsSheet.ACTIVITY -> ListSheet(
                    title = stringResource(R.string.sheet_activity_level),
                    items = ActivityLevel.values().toList(),
                    label = { stringResource(it.displayNameRes) },
                    subtitle = { stringResource(it.subtitleRes) },
                    selected = { it == ui.profile?.activityLevel },
                    onSelect = { a -> vm.updateProfile { it.copy(activityLevel = a) }; onDismiss() },
                    icon = { activityIcon(it) }
                )
                SettingsSheet.GOAL -> ListSheet(
                    title = stringResource(R.string.sheet_goal),
                    items = WeightGoal.values().toList(),
                    label = { stringResource(it.displayNameRes) },
                    selected = { it == ui.profile?.goal },
                    icon = { goalIcon(it) },
                    onSelect = { g ->
                        // Mirrors iOS ProfileView.swift profile.goal onChange:
                        //   - Switching to MAINTAIN clears weeklyChangeKg + goalWeightKg.
                        //   - Switching to LOSE/GAIN seeds weeklyChangeKg if missing and
                        //     clears goalWeightKg if it now contradicts the new direction.
                        // Then recompute calories+macros from the new goal.
                        vm.updateProfile { p ->
                            when (g) {
                                WeightGoal.MAINTAIN ->
                                    p.copy(goal = g, weeklyChangeKg = null, goalWeightKg = null)
                                else -> {
                                    val gw = p.goalWeightKg
                                    val mismatched = gw != null && (
                                        (g == WeightGoal.LOSE && gw >= p.weightKg) ||
                                        (g == WeightGoal.GAIN && gw <= p.weightKg)
                                    )
                                    p.copy(
                                        goal = g,
                                        weeklyChangeKg = p.weeklyChangeKg ?: 0.5,
                                        goalWeightKg = if (mismatched) null else p.goalWeightKg
                                    )
                                }
                            }
                        }
                        onDismiss()
                    }
                )
                SettingsSheet.GOAL_WEIGHT -> {
                    val kg = ui.profile?.goalWeightKg ?: (ui.profile?.weightKg ?: 70.0)
                    WeightSheet(
                        titleText = stringResource(R.string.sheet_target_weight),
                        current = kg,
                        useMetric = ui.weightMetric,
                        onUnitChange = { metric -> vm.setWeightUnit(if (metric) "kg" else "lbs") },
                        onSave = { newKg ->
                            // Mirrors iOS ProfileView.swift case .editGoalWeight: a Lose goal
                            // requires target < current weight; a Gain goal requires target >
                            // current weight. Reject mismatched targets with an alert instead
                            // of silently saving an unreachable goal.
                            val p = ui.profile
                            val current = p?.weightKg
                            val invalid = p != null && current != null && (
                                (p.goal == WeightGoal.LOSE && newKg >= current) ||
                                (p.goal == WeightGoal.GAIN && newKg <= current)
                            )
                            if (invalid) {
                                onInvalidGoalWeight(
                                    if (p!!.goal == WeightGoal.LOSE)
                                        invalidLoseMsg
                                    else
                                        invalidGainMsg
                                )
                            } else {
                                vm.updateProfile { it.copy(goalWeightKg = newKg) }
                                onDismiss()
                            }
                        }
                    )
                }
                SettingsSheet.GOAL_SPEED -> GoalSpeedSheet(
                    current = ui.profile?.weeklyChangeKg ?: 0.5,
                    goal = ui.profile?.goal ?: WeightGoal.MAINTAIN,
                    useMetric = ui.weightMetric,
                    onSave = { kg -> vm.updateProfile { it.copy(weeklyChangeKg = kg) }; onDismiss() }
                )
                SettingsSheet.BIRTHDAY -> BirthdaySheet(
                    current = ui.profile?.birthday ?: Instant.now(),
                    onSave = { newInstant ->
                        vm.updateProfile { it.copy(birthday = newInstant) }
                        onDismiss()
                    }
                )
                SettingsSheet.APPEARANCE -> ListSheet(
                    title = stringResource(R.string.sheet_appearance),
                    items = listOf(
                        "system" to stringResource(R.string.settings_appearance_system),
                        "light" to stringResource(R.string.settings_appearance_light),
                        "dark" to stringResource(R.string.settings_appearance_dark),
                        "darkGray" to stringResource(R.string.settings_appearance_dark_gray)
                    ),
                    label = { it.second },
                    selected = { it.first == ui.appearanceMode },
                    onSelect = { vm.setAppearanceMode(it.first); onDismiss() },
                    icon = { appearanceIcon(it.first) }
                )
                SettingsSheet.APP_LANGUAGE -> {
                    val selectedTag = currentAppLanguageTag()
                    ListSheet(
                        title = stringResource(R.string.sheet_app_language),
                        items = listOf<String?>(null) + AppLanguage.supportedTags,
                        label = { tag ->
                            tag?.let { AppLanguage.displayName(it) }
                                ?: stringResource(R.string.settings_app_language_system)
                        },
                        selected = { it == selectedTag },
                        onSelect = { tag ->
                            applyAppLanguage(tag)
                            onDismiss()
                        }
                    )
                }
                SettingsSheet.WEEK_START -> ListSheet(
                    title = stringResource(R.string.sheet_week_starts),
                    items = listOf(
                        false to stringResource(R.string.settings_week_sunday),
                        true to stringResource(R.string.settings_week_monday)
                    ),
                    label = { it.second },
                    selected = { it.first == ui.weekStartsOnMonday },
                    onSelect = { vm.setWeekStartsOnMonday(it.first); onDismiss() }
                )
                SettingsSheet.ENERGY_UNIT -> ListSheet(
                    title = stringResource(R.string.settings_energy_unit),
                    items = EnergyUnit.entries,
                    label = { stringResource(energyUnitTitleRes(it)) },
                    selected = { it == ui.energyUnit },
                    onSelect = { vm.setEnergyUnit(it); onDismiss() }
                )
                SettingsSheet.SHARE_LINKS -> ListSheet(
                    title = stringResource(R.string.share_links_title),
                    items = MealShareLinkStyle.entries,
                    label = { stringResource(it.titleRes) },
                    subtitle = { stringResource(it.detailRes) },
                    selected = { it == ui.mealShareLinkStyle },
                    onSelect = { vm.setMealShareLinkStyle(it); onDismiss() }
                )
                SettingsSheet.MEAL_TIMES -> MealTimesSheet(
                    current = ui.mealSchedule,
                    onSave = {
                        vm.setMealSchedule(it)
                        onDismiss()
                    }
                )
                SettingsSheet.WATER_GOAL -> WaterGoalSheet(
                    current = ui.waterDailyGoalMl,
                    unit = ui.waterUnit,
                    onSave = {
                        vm.setWaterDailyGoalMl(it)
                        onDismiss()
                    }
                )
                SettingsSheet.WATER_UNIT -> ListSheet(
                    title = stringResource(R.string.settings_water_unit),
                    items = WaterUnit.entries,
                    label = {
                        if (it == WaterUnit.MILLILITERS) {
                            stringResource(R.string.settings_water_unit_ml)
                        } else {
                            stringResource(R.string.settings_water_unit_fl_oz)
                        }
                    },
                    selected = { it == ui.waterUnit },
                    onSelect = { vm.setWaterUnit(it); onDismiss() }
                )
                SettingsSheet.WATER_QUICK_ADD -> WaterQuickAddSheet(
                    current = ui.waterQuickAddPresetsMl,
                    unit = ui.waterUnit,
                    onSave = {
                        vm.setWaterQuickAddPresetsMl(it)
                        onDismiss()
                    }
                )
                SettingsSheet.FASTING_GOAL -> FastingGoalSheet(
                    currentMinutes = ui.fastingDefaultGoalMinutes,
                    onSave = {
                        vm.setFastingDefaultGoalMinutes(it)
                        onDismiss()
                    }
                )
                SettingsSheet.CALORIES -> {
                    val energyUnit = LocalEnergyUnit.current
                    val currentKcal = ui.profile?.effectiveCalories ?: 2000
                    NutritionPickerSheet(
                        label = stringResource(R.string.macro_calories), unit = energyUnitLabel(),
                        currentValue = energyUnit.displayValue(currentKcal),
                        range = energyUnit.goalPickerRange, step = energyUnit.goalPickerStep,
                        onSave = { v ->
                            vm.editCaloriesGoal(energyUnit.goalKcal(v, currentKcal))
                            onDismiss()
                        },
                        onResetToAuto = if (ui.profile?.caloriesLocked == true) {
                            { vm.resetCaloriesLock(); onDismiss() }
                        } else null
                    )
                }
                SettingsSheet.PROTEIN -> NutritionPickerSheet(
                    label = stringResource(R.string.macro_protein), unit = stringResource(R.string.unit_g),
                    currentValue = ui.profile?.effectiveProtein ?: 0,
                    range = 10..500, step = 5,
                    onSave = { v ->
                        vm.editMacroGoal(AutoBalanceMacro.PROTEIN, v) { onRebalanceBlocked() }
                        onDismiss()
                    },
                    onResetToAuto = if (ui.profile?.isMacroLocked(AutoBalanceMacro.PROTEIN) == true) {
                        { vm.resetMacroLock(AutoBalanceMacro.PROTEIN); onDismiss() }
                    } else null
                )
                SettingsSheet.CARBS -> NutritionPickerSheet(
                    label = stringResource(R.string.macro_carbs), unit = stringResource(R.string.unit_g),
                    currentValue = ui.profile?.effectiveCarbs ?: 0,
                    range = 0..800, step = 5,
                    onSave = { v ->
                        vm.editMacroGoal(AutoBalanceMacro.CARBS, v) { onRebalanceBlocked() }
                        onDismiss()
                    },
                    onResetToAuto = if (ui.profile?.isMacroLocked(AutoBalanceMacro.CARBS) == true) {
                        { vm.resetMacroLock(AutoBalanceMacro.CARBS); onDismiss() }
                    } else null
                )
                SettingsSheet.FAT -> NutritionPickerSheet(
                    label = stringResource(R.string.macro_fat), unit = stringResource(R.string.unit_g),
                    currentValue = ui.profile?.effectiveFat ?: 0,
                    range = 10..300, step = 5,
                    onSave = { v ->
                        vm.editMacroGoal(AutoBalanceMacro.FAT, v) { onRebalanceBlocked() }
                        onDismiss()
                    },
                    onResetToAuto = if (ui.profile?.isMacroLocked(AutoBalanceMacro.FAT) == true) {
                        { vm.resetMacroLock(AutoBalanceMacro.FAT); onDismiss() }
                    } else null
                )
                SettingsSheet.OPTIONAL_NUTRIENTS -> OptionalNutrientGoalsSheet(
                    goals = ui.optionalNutrientGoals,
                    onChange = vm::setOptionalNutrientGoals,
                    onDismiss = onDismiss
                )
            }
            Spacer(Modifier.height(14.dp))
        }

    }
}

// Closest Material mappings for the iOS SF Symbols used in picker rows.
private fun genderIcon(g: Gender): ImageVector = when (g) {
    Gender.MALE -> Icons.Outlined.Male
    Gender.FEMALE -> Icons.Outlined.Female
    Gender.OTHER -> Icons.Outlined.Wc
}

private fun activityIcon(a: ActivityLevel): ImageVector = when (a) {
    ActivityLevel.SEDENTARY -> Icons.Outlined.SelfImprovement
    ActivityLevel.LIGHT -> Icons.AutoMirrored.Outlined.DirectionsWalk
    ActivityLevel.MODERATE -> Icons.AutoMirrored.Outlined.DirectionsRun
    ActivityLevel.ACTIVE -> Icons.Outlined.LocalDining
    ActivityLevel.VERY_ACTIVE -> Icons.Outlined.FitnessCenter
    ActivityLevel.EXTRA_ACTIVE -> Icons.Outlined.SportsMartialArts
}

private fun goalIcon(g: WeightGoal): ImageVector = when (g) {
    WeightGoal.LOSE -> Icons.AutoMirrored.Filled.TrendingDown
    WeightGoal.MAINTAIN -> Icons.AutoMirrored.Filled.TrendingFlat
    WeightGoal.GAIN -> Icons.AutoMirrored.Outlined.TrendingUp
}

private fun appearanceIcon(key: String): ImageVector = when (key) {
    "light" -> Icons.Outlined.LightMode
    "dark", "darkGray" -> Icons.Outlined.DarkMode
    else -> Icons.Outlined.SettingsBrightness
}
