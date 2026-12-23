package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.voice.OrbMode
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascot as Mascot
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascotColor
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascotOptions
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascotPersonality
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascotPreferences
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.voice.VoiceMascot

@Composable
internal fun VoiceMascotGallery(preferences: VoiceMascotPreferences, onSelect: (Mascot) -> Unit) {
    val palette = MaterialTheme.colorScheme
    val tileShape = RoundedCornerShape(AppLayout.FieldCorner)
    val largeText = LocalDensity.current.fontScale >= 1.35f
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        val columns = if (largeText || maxWidth < 228.dp) 2 else 3
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Mascot.entries.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { mascot ->
                        val selected = preferences.selected == mascot
                        Box(
                            Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(tileShape)
                                .background(if (selected) AppColors.Calorie.copy(alpha = 0.1f) else palette.onSurface.copy(alpha = 0.04f))
                                .then(if (selected) Modifier.border(1.5.dp, AppColors.Calorie, tileShape) else Modifier)
                                .testTag("settings.voiceMascot.gallery.${mascot.name}")
                                .selectable(selected = selected, role = Role.RadioButton) { onSelect(mascot) }
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                VoiceMascot(
                                    OrbMode.IDLE, Modifier.fillMaxWidth().size(55.dp),
                                    preferences.profileFor(mascot), motionEnabled = false
                                )
                                Text(
                                    if (mascot == Mascot.ORB) stringResource(R.string.voice_mascot_classic_orb) else mascot.displayName,
                                    color = palette.onSurface,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 2,
                                    minLines = 2,
                                    textAlign = TextAlign.Center
                                )
                            }
                            if (selected) {
                                Icon(
                                    Icons.Filled.CheckCircle, contentDescription = null, tint = AppColors.Calorie,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(14.dp)
                                )
                            }
                        }
                    }
                    // A short last row keeps the size of the tiles above.
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
internal fun VoiceMascotSettingsContent(
    preferences: VoiceMascotPreferences,
    onEdit: (Mascot, (VoiceMascotOptions) -> VoiceMascotOptions) -> Unit
) {
    val profile = preferences.profile
    var name by rememberSaveable(profile.mascot) { mutableStateOf(profile.options.name) }
    val focus = LocalFocusManager.current
    fun saveName() {
        val clean = VoiceMascotPreferences.cleanName(name)
        name = clean
        if (clean != profile.options.name) onEdit(profile.mascot) { it.copy(name = clean) }
        focus.clearFocus()
    }

    Column(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            VoiceMascot(OrbMode.IDLE, Modifier.size(132.dp), profile, motionEnabled = false)
            Text(profile.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.padding(horizontal = AppLayout.CardPadding, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val label = stringResource(R.string.label_name)
            Text(label, fontSize = 13.sp, lineHeight = 18.sp, color = settingsGrey)
            FudGlassTextField(
                value = name,
                onValueChange = { name = it.take(100) },
                placeholder = profile.mascot.displayName,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { saveName() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = label }
                    .testTag("settings.voiceMascot.name")
            )
            if (name != profile.options.name) {
                SettingsPillButton(stringResource(R.string.action_save), { saveName() }, Modifier.align(Alignment.End))
            }
        }
        SettingChoiceRow(
            label = stringResource(R.string.voice_mascot_color),
            selection = profile.options.color,
            options = VoiceMascotColor.entries,
            icon = Icons.Outlined.Palette,
            modifier = Modifier.testTag("settings.voiceMascot.color"),
            optionLabel = { stringResource(it.titleRes) },
            onSelect = { color -> onEdit(profile.mascot) { it.copy(color = color) } }
        )
        SettingsDivider()
        SettingChoiceRow(
            label = stringResource(R.string.voice_mascot_personality),
            selection = profile.options.personality,
            options = VoiceMascotPersonality.entries,
            icon = Icons.Outlined.RecordVoiceOver,
            modifier = Modifier.testTag("settings.voiceMascot.personality"),
            optionLabel = { stringResource(it.titleRes) },
            onSelect = { personality -> onEdit(profile.mascot) { it.copy(personality = personality) } }
        )
        SettingNote(stringResource(R.string.voice_mascot_next_session))
    }
}
