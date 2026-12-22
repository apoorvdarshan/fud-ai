package com.apoorvdarshan.calorietracker.ui.settings

import com.apoorvdarshan.calorietracker.ui.components.GlassDropdownMenu
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LocalDining
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AppLanguage
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.MealShareLinkStyle
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.theme.AppThemeColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun AppPreferenceSettings(
    ui: SettingsUiState,
    vm: SettingsViewModel,
    nav: NavHostController,
    container: AppContainer,
    settingsScope: CoroutineScope,
    hideVoiceShortcut: Boolean,
    hapticsEnabled: Boolean,
    hideBarcodePhoto: Boolean,
    onSavePhotosToGalleryChanged: (Boolean) -> Unit
) {
    SectionCard {
        ToggleRow(stringResource(R.string.settings_hide_voice_shortcut), hideVoiceShortcut,
            icon = Icons.Outlined.Mic, help = R.string.settings_help_hide_voice,
            onChange = { settingsScope.launch { container.prefs.setHideVoiceShortcut(it) } })
        HorizontalDivider()
        ToggleRow(stringResource(R.string.settings_hide_barcode_photo), hideBarcodePhoto,
            icon = Icons.Outlined.Tune, help = R.string.settings_help_hide_barcode_photo,
            onChange = { settingsScope.launch { container.prefs.setHideBarcodePhoto(it) } })
        HorizontalDivider()
        ToggleRow(
            stringResource(R.string.settings_haptics),
            hapticsEnabled,
            switchModifier = Modifier.testTag("settings.haptics"),
            help = R.string.settings_help_haptics,
            onChange = { settingsScope.launch { container.prefs.setHapticsEnabled(it) } }
        )
        HorizontalDivider()
        HealthInsightsSettingsRows(container.prefs)
    }
    SectionCard {
        SettingChoiceRow(stringResource(R.string.settings_appearance), ui.appearanceMode,
            listOf("system", "light", "dark", "darkGray"), Icons.Outlined.Brightness6, optionLabel = {
            when (it) {
                "light" -> stringResource(R.string.settings_appearance_light)
                "dark" -> stringResource(R.string.settings_appearance_dark)
                "darkGray" -> stringResource(R.string.settings_appearance_dark_gray)
                else -> stringResource(R.string.settings_appearance_system)
            }
        }, optionIcon = ::appearanceIcon, onSelect = vm::setAppearanceMode)
        HorizontalDivider()
        SettingChoiceRow(stringResource(R.string.settings_app_language), currentAppLanguageTag(),
            listOf<String?>(null) + AppLanguage.supportedTags, Icons.Outlined.Translate,
            optionLabel = { it?.let(AppLanguage::displayName) ?: stringResource(R.string.settings_app_language_system) },
            onSelect = ::applyAppLanguage)
        HorizontalDivider()
        var themeMenuExpanded by remember { mutableStateOf(false) }
        Box {
            SettingRow(
                stringResource(R.string.settings_theme_color),
                stringResource(ui.appThemeColor.displayNameRes),
                icon = Icons.Outlined.Palette,
                inlineMenu = true
            ) { themeMenuExpanded = true }
            // Zero-size anchor at the row's trailing edge so the menu drops
            // under the value text (right side), not the row's left edge.
            Box(Modifier.align(Alignment.BottomEnd)) {
                GlassDropdownMenu(
                    expanded = themeMenuExpanded,
                    onDismissRequest = { themeMenuExpanded = false },
                    modifier = Modifier.heightIn(max = 420.dp)
                ) {
                    AppThemeColor.values().forEach { themeColor ->
                        DropdownMenuItem(
                            text = { Text(stringResource(themeColor.displayNameRes)) },
                            leadingIcon = { ThemeColorSwatch(themeColor, Modifier.size(22.dp)) },
                            trailingIcon = if (themeColor == ui.appThemeColor) {
                                {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = stringResource(R.string.sheet_selected_a11y),
                                        tint = AppColors.Calorie,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                vm.setAppThemeColor(themeColor)
                                themeMenuExpanded = false
                            }
                        )
                    }
                }
            }
        }
    }
    SectionCard(target = SettingsTarget.LOGGING) {
        ToggleRow(
            label = stringResource(R.string.settings_default_to_grams),
            checked = ui.preferGramsByDefault,
            icon = Icons.Outlined.LocalDining,
            help = R.string.settings_help_default_grams,
            onChange = vm::setPreferGramsByDefault
        )
        HorizontalDivider()
        ToggleRow(
            label = stringResource(R.string.settings_save_photos_to_gallery),
            subtitle = stringResource(R.string.settings_save_photos_to_gallery_subtitle),
            checked = ui.saveMealPhotosToGallery,
            icon = Icons.Outlined.Download,
            onChange = { onSavePhotosToGalleryChanged(it) }
        )
        HorizontalDivider()
        ToggleRow(
            label = stringResource(R.string.settings_auto_detect_barcodes),
            checked = ui.autoDetectBarcodes,
            icon = Icons.Outlined.QrCodeScanner,
            help = R.string.settings_help_auto_barcodes,
            onChange = vm::setAutoDetectBarcodes
        )
    }
    SectionCard(target = SettingsTarget.UNITS) {
        SettingChoiceRow(stringResource(R.string.settings_week_starts), ui.weekStartsOnMonday, listOf(false, true),
            Icons.Outlined.CalendarToday, optionLabel = {
                stringResource(if (it) R.string.settings_week_monday else R.string.settings_week_sunday)
            }, help = R.string.settings_help_week_start, onSelect = vm::setWeekStartsOnMonday)
        HorizontalDivider()
        SettingChoiceRow(stringResource(R.string.settings_energy_unit), ui.energyUnit, EnergyUnit.entries,
            Icons.Outlined.LocalFireDepartment, optionLabel = { stringResource(energyUnitTitleRes(it)) },
            help = R.string.settings_help_energy_unit, onSelect = vm::setEnergyUnit)
        HorizontalDivider()
        SettingChoiceRow(stringResource(R.string.share_links_title), ui.mealShareLinkStyle, MealShareLinkStyle.entries,
            Icons.Outlined.Link, optionLabel = { stringResource(it.titleRes) }, subtitle = { stringResource(it.detailRes) },
            onSelect = vm::setMealShareLinkStyle)
    }
    SectionCard(title = stringResource(R.string.settings_meal_times_customize)) {
        SettingRow(
            stringResource(R.string.settings_quick_actions),
            stringResource(R.string.settings_meal_times_customize),
            icon = Icons.Outlined.Bolt
        ) { nav.navigate(FudAIRoutes.QUICK_ACTIONS) }
        HorizontalDivider()
        SettingRow(
            stringResource(R.string.settings_add_menu_title),
            stringResource(R.string.settings_meal_times_customize),
            icon = Icons.Outlined.Add
        ) { nav.navigate(FudAIRoutes.ADD_MENU) }
        HorizontalDivider()
        SettingRow(
            stringResource(R.string.product_information),
            stringResource(R.string.settings_meal_times_customize),
            icon = Icons.Outlined.QrCodeScanner
        ) { nav.navigate(FudAIRoutes.PRODUCT_INFO) }
        HorizontalDivider()
        SettingRow(
            stringResource(R.string.settings_tab_bar),
            stringResource(R.string.settings_meal_times_customize),
            icon = Icons.Outlined.Tab
        ) { nav.navigate(FudAIRoutes.TAB_BAR) }
    }
}

@Composable
private fun ThemeColorSwatch(themeColor: AppThemeColor, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(themeColor.start, themeColor.end)))
    )
}
