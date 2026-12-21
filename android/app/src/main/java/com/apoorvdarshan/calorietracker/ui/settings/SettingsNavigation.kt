package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.voice.VoiceSettingsSection
import com.apoorvdarshan.calorietracker.ui.about.AboutFooter
import com.apoorvdarshan.calorietracker.ui.about.AboutSettingsCategory
import com.apoorvdarshan.calorietracker.ui.components.FudIconBubble
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

internal enum class SettingsCategory(
    val titleRes: Int,
    val icon: ImageVector,
    val aboutCategory: AboutSettingsCategory? = null
) {
    PERSONAL_INFO(R.string.settings_section_personal, Icons.Outlined.Person),
    GOALS_NUTRITION(R.string.settings_section_goals, Icons.Outlined.TrackChanges),
    TRACKING_NOTIFICATIONS(R.string.settings_section_tracking_notifications, Icons.Outlined.Notifications),
    AI_ACCESS(R.string.settings_category_ai_access, Icons.Outlined.WorkspacePremium),
    AI_PROVIDERS(R.string.settings_category_ai_providers, Icons.Outlined.SmartToy),
    SPEECH_TO_TEXT(R.string.settings_section_speech, Icons.Outlined.Mic),
    VOICE_ASSISTANT(R.string.settings_category_voice_assistant, Icons.Outlined.RecordVoiceOver),
    APP_PREFERENCES(R.string.settings_section_app, Icons.Outlined.Tune),
    WORKOUT(R.string.settings_section_workout, Icons.Outlined.FitnessCenter),
    HEALTH_DATA(R.string.settings_section_health, Icons.Outlined.Favorite),
    DATA_MANAGEMENT(R.string.settings_section_data_management, Icons.Outlined.Download),
    APP_UPDATES(
        R.string.about_category_app_updates,
        AboutSettingsCategory.APP_UPDATES.icon,
        AboutSettingsCategory.APP_UPDATES
    ),
    SUPPORT(
        R.string.about_category_support,
        AboutSettingsCategory.SUPPORT.icon,
        AboutSettingsCategory.SUPPORT
    ),
    HELP_FEEDBACK(
        R.string.about_category_help_feedback,
        AboutSettingsCategory.HELP_FEEDBACK.icon,
        AboutSettingsCategory.HELP_FEEDBACK
    ),
    COMMUNITY(
        R.string.about_category_community,
        AboutSettingsCategory.COMMUNITY.icon,
        AboutSettingsCategory.COMMUNITY
    ),
    LEGAL(
        R.string.about_category_legal,
        AboutSettingsCategory.LEGAL.icon,
        AboutSettingsCategory.LEGAL
    );

    /** Whether the page shows values from [SettingsViewModel]'s stored-settings snapshot. */
    val readsSettingsSnapshot: Boolean
        get() = aboutCategory == null && this != VOICE_ASSISTANT && this != AI_ACCESS

    /** The voice assistant's name for this category (`open_screen` / `get_app_state`). */
    val voiceSection: VoiceSettingsSection?
        get() = when (this) {
            PERSONAL_INFO -> VoiceSettingsSection.PROFILE
            GOALS_NUTRITION -> VoiceSettingsSection.GOALS
            TRACKING_NOTIFICATIONS -> VoiceSettingsSection.NOTIFICATIONS
            AI_ACCESS, AI_PROVIDERS -> VoiceSettingsSection.AI_PROVIDERS
            SPEECH_TO_TEXT -> VoiceSettingsSection.SPEECH
            VOICE_ASSISTANT -> VoiceSettingsSection.VOICE_ASSISTANT
            APP_PREFERENCES -> VoiceSettingsSection.APPEARANCE
            WORKOUT -> VoiceSettingsSection.WORKOUTS
            HEALTH_DATA -> VoiceSettingsSection.HEALTH
            DATA_MANAGEMENT -> VoiceSettingsSection.DATA
            APP_UPDATES -> VoiceSettingsSection.APP_UPDATES
            SUPPORT -> VoiceSettingsSection.ABOUT
            HELP_FEEDBACK -> VoiceSettingsSection.HELP_FEEDBACK
            COMMUNITY -> VoiceSettingsSection.COMMUNITY
            LEGAL -> VoiceSettingsSection.LEGAL
        }

    companion object {
        val preferenceEntries = entries.filter { it.aboutCategory == null }
        val appInfoEntries = entries.filter { it.aboutCategory != null }

        /** Where the voice assistant's settings section opens; About lands on App Updates. */
        fun forVoiceSection(section: VoiceSettingsSection): SettingsCategory = when (section) {
            VoiceSettingsSection.PROFILE -> PERSONAL_INFO
            VoiceSettingsSection.GOALS -> GOALS_NUTRITION
            // Tracking and notifications share one page (#432); REMINDERS still opens it.
            VoiceSettingsSection.REMINDERS, VoiceSettingsSection.NOTIFICATIONS -> TRACKING_NOTIFICATIONS
            VoiceSettingsSection.AI_PROVIDERS -> AI_PROVIDERS
            VoiceSettingsSection.SPEECH -> SPEECH_TO_TEXT
            VoiceSettingsSection.APPEARANCE -> APP_PREFERENCES
            VoiceSettingsSection.WORKOUTS -> WORKOUT
            VoiceSettingsSection.HEALTH -> HEALTH_DATA
            VoiceSettingsSection.DATA -> DATA_MANAGEMENT
            VoiceSettingsSection.VOICE_ASSISTANT -> VOICE_ASSISTANT
            VoiceSettingsSection.ABOUT -> SUPPORT
            VoiceSettingsSection.APP_UPDATES -> APP_UPDATES
            VoiceSettingsSection.HELP_FEEDBACK -> HELP_FEEDBACK
            VoiceSettingsSection.COMMUNITY -> COMMUNITY
            VoiceSettingsSection.LEGAL -> LEGAL
        }
    }
}

