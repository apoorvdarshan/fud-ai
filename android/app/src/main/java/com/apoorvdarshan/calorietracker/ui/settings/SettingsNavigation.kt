package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.apoorvdarshan.calorietracker.ui.components.AppIconTile
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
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
    COMPUTER_LINK(R.string.computer_link_title, Icons.Outlined.Computer),
    CHATGPT_LINK(R.string.chatgpt_link_title, Icons.Outlined.Forum),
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

    /** What the page is about, in the colours the rest of the app uses for it. */
    val color: Color
        @Composable get() = when (this) {
            PERSONAL_INFO, HEALTH_DATA -> AppMeaning.Body
            TRACKING_NOTIFICATIONS -> AppMeaning.Food
            WORKOUT -> AppMeaning.EnergyBurn
            GOALS_NUTRITION, AI_ACCESS, AI_PROVIDERS, SPEECH_TO_TEXT, VOICE_ASSISTANT, COMPUTER_LINK, CHATGPT_LINK, SUPPORT -> AppColors.Calorie
            APP_PREFERENCES, DATA_MANAGEMENT, APP_UPDATES, HELP_FEEDBACK, COMMUNITY, LEGAL -> settingsGrey
        }

    /** Whether the page shows values from [SettingsViewModel]'s stored-settings snapshot. */
    val readsSettingsSnapshot: Boolean
        get() = aboutCategory == null && this !in setOf(VOICE_ASSISTANT, COMPUTER_LINK, CHATGPT_LINK, AI_ACCESS)

    /** The voice assistant's name for this category (`open_screen` / `get_app_state`). */
    val voiceSection: VoiceSettingsSection?
        get() = when (this) {
            PERSONAL_INFO -> VoiceSettingsSection.PROFILE
            GOALS_NUTRITION -> VoiceSettingsSection.GOALS
            TRACKING_NOTIFICATIONS -> VoiceSettingsSection.NOTIFICATIONS
            AI_ACCESS, AI_PROVIDERS -> VoiceSettingsSection.AI_PROVIDERS
            SPEECH_TO_TEXT -> VoiceSettingsSection.SPEECH
            VOICE_ASSISTANT -> VoiceSettingsSection.VOICE_ASSISTANT
            COMPUTER_LINK, CHATGPT_LINK -> null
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
internal fun SettingsCategoryHub(
    hasUnreadUpdate: Boolean,
    query: String,
    modifier: Modifier = Modifier,
    onSelect: (SettingsCategory, SettingsTarget) -> Unit
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)) {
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
                .heightIn(min = 52.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconTile(category.icon, color = category.color, size = 32.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                val title = stringResource(category.titleRes)
                val label = match?.label.orEmpty()
                Text(label.ifEmpty { title }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                if (label.isNotEmpty()) Text(title, fontSize = 13.sp, lineHeight = 18.sp, color = settingsGrey)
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
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                modifier = Modifier.size(20.dp)
            )
        }
        if (index != categories.lastIndex) SettingsDivider(inset = 60.dp)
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
internal fun SettingsDetailHeader(backLabel: String, title: String, onBack: () -> Unit) {
    Column {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onBack)
                .heightIn(min = 48.dp)
                .padding(horizontal = 2.dp),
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

/** A page opened from one of the settings pages: the way back, its title, then [content]. */
@Composable
internal fun SettingsSubPage(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = AppLayout.SideMargin),
            contentPadding = PaddingValues(top = 14.dp, bottom = BottomNavScrollPadding),
            verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)
        ) {
            item { SettingsDetailHeader(stringResource(R.string.nav_settings), title, onBack) }
            content()
        }
    }
}
