package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Grain
import androidx.compose.material.icons.outlined.Grass
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.OptionalNutrient
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextButton
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.valueWithUnit

@Composable
fun OptionalNutrientGoalsScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    var editing by remember { mutableStateOf<OptionalNutrient?>(null) }

    SettingsSubPage(stringResource(R.string.settings_other_nutrient_goals), onBack) {
        item {
            SectionCard(footer = stringResource(R.string.settings_other_nutrients_note)) {
                OptionalNutrient.values().forEachIndexed { index, nutrient ->
                    OptionalNutrientGoalRow(
                        nutrient = nutrient,
                        value = ui.optionalNutrientGoals.valueFor(nutrient),
                        onClick = { editing = nutrient }
                    )
                    if (index != OptionalNutrient.values().lastIndex) {
                        SettingsDivider()
                    }
                }
            }
        }

        item {
            SectionCard(footer = stringResource(R.string.settings_amino_acids_note)) {
                ToggleRow(
                    label = stringResource(R.string.nutrition_section_amino_acids),
                    checked = ui.aminoAcidEstimatesEnabled,
                    icon = Icons.Outlined.Science,
                    onChange = vm::setAminoAcidEstimatesEnabled
                )
            }
        }
    }

    editing?.let { nutrient ->
        FudGlassDialog(onDismissRequest = { editing = null }) {
            NutritionPickerSheet(
                label = stringResource(nutrient.displayNameRes),
                unit = stringResource(nutrient.unitRes),
                currentValue = ui.optionalNutrientGoals.valueFor(nutrient),
                range = nutrient.pickerRange(),
                step = nutrient.pickerStep(),
                allowCustomValue = true,
                guidanceUpperLimit = nutrient.generalAdultUpperLimit(),
                customValueDetail = nutrient::customValueDetail,
                onSave = { value ->
                    vm.setOptionalNutrientGoals(ui.optionalNutrientGoals.edited(nutrient, value))
                    editing = null
                }
            )
            FudGlassTextButton(
                text = stringResource(R.string.action_cancel),
                onClick = { editing = null },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
            )
        }
    }
}

@Composable
private fun OptionalNutrientGoalRow(
    nutrient: OptionalNutrient,
    value: Int,
    onClick: () -> Unit
) {
    SettingRow(
        stringResource(nutrient.displayNameRes),
        valueWithUnit(value.toString(), nutrient.unit),
        icon = nutrient.icon(),
        leadingContent = nutrient.vitaminLetter()?.let { letter -> { VitaminLetter(letter) } },
        onClick = onClick
    )
}

/** The same idea as the iPhone app's symbol for each nutrient. */
private fun OptionalNutrient.icon(): ImageVector = when (this) {
    OptionalNutrient.SUGAR -> Icons.Outlined.ViewInAr
    OptionalNutrient.ADDED_SUGAR -> Icons.Outlined.AddCircleOutline
    OptionalNutrient.FIBER -> Icons.Outlined.Grass
    OptionalNutrient.SATURATED_FAT -> Icons.Outlined.Contrast
    OptionalNutrient.CHOLESTEROL -> Icons.Outlined.FavoriteBorder
    OptionalNutrient.CAFFEINE -> Icons.Outlined.Coffee
    OptionalNutrient.SODIUM -> Icons.Outlined.Grain
    OptionalNutrient.POTASSIUM -> Icons.Outlined.MonitorHeart
    OptionalNutrient.TRANS_FAT -> Icons.Outlined.WarningAmber
    OptionalNutrient.CALCIUM -> Icons.Outlined.Accessibility
    OptionalNutrient.IRON -> Icons.Outlined.Bolt
    OptionalNutrient.MAGNESIUM -> Icons.Outlined.AutoAwesome
    OptionalNutrient.ZINC -> Icons.Outlined.Shield
    OptionalNutrient.FOLATE -> Icons.Outlined.Eco
    OptionalNutrient.OMEGA3 -> Icons.Outlined.WaterDrop
    else -> Icons.Outlined.FitnessCenter
}

private fun OptionalNutrient.vitaminLetter(): String? = when (this) {
    OptionalNutrient.VITAMIN_A -> "A"
    OptionalNutrient.VITAMIN_B12 -> "B"
    OptionalNutrient.VITAMIN_C -> "C"
    OptionalNutrient.VITAMIN_D -> "D"
    OptionalNutrient.VITAMIN_E -> "E"
    OptionalNutrient.VITAMIN_K -> "K"
    else -> null
}

