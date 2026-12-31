package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import com.apoorvdarshan.calorietracker.services.study.WeightStudy
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
import android.content.res.Resources
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R.string as S
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.AppLanguage
import com.apoorvdarshan.calorietracker.models.FoodLogMethod
import com.apoorvdarshan.calorietracker.models.HomeDeficitSource
import com.apoorvdarshan.calorietracker.models.OptionalNutrient
import com.apoorvdarshan.calorietracker.models.ProductInfoField
import com.apoorvdarshan.calorietracker.models.QuickAction
import com.apoorvdarshan.calorietracker.models.SpeechLanguage
import com.apoorvdarshan.calorietracker.models.SpeechProvider
import com.apoorvdarshan.calorietracker.services.voice.LiveProvider
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.text.Normalizer

internal enum class SettingsTarget(val route: String? = null) {
    TOP, ENERGY_BURN, HOME_DEFICIT, TARGETS, WATER, FASTING, NOTIFICATIONS, LOGGING, UNITS, TRANSFER, DELETION, STORAGE,
    PROVIDER, VOICE, BEHAVIOR, MINUTES, LAUNCH, MASCOT, FALLBACK, DOWNLOADS, TEXT, KEYS, PHOTO_BACKUPS, TEXT_BACKUPS,
    FREE_OPTIONS, ADVANCED, INSTRUCTIONS,
    MEASUREMENTS(FudAIRoutes.BODY_MEASUREMENTS), ALLERGENS(FudAIRoutes.ALLERGEN_SENSITIVITIES),
    NUTRIENTS(FudAIRoutes.OPTIONAL_NUTRIENT_GOALS), METHODS(FudAIRoutes.CALCULATION_METHODS),
    PRODUCTS(FudAIRoutes.PRODUCT_INFO), QUICK_ACTIONS(FudAIRoutes.QUICK_ACTIONS), ADD_MENU(FudAIRoutes.ADD_MENU),
    TAB_BAR(FudAIRoutes.TAB_BAR), NUTRIENT_COLORS(FudAIRoutes.NUTRIENT_COLORS), SCALE(FudAIRoutes.BLUETOOTH_SCALE),
    COROS(FudAIRoutes.COROS)
}

internal val LocalSettingsTarget = compositionLocalOf { SettingsTarget.TOP }

/** @param below the room to leave under it, so nothing hides behind the floating tabs. */
@Composable
internal fun Modifier.settingsAnchor(target: SettingsTarget?, below: Dp = BottomNavScrollPadding): Modifier {
    if (target == null || target != LocalSettingsTarget.current) return this
    val requester = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val room = with(LocalDensity.current) { below.toPx() }
    LaunchedEffect(target) {
        withFrameNanos { }
        // The page runs on under the floating tabs, so ask for the room above them too.
        requester.bringIntoView(Rect(0f, 0f, size.width.toFloat(), size.height + room))
    }
    return onSizeChanged { size = it }.bringIntoViewRequester(requester)
}

@Composable
internal fun SettingsSearchBar(query: String, update: (String) -> Unit) {
    val focus = LocalFocusManager.current
    SectionCard {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            BasicTextField(query, update, Modifier.weight(1f).testTag("settings.search"),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                cursorBrush = SolidColor(AppColors.Calorie),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
            ) { field ->
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(stringResource(S.search), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    field()
                }
            }
            if (query.isNotEmpty()) IconButton(onClick = { update("") }) {
                Icon(Icons.Filled.Close, stringResource(S.clear_search))
            }
        }
    }
}

internal data class SettingsResult(val category: SettingsCategory, val target: SettingsTarget, val label: String)

private val accents = Regex("\\p{Mn}+")
private fun String.folded() = Normalizer.normalize(lowercase(), Normalizer.Form.NFD)
    .replace(accents, "").replace('-', ' ')

/** Static labels only: no credential, personal record or message is used as a search term. */
private class SettingsIndex(res: Resources) {
    private data class Entry(val category: SettingsCategory, val target: SettingsTarget,
                             val labels: List<String>, val terms: String)
    private val entries = mutableListOf<Entry>()
    private val titles = SettingsCategory.entries.associateWith { res.getString(it.titleRes).folded() }