@Composable
internal fun SettingsCategoryHub(hasUnreadUpdate: Boolean, query: String, onQuery: (String) -> Unit,
                                 onSelect: (SettingsCategory, SettingsTarget) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SettingsSearchBar(query, onQuery)
        if (query.isBlank()) {
            SectionCard { SettingsCategoryRows(SettingsCategory.preferenceEntries, onSelect) }
            SectionCard { SettingsCategoryRows(SettingsCategory.appInfoEntries, onSelect, hasUnreadUpdate) }
            AboutFooter()
        } else {
            val results = settingsResults(query)
            if (results.isEmpty()) {
                Text(stringResource(R.string.settings_no_matches), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(20.dp))
            } else SectionCard {
                SettingsCategoryRows(results.map { it.category }, onSelect, hasUnreadUpdate, results)
            }
        }
    }
}

@Composable
private fun SettingsCategoryRows(
    categories: List<SettingsCategory>,
    onSelect: (SettingsCategory, SettingsTarget) -> Unit,
    hasUnreadUpdate: Boolean = false,
    results: List<SettingsResult> = emptyList()
) {
    categories.forEachIndexed { index, category ->
        val match = results.getOrNull(index)
        val target = match?.target ?: SettingsTarget.TOP
        val tag = if (match == null) "settings.category.${category.name}" else "settings.result.${category.name}.$target"
        Row(
            modifier = Modifier
                .testTag(tag)
                .fillMaxWidth()
                .clickable { onSelect(category, target) }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FudIconBubble(
                icon = category.icon,
                size = 28.dp,
                iconSize = 17.dp,
                tint = AppColors.Calorie
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                val title = stringResource(category.titleRes)
                val label = match?.label.orEmpty()
                Text(label.ifEmpty { title }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                if (label.isNotEmpty()) Text(title, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (hasUnreadUpdate && category == SettingsCategory.APP_UPDATES) {
                androidx.compose.foundation.Canvas(Modifier.size(8.dp), contentDescription = stringResource(R.string.about_update_available)) {
                    drawCircle(AppColors.Calorie)
                }
                Spacer(Modifier.width(8.dp))
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                modifier = Modifier.size(20.dp)
            )
        }
        if (index != categories.lastIndex) HorizontalDivider()
    }
}

@Composable
internal fun SettingsCategoryHeader(category: SettingsCategory, onBack: () -> Unit) {
    SettingsDetailHeader(
        backLabel = stringResource(R.string.nav_settings),
        title = stringResource(category.titleRes),
        onBack = onBack
    )
}

@Composable
private fun SettingsDetailHeader(backLabel: String, title: String, onBack: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onBack)
                .padding(horizontal = 2.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = AppColors.Calorie,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                backLabel,
                color = AppColors.Calorie,
                fontWeight = FontWeight.SemiBold
            )
        }
        Text(
            text = title,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}
