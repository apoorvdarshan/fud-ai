package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.HomeTopNutrient
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.theme.AppThemeColor
import com.apoorvdarshan.calorietracker.ui.theme.LocalNutrientColors
import com.apoorvdarshan.calorietracker.ui.theme.NutrientColors
import kotlinx.coroutines.launch

/** Settings > App Settings > Nutrient Colors: a colour of its own for each nutrient. */
@Composable
fun NutrientColorsScreen(container: AppContainer, onBack: () -> Unit) {
    val colors = LocalNutrientColors.current
    val scope = rememberCoroutineScope()
    fun update(change: (NutrientColors) -> NutrientColors) {
        scope.launch { container.prefs.updateNutrientColors(change) }
    }

    SettingsSubPage(stringResource(R.string.settings_nutrient_colors), onBack) {
        items(HomeTopNutrient.sections, key = { (group, _) -> group?.name ?: "macros" }) { (group, nutrients) ->
            SectionCard(title = stringResource(group?.titleRes ?: R.string.nutrition_section_macros)) {
                nutrients.forEachIndexed { index, nutrient ->
                    if (index > 0) SettingsDivider()
                    NutrientColorRow(nutrient, colors[nutrient]) { color -> update { it.with(nutrient, color) } }
                }
            }
        }
        item(key = "reset") {
            SectionCard(footer = stringResource(R.string.nutrient_colors_footer)) {
                SettingRow(
                    stringResource(R.string.nutrient_colors_reset_all), "",
                    icon = Icons.Outlined.Refresh,
                    modifier = Modifier.testTag("settings.nutrientColors.reset"),
                    enabled = colors.count > 0,
                    showArrow = false
                ) { update { NutrientColors.None } }
            }
        }
    }
}

/** The dot shows the colour; its name only stands there when it isn't the Theme Color. */
@Composable
private fun NutrientColorRow(nutrient: HomeTopNutrient, color: AppThemeColor?, choose: (AppThemeColor?) -> Unit) {
    val sameAsTheme = stringResource(R.string.nutrient_color_same)
    val name = color?.let { stringResource(it.displayNameRes) }
    InlinePicker(
        stringResource(nutrient.displayNameRes), name.orEmpty(),
        icon = { ThemeColorSwatch(color ?: AppColors.ThemeColor, Modifier.size(22.dp)) },
        modifier = Modifier.testTag("settings.nutrientColors.${nutrient.storageKey}")
            .semantics { stateDescription = name ?: sameAsTheme }
    ) { close ->
        MenuOption(sameAsTheme, color == null,
            leading = { ThemeColorSwatch(AppColors.ThemeColor, Modifier.size(22.dp)) }) {
            close()
            choose(null)
        }
        ThemeColorOptions(color) {
            close()
            choose(it)
        }
    }
}

/** Every theme colour with its swatch, for the Theme Color and for single nutrients. */
@Composable
internal fun ThemeColorOptions(selected: AppThemeColor?, choose: (AppThemeColor) -> Unit) {
    AppThemeColor.entries.forEach { themeColor ->
        MenuOption(stringResource(themeColor.displayNameRes), themeColor == selected,
            leading = { ThemeColorSwatch(themeColor, Modifier.size(22.dp)) }) { choose(themeColor) }
    }
}

@Composable
internal fun ThemeColorSwatch(themeColor: AppThemeColor, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(themeColor.start, themeColor.end)))
    )
}