    init {
        fun SettingsCategory.add(vararg ids: Int, target: SettingsTarget = SettingsTarget.TOP,
                                 aliases: String = "", choices: List<String> = emptyList()) {
            val labels = ids.map(res::getString) + choices
            entries += Entry(this, target, labels, (labels.joinToString(" ") + " " + aliases).folded())
        }
        with(SettingsCategory.PERSONAL_INFO) {
            add(S.settings_gender, S.settings_birthday, S.settings_height, S.settings_weight, S.settings_body_fat,
                S.settings_goal_body_fat, aliases = "age profile units kg lb")
            add(S.body_measurements_title, target = SettingsTarget.MEASUREMENTS, aliases = "waist hips chest neck tape")
            add(S.settings_allergen_sensitivities, target = SettingsTarget.ALLERGENS, aliases = "allergies intolerances")
        }
        with(SettingsCategory.GOALS_NUTRITION) {
            add(S.settings_weight_goal, S.settings_goal_weight, S.settings_weekly_change, S.settings_activity_level,
                S.settings_adaptive_goals, S.settings_energy_goals, aliases = "lose gain maintain burn")
            add(S.workout_calories_title, target = SettingsTarget.ENERGY_BURN, aliases = "exercise burn watch")
            add(S.home_deficit_title, target = SettingsTarget.HOME_DEFICIT,
                aliases = "surplus net calories burned maintenance hide " +
                    HomeDeficitSource.entries.joinToString(" ") { res.getString(it.titleRes) })
            add(S.settings_section_daily_targets, S.optional_calorie_range, S.settings_calories, S.settings_estimated_maintenance,
                S.macro_protein, S.macro_carbs, S.macro_fat, S.settings_recalculate_goals,
                target = SettingsTarget.TARGETS, aliases = "macros kcal lock")
            add(S.settings_other_nutrient_goals, S.nutrition_section_amino_acids,
                target = SettingsTarget.NUTRIENTS, aliases = "vitamins fibre salt minerals",
                choices = OptionalNutrient.entries.map { res.getString(it.displayNameRes) })
            add(S.settings_calc_methods, target = SettingsTarget.METHODS, aliases = "BMR TDEE formulas")
        }
        with(SettingsCategory.TRACKING_NOTIFICATIONS) {
            add(S.settings_meal_times, S.wrapped_setting_title, aliases = "breakfast lunch dinner snack")
            add(S.settings_day_start, aliases = "midnight night shift new day reset")
            add(S.settings_water_tracking, S.settings_water_goal, S.settings_water_unit, S.settings_water_quick_add,
                target = SettingsTarget.WATER, aliases = "hydration ml oz")
            add(S.settings_fasting_tracking, S.settings_fasting_goal, target = SettingsTarget.FASTING)
            add(S.settings_notifications, S.settings_notif_food_reminders, S.settings_notif_daily_summary,
                S.settings_notif_weight_reminder, S.settings_notif_body_fat_reminder, S.settings_notif_water_reminder,
                S.settings_notif_fasting_goal, S.settings_notif_goal_alerts, S.settings_notif_app_updates,
                S.settings_battery_opt, target = SettingsTarget.NOTIFICATIONS, aliases = "alerts repeat reminders")
        }
        SettingsCategory.AI_ACCESS.add(S.hosted_mode_title, S.hosted_mode_byok, S.hosted_mode_hosted, S.hosted_view_plans,
            S.hosted_buy_credits, S.hosted_manage_subscription, S.hosted_restore, aliases = "BYOK billing plus pro usage free scans")
        with(SettingsCategory.AI_PROVIDERS) {
            add(S.model_photos, S.label_primary, S.model_backup, S.model_add_backup, S.settings_ai_model, S.settings_server_url, S.model_test,
                aliases = "vision fallback custom " + AIProvider.visionProviders.joinToString(" ") {
                    res.getString(it.displayNameRes) + " " + it.models.joinToString(" ")
                })
            add(S.model_text, S.model_same_as_photos, S.label_primary, S.model_backup, S.model_add_backup, S.settings_ai_model, S.settings_server_url, S.model_test,
                target = SettingsTarget.TEXT, aliases = "coach fallback custom " + AIProvider.textProviders.joinToString(" ") {
                    res.getString(it.displayNameRes) + " " + it.textModels.joinToString(" ")
                })
            add(S.model_keys, target = SettingsTarget.KEYS, aliases = "credentials BYOK sign in log in OpenRouter Hugging Face")
            add(S.free_options_title, target = SettingsTarget.FREE_OPTIONS, aliases = "free tier limit API key")
            add(S.settings_on_device_models, target = SettingsTarget.DOWNLOADS, aliases = "Gemma offline local downloads")
            add(S.model_advanced, S.settings_request_timeout, S.settings_gemini_timeout, S.settings_reasoning_effort,
                S.settings_max_tokens, target = SettingsTarget.ADVANCED)
            add(S.settings_section_custom_instructions, target = SettingsTarget.INSTRUCTIONS, aliases = "context prompt")
        }
        with(SettingsCategory.SPEECH_TO_TEXT) {
            add(S.settings_ai_provider, S.label_primary, S.settings_speech_language, S.settings_speech_model, S.settings_api_key,
                choices = SpeechLanguage.entries.map { res.getString(it.displayNameRes) },
                aliases = "STT microphone dictation recognition " + SpeechProvider.entries.joinToString(" ") {
                    res.getString(it.displayNameRes) + " " + it.recordedModelChoices.joinToString(" ")
                })
            add(S.model_backup, S.settings_section_speech_fallback, target = SettingsTarget.FALLBACK, aliases = "retry")
            add(S.settings_on_device_models, target = SettingsTarget.DOWNLOADS, aliases = "download local offline Whisper Parakeet Qwen3 ASR")
        }
        with(SettingsCategory.VOICE_ASSISTANT) {
            add(S.voice_mascot, S.voice_mascot_color, S.voice_mascot_personality, S.settings_meal_times_customize,
                target = SettingsTarget.MASCOT, aliases = "name")
            add(S.voice_settings_provider, S.voice_provider_automatic, S.voice_qwen_workspace, S.voice_qwen_workspace_key,
                target = SettingsTarget.PROVIDER, aliases = "live OpenAI Gemini xAI GPT-Live")
            add(S.voice_settings_model, S.voice_settings_voice, S.voice_settings_language, S.voice_preview_start,
                target = SettingsTarget.VOICE, aliases = LiveProvider.entries.flatMap { it.models + it.voices }.joinToString(" "),
                choices = AppLanguage.supportedTags.map(AppLanguage::displayName))
            add(S.voice_settings_auto_capture, S.voice_settings_gemini_barge_in, S.voice_settings_confirm_saves,
                S.voice_settings_save_to_coach, target = SettingsTarget.BEHAVIOR, aliases = "camera noise")
            add(S.voice_settings_minutes_left, target = SettingsTarget.MINUTES, aliases = "credits plus pro")
            add(S.voice_settings_open_title, S.voice_settings_add_tile, S.voice_settings_add_widget, target = SettingsTarget.LAUNCH)
        }
        SettingsCategory.COMPUTER_LINK.add(S.computer_link_computers, S.computer_link_asks_first, S.computer_link_tailscale,
            S.computer_link_later, S.computer_link_app, S.computer_link_ai_app,
            aliases = "MCP Claude Code Codex agent remote control mac PC laptop desktop Linux terminal download")
        SettingsCategory.CHATGPT_LINK.add(S.chatgpt_link_writes, S.chatgpt_link_changes, S.chatgpt_link_turn_off,
            aliases = "OpenAI GPT plugin app code connect sync AI chat")
        with(SettingsCategory.APP_PREFERENCES) {
            add(S.settings_hide_voice_shortcut, S.settings_hide_barcode_photo, S.settings_haptics,
                S.settings_appearance, S.settings_appearance_dark, S.settings_appearance_light, S.settings_app_language,
                S.settings_theme_color, S.health_insights_settings_age, S.health_insights_settings_diet, aliases = "vibration mode",
                choices = AppLanguage.supportedTags.map(AppLanguage::displayName))
            add(S.settings_nutrient_colors, target = SettingsTarget.NUTRIENT_COLORS, aliases = "colours macros theme")
            add(S.settings_default_to_grams, S.settings_save_photos_to_gallery, S.settings_auto_detect_barcodes,
                S.settings_automatic_emojis,
                target = SettingsTarget.LOGGING, aliases = "camera icon")
            add(S.settings_week_starts, S.settings_energy_unit, S.share_links_title,
                target = SettingsTarget.UNITS, aliases = "monday sunday kcal kilojoules")
            add(S.settings_quick_actions, S.settings_app_icon_shortcuts, target = SettingsTarget.QUICK_ACTIONS,
                choices = QuickAction.entries.map { res.getString(it.titleRes) })
            add(S.settings_add_menu_title, S.settings_home_food_shortcuts, S.settings_add_menu_hidden, S.settings_add_menu_group_name,
                target = SettingsTarget.ADD_MENU, aliases = "add menu", choices = FoodLogMethod.AddMenuCases.map { res.getString(it.titleRes) })
            add(S.product_information, S.usda_reference_values_title, S.usda_reference_values_toggle, S.usda_fooddata_central,
                S.product_info_settings_show, S.product_info_settings_fields, target = SettingsTarget.PRODUCTS,
                aliases = "barcode API key food facts", choices = ProductInfoField.entries.map { res.getString(it.labelRes) })
            add(S.settings_tab_bar, target = SettingsTarget.TAB_BAR, aliases = "tabs navigation order")
        }
        SettingsCategory.WORKOUT.add(S.settings_training_split, S.settings_rpe_scale, S.settings_rest_timer,
            S.settings_walk_run_quick_log, aliases = "running walking exercise sets strength")
        SettingsCategory.HEALTH_DATA.add(S.settings_health_connect, S.settings_health_water_sync, S.settings_health_water_import,
            S.health_import_title, S.settings_workout_health_access, S.settings_health_exercise_access, S.settings_health_history_access,
            S.settings_manage_health_access, S.settings_permissions)
        SettingsCategory.HEALTH_DATA.add(S.coros_title, S.coros_connect, S.coros_disconnect, S.coros_region,
            target = SettingsTarget.COROS, aliases = "watch workouts sync import")
        SettingsCategory.HEALTH_DATA.add(S.bluetooth_scale_title, target = SettingsTarget.SCALE, aliases = "weight pairing")
        with(SettingsCategory.DATA_MANAGEMENT) {
            if (WeightStudy.isShown) {
                add(S.weight_study_section, S.weight_study_toggle, aliases = "research formula opt in")
            }
            add(S.cloud_backup_title, S.cloud_backup_now, S.cloud_backup_restore_now, S.cloud_backup_delete,
                S.cloud_backup_sign_out, S.cloud_backup_switch_account, aliases = "sync")
            add(S.export_diary_title, S.import_diary_title, target = SettingsTarget.TRANSFER, aliases = "json transfer")
            add(S.delete_food_by_date, S.settings_clear_food_log, S.settings_delete_all_data,
                target = SettingsTarget.DELETION, aliases = "reset erase")
            add(S.storage_title, S.storage_compress_photos, S.storage_clear_cache, target = SettingsTarget.STORAGE, aliases = "space")
        }
        SettingsCategory.APP_UPDATES.add(S.about_check_updates, S.about_app_version, S.about_open_source, aliases = "release notes")
        SettingsCategory.SUPPORT.add(S.tip_jar_title, S.about_rate, S.about_share, S.about_star_github,
            S.about_vote_ph, aliases = "donate review")
        SettingsCategory.HELP_FEEDBACK.add(S.about_report_issue, S.about_report_issue_discord, S.about_request_feature,
            S.about_request_feature_discord, S.about_contact, aliases = "bug email support")
        SettingsCategory.COMMUNITY.add(S.about_join_discord, S.about_follow_x, S.about_follow_linkedin,
            S.about_follow_instagram, aliases = "twitter social")
        SettingsCategory.LEGAL.add(S.about_privacy, S.about_terms, S.about_udyam, S.about_ace, S.about_duns,
            S.about_litert_notices, S.about_whisper_notices, S.about_sherpa_notices, aliases = "licenses")
    }

    fun results(query: String): List<SettingsResult> {
        val words = query.folded().split(Regex("\\s+")).filter(String::isNotEmpty)
        if (words.isEmpty()) return emptyList()
        return titles.flatMap { (category, title) ->
            val terms = words.filterNot(title::contains)
            if (terms.isEmpty()) listOf(SettingsResult(category, SettingsTarget.TOP, ""))
            else entries.filter { it.category == category && terms.all(it.terms::contains) }.map { entry ->
                val group = entry.labels.first()
                val matched = entry.labels.firstOrNull { terms.all(it.folded()::contains) } ?: group
                val isRoute = category == SettingsCategory.AI_PROVIDERS &&
                    (entry.target == SettingsTarget.TOP || entry.target == SettingsTarget.TEXT)
                val label = if (isRoute && matched != group) "$group · $matched" else matched
                SettingsResult(category, entry.target, label)
            }
        }
    }
}

@Composable
internal fun settingsResults(query: String): List<SettingsResult> {
    val resources = LocalResources.current
    val index = remember(LocalConfiguration.current) { SettingsIndex(resources) }
    return remember(index, query) { index.results(query) }
}