/** A letter in a ring, drawn like the outline icons around it. */
@Composable
private fun VitaminLetter(letter: String) {
    Box(
        Modifier.size(19.dp).border(1.7.dp, AppColors.Calorie, CircleShape).clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) {
        // Sized like an icon, so it doesn't outgrow its ring with large text.
        val size = with(LocalDensity.current) { 11.dp.toSp() }
        Text(letter, fontSize = size, lineHeight = size, fontWeight = FontWeight.Bold, color = AppColors.Calorie)
    }
}

@Composable
internal fun optionalNutrientSummary(goals: OptionalNutrientGoals): String =
    stringResource(R.string.nutrient_fiber_format, goals.fiber.toString()) + ", " +
        stringResource(R.string.nutrient_sodium_format, goals.sodium.toString())

private fun OptionalNutrient.pickerRange(): IntRange = when (this) {
    OptionalNutrient.SUGAR -> 0..200
    OptionalNutrient.ADDED_SUGAR -> 0..100
    OptionalNutrient.FIBER -> 0..100
    OptionalNutrient.SATURATED_FAT -> 0..80
    OptionalNutrient.CHOLESTEROL -> 0..1000
    OptionalNutrient.CAFFEINE -> 0..1000
    OptionalNutrient.CREATINE,
    OptionalNutrient.BETA_ALANINE,
    OptionalNutrient.L_CITRULLINE,
    OptionalNutrient.L_CARNITINE,
    OptionalNutrient.L_ARGININE,
    OptionalNutrient.TAURINE,
    OptionalNutrient.BETAINE,
    OptionalNutrient.HMB -> 0..50
    OptionalNutrient.SODIUM -> 0..5000
    OptionalNutrient.POTASSIUM -> 0..7000
    OptionalNutrient.TRANS_FAT -> 0..10
    OptionalNutrient.CALCIUM -> 300..2000
    OptionalNutrient.IRON -> 5..45
    OptionalNutrient.MAGNESIUM -> 100..800
    OptionalNutrient.ZINC -> 3..40
    OptionalNutrient.VITAMIN_A -> 300..3000
    OptionalNutrient.VITAMIN_C -> 20..500
    OptionalNutrient.VITAMIN_D -> 5..100
    OptionalNutrient.VITAMIN_B12 -> 1..20
    OptionalNutrient.VITAMIN_E -> 5..100
    OptionalNutrient.VITAMIN_K -> 30..300
    OptionalNutrient.FOLATE -> 100..1000
    OptionalNutrient.OMEGA3 -> 0..10
}

private fun OptionalNutrient.pickerStep(): Int = when (this) {
    OptionalNutrient.FIBER,
    OptionalNutrient.SATURATED_FAT,
    OptionalNutrient.TRANS_FAT,
    OptionalNutrient.IRON,
    OptionalNutrient.ZINC,
    OptionalNutrient.VITAMIN_D,
    OptionalNutrient.VITAMIN_B12,
    OptionalNutrient.VITAMIN_E,
    OptionalNutrient.OMEGA3,
    OptionalNutrient.CREATINE,
    OptionalNutrient.BETA_ALANINE,
    OptionalNutrient.L_CITRULLINE,
    OptionalNutrient.L_CARNITINE,
    OptionalNutrient.L_ARGININE,
    OptionalNutrient.TAURINE,
    OptionalNutrient.BETAINE,
    OptionalNutrient.HMB -> 1
    OptionalNutrient.CHOLESTEROL,
    OptionalNutrient.CAFFEINE -> 25
    OptionalNutrient.SODIUM,
    OptionalNutrient.POTASSIUM,
    OptionalNutrient.CALCIUM,
    OptionalNutrient.VITAMIN_A,
    OptionalNutrient.FOLATE -> 50
    OptionalNutrient.MAGNESIUM -> 25
    OptionalNutrient.VITAMIN_C,
    OptionalNutrient.VITAMIN_K -> 10
    OptionalNutrient.SUGAR,
    OptionalNutrient.ADDED_SUGAR -> 5
}

/**
 * General adult upper intake levels used as non-blocking custom-goal guidance.
 * Nutrients without a clear food-inclusive upper level intentionally return null.
 */
private fun OptionalNutrient.generalAdultUpperLimit(): Int? = when (this) {
    OptionalNutrient.CALCIUM -> 2_500
    OptionalNutrient.IRON -> 45
    OptionalNutrient.ZINC -> 40
    OptionalNutrient.VITAMIN_A -> 3_000
    OptionalNutrient.VITAMIN_C -> 2_000
    OptionalNutrient.VITAMIN_D -> 100
    OptionalNutrient.VITAMIN_E -> 1_000
    OptionalNutrient.FOLATE -> 1_000
    else -> null
}

private fun OptionalNutrient.customValueDetail(value: Int): String? =
    if (this == OptionalNutrient.VITAMIN_D) "${value * 40} IU" else null
